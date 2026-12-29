package com.originglass.blur.glass

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import com.originglass.blur.core.AppPrefs

object GlassHelper {
    fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    fun dpInt(context: Context, value: Float): Int =
        dp(context, value).toInt()

    fun resolveTintColor(context: Context, preset: AppPrefs.GlassPreset): Int {
        if (preset != AppPrefs.GlassPreset.ADAPTIVE) return preset.tintHex
        return try {
            val wm = WallpaperManager.getInstance(context)
            val colors = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            colors?.primaryColor?.toArgb() ?: preset.tintHex
        } catch (_: Throwable) {
            preset.tintHex
        }
    }

    fun makeCardGlass(
        context: Context,
        cornerDp: Float = AppPrefs.cardCornerDp.toFloat(),
        opacityPercent: Int = AppPrefs.glassOpacity,
        dark: Boolean = AppPrefs.darkGlass,
        preset: AppPrefs.GlassPreset = AppPrefs.glassPreset,
        elevated: Boolean = false
    ): LiquidGlassDrawable {
        val tint = resolveTintColor(context, preset)
        val base = if (dark) Color.rgb(16, 22, 36) else Color.rgb(240, 246, 255)
        val alpha = ((opacityPercent / 100f) * 255f).toInt().coerceIn(28, 228)
        return LiquidGlassDrawable(
            cornerRadiusPx = dp(context, cornerDp),
            baseColor = base,
            tintColor = tint,
            fillAlpha = alpha,
            borderStrokePx = dp(context, if (elevated) 1.35f else 1.0f),
            isDark = dark,
            elevated = elevated
        )
    }

    fun makePillGlass(
        context: Context,
        active: Boolean = false,
        dark: Boolean = AppPrefs.darkGlass,
        accentColor: Int = Color.rgb(59, 130, 246)
    ): LiquidGlassDrawable {
        val base = if (active) {
            ColorUtils.blendARGB(accentColor, Color.WHITE, if (dark) 0.12f else 0.08f)
        } else {
            if (dark) Color.rgb(255, 255, 255) else Color.rgb(15, 23, 42)
        }
        val alpha = when {
            active -> 215
            dark -> 34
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
        if (dark) Color.argb(182, 214, 226, 248) else Color.argb(175, 45, 62, 92)

    fun subtleTextColor(dark: Boolean): Int =
        if (dark) Color.argb(138, 195, 212, 240) else Color.argb(130, 71, 85, 114)

    @SuppressLint("ClickableViewAccessibility")
    fun attachSpringPress(view: View, scaleDown: Float = 0.965f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(scaleDown).scaleY(scaleDown).setDuration(90).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
                }
            }
            false
        }
    }
}
