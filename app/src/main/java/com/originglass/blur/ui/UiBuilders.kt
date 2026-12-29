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
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.materialswitch.MaterialSwitch
import com.originglass.blur.core.AppPrefs
import com.originglass.blur.glass.GlassHelper
import com.originglass.blur.glass.LiquidGlassDrawable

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
                opacityPercent = if (dark) (if (elevated) 56 else 44) else (if (elevated) 68 else 56),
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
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
        accent: Int = Color.rgb(59, 130, 246),
        onClick: () -> Unit
    ): TextView {
        return TextView(ctx).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (primary) Color.WHITE else GlassHelper.primaryTextColor(dark))
            background = GlassHelper.makePillGlass(ctx, active = primary, dark = dark, accentColor = accent)
            val hp = GlassHelper.dpInt(ctx, 16f)
            val vp = GlassHelper.dpInt(ctx, 11f)
            setPadding(hp, vp, hp, vp)
            GlassHelper.attachSpringPress(this, 0.96f)
            setOnClickListener {
                if (AppPrefs.hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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
            setPadding(0, GlassHelper.dpInt(ctx, 6f), 0, GlassHelper.dpInt(ctx, 6f))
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
                if (AppPrefs.hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onToggle(isChecked)
            }
        }
        row.addView(textCol)
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        return row
    }

    fun sliderRow(
        ctx: Context,
        title: String,
        valueFormatter: (Int) -> String,
        minValue: Int,
        maxValue: Int,
        currentValue: Int,
        dark: Boolean,
        onChanged: (Int) -> Unit
    ): LinearLayout {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, GlassHelper.dpInt(ctx, 6f), 0, GlassHelper.dpInt(ctx, 8f))
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = TextView(ctx).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valView = TextView(ctx).apply {
            text = valueFormatter(currentValue)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.rgb(96, 165, 250))
        }
        header.addView(titleView)
        header.addView(valView)

        val seek = SeekBar(ctx).apply {
            max = (maxValue - minValue).coerceAtLeast(1)
            progress = (currentValue - minValue).coerceIn(0, max)
            setPadding(GlassHelper.dpInt(ctx, 6f), GlassHelper.dpInt(ctx, 8f), GlassHelper.dpInt(ctx, 6f), GlassHelper.dpInt(ctx, 4f))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val actual = minValue + progress
                    valView.text = valueFormatter(actual)
                    if (fromUser) onChanged(actual)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }

        col.addView(header)
        col.addView(seek)
        return col
    }

    fun chipRow(
        ctx: Context,
        items: List<Pair<String, String>>,
        selectedId: String,
        dark: Boolean,
        accent: Int,
        onSelected: (String) -> Unit
    ): View {
        val scroll = android.widget.HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, GlassHelper.dpInt(ctx, 4f), 0, GlassHelper.dpInt(ctx, 6f))
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val chipViews = mutableMapOf<String, TextView>()
        for ((id, label) in items) {
            val active = id == selectedId
            val chip = TextView(ctx).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(if (active) Color.WHITE else GlassHelper.primaryTextColor(dark))
                background = GlassHelper.makePillGlass(ctx, active = active, dark = dark, accentColor = accent)
                val hp = GlassHelper.dpInt(ctx, 13f)
                val vp = GlassHelper.dpInt(ctx, 7f)
                setPadding(hp, vp, hp, vp)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = GlassHelper.dpInt(ctx, 8f) }
                GlassHelper.attachSpringPress(this, 0.95f)
                setOnClickListener {
                    if (AppPrefs.hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    chipViews.forEach { (cid, tv) ->
                        val isSel = cid == id
                        tv.setTextColor(if (isSel) Color.WHITE else GlassHelper.primaryTextColor(dark))
                        tv.background = GlassHelper.makePillGlass(ctx, active = isSel, dark = dark, accentColor = accent)
                    }
                    onSelected(id)
                }
            }
            chipViews[id] = chip
            row.addView(chip)
        }
        scroll.addView(row)
        return scroll
    }

    fun divider(ctx: Context, dark: Boolean): View {
        return View(ctx).apply {
            setBackgroundColor(if (dark) Color.argb(26, 255, 255, 255) else Color.argb(24, 15, 23, 42))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                GlassHelper.dpInt(ctx, 0.8f).coerceAtLeast(1)
            ).apply {
                val vm = GlassHelper.dpInt(ctx, 6f)
                setMargins(0, vm, 0, vm)
            }
        }
    }

    fun permissionRow(
        ctx: Context,
        title: String,
        subtitle: String,
        statusText: String,
        granted: Boolean,
        dark: Boolean,
        actionLabel: String,
        onAction: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, GlassHelper.dpInt(ctx, 8f), 0, GlassHelper.dpInt(ctx, 8f))
        }
        val dot = FrameLayout(ctx).apply {
            val bgColor = if (granted) Color.rgb(16, 185, 129) else Color.rgb(245, 158, 11)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ColorUtils.setAlphaComponent(bgColor, if (dark) 54 else 38))
                setStroke(GlassHelper.dpInt(ctx, 1f), bgColor)
            }
            layoutParams = LinearLayout.LayoutParams(GlassHelper.dpInt(ctx, 30f), GlassHelper.dpInt(ctx, 30f)).apply {
                marginEnd = GlassHelper.dpInt(ctx, 11f)
            }
            if (granted) {
                val ic = ImageView(ctx).apply {
                    setImageResource(com.originglass.blur.R.drawable.ic_check)
                    setColorFilter(bgColor)
                    val p = GlassHelper.dpInt(ctx, 6f)
                    setPadding(p, p, p, p)
                }
                addView(ic, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            } else {
                val inner = View(ctx).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(bgColor)
                    }
                }
                addView(inner, FrameLayout.LayoutParams(GlassHelper.dpInt(ctx, 8f), GlassHelper.dpInt(ctx, 8f), Gravity.CENTER))
            }
        }
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = GlassHelper.dpInt(ctx, 8f)
            }
        }
        col.addView(TextView(ctx).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
        })
        col.addView(TextView(ctx).apply {
            text = "$statusText • $subtitle"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(ctx, 1f), 0, 0)
        })

        val btn = TextView(ctx).apply {
            text = actionLabel
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (granted) GlassHelper.secondaryTextColor(dark) else Color.WHITE)
            background = GlassHelper.makePillGlass(
                ctx,
                active = !granted,
                dark = dark,
                accentColor = Color.rgb(59, 130, 246)
            )
            val hp = GlassHelper.dpInt(ctx, 12f)
            val vp = GlassHelper.dpInt(ctx, 6f)
            setPadding(hp, vp, hp, vp)
            GlassHelper.attachSpringPress(this, 0.94f)
            setOnClickListener { onAction() }
        }

        row.addView(dot)
        row.addView(col)
        row.addView(btn)
        return row
    }

    fun updateGlassSurface(view: View, ctx: Context, elevated: Boolean = false) {
        val drawable = view.background
        val tint = GlassHelper.resolveTintColor(ctx, AppPrefs.glassPreset)
        val dark = AppPrefs.darkGlass
        val base = if (dark) Color.rgb(16, 22, 36) else Color.rgb(240, 246, 255)
        val alpha = ((AppPrefs.glassOpacity / 100f) * 255f).toInt().coerceIn(28, 228)
        if (drawable is LiquidGlassDrawable) {
            drawable.updateStyle(
                cornerRadiusPx = GlassHelper.dp(ctx, AppPrefs.cardCornerDp.toFloat()),
                baseColor = base,
                tintColor = tint,
                fillAlpha = alpha,
                isDark = dark
            )
        } else {
            view.background = GlassHelper.makeCardGlass(ctx, elevated = elevated)
        }
    }
}
