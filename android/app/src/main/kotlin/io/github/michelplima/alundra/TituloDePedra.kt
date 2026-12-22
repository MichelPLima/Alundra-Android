package io.github.michelplima.alundra

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.random.Random

/**
 * "ALUNDRA" em letras de pedra com um clarão vermelho que respira, desenhado aqui (nenhuma arte do jogo). Fica parado
 * quando o sistema está com as animações desligadas.
 */
@SuppressLint("ViewConstructor")
class TituloDePedra(c: Context) : View(c) {
    private var pedra: Bitmap? = null
    private var clarao: Bitmap? = null
    private val tintaClarao = Paint()
    private val pulso = ValueAnimator.ofFloat(.55f, 1f).apply {
        duration = 1800
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { invalidate() }
    }

    init {
        contentDescription = c.getString(R.string.app_name)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun animar(liga: Boolean) = if(liga && ValueAnimator.areAnimatorsEnabled()) pulso.start() else pulso.cancel()

    override fun onDetachedFromWindow() {
        pulso.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, wAntes: Int, hAntes: Int) {
        pedra = null
        clarao = null
        if(w < 100 || h < 40) return

        // Montado com corpo 100 e depois ajustado ao espaço: os dois As maiores, letras coladas e inclinadas
        val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); textSkewX = -.16f }
        val letras = Path()
        var x = 0f
        for((i, letra) in "ALUNDRA".withIndex()) {
            val grande = i == 0 || i == 6
            pincel.textSize = if(i == 0) 150f else if(grande) 122f else 88f
            val desce = if(i == 0) 26f else if(grande) 8f else 0f
            val p = Path()
            pincel.getTextPath(letra.toString(), 0, 1, x, desce, p)
            letras.addPath(p)
            x += pincel.measureText(letra.toString()) * if(i == 0) .86f else .95f
        }
        // O risco de espada por baixo
        letras.addPath(Path().apply {
            moveTo(62f, 20f); quadTo(x * .55f, 34f, x + 30f, 8f); quadTo(x * .6f, 24f, 62f, 12f); close()
        })
        val caixa = RectF().also { @Suppress("DEPRECATION") letras.computeBounds(it, true) }
        val folga = h * .13f
        val m = Matrix()
        m.setRectToRect(caixa, RectF(folga, folga, w - folga, h - folga), Matrix.ScaleToFit.CENTER)
        letras.transform(m)
        @Suppress("DEPRECATION") letras.computeBounds(caixa, true)

        val brilho = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(brilho).run {
            val t = Paint(Paint.ANTI_ALIAS_FLAG)
            t.color = Color.rgb(0xB0, 0x10, 0x08)
            t.style = Paint.Style.FILL_AND_STROKE
            t.strokeWidth = h * .05f
            t.maskFilter = BlurMaskFilter(h * .1f, BlurMaskFilter.Blur.NORMAL)
            drawPath(letras, t)
            t.color = Color.rgb(0xFF, 0x40, 0x20)
            t.strokeWidth = h * .015f
            t.maskFilter = BlurMaskFilter(h * .03f, BlurMaskFilter.Blur.NORMAL)
            drawPath(letras, t)
        }

        val frente = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(frente).run {
            val t = Paint(Paint.ANTI_ALIAS_FLAG)
            save()
            clipPath(letras)
            t.shader = LinearGradient(0f, caixa.top, 0f, caixa.bottom, intArrayOf(Color.rgb(0x9C, 0xA2, 0xA0), Color.rgb(0x5C, 0x62, 0x62), Color.rgb(0x38, 0x3A, 0x3C)), null, Shader.TileMode.CLAMP)
            drawPaint(t)
            t.shader = null
            // Textura: manchas claras e escuras
            val sorte = Random(1997)
            repeat(900) {
                val claro = sorte.nextBoolean()
                t.color = if(claro) Color.argb(26, 255, 255, 250) else Color.argb(38, 0, 0, 0)
                val r = h * (.004f + sorte.nextFloat() * .022f)
                val px = sorte.nextFloat() * w
                val py = sorte.nextFloat() * h
                drawOval(px - r * 1.7f, py - r, px + r * 1.7f, py + r, t)
            }
            restore()
            t.style = Paint.Style.STROKE
            t.strokeWidth = h * .008f
            t.shader = LinearGradient(0f, caixa.top, 0f, caixa.bottom, Color.rgb(0xD8, 0xDC, 0xD4), Color.rgb(0x14, 0x14, 0x16), Shader.TileMode.CLAMP)
            drawPath(letras, t)
        }
        clarao = brilho
        pedra = frente
    }

    override fun onDraw(c: Canvas) {
        val frente = pedra ?: return
        tintaClarao.alpha = ((if(pulso.isRunning) pulso.animatedValue as Float else 1f) * 255).toInt()
        c.drawBitmap(clarao!!, 0f, 0f, tintaClarao)
        c.drawBitmap(frente, 0f, 0f, null)
    }
}
