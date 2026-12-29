package com.originglass.blur.glass

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

/**
 * Draws an OriginOS 7-inspired Liquid Glass surface:
 * - Translucent frosted base blended with optional accent tint
 * - Diagonal specular sheen layer
 * - Refractive hairline rim border (bright top-left & subtle bottom-right highlight)
 */
class LiquidGlassDrawable(
    private var cornerRadiusPx: Float,
    private var baseColor: Int,
    private var tintColor: Int,
    private var fillAlpha: Int,
    private var borderStrokePx: Float,
    private var isDark: Boolean = true,
    private var elevated: Boolean = false
) : Drawable() {

    private val rectF = RectF()
    private val borderRectF = RectF()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = borderStrokePx
    }

    private fun rebuildShaders(bounds: Rect) {
        if (bounds.isEmpty) return
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()

        // Blend base frost color with subtle tint wash.
        val blended = ColorUtils.blendARGB(baseColor, tintColor, if (isDark) 0.16f else 0.14f)
        fillPaint.color = ColorUtils.setAlphaComponent(blended, fillAlpha.coerceIn(18, 240))

        // Top-left to bottom-right specular sheen simulating curved liquid glass.
        val topSheenAlpha = when {
            isDark && elevated -> 48
            isDark -> 30
            elevated -> 140
            else -> 95
        }
        val midSheenAlpha = if (isDark) 8 else 26
        val bottomSheenAlpha = if (isDark) 18 else 42

        sheenPaint.shader = LinearGradient(
            bounds.left.toFloat(), bounds.top.toFloat(),
            bounds.left + w * 0.85f, bounds.top + h,
            intArrayOf(
                Color.argb(topSheenAlpha, 255, 255, 255),
                Color.argb(midSheenAlpha, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Color.argb(bottomSheenAlpha, 210, 232, 255)
            ),
            floatArrayOf(0f, 0.35f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        // Hairline refractive rim border.
        val brightRim = if (isDark) Color.argb(if (elevated) 145 else 108, 255, 255, 255)
        else Color.argb(if (elevated) 230 else 195, 255, 255, 255)
        val dimRim = if (isDark) Color.argb(26, 255, 255, 255) else Color.argb(55, 120, 145, 190)
        val secondaryRim = if (isDark) Color.argb(66, 175, 216, 255) else Color.argb(130, 255, 255, 255)

        borderPaint.strokeWidth = borderStrokePx
        borderPaint.shader = LinearGradient(
            bounds.left.toFloat(), bounds.top.toFloat(),
            bounds.right.toFloat(), bounds.bottom.toFloat(),
            intArrayOf(brightRim, dimRim, secondaryRim),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    fun updateStyle(
        cornerRadiusPx: Float = this.cornerRadiusPx,
        baseColor: Int = this.baseColor,
        tintColor: Int = this.tintColor,
        fillAlpha: Int = this.fillAlpha,
        isDark: Boolean = this.isDark
    ) {
        this.cornerRadiusPx = cornerRadiusPx
        this.baseColor = baseColor
        this.tintColor = tintColor
        this.fillAlpha = fillAlpha
        this.isDark = isDark
        rebuildShaders(bounds)
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        val inset = borderStrokePx / 2f
        borderRectF.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        rebuildShaders(bounds)
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return
        val r = cornerRadiusPx.coerceAtMost(minOf(rectF.width(), rectF.height()) / 2f)
        canvas.drawRoundRect(rectF, r, r, fillPaint)
        canvas.drawRoundRect(rectF, r, r, sheenPaint)
        canvas.drawRoundRect(borderRectF, r, r, borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        sheenPaint.alpha = alpha
        borderPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
