package io.github.michelplima.alundra

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.DigestOutputStream
import java.security.MessageDigest

/**
 * Confere o aplicador com os arquivos de verdade, que não vão para o git:
 * ALUNDRA_ORIGINAL = Alundra (USA) (Rev 1).bin, ALUNDRA_PATCH = o .xdelta da 4.1, USA ou PT-BR.
 */
class VcdiffTest {
    @Test fun `disco americano mais patch da a Definitive Edition`() {
        val original = System.getenv("ALUNDRA_ORIGINAL")
        val patch = System.getenv("ALUNDRA_PATCH")
        assumeTrue(original != null && patch != null)
        val hash = MessageDigest.getInstance("SHA-256")
        var total = 0L
        FileChannel.open(File(original!!).toPath(), StandardOpenOption.READ).use { canal ->
            val origem = canal.map(FileChannel.MapMode.READ_ONLY, 0, canal.size())
            File(patch!!).inputStream().use { p -> Vcdiff(p, origem).aplicar(DigestOutputStream(OutputStream.nullOutputStream(), hash)) { total = it } }
        }
        val edicoes = mapOf(BuildConfig.PTBR_SHA256 to BuildConfig.PTBR_TAMANHO, BuildConfig.DE_USA_SHA256 to BuildConfig.DE_USA_TAMANHO)
        assertEquals(edicoes[hash.digest().joinToString("") { "%02x".format(it) }], total)
    }
}
