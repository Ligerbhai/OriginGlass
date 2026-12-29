package com.originglass.blur.glass

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import com.originglass.blur.core.AppPrefs

object GlassHelper {
    val ORIGIN_BLUE = Color.rgb(37, 99, 235)

    fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    fun dpInt(context: Context, value: Float): Int =
        dp(context, value).toInt()

    fun makeCardGlass(
        context: Context,
        cornerDp: Float = 24f,
        opacityPercent: Int = 48,
        dark: Boolean = AppPrefs.darkGlass,
        tintColor: Int = ORIGIN_BLUE,
        elevated: Boolean = false
    ): LiquidGlassDrawable {
        val base = if (dark) Color.rgb(16, 22, 36) else Color.rgb(240, 246, 255)
        val alpha = ((opacityPercent / 100f) * 255f).toInt().coerceIn(28, 228)
        return LiquidGlassDrawable(
            cornerRadiusPx = dp(context, cornerDp),
            baseColor = base,
            tintColor = tintColor,
            fillAlpha = alpha,
            borderStrokePx = dp(context, if (elevated) 1.3f else 1.0f),
            isDark = dark,
            elevated = elevated
        )
    }

    fun makePillGlass(
        context: Context,
        active: Boolean = false,
        dark: Boolean = AppPrefs.darkGlass,
        accentColor: Int = ORIGIN_BLUE
    ): LiquidGlassDrawable {
        val base = if (active) {
            ColorUtils.blendARGB(accentColor, Color.WHITE, if (dark) 0.12f else 0.08f)
        } else {
            if (dark) Color.rgb(255, 255, 255) else Color.rgb(15, 23, 42)
        }
        val alpha = when {
            active -> 218
            dark -> 36
            else -> 24
        }
        return LiquidGlassDrawable(
            cornerRadiusPx = dp(context, 99f),
            baseColor = base,
            tintColor = if (active) accentColor else base,
            fillAlpha = alpha,
            borderStrokePx = dp(context, 1f),
            isDark = dark,
            elevated = active
        )
    }

    fun primaryTextColor(dark: Boolean): Int =
        if (dark) Color.argb(245, 248, 251, 255) else Color.argb(242, 15, 23, 42)

    fun secondaryTextColor(dark: Boolean): Int =
        if (dark) Color.argb(185, 214, 226, 248) else Color.argb(175, 45, 62, 92)

    fun subtleTextColor(dark: Boolean): Int =
        if (dark) Color.argb(140, 195, 212, 240) else Color.argb(132, 71, 85, 114)

    @SuppressLint("ClickableViewAccessibility")
    fun attachSpringPress(view: View, scaleDown: Float = 0.965f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(scaleDown).scaleY(scaleDown).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
            }
            false
        }
    }
}
