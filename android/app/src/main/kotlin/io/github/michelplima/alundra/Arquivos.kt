package io.github.michelplima.alundra

import android.content.Context
import java.io.File

/**
 * Pasta de dados do jogo: Android/data/<app>/files. É a "pasta do executável" para o motor (disc/, saves/, mods/,
 * settings.toml), acessível por USB para backup dos saves.
 */
object Arquivos {
    fun pasta(c: Context): File = c.getExternalFilesDir(null) ?: c.filesDir

    fun log(c: Context) = File(pasta(c), "alundra.log")

    /** Copia os dados que vêm no APK (assets/dados) uma vez por versão instalada. */
    fun instalarDados(c: Context) {
        val carimbo = File(pasta(c), ".versao_dos_dados")
        val versao = c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime.toString()
        if(carimbo.isFile && carimbo.readText() == versao) return
        File(pasta(c), "mods/bundled").deleteRecursively() // pacotes que saíram do app não ficam para trás
        copiar(c, "dados", pasta(c))
        carimbo.writeText(versao)
    }

    private fun copiar(c: Context, de: String, para: File) {
        val filhos = c.assets.list(de)
        if(!filhos.isNullOrEmpty()) return filhos.forEach { copiar(c, "$de/$it", File(para, it)) }
        // As escolhas do jogador sobrevivem às atualizações
        if(para.name == "state.toml" && para.exists()) return
        para.parentFile?.mkdirs()
        c.assets.open(de).use { e -> para.outputStream().use { e.copyTo(it) } }
    }

    /**
     * Antes de abrir o jogo pelo menu do app: as trapaças começam sempre desligadas. O reinício pelo menu do jogo não
     * passa por aqui, senão nunca daria para ligar uma.
     */
    fun prepararPartida(c: Context) {
        val estado = File(pasta(c), "mods/state.toml")
        if(estado.isFile) {
            var trapaca = false
            val antes = estado.readLines()
            val depois = antes.map { linha ->
                if(linha.startsWith("[[")) trapaca = false
                if(linha.startsWith("id = \"cheat")) trapaca = true
                if(trapaca && linha.startsWith("enabled = true")) "enabled = false" else linha
            }
            if(depois != antes) estado.writeText(depois.joinToString("\n", postfix = "\n"))
        }
        // O menu do jogo é em português; nos outros idiomas ele começa em inglês
        val idioma = File(pasta(c), "ui_language.txt")
        if(!idioma.exists() && !Idioma.portugues()) idioma.writeText("en\n")
    }
}
