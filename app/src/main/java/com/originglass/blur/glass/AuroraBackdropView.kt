package com.originglass.blur.glass

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Luminous ambient aurora backdrop inspired by OriginOS 7 so glass cards visibly refract color.
 * Keeps allocation zero inside onDraw and pauses automatically when hidden/detached.
 */
class AuroraBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var phase = 0f
    private var darkTheme = true
    private var animator: ValueAnimator? = null
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setDarkTheme(dark: Boolean) {
        if (darkTheme != dark) {
            darkTheme = dark
            rebuildBaseShader()
            invalidate()
        }
    }

    private fun rebuildBaseShader() {
        val h = height.toFloat().coerceAtLeast(1f)
        val w = width.toFloat().coerceAtLeast(1f)
        basePaint.shader = if (darkTheme) {
            LinearGradient(
                0f, 0f, w * 0.6f, h,
                intArrayOf(
                    Color.rgb(8, 13, 28),
                    Color.rgb(12, 22, 48),
                    Color.rgb(9, 16, 36)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                0f, 0f, w * 0.6f, h,
                intArrayOf(
                    Color.rgb(216, 232, 255),
                    Color.rgb(232, 240, 255),
                    Color.rgb(206, 224, 250)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildBaseShader()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnim()
    }

    override fun onDetachedFromWindow() {
        stopAnim()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) startAnim() else stopAnim()
    }

    private fun startAnim() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
            duration = 22000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopAnim() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, basePaint)

        val alphaPrimary = if (darkTheme) 128 else 140
        val alphaSecondary = if (darkTheme) 105 else 115
        val alphaAccent = if (darkTheme) 90 else 100

        // Floating sapphire orb (top left)
        drawOrb(
            canvas,
            cx = w * (0.22f + 0.14f * sin(phase)),
            cy = h * (0.16f + 0.06f * cos(phase)),
            radius = maxOf(w, h) * 0.44f,
            color = Color.argb(alphaPrimary, 37, 99, 235)
        )

        // Floating cyan-teal orb (mid right)
        drawOrb(
            canvas,
            cx = w * (0.82f + 0.10f * cos(phase + 1.4f)),
            cy = h * (0.36f + 0.08f * sin(phase + 1.4f)),
            radius = maxOf(w, h) * 0.38f,
            color = Color.argb(alphaSecondary, 6, 182, 212)
        )

        // Floating violet-indigo orb (lower left)
        drawOrb(
            canvas,
            cx = w * (0.26f + 0.12f * sin(phase + 2.8f)),
            cy = h * (0.76f + 0.07f * cos(phase + 2.8f)),
            radius = maxOf(w, h) * 0.42f,
            color = Color.argb(alphaAccent, 124, 58, 237)
        )
    }

    private fun drawOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        orbPaint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(color, Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, orbPaint)
    }
}
