package io.github.michelplima.alundra

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView

/** Cores da tela de título do jogo: pedra, creme e brasa sobre preto. */
object Cores {
    val CREME = Color.rgb(0xF0, 0xE6, 0xC0)
    val APAGADO = Color.rgb(0x86, 0x7E, 0x66)
    val DOURADO = Color.rgb(0xFF, 0xD8, 0x70)
    val BRASA = Color.rgb(0xC8, 0x24, 0x10)
    val PEDRA = Color.rgb(0x6E, 0x72, 0x70)
    val PEDRA_CLARA = Color.rgb(0xA8, 0xAC, 0xA6)
    val PEDRA_ESCURA = Color.rgb(0x2A, 0x2C, 0x2C)
}

/** Moldura de pedra sobre fundo quase preto. [u] é a unidade de medida da tela inicial. */
class Janela(private val u: Int) : Drawable() {
    private val tinta = Paint()

    override fun draw(c: Canvas) {
        fun retangulo(borda: Float, cor: Int) {
            tinta.color = cor
            c.drawRect(bounds.left + borda, bounds.top + borda, bounds.right - borda, bounds.bottom - borda, tinta)
        }
        retangulo(0f, Cores.PEDRA_ESCURA)
        retangulo(.7f * u, Cores.PEDRA_CLARA)
        retangulo(1.4f * u, Cores.PEDRA)
        retangulo(2.4f * u, Cores.PEDRA_ESCURA)
        retangulo(3.1f * u, Color.rgb(0x0C, 0x0B, 0x0E))
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filtro: ColorFilter?) {}
    @Deprecated("Exigido pela classe base")
    override fun getOpacity() = PixelFormat.OPAQUE
}

@SuppressLint("ViewConstructor")
open class Texto(c: Context, protected val u: Int, corpo: Float = 12f) : TextView(c) {
    init {
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        includeFontPadding = false
        setTextSize(TypedValue.COMPLEX_UNIT_PX, corpo * u)
        setTextColor(Cores.CREME)
    }
}

/** Opção do menu. A escolhida ([isActivated]) fica dourada sobre um clarão de brasa, como no título do jogo. */
@SuppressLint("ViewConstructor")
class Opcao(c: Context, u: Int) : Texto(c, u, 13f) {
    private val tinta = Paint()

    init {
        isFocusable = true
        isClickable = true
        background = null
        defaultFocusHighlightEnabled = false
        gravity = Gravity.CENTER_VERTICAL
        setPadding(9 * u, 0, 9 * u, 0)
    }

    override fun onSizeChanged(w: Int, h: Int, wAntes: Int, hAntes: Int) {
        super.onSizeChanged(w, h, wAntes, hAntes)
        tinta.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(0, Cores.BRASA, Cores.BRASA, 0), floatArrayOf(0f, .1f, .55f, 1f), Shader.TileMode.CLAMP)
    }

    private fun colorir() = setTextColor(if(!isEnabled) Cores.APAGADO else if(isActivated || isPressed) Cores.DOURADO else Cores.CREME)

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        colorir()
    }

    override fun onDraw(c: Canvas) {
        if(isActivated) {
            tinta.alpha = if(!isEnabled) 60 else if(isPressed) 220 else 150
            c.drawRect(0f, height * .12f, width.toFloat(), height * .88f, tinta)
        }
        super.onDraw(c)
    }
}
