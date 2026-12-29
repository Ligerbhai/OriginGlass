package com.originglass.blur.shade

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.originglass.blur.R
import com.originglass.blur.core.AppPrefs
import com.originglass.blur.glass.GlassHelper
import com.originglass.blur.notifications.NotificationFeedService
import com.originglass.blur.notifications.ShadeNotification
import com.originglass.blur.shizuku.ShizukuBridge
import com.originglass.blur.ui.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class ShadeOverlayController(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val controls = QuickControlsController(appContext)

    private var activeWindowManager: WindowManager? = null
    private var rootView: FrameLayout? = null
    private var backdropImage: ImageView? = null
    private var shadeContent: LinearLayout? = null
    private var notifListContainer: LinearLayout? = null
    private var engineBadgeView: TextView? = null
    private var currentBackdropBitmap: Bitmap? = null
    private var isShowing = false
    private var isPreviewMode = false
    private var isDismissing = false

    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())

    private val notifListener: (List<ShadeNotification>) -> Unit = { list ->
        mainHandler.post {
            if (isShowing) populateNotifications(list)
        }
    }

    fun isVisible(): Boolean = isShowing

    fun toggle(previewIfEmpty: Boolean = true) {
        if (isShowing) dismiss() else show(previewIfEmpty = previewIfEmpty)
    }

    fun show(previewIfEmpty: Boolean = true) {
        if (isShowing) return
        val overlayCtx = resolveOverlayContext()
        val wm = overlayCtx.getSystemService(WindowManager::class.java) ?: return
        val useA11yOverlay = ShadeAccessibilityService.instance != null
        if (!useA11yOverlay && !Settings.canDrawOverlays(appContext)) return

        isPreviewMode = previewIfEmpty
        isDismissing = false
        activeWindowManager = wm

        val dark = AppPrefs.darkGlass
        val blurMode = AppPrefs.blurMode
        val crossWindowAllowed = try { wm.isCrossWindowBlurEnabled } catch (_: Throwable) { false }
        val wantsNativeBlur = (blurMode == AppPrefs.BlurMode.AUTO || blurMode == AppPrefs.BlurMode.NATIVE)
        val wantsShizukuFrost = ShizukuBridge.isReady() && (
            blurMode == AppPrefs.BlurMode.SHIZUKU_FROST ||
                (blurMode == AppPrefs.BlurMode.AUTO && !crossWindowAllowed)
            )

        val windowType = if (useA11yOverlay) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            (if (wantsNativeBlur && AppPrefs.blurIntensity > 0) WindowManager.LayoutParams.FLAG_BLUR_BEHIND else 0)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            dimAmount = (AppPrefs.dimBehindPercent / 100f).coerceIn(0f, 0.6f)
            if (wantsNativeBlur) {
                blurBehindRadius = (AppPrefs.blurIntensity * 1.2f).toInt().coerceIn(0, 120)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val engineLabel = when {
            wantsShizukuFrost -> "Shizuku Frost"
            wantsNativeBlur && crossWindowAllowed -> "GPU Blur ${AppPrefs.blurIntensity}%"
            wantsNativeBlur && !crossWindowAllowed -> "Glass Frost"
            else -> "Tint Mode"
        }

        val root = buildRootView(overlayCtx, dark, engineLabel)
        rootView = root

        try {
            wm.addView(root, lp)
            isShowing = true
        } catch (_: Throwable) {
            rootView = null
            activeWindowManager = null
            return
        }

        NotificationFeedService.addListener(notifListener)

        // Subtle slide & fade spring entrance like OriginOS 7.
        root.alpha = 0f
        shadeContent?.translationY = -GlassHelper.dp(overlayCtx, 42f)
        root.animate().alpha(1f).setDuration(190).start()
        shadeContent?.animate()?.translationY(0f)?.setDuration(260)?.start()

        if (wantsShizukuFrost) {
            // Delay slightly? No — capture immediately so the shade blurs what was actually behind it.
            val radius = (AppPrefs.blurIntensity / 4).coerceIn(6, 26)
            ShizukuBridge.captureBlurredBackdrop(radius) { bmp ->
                if (!isShowing || isDismissing || bmp == null) {
                    bmp?.recycle()
                    return@captureBlurredBackdrop
                }
                currentBackdropBitmap?.recycle()
                currentBackdropBitmap = bmp
                backdropImage?.setImageBitmap(bmp)
                backdropImage?.alpha = 0f
                backdropImage?.animate()?.alpha(1f)?.setDuration(220)?.start()
                engineBadgeView?.text = "Shizuku Frost • Live"
            }
        }

        if (AppPrefs.hapticsEnabled) {
            root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    fun dismiss() {
        if (!isShowing || isDismissing) return
        isDismissing = true
        NotificationFeedService.removeListener(notifListener)
        val rv = rootView
        val wm = activeWindowManager
        if (rv == null || wm == null) {
            cleanup()
            return
        }
        shadeContent?.animate()
            ?.translationY(-GlassHelper.dp(appContext, 36f))
            ?.setDuration(170)
            ?.start()
        rv.animate()
            .alpha(0f)
            .setDuration(170)
            .withEndAction {
                try {
                    wm.removeView(rv)
                } catch (_: Throwable) {
                }
                cleanup()
            }
            .start()
    }

    private fun cleanup() {
        currentBackdropBitmap?.recycle()
        currentBackdropBitmap = null
        backdropImage = null
        shadeContent = null
        notifListContainer = null
        engineBadgeView = null
        rootView = null
        activeWindowManager = null
        isShowing = false
        isDismissing = false
    }

    private fun resolveOverlayContext(): Context =
        ShadeAccessibilityService.instance ?: appContext

    @SuppressLint("ClickableViewAccessibility")
    private fun buildRootView(ctx: Context, dark: Boolean, engineLabel: String): FrameLayout {
        val root = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusableInTouchMode = true
            requestFocus()
        }

        // Layer 1: Optional transient Shizuku blurred backdrop (in-RAM only, discarded on close).
        val bgImage = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
        }
        backdropImage = bgImage
        root.addView(bgImage, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Layer 2: Soft translucent ambient scrim tuned to OriginOS 7 glass tint.
        val tint = GlassHelper.resolveTintColor(ctx, AppPrefs.glassPreset)
        val scrimAlpha = if (dark) (AppPrefs.glassOpacity * 1.45f).toInt().coerceIn(55, 165)
        else (AppPrefs.glassOpacity * 1.6f).toInt().coerceIn(85, 195)
        val scrimBase = if (dark) Color.rgb(7, 11, 22) else Color.rgb(225, 236, 255)
        val scrimColor = ColorUtils.setAlphaComponent(
            ColorUtils.blendARGB(scrimBase, tint, if (dark) 0.14f else 0.12f),
            scrimAlpha
        )
        val scrimView = View(ctx).apply {
            setBackgroundColor(scrimColor)
            setOnClickListener { dismiss() }
        }
        root.addView(scrimView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Layer 3: Foreground scrollable Liquid Glass shade content.
        val padH = GlassHelper.dpInt(ctx, 16f)
        val topInset = getStatusBarHeight(ctx) + GlassHelper.dpInt(ctx, 14f)
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, topInset, padH, GlassHelper.dpInt(ctx, 24f))
        }
        shadeContent = content

        content.addView(buildHeader(ctx, dark, engineLabel))

        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
        }
        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, GlassHelper.dpInt(ctx, 12f), 0, GlassHelper.dpInt(ctx, 18f))
        }

        if (AppPrefs.showQuickControls) {
            inner.addView(buildQuickControlsCard(ctx, dark))
        }

        val notifHeader = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                GlassHelper.dpInt(ctx, 4f),
                GlassHelper.dpInt(ctx, 16f),
                GlassHelper.dpInt(ctx, 4f),
                GlassHelper.dpInt(ctx, 10f)
            )
        }
        val notifTitle = TextView(ctx).apply {
            text = "Notifications"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val clearBtn = TextView(ctx).apply {
            text = "Clear all"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            background = GlassHelper.makePillGlass(ctx, active = false, dark = dark)
            val hp = GlassHelper.dpInt(ctx, 14f)
            val vp = GlassHelper.dpInt(ctx, 6f)
            setPadding(hp, vp, hp, vp)
            GlassHelper.attachSpringPress(this)
            setOnClickListener {
                if (AppPrefs.hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                NotificationFeedService.instance?.clearAllClearable()
                if (isPreviewMode && NotificationFeedService.currentNotifications.isEmpty()) {
                    dismiss()
                }
            }
        }
        notifHeader.addView(notifTitle)
        notifHeader.addView(clearBtn)
        inner.addView(notifHeader)

        val listContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        notifListContainer = listContainer
        inner.addView(listContainer)
        populateNotifications(NotificationFeedService.currentNotifications)

        scroll.addView(inner, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        content.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        // Bottom swipe-up handle pill to dismiss shade smoothly.
        val handleContainer = FrameLayout(ctx).apply {
            val hLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                GlassHelper.dpInt(ctx, 36f)
            )
            layoutParams = hLp
            var startY = 0f
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startY = event.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = event.rawY - startY
                        if (dy < 0) content.translationY = dy * 0.45f
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (event.rawY - startY < -GlassHelper.dp(ctx, 38f)) {
                            dismiss()
                        } else {
                            content.animate().translationY(0f).setDuration(180).start()
                        }
                        true
                    }
                    else -> false
                }
            }
            setOnClickListener { dismiss() }
        }
        val pill = View(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassHelper.dp(ctx, 99f)
                setColor(if (dark) Color.argb(130, 255, 255, 255) else Color.argb(120, 30, 41, 59))
            }
        }
        handleContainer.addView(pill, FrameLayout.LayoutParams(
            GlassHelper.dpInt(ctx, 64f),
            GlassHelper.dpInt(ctx, 5f),
            Gravity.CENTER
        ))
        content.addView(handleContainer)

        root.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        return root
    }

    private fun buildHeader(ctx: Context, dark: Boolean, engineLabel: String): View {
        val now = Date()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(GlassHelper.dpInt(ctx, 4f), 0, GlassHelper.dpInt(ctx, 4f), GlassHelper.dpInt(ctx, 4f))
        }

        val clockCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        clockCol.addView(TextView(ctx).apply {
            text = clockFormat.format(now)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            letterSpacing = -0.02f
        })
        clockCol.addView(TextView(ctx).apply {
            text = dateFormat.format(now)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
        })

        val badge = TextView(ctx).apply {
            text = engineLabel
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            background = GlassHelper.makePillGlass(ctx, active = false, dark = dark)
            val hp = GlassHelper.dpInt(ctx, 11f)
            val vp = GlassHelper.dpInt(ctx, 5f)
            setPadding(hp, vp, hp, vp)
        }
        engineBadgeView = badge

        val settingsBtn = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_settings)
            setColorFilter(GlassHelper.primaryTextColor(dark))
            background = GlassHelper.makePillGlass(ctx, active = false, dark = dark)
            val p = GlassHelper.dpInt(ctx, 9f)
            setPadding(p, p, p, p)
            val lp = LinearLayout.LayoutParams(GlassHelper.dpInt(ctx, 38f), GlassHelper.dpInt(ctx, 38f))
            lp.marginStart = GlassHelper.dpInt(ctx, 8f)
            layoutParams = lp
            GlassHelper.attachSpringPress(this)
            setOnClickListener {
                dismiss()
                val intent = Intent(appContext, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                appContext.startActivity(intent)
            }
        }

        val closeBtn = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(GlassHelper.primaryTextColor(dark))
            background = GlassHelper.makePillGlass(ctx, active = false, dark = dark)
            val p = GlassHelper.dpInt(ctx, 9f)
            setPadding(p, p, p, p)
            val lp = LinearLayout.LayoutParams(GlassHelper.dpInt(ctx, 38f), GlassHelper.dpInt(ctx, 38f))
            lp.marginStart = GlassHelper.dpInt(ctx, 6f)
            layoutParams = lp
            GlassHelper.attachSpringPress(this)
            setOnClickListener { dismiss() }
        }

        row.addView(clockCol)
        row.addView(badge)
        row.addView(settingsBtn)
        row.addView(closeBtn)
        return row
    }

    private fun buildQuickControlsCard(ctx: Context, dark: Boolean): View {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassHelper.makeCardGlass(ctx, elevated = true)
            val p = GlassHelper.dpInt(ctx, 14f)
            setPadding(p, p, p, p)
        }

        val grid = GridLayout(ctx).apply {
            columnCount = 3
            rowCount = 2
            useDefaultMargins = false
        }

        val accent = GlassHelper.resolveTintColor(ctx, AppPrefs.glassPreset)

        data class TileSpec(
            val label: String,
            val iconRes: Int,
            val active: () -> Boolean,
            val toggle: ((Boolean) -> Unit) -> Unit
        )

        val tiles = listOf(
            TileSpec("Wi-Fi", R.drawable.ic_wifi, { controls.isWifiOn() }, { controls.toggleWifi(it) }),
            TileSpec("Data", R.drawable.ic_signal, { controls.isDataOn() }, { controls.toggleData(it) }),
            TileSpec("Bluetooth", R.drawable.ic_bluetooth, { controls.isBluetoothOn() }, { controls.toggleBluetooth(it) }),
            TileSpec("Torch", R.drawable.ic_flashlight, { controls.isTorchOn() }, { controls.toggleTorch(it) }),
            TileSpec("Rotate", R.drawable.ic_rotate, { controls.isAutoRotateOn() }, { controls.toggleAutoRotate(it) }),
            TileSpec("DND", R.drawable.ic_dnd, { controls.isDndOn() }, { controls.toggleDnd(it) })
        )

        for (spec in tiles) {
            var activeState = spec.active()
            val tileView = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val hp = GlassHelper.dpInt(ctx, 10f)
                val vp = GlassHelper.dpInt(ctx, 11f)
                setPadding(hp, vp, hp, vp)
                background = GlassHelper.makePillGlass(ctx, active = activeState, dark = dark, accentColor = accent)
                GlassHelper.attachSpringPress(this, 0.94f)
            }
            val icon = ImageView(ctx).apply {
                setImageResource(spec.iconRes)
                setColorFilter(if (activeState) Color.WHITE else GlassHelper.primaryTextColor(dark))
            }
            val label = TextView(ctx).apply {
                text = spec.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(if (activeState) Color.WHITE else GlassHelper.primaryTextColor(dark))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                lp.marginStart = GlassHelper.dpInt(ctx, 6f)
                layoutParams = lp
            }
            tileView.addView(icon, LinearLayout.LayoutParams(GlassHelper.dpInt(ctx, 17f), GlassHelper.dpInt(ctx, 17f)))
            tileView.addView(label)

            tileView.setOnClickListener {
                if (AppPrefs.hapticsEnabled) tileView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                spec.toggle { newState ->
                    activeState = newState
                    tileView.background = GlassHelper.makePillGlass(ctx, active = newState, dark = dark, accentColor = accent)
                    val color = if (newState) Color.WHITE else GlassHelper.primaryTextColor(dark)
                    icon.setColorFilter(color)
                    label.setTextColor(color)
                }
            }

            val glp = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                val m = GlassHelper.dpInt(ctx, 4f)
                setMargins(m, m, m, m)
            }
            grid.addView(tileView, glp)
        }

        card.addView(grid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        // Compact sliders row for Brightness & Media Volume.
        card.addView(buildSliderRow(ctx, dark, R.drawable.ic_brightness, controls.getBrightness(), 255) { v ->
            controls.setBrightness(v)
        })
        card.addView(buildSliderRow(ctx, dark, R.drawable.ic_volume, controls.getMediaVolumePercent(), 100) { v ->
            controls.setMediaVolumePercent(v)
        })

        return card
    }

    private fun buildSliderRow(
        ctx: Context,
        dark: Boolean,
        iconRes: Int,
        initialValue: Int,
        maxValue: Int,
        onChange: (Int) -> Unit
    ): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(GlassHelper.dpInt(ctx, 6f), GlassHelper.dpInt(ctx, 10f), GlassHelper.dpInt(ctx, 4f), 0)
        }
        val icon = ImageView(ctx).apply {
            setImageResource(iconRes)
            setColorFilter(GlassHelper.secondaryTextColor(dark))
        }
        val seek = SeekBar(ctx).apply {
            max = maxValue
            progress = initialValue.coerceIn(0, maxValue)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = GlassHelper.dpInt(ctx, 8f)
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) onChange(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        row.addView(icon, LinearLayout.LayoutParams(GlassHelper.dpInt(ctx, 18f), GlassHelper.dpInt(ctx, 18f)))
        row.addView(seek)
        return row
    }

    private fun populateNotifications(realList: List<ShadeNotification>) {
        val container = notifListContainer ?: return
        val ctx = container.context
        val dark = AppPrefs.darkGlass
        container.removeAllViews()

        val items = when {
            realList.isNotEmpty() -> {
                if (AppPrefs.showMediaCard) realList else realList.filterNot { it.isMedia }
            }
            isPreviewMode -> NotificationFeedService.createDemoNotifications()
            else -> emptyList()
        }

        if (items.isEmpty()) {
            val emptyCard = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = GlassHelper.makeCardGlass(ctx, dark = dark)
                val p = GlassHelper.dpInt(ctx, 24f)
                setPadding(p, p, p, p)
            }
            val msg = if (NotificationFeedService.isPermissionGranted(ctx)) {
                "No active notifications right now."
            } else {
                "Grant Notification Access inside OriginGlass to see live notifications here."
            }
            emptyCard.addView(TextView(ctx).apply {
                text = msg
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(GlassHelper.secondaryTextColor(dark))
            })
            container.addView(emptyCard)
            return
        }

        for (item in items) {
            val card = buildNotificationCard(ctx, item, dark)
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = GlassHelper.dpInt(ctx, 10f)
            }
            container.addView(card, lp)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildNotificationCard(ctx: Context, item: ShadeNotification, dark: Boolean): View {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassHelper.makeCardGlass(ctx, dark = dark, elevated = item.isMedia)
            val p = GlassHelper.dpInt(ctx, 14f)
            setPadding(p, p, p, p)
        }

        // Top row: icon, app name, relative timestamp.
        val metaRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val iconView = ImageView(ctx).apply {
            if (item.icon != null) {
                setImageDrawable(item.icon)
            } else {
                setImageResource(R.drawable.ic_glass_tile)
                setColorFilter(item.accentColor)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val iconFrame = FrameLayout(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ColorUtils.setAlphaComponent(item.accentColor, if (dark) 48 else 32))
            }
            val pad = GlassHelper.dpInt(ctx, 4f)
            setPadding(pad, pad, pad, pad)
            addView(iconView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        metaRow.addView(iconFrame, LinearLayout.LayoutParams(
            GlassHelper.dpInt(ctx, 26f),
            GlassHelper.dpInt(ctx, 26f)
        ))

        val appLabel = TextView(ctx).apply {
            text = if (item.subText.isNotBlank()) "${item.appName} • ${item.subText}" else item.appName
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = GlassHelper.dpInt(ctx, 8f)
            }
        }
        metaRow.addView(appLabel)

        val relTime = DateUtils.getRelativeTimeSpanString(
            item.timestampMs,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE
        ).toString()
        metaRow.addView(TextView(ctx).apply {
            text = relTime
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(GlassHelper.subtleTextColor(dark))
        })

        card.addView(metaRow)

        val titleView = TextView(ctx).apply {
            text = item.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, GlassHelper.dpInt(ctx, 7f), 0, 0)
        }
        card.addView(titleView)

        val bodyView = TextView(ctx).apply {
            text = item.text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(GlassHelper.dp(ctx, 2f), 1f)
            visibility = if (item.text.isBlank()) View.GONE else View.VISIBLE
            setPadding(0, GlassHelper.dpInt(ctx, 3f), 0, 0)
        }
        card.addView(bodyView)

        // Optional notification quick actions.
        if (item.actions.isNotEmpty()) {
            val actionsRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, GlassHelper.dpInt(ctx, 10f), 0, 0)
            }
            for (action in item.actions) {
                val pill = TextView(ctx).apply {
                    text = action.title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(GlassHelper.primaryTextColor(dark))
                    background = GlassHelper.makePillGlass(ctx, active = false, dark = dark)
                    val hp = GlassHelper.dpInt(ctx, 12f)
                    val vp = GlassHelper.dpInt(ctx, 6f)
                    setPadding(hp, vp, hp, vp)
                    val lp = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    lp.marginEnd = GlassHelper.dpInt(ctx, 8f)
                    layoutParams = lp
                    GlassHelper.attachSpringPress(this)
                    setOnClickListener {
                        try {
                            action.intent.send()
                            if (AppPrefs.hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            dismiss()
                        } catch (_: Throwable) {
                        }
                    }
                }
                actionsRow.addView(pill)
            }
            card.addView(actionsRow)
        }

        // Tap to expand or launch contentIntent; horizontal swipe to dismiss.
        var downX = 0f
        var dragging = false
        val touchSlop = GlassHelper.dp(ctx, 16f)
        val dismissThreshold = GlassHelper.dp(ctx, 110f)

        card.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    dragging = false
                    v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    if (item.isClearable && abs(dx) > touchSlop) {
                        dragging = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        v.translationX = dx
                        v.alpha = (1f - abs(dx) / (dismissThreshold * 2.2f)).coerceIn(0.25f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                    val dx = event.rawX - downX
                    if (dragging && item.isClearable && abs(dx) > dismissThreshold) {
                        v.animate()
                            .translationX(if (dx > 0) dismissThreshold * 3.5f else -dismissThreshold * 3.5f)
                            .alpha(0f)
                            .setDuration(180)
                            .withEndAction {
                                if (!item.isDemo) {
                                    NotificationFeedService.instance?.dismissNotification(item.key)
                                } else {
                                    (v.parent as? ViewGroup)?.removeView(v)
                                }
                            }
                            .start()
                    } else if (dragging) {
                        v.animate().translationX(0f).alpha(1f).setDuration(180).start()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        val pi = item.contentIntent
                        if (pi != null) {
                            try {
                                pi.send()
                                dismiss()
                            } catch (_: Throwable) {
                            }
                        } else {
                            // Expand/collapse body text when no PendingIntent (or demo preview).
                            bodyView.maxLines = if (bodyView.maxLines == 2) 10 else 2
                        }
                    }
                    true
                }
                else -> false
            }
        }

        return card
    }

    private fun getStatusBarHeight(ctx: Context): Int {
        val resId = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) ctx.resources.getDimensionPixelSize(resId) else GlassHelper.dpInt(ctx, 28f)
    }
}
