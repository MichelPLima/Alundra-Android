package io.github.michelplima.alundra

import android.content.res.Configuration
import android.content.res.Resources
import android.view.ContextThemeWrapper
import java.util.Locale

/**
 * Idioma das telas do app: português se o do aparelho for pt-BR, inglês para todos os outros. A escolha do próprio
 * Android não serve: ela também usa o português em pt-PT e quando ele é só o segundo idioma do aparelho.
 */
object Idioma {
    private fun doAparelho() = Resources.getSystem().configuration.locales[0]

    fun portugues() = doAparelho().let { it.language == "pt" && it.country == "BR" }

    /** Chamar em attachBaseContext, antes de qualquer uso dos recursos. */
    fun aplicar(tela: ContextThemeWrapper) = tela.applyOverrideConfiguration(Configuration().apply {
        fontScale = 0f // 0 = não mexer: só o idioma muda
        setLocale(if(portugues()) doAparelho() else Locale.ENGLISH)
    })
}
