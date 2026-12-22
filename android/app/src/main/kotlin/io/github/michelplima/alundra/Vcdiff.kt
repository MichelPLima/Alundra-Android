package io.github.michelplima.alundra

import org.tukaani.xz.XZInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.zip.Adler32

/**
 * Aplica patches .xdelta (VCDIFF, RFC 3284, com as extensões do xdelta3: compressão LZMA das seções e Adler-32 por
 * janela). O patch é lido em sequência; o [original] precisa de acesso aleatório.
 */
class Vcdiff(patch: InputStream, private val original: ByteBuffer) {
    private val entrada = patch.buffered(1 shl 16)
    private val comprimido: Boolean
    // Cada tipo de seção é um fluxo LZMA único, que continua de uma janela para a outra
    private val fluxos = Array(3) { Fluxo() }

    private val perto = IntArray(4)
    private val igual = IntArray(3 * 256)
    private var proximo = 0

    init {
        if(byte() != 0xD6 || byte() != 0xC3 || byte() != 0xC4 || byte() != 0) throw IOException("VCDIFF")
        val indicador = byte()
        comprimido = indicador and 1 != 0
        if(comprimido && byte() != 2) throw IOException("VCDIFF: compressor")
        if(indicador and 2 != 0) throw IOException("VCDIFF: tabela")
        if(indicador and 4 != 0) ler(numero())
    }

    /** Grava o arquivo novo em [saida]. [progresso] recebe os bytes já gravados. */
    fun aplicar(saida: OutputStream, progresso: (Long) -> Unit) {
        var total = 0L
        while(true) {
            val janela = entrada.read()
            if(janela < 0) break
            if(janela and 2 != 0) throw IOException("VCDIFF: VCD_TARGET")
            val temOrigem = janela and 1 != 0
            val tamOrigem = if(temOrigem) numero() else 0
            val posOrigem = if(temOrigem) numero() else 0
            if(posOrigem.toLong() + tamOrigem > original.capacity()) throw IOException("VCDIFF: origem")
            numero() // tamanho da janela codificada
            val alvo = ByteArray(numero().also { if(it > MAIOR_JANELA) throw IOException("VCDIFF: janela") })
            val compressao = byte()
            val tamanhos = IntArray(3) { numero() }
            val soma = if(janela and 4 != 0) (0 until 4).fold(0L) { n, _ -> n shl 8 or byte().toLong() } else -1L
            val secoes = Array(3) { i ->
                val bruto = ler(tamanhos[i])
                Secao(if(comprimido && compressao shr i and 1 != 0) fluxos[i].abrir(bruto) else bruto)
            }
            montar(alvo, secoes[0], secoes[1], secoes[2], posOrigem, tamOrigem)
            if(soma >= 0 && Adler32().apply { update(alvo) }.value != soma) throw IOException("VCDIFF: Adler-32")
            saida.write(alvo)
            total += alvo.size
            progresso(total)
        }
    }

    private fun montar(alvo: ByteArray, dados: Secao, instrucoes: Secao, enderecos: Secao, posOrigem: Int, tamOrigem: Int) {
        perto.fill(0)
        igual.fill(0)
        proximo = 0
        val origem = original.duplicate()
        var t = 0
        while(instrucoes.resta()) {
            val codigo = instrucoes.byte()
            for(metade in 0..1) {
                val op = TABELA[codigo * 6 + metade * 3]
                if(op == NADA) continue
                var n = TABELA[codigo * 6 + metade * 3 + 1]
                if(n == 0) n = instrucoes.numero()
                if(n < 0 || n > alvo.size - t) throw IOException("VCDIFF: tamanho")
                when(op) {
                    SOMA -> dados.copiar(alvo, t, n)
                    REPETE -> alvo.fill(dados.byte().toByte(), t, t + n)
                    COPIA -> {
                        var de = endereco(TABELA[codigo * 6 + metade * 3 + 2], enderecos, tamOrigem + t)
                        var para = t
                        var falta = n
                        if(de < tamOrigem) {
                            val parte = minOf(falta, tamOrigem - de)
                            origem.position(posOrigem + de)
                            origem.get(alvo, para, parte)
                            de += parte; para += parte; falta -= parte
                        }
                        // Um a um: a cópia pode alcançar o que ela mesma escreve
                        var i = de - tamOrigem
                        while(falta-- > 0) alvo[para++] = alvo[i++]
                    }
                }
                t += n
            }
        }
        if(t != alvo.size) throw IOException("VCDIFF: janela incompleta")
    }

