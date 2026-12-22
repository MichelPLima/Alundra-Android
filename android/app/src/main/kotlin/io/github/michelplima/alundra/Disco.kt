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
 * O disco do jogo, em files/disc/. O app só roda a Definitive Edition 4.1 PT-BR, e há dois jeitos de tê-la: importar o
 * .bin já pronto, ou importar o disco americano e depois o .xdelta oficial, que é aplicado aqui.
 */
object Disco {
    enum class Estado { FALTA, FALTA_PATCH, PRONTO }

    private fun pasta(c: Context) = File(Arquivos.pasta(c), "disc")
    private fun pronto(c: Context) = File(pasta(c), BuildConfig.DISCO_ARQUIVO)
    private fun original(c: Context) = File(pasta(c), "original.bin")
    fun cue(c: Context) = File(pasta(c), BuildConfig.DISCO_ARQUIVO.removeSuffix(".bin") + ".cue")

    /** Os arquivos só ganham o nome final depois de conferidos, então o tamanho basta. */
    fun estado(c: Context) = when {
        pronto(c).length() == BuildConfig.DISCO_TAMANHO && cue(c).isFile -> Estado.PRONTO
        original(c).length() == BuildConfig.ORIGINAL_TAMANHO -> Estado.FALTA_PATCH
        else -> Estado.FALTA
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
        if(!cabe(c, BuildConfig.ORIGINAL_TAMANHO)) return R.string.sem_espaco
        val temp = File(pasta(c), "importando.parte")
        try {
            val hash = gravar(temp) { saida ->
                val b = ByteArray(1 shl 18)
                var total = 0L
                while(true) {
                    val n = e.read(b)
                    if(n < 0) break
                    total += n
                    if(total > BuildConfig.ORIGINAL_TAMANHO) return R.string.disco_errado
                    saida.write(b, 0, n)
                    progresso((total * 1000 / BuildConfig.ORIGINAL_TAMANHO).toInt())
                }
            }
            return when(hash) {
                BuildConfig.DISCO_SHA256 -> concluir(c, temp)
                BuildConfig.ORIGINAL_SHA256 -> {
                    mover(temp, original(c))
                    R.string.original_ok
                }
                else -> R.string.disco_errado
            }
        } finally {
            temp.delete()
        }
    }

    private fun aplicarPatch(c: Context, patch: InputStream, progresso: (Int) -> Unit): Int {
        if(estado(c) == Estado.PRONTO) return R.string.disco_ok
        if(estado(c) != Estado.FALTA_PATCH) return R.string.patch_sem_disco
        if(!cabe(c, BuildConfig.DISCO_TAMANHO)) return R.string.sem_espaco
        val temp = File(pasta(c), "importando.parte")
        try {
            val hash = FileChannel.open(original(c).toPath(), StandardOpenOption.READ).use { canal ->
                val origem = canal.map(FileChannel.MapMode.READ_ONLY, 0, canal.size())
                gravar(temp) { saida ->
                    Vcdiff(patch, origem).aplicar(saida) { progresso((it * 1000 / BuildConfig.DISCO_TAMANHO).toInt()) }
                }
            }
            return if(hash == BuildConfig.DISCO_SHA256) concluir(c, temp) else R.string.patch_errado
        } finally {
            temp.delete()
        }
    }

    private fun concluir(c: Context, temp: File): Int {
        mover(temp, pronto(c))
        cue(c).writeText("FILE \"${BuildConfig.DISCO_ARQUIVO}\" BINARY\n  TRACK 01 MODE2/2352\n    INDEX 01 00:00:00\n")
        original(c).delete() // só a cópia do app
        return R.string.disco_ok
    }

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
