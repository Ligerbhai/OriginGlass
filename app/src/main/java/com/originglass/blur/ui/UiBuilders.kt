package com.originglass.blur.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.materialswitch.MaterialSwitch
import com.originglass.blur.glass.GlassHelper

object UiBuilders {

    fun glassCard(
        ctx: Context,
        dark: Boolean,
        elevated: Boolean = false,
        padDp: Float = 16f,
        bottomMarginDp: Float = 12f
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassHelper.makeCardGlass(
                context = ctx,
                cornerDp = 24f,
                opacityPercent = if (dark) (if (elevated) 58 else 46) else (if (elevated) 70 else 58),
                dark = dark,
                elevated = elevated
            )
            val p = GlassHelper.dpInt(ctx, padDp)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = GlassHelper.dpInt(ctx, bottomMarginDp)
            }
        }
    }

    fun sectionLabel(ctx: Context, text: String, dark: Boolean): TextView {
        return TextView(ctx).apply {
            this.text = text.uppercase()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.08f
            setTextColor(GlassHelper.subtleTextColor(dark))
            setPadding(
                GlassHelper.dpInt(ctx, 6f),
                GlassHelper.dpInt(ctx, 8f),
                GlassHelper.dpInt(ctx, 6f),
                GlassHelper.dpInt(ctx, 8f)
            )
        }
    }

    fun badge(ctx: Context, text: String, color: Int, dark: Boolean): TextView {
        return TextView(ctx).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (dark) ColorUtils.blendARGB(color, Color.WHITE, 0.55f) else color)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassHelper.dp(ctx, 99f)
                setColor(ColorUtils.setAlphaComponent(color, if (dark) 52 else 30))
                setStroke(GlassHelper.dpInt(ctx, 0.8f), ColorUtils.setAlphaComponent(color, if (dark) 115 else 85))
            }
            val hp = GlassHelper.dpInt(ctx, 10f)
            val vp = GlassHelper.dpInt(ctx, 4f)
            setPadding(hp, vp, hp, vp)
        }
    }

    fun pillButton(
        ctx: Context,
        label: String,
        primary: Boolean,
        dark: Boolean,
        accent: Int = GlassHelper.ORIGIN_BLUE,
        onClick: () -> Unit
    ): TextView {
        return TextView(ctx).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (primary) Color.WHITE else GlassHelper.primaryTextColor(dark))
            background = GlassHelper.makePillGlass(ctx, active = primary, dark = dark, accentColor = accent)
            val hp = GlassHelper.dpInt(ctx, 14f)
            val vp = GlassHelper.dpInt(ctx, 10f)
            setPadding(hp, vp, hp, vp)
            GlassHelper.attachSpringPress(this, 0.96f)
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        }
    }

    fun switchRow(
        ctx: Context,
        title: String,
        subtitle: String,
        checked: Boolean,
        dark: Boolean,
        onToggle: (Boolean) -> Unit
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, GlassHelper.dpInt(ctx, 4f), 0, GlassHelper.dpInt(ctx, 4f))
        }
        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = GlassHelper.dpInt(ctx, 12f)
            }
        }
        textCol.addView(TextView(ctx).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
        })
        if (subtitle.isNotBlank()) {
            textCol.addView(TextView(ctx).apply {
                text = subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(GlassHelper.secondaryTextColor(dark))
                setPadding(0, GlassHelper.dpInt(ctx, 2f), 0, 0)
            })
        }
        val sw = MaterialSwitch(ctx).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked ->
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onToggle(isChecked)
            }
        }
        row.addView(textCol)
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        return row
    }

    fun divider(ctx: Context, dark: Boolean): View {
        return View(ctx).apply {
            setBackgroundColor(if (dark) Color.argb(26, 255, 255, 255) else Color.argb(24, 15, 23, 42))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                GlassHelper.dpInt(ctx, 0.8f).coerceAtLeast(1)
            ).apply {
                val vm = GlassHelper.dpInt(ctx, 8f)
                setMargins(0, vm, 0, vm)
            }
        }
    }
}
