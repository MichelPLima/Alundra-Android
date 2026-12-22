package io.github.michelplima.alundra

import android.content.Context
import android.net.Uri
import android.os.StatFs
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * O disco do jogo, em files/disc/. Fica um por vez: importar outra edição troca a que está lá, e cada uma tem os seus
 * cartões de memória. As Definitive Editions também podem sair do disco americano com o .xdelta oficial, aplicado aqui.
 */
object Disco {
    /** [config] é o arquivo de configuração do motor para este disco. */
    enum class Edicao(val arquivo: String, val tamanho: Long, val sha256: String, val config: String, val nome: Int, val pronta: Int) {
        USA(BuildConfig.USA_ARQUIVO, BuildConfig.USA_TAMANHO, BuildConfig.USA_SHA256, "game-usa.toml", R.string.disco_usa, R.string.usa_ok),
        DE_USA(BuildConfig.DE_USA_ARQUIVO, BuildConfig.DE_USA_TAMANHO, BuildConfig.DE_USA_SHA256, "game-de-usa.toml", R.string.disco_de_usa, R.string.de_usa_ok),
        PTBR(BuildConfig.PTBR_ARQUIVO, BuildConfig.PTBR_TAMANHO, BuildConfig.PTBR_SHA256, "game.toml", R.string.disco_ptbr, R.string.ptbr_ok),
    }

    private fun pasta(c: Context) = File(Arquivos.pasta(c), "disc")
    private fun bin(c: Context, e: Edicao) = File(pasta(c), e.arquivo)
    fun cue(c: Context, e: Edicao) = File(pasta(c), e.arquivo.removeSuffix(".bin") + ".cue")

    /** A edição importada. Os arquivos só ganham o nome final depois de conferidos, então o tamanho basta. */
    fun edicao(c: Context): Edicao? {
        // Até a 0.1.0 o disco americano esperava o patch com este nome
        val antigo = File(pasta(c), "original.bin")
        if(antigo.length() == Edicao.USA.tamanho && antigo.renameTo(bin(c, Edicao.USA))) gravarCue(c, Edicao.USA)
        return Edicao.entries.lastOrNull { bin(c, it).length() == it.tamanho && cue(c, it).isFile }
    }

    /** Importa um .bin, um .zip com ele ou o .xdelta, pelo conteúdo. Devolve o texto do resultado. */
    fun importar(c: Context, uri: Uri, progresso: (Int) -> Unit): Int {
        val arquivo = c.contentResolver.openInputStream(uri) ?: throw IOException("openInputStream")
        return BufferedInputStream(arquivo, 1 shl 16).use { e ->
            e.mark(16)
            val inicio = ByteArray(12)
            var n = 0
            while(n < 12) { val lido = e.read(inicio, n, 12 - n); if(lido < 0) break; n += lido }
            e.reset()
            fun comeca(vararg b: Int) = b.indices.all { inicio[it] == b[it].toByte() }
            when {
                comeca(0xD6, 0xC3, 0xC4) -> aplicarPatch(c, e, progresso)
                comeca(0x50, 0x4B, 0x03, 0x04) -> importarZip(c, e, progresso)
                comeca(0x52, 0x61, 0x72, 0x21) || comeca(0x37, 0x7A, 0xBC, 0xAF) -> R.string.disco_compactado
                comeca(0x46, 0x49, 0x4C, 0x45) -> R.string.disco_cue // "FILE"
                comeca(0, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0) -> copiar(c, e, progresso)
                else -> R.string.disco_errado
            }
        }
    }

    private fun importarZip(c: Context, e: InputStream, progresso: (Int) -> Unit): Int {
        val zip = ZipInputStream(e)
        while(true) {
            val item = zip.nextEntry ?: return R.string.disco_errado
            val nome = item.name.lowercase()
            if(nome.endsWith(".xdelta")) return aplicarPatch(c, zip, progresso)
            if(nome.endsWith(".bin") || nome.endsWith(".img")) return copiar(c, zip, progresso)
        }
    }

    private fun copiar(c: Context, e: InputStream, progresso: (Int) -> Unit): Int {
        val maior = Edicao.entries.maxOf { it.tamanho }
        if(!cabe(c, maior)) return R.string.sem_espaco
        val temp = File(pasta(c), "importando.parte")
        try {
            val hash = gravar(temp) { saida ->
                val b = ByteArray(1 shl 18)
                var total = 0L
                while(true) {
                    val n = e.read(b)
                    if(n < 0) break
                    total += n
                    if(total > maior) return R.string.disco_errado
                    saida.write(b, 0, n)
                    progresso((total * 1000 / maior).toInt())
                }
            }
            val edicao = Edicao.entries.find { it.sha256 == hash } ?: return R.string.disco_errado
            return concluir(c, temp, edicao)
        } finally {
            temp.delete()
        }
    }

    private fun aplicarPatch(c: Context, patch: InputStream, progresso: (Int) -> Unit): Int {
        if(edicao(c) != Edicao.USA) return R.string.patch_sem_disco
        val possiveis = Edicao.entries - Edicao.USA // só o resultado diz de qual edição é o patch
        val maior = possiveis.maxOf { it.tamanho }
        if(!cabe(c, maior)) return R.string.sem_espaco
        val temp = File(pasta(c), "importando.parte")
        try {
            val hash = FileChannel.open(bin(c, Edicao.USA).toPath(), StandardOpenOption.READ).use { canal ->
                val origem = canal.map(FileChannel.MapMode.READ_ONLY, 0, canal.size())
                gravar(temp) { saida ->
                    Vcdiff(patch, origem).aplicar(saida) { progresso((it * 1000 / maior).toInt()) }
                }
            }
            val edicao = possiveis.find { it.sha256 == hash } ?: return R.string.patch_errado
            return concluir(c, temp, edicao)
        } finally {
            temp.delete()
        }
    }

    private fun concluir(c: Context, temp: File, edicao: Edicao): Int {
        mover(temp, bin(c, edicao))
        gravarCue(c, edicao)
        // Só a cópia do app; os saves das outras edições ficam
        for(outra in Edicao.entries - edicao) { bin(c, outra).delete(); cue(c, outra).delete() }
        return edicao.pronta
    }

    private fun gravarCue(c: Context, e: Edicao) =
        cue(c, e).writeText("FILE \"${e.arquivo}\" BINARY\n  TRACK 01 MODE2/2352\n    INDEX 01 00:00:00\n")

    private inline fun gravar(destino: File, escrever: (OutputStream) -> Unit): String {
        destino.parentFile?.mkdirs()
        val hash = MessageDigest.getInstance("SHA-256")
        DigestOutputStream(FileOutputStream(destino), hash).use(escrever)
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    private fun mover(de: File, para: File) {
        para.delete()
        if(!de.renameTo(para)) throw IOException(para.name)
    }

    private fun cabe(c: Context, bytes: Long): Boolean {
        pasta(c).mkdirs()
        File(pasta(c), "importando.parte").delete() // sobra de uma importação interrompida
        return StatFs(pasta(c).path).availableBytes > bytes + (32L shl 20)
    }
}