    private fun endereco(modo: Int, s: Secao, aqui: Int): Int {
        val e = when(modo) {
            0 -> s.numero()
            1 -> aqui - s.numero()
            in 2..5 -> perto[modo - 2] + s.numero()
            else -> igual[(modo - 6) * 256 + s.byte()]
        }
        if(e < 0 || e >= aqui) throw IOException("VCDIFF: endereço")
        perto[proximo] = e
        proximo = (proximo + 1) % perto.size
        igual[e % igual.size] = e
        return e
    }

    private fun byte() = entrada.read().also { if(it < 0) throw EOFException() }

    private fun numero(): Int = numero(::byte)

    private fun ler(n: Int): ByteArray {
        if(n < 0 || n > MAIOR_JANELA) throw IOException("VCDIFF: seção")
        val b = ByteArray(n)
        var lido = 0
        while(lido < n) lido += entrada.read(b, lido, n - lido).also { if(it < 0) throw EOFException() }
        return b
    }

    private class Secao(private val b: ByteArray) {
        private var i = 0
        fun resta() = i < b.size
        fun byte() = if(i < b.size) b[i++].toInt() and 0xFF else throw EOFException()
        fun numero() = numero(::byte)
        fun copiar(para: ByteArray, em: Int, n: Int) {
            if(n > b.size - i) throw EOFException()
            b.copyInto(para, em, i, i + n)
            i += n
        }
    }

    /** Entrega ao descompressor os pedaços do fluxo LZMA que cada janela traz. */
    private class Fluxo : InputStream() {
        private var pedaco = ByteArray(0)
        private var i = 0
        private var xz: XZInputStream? = null

        fun abrir(bruto: ByteArray): ByteArray {
            pedaco = bruto
            i = 0
            val n = numero { read().also { if(it < 0) throw EOFException() } }
            if(n < 0 || n > MAIOR_JANELA) throw IOException("VCDIFF: seção")
            val fonte = xz ?: XZInputStream(this).also { xz = it }
            val saida = ByteArray(n)
            var lido = 0
            while(lido < n) lido += fonte.read(saida, lido, n - lido).also { if(it < 0) throw EOFException() }
            return saida
        }

        override fun read() = if(i < pedaco.size) pedaco[i++].toInt() and 0xFF else -1
        override fun read(b: ByteArray, em: Int, n: Int): Int {
            if(n == 0) return 0
            if(i >= pedaco.size) return -1
            val parte = minOf(n, pedaco.size - i)
            pedaco.copyInto(b, em, i, i + parte)
            i += parte
            return parte
        }
    }

    private companion object {
        const val MAIOR_JANELA = 64 shl 20
        const val NADA = 0
        const val SOMA = 1
        const val REPETE = 2
        const val COPIA = 3

        inline fun numero(byte: () -> Int): Int {
            var n = 0L
            while(true) {
                val b = byte()
                n = n shl 7 or (b and 0x7F).toLong()
                if(n > Int.MAX_VALUE) throw IOException("VCDIFF: número")
                if(b and 0x80 == 0) return n.toInt()
            }
        }

        /** Tabela padrão da RFC 3284: 256 códigos com duas instruções (tipo, tamanho, modo) cada. */
        val TABELA = IntArray(256 * 6).also { t ->
            var c = 0
            fun par(op1: Int, n1: Int, m1: Int, op2: Int = NADA, n2: Int = 0, m2: Int = 0) {
                intArrayOf(op1, n1, m1, op2, n2, m2).copyInto(t, c++ * 6)
            }
            par(REPETE, 0, 0)
            for(n in 0..17) par(SOMA, n, 0)
            for(m in 0..8) { par(COPIA, 0, m); for(n in 4..18) par(COPIA, n, m) }
            for(m in 0..5) for(s in 1..4) for(n in 4..6) par(SOMA, s, 0, COPIA, n, m)
            for(m in 6..8) for(s in 1..4) par(SOMA, s, 0, COPIA, 4, m)
            for(m in 0..8) par(COPIA, 4, m, SOMA, 1, 0)
            check(c == 256)
        }
    }
}
