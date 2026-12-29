package com.originglass.blur.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.originglass.blur.R
import com.originglass.blur.core.AppPrefs
import com.originglass.blur.core.DeviceDiagnostics
import com.originglass.blur.glass.AuroraBackdropView
import com.originglass.blur.glass.GlassHelper
import com.originglass.blur.notifications.NotificationFeedService
import com.originglass.blur.shade.GlassShadeService
import com.originglass.blur.shade.ShadeAccessibilityService
import com.originglass.blur.shizuku.NativeBlurTweaks
import com.originglass.blur.shizuku.ShizukuBridge
import com.originglass.blur.shizuku.TweakDef

class MainActivity : AppCompatActivity() {

    private enum class Tab { HOME, STUDIO, TWEAKS, DIAG }

    private var currentTab = Tab.HOME
    private lateinit var rootFrame: FrameLayout
    private lateinit var auroraBackdrop: AuroraBackdropView
    private lateinit var pageContainer: FrameLayout
    private lateinit var scrollView: ScrollView
    private lateinit var contentHost: LinearLayout
    private lateinit var dockContainer: LinearLayout
    private lateinit var topBarTitle: TextView
    private lateinit var topBarSubtitle: TextView
    private lateinit var previewChip: TextView

    private var inAppPreviewOverlay: View? = null
    private var lastScanOutput: String = ""
    private var topInsetPx = 0
    private var bottomInsetPx = 0

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { renderCurrentTab() }

    private val shizukuListener: (ShizukuBridge.Status) -> Unit = {
        runOnUiThread {
            updateTopSubtitle()
            if (currentTab == Tab.HOME || currentTab == Tab.TWEAKS || currentTab == Tab.DIAG) {
                renderCurrentTab()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        lastScanOutput = AppPrefs.lastScanReport

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (inAppPreviewOverlay != null) {
                    dismissInAppPreview()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        buildShell()
        applyWindowInsets()
        ShizukuBridge.addListener(shizukuListener)
        renderCurrentTab()
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshStatus(autoBind = true)
        updateTopSubtitle()
        renderCurrentTab()
    }

    override fun onDestroy() {
        ShizukuBridge.removeListener(shizukuListener)
        super.onDestroy()
    }

    private fun buildShell() {
        val dark = AppPrefs.darkGlass
        rootFrame = FrameLayout(this)

        auroraBackdrop = AuroraBackdropView(this).apply {
            setDarkTheme(dark)
        }
        rootFrame.addView(auroraBackdrop, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        pageContainer = FrameLayout(this)

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Crisp OriginOS 7 Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                GlassHelper.dpInt(this@MainActivity, 20f),
                GlassHelper.dpInt(this@MainActivity, 14f),
                GlassHelper.dpInt(this@MainActivity, 20f),
                GlassHelper.dpInt(this@MainActivity, 10f)
            )
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        topBarTitle = TextView(this).apply {
            text = "OriginGlass"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = -0.02f
            setTextColor(GlassHelper.primaryTextColor(dark))
        }
        topBarSubtitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
        }
        titleCol.addView(topBarTitle)
        titleCol.addView(topBarSubtitle)

        previewChip = UiBuilders.pillButton(
            this,
            "Preview",
            primary = false,
            dark = dark
        ) { showInAppBlurPreview() }

        header.addView(titleCol)
        header.addView(previewChip)
        mainCol.addView(header)

        scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
        }
        contentHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                GlassHelper.dpInt(this@MainActivity, 16f),
                GlassHelper.dpInt(this@MainActivity, 6f),
                GlassHelper.dpInt(this@MainActivity, 16f),
                GlassHelper.dpInt(this@MainActivity, 110f)
            )
        }
        scrollView.addView(contentHost, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        mainCol.addView(scrollView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        pageContainer.addView(mainCol, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Floating OriginOS 7 Liquid Glass Bottom Dock
        dockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GlassHelper.makeCardGlass(
                this@MainActivity,
                cornerDp = 30f,
                opacityPercent = if (dark) 62 else 74,
                dark = dark,
                elevated = true
            )
            val hp = GlassHelper.dpInt(this@MainActivity, 10f)
            val vp = GlassHelper.dpInt(this@MainActivity, 8f)
            setPadding(hp, vp, hp, vp)
            elevation = GlassHelper.dp(this@MainActivity, 12f)
        }
        val dockLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            val hm = GlassHelper.dpInt(this@MainActivity, 16f)
            setMargins(hm, 0, hm, GlassHelper.dpInt(this@MainActivity, 18f))
        }
        pageContainer.addView(dockContainer, dockLp)

        rootFrame.addView(pageContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        setContentView(rootFrame)
        updateSystemBarsAppearance()
        updateTopSubtitle()
        rebuildDock()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topInsetPx = bars.top
            bottomInsetPx = bars.bottom
            val mainCol = pageContainer.getChildAt(0)
            mainCol.setPadding(0, topInsetPx, 0, 0)
            val dockLp = dockContainer.layoutParams as FrameLayout.LayoutParams
            dockLp.bottomMargin = bottomInsetPx + GlassHelper.dpInt(this, 14f)
            dockContainer.layoutParams = dockLp
            insets
        }
    }

    private fun updateSystemBarsAppearance() {
        val dark = AppPrefs.darkGlass
        val controller = WindowCompat.getInsetsController(window, rootFrame)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    private fun updateTopSubtitle() {
        val shizukuText = when (ShizukuBridge.status) {
            ShizukuBridge.Status.READY -> "Shizuku ready (uid ${ShizukuBridge.getBoundUid()})"
            ShizukuBridge.Status.BINDING -> "Connecting to Shizuku..."
            ShizukuBridge.Status.NEEDS_PERMISSION -> "Shizuku permission needed"
            ShizukuBridge.Status.NOT_RUNNING -> "Shizuku installed, start service"
            ShizukuBridge.Status.NOT_INSTALLED -> "No-root • Install Shizuku for full mode"
        }
        topBarSubtitle.text = "OriginOS 6 Blur Engine • $shizukuText"
    }

    private fun rebuildDock() {
        val dark = AppPrefs.darkGlass
        dockContainer.removeAllViews()
        val accent = GlassHelper.resolveTintColor(this, AppPrefs.glassPreset)

        val entries = listOf(
            Triple(Tab.HOME, "Home", R.drawable.ic_home),
            Triple(Tab.STUDIO, "Studio", R.drawable.ic_tune),
            Triple(Tab.TWEAKS, "Tweaks", R.drawable.ic_bolt),
            Triple(Tab.DIAG, "Diag", R.drawable.ic_diag)
        )

        for ((tab, label, iconRes) in entries) {
            val active = tab == currentTab
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val vp = GlassHelper.dpInt(this@MainActivity, 7f)
                setPadding(GlassHelper.dpInt(this@MainActivity, 6f), vp, GlassHelper.dpInt(this@MainActivity, 6f), vp)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (active) {
                    background = GlassHelper.makePillGlass(this@MainActivity, active = true, dark = dark, accentColor = accent)
                }
                GlassHelper.attachSpringPress(this, 0.93f)
                setOnClickListener {
                    if (currentTab != tab) {
                        currentTab = tab
                        rebuildDock()
                        scrollView.scrollTo(0, 0)
                        renderCurrentTab()
                    }
                }
            }
            val color = if (active) Color.WHITE else GlassHelper.secondaryTextColor(dark)
            item.addView(ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(color)
                layoutParams = LinearLayout.LayoutParams(
                    GlassHelper.dpInt(this@MainActivity, 20f),
                    GlassHelper.dpInt(this@MainActivity, 20f)
                )
            })
            item.addView(TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(color)
                setPadding(0, GlassHelper.dpInt(this@MainActivity, 2f), 0, 0)
            })
            dockContainer.addView(item)
        }
    }

    private fun renderCurrentTab() {
        contentHost.removeAllViews()
        when (currentTab) {
            Tab.HOME -> buildHomeTab()
            Tab.STUDIO -> buildStudioTab()
            Tab.TWEAKS -> buildTweaksTab()
            Tab.DIAG -> buildDiagTab()
        }
    }

    // -------------------------------------------------------------------------
    // TAB 1: HOME
    // -------------------------------------------------------------------------
    private fun buildHomeTab() {
        val dark = AppPrefs.darkGlass
        val accent = GlassHelper.resolveTintColor(this, AppPrefs.glassPreset)
        val info = DeviceDiagnostics.collect(this)
        val overlayGranted = Settings.canDrawOverlays(this) || ShadeAccessibilityService.isEnabled()
        val serviceActive = GlassShadeService.instance != null && AppPrefs.shadeEnabled

        // Hero Glass Card
        val hero = UiBuilders.glassCard(this, dark, elevated = true, padDp = 18f)
        val badgesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        badgesRow.addView(
            UiBuilders.badge(
                this,
                if (serviceActive) "SHADE ACTIVE" else "READY TO START",
                if (serviceActive) Color.rgb(16, 185, 129) else Color.rgb(59, 130, 246),
                dark
            )
        )
        badgesRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(GlassHelper.dpInt(this@MainActivity, 8f), 1)
        })
        badgesRow.addView(
            UiBuilders.badge(
                this,
                if (info.crossWindowBlurEnabled) "GPU Blur ON" else "Frost Fallback",
                if (info.crossWindowBlurEnabled) Color.rgb(6, 182, 212) else Color.rgb(245, 158, 11),
                dark
            )
        )
        hero.addView(badgesRow)

        hero.addView(TextView(this).apply {
            text = "Liquid Glass Notification Blur"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 12f), 0, 0)
        })
        hero.addView(TextView(this).apply {
            text = "Brings OriginOS 7-style frosted blur to budget OriginOS 6 phones without root — combining native Shizuku blur flags with a live Liquid Glass notification shade."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setLineSpacing(GlassHelper.dp(this@MainActivity, 2.5f), 1f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 6f), 0, GlassHelper.dpInt(this@MainActivity, 16f))
        })

        val ctaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val toggleBtn = UiBuilders.pillButton(
            this,
            if (serviceActive) "Stop Shade Service" else "Start Glass Shade",
            primary = true,
            dark = dark,
            accent = if (serviceActive) Color.rgb(239, 68, 68) else accent
        ) {
            if (serviceActive) {
                GlassShadeService.stop(this)
                AppPrefs.shadeEnabled = false
                toast("OriginGlass shade paused")
                contentHost.postDelayed({ renderCurrentTab() }, 180)
            } else {
                if (!overlayGranted) {
                    toast("Grant Display Over Other Apps first")
                    openOverlaySettings()
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    AppPrefs.shadeEnabled = true
                    GlassShadeService.start(this)
                    toast("Top-edge Liquid Glass trigger is active!")
                    contentHost.postDelayed({ renderCurrentTab() }, 220)
                }
            }
        }
        toggleBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = GlassHelper.dpInt(this@MainActivity, 8f)
        }

        val testBtn = UiBuilders.pillButton(
            this,
            "Test Blur",
            primary = false,
            dark = dark
        ) {
            if (overlayGranted) {
                GlassShadeService.openShade(this)
            } else {
                showInAppBlurPreview()
            }
        }

        ctaRow.addView(toggleBtn)
        ctaRow.addView(testBtn)
        hero.addView(ctaRow)
        contentHost.addView(hero)

        // Setup Checklist Card
        contentHost.addView(UiBuilders.sectionLabel(this, "No-Root Setup Checklist", dark))
        val permsCard = UiBuilders.glassCard(this, dark, padDp = 16f)

        val shizukuStatus = ShizukuBridge.status
        val shizukuLabel = when (shizukuStatus) {
            ShizukuBridge.Status.READY -> "Connected (uid ${ShizukuBridge.getBoundUid()})"
            ShizukuBridge.Status.BINDING -> "Binding"
            ShizukuBridge.Status.NEEDS_PERMISSION -> "Permission needed"
            ShizukuBridge.Status.NOT_RUNNING -> "Not started"
            ShizukuBridge.Status.NOT_INSTALLED -> "Not installed"
        }
        val shizukuAction = when (shizukuStatus) {
            ShizukuBridge.Status.READY -> "OK"
            ShizukuBridge.Status.NEEDS_PERMISSION -> "Grant"
            ShizukuBridge.Status.NOT_RUNNING -> "Open"
            ShizukuBridge.Status.NOT_INSTALLED -> "Guide"
            ShizukuBridge.Status.BINDING -> "Wait"
        }

        permsCard.addView(
            UiBuilders.permissionRow(
                this,
                "Shizuku Access",
                "Enables native blur flags, frost capture & QS toggles",
                shizukuLabel,
                shizukuStatus == ShizukuBridge.Status.READY,
                dark,
                shizukuAction
            ) { handleShizukuAction(shizukuStatus) }
        )
        permsCard.addView(UiBuilders.divider(this, dark))

        permsCard.addView(
            UiBuilders.permissionRow(
                this,
                "Display Over Other Apps",
                "Needed to show the pull-down Liquid Glass shade",
                if (Settings.canDrawOverlays(this)) "Allowed" else "Missing",
                Settings.canDrawOverlays(this),
                dark,
                if (Settings.canDrawOverlays(this)) "Manage" else "Allow"
            ) { openOverlaySettings() }
        )
        permsCard.addView(UiBuilders.divider(this, dark))

        val notifGranted = NotificationFeedService.isPermissionGranted(this)
        permsCard.addView(
            UiBuilders.permissionRow(
                this,
                "Notification Access",
                "Shows real WhatsApp/app notifications inside glass cards",
                if (notifGranted) "Allowed" else "Missing",
                notifGranted,
                dark,
                if (notifGranted) "Manage" else "Allow"
            ) {
                startActivitySafe(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        )
        permsCard.addView(UiBuilders.divider(this, dark))

        val a11yGranted = ShadeAccessibilityService.isEnabled()
        permsCard.addView(
            UiBuilders.permissionRow(
                this,
                "Top Overlay (Optional)",
                "Places trigger above OriginOS status bar • reads zero content",
                if (a11yGranted) "Enabled" else "Optional",
                a11yGranted,
                dark,
                if (a11yGranted) "Manage" else "Enable"
            ) {
                startActivitySafe(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        )
        contentHost.addView(permsCard)

        // OriginOS 6 Battery Tip Card
        contentHost.addView(UiBuilders.sectionLabel(this, "OriginOS 6 Stability Tips", dark))
        val tipCard = UiBuilders.glassCard(this, dark, padDp = 16f)
        tipCard.addView(TextView(this).apply {
            text = "Keep Vivo from pausing the shade"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
        })
        tipCard.addView(TextView(this).apply {
            text = "1. App info → Battery → Allow high background power usage / Unrestricted\n" +
                "2. Enable Autostart for OriginGlass (and Shizuku)\n" +
                "3. Lock OriginGlass card in Recents so swipe-down always responds instantly."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(GlassHelper.dp(this@MainActivity, 3f), 1f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 6f), 0, 0)
        })
        val privacyPill = TextView(this).apply {
            text = "100% Offline • No INTERNET permission • Zero telemetry"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.rgb(52, 211, 153))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 10f), 0, 0)
        }
        tipCard.addView(privacyPill)
        contentHost.addView(tipCard)
    }

    // -------------------------------------------------------------------------
    // TAB 2: STUDIO (LIVE BLUR & LIQUID GLASS CUSTOMIZER)
    // -------------------------------------------------------------------------
    private fun buildStudioTab() {
        val dark = AppPrefs.darkGlass
        val accent = GlassHelper.resolveTintColor(this, AppPrefs.glassPreset)

        // Live Interactive Mini Preview Card
        val previewShell = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = GlassHelper.dp(this@MainActivity, 24f)
                setColor(if (dark) Color.rgb(10, 16, 32) else Color.rgb(218, 232, 252))
            }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                GlassHelper.dpInt(this@MainActivity, 148f)
            ).apply { bottomMargin = GlassHelper.dpInt(this@MainActivity, 14f) }
        }
        val previewBg = AuroraBackdropView(this).apply {
            setDarkTheme(dark)
        }
        previewShell.addView(previewBg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val sampleCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassHelper.makeCardGlass(this@MainActivity, elevated = true)
            val p = GlassHelper.dpInt(this@MainActivity, 14f)
            setPadding(p, p, p, p)
        }
        sampleCard.addView(TextView(this).apply {
            text = "OriginGlass • Live Preview"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
        })
        sampleCard.addView(TextView(this).apply {
            text = "OriginOS 7 Liquid Glass"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 4f), 0, 0)
        })
        sampleCard.addView(TextView(this).apply {
            text = "Drag the sliders below — changes apply live to your notification shade!"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 3f), 0, 0)
        })
        previewShell.addView(sampleCard, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply {
            val m = GlassHelper.dpInt(this@MainActivity, 16f)
            setMargins(m, 0, m, 0)
        })
        contentHost.addView(previewShell)

        fun refreshPreviewStyle() {
            UiBuilders.updateGlassSurface(sampleCard, this, elevated = true)
            val r = (AppPrefs.blurIntensity / 4f).coerceIn(0f, 25f)
            previewBg.setRenderEffect(
                if (r > 0.5f && AppPrefs.blurMode != AppPrefs.BlurMode.TINT_ONLY)
                    RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
                else null
            )
        }
        refreshPreviewStyle()

        // Blur Mode
        contentHost.addView(UiBuilders.sectionLabel(this, "Blur Engine", dark))
        val modeCard = UiBuilders.glassCard(this, dark)
        modeCard.addView(
            UiBuilders.chipRow(
                this,
                AppPrefs.BlurMode.entries.map { it.id to it.label },
                AppPrefs.blurMode.id,
                dark,
                accent
            ) { id ->
                AppPrefs.blurMode = AppPrefs.BlurMode.fromId(id)
                refreshPreviewStyle()
            }
        )
        modeCard.addView(TextView(this).apply {
            text = "Auto uses zero-latency GPU blur (FLAG_BLUR_BEHIND) when supported, and falls back to transient in-RAM Shizuku Frost Blur if Vivo locked SurfaceFlinger blur."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(GlassHelper.subtleTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 4f), 0, 0)
        })
        contentHost.addView(modeCard)

        // Sliders
        contentHost.addView(UiBuilders.sectionLabel(this, "Liquid Glass Optics", dark))
        val opticsCard = UiBuilders.glassCard(this, dark)
        opticsCard.addView(UiBuilders.sliderRow(this, "Blur Intensity", { "$it%" }, 0, 100, AppPrefs.blurIntensity, dark) {
            AppPrefs.blurIntensity = it
            refreshPreviewStyle()
        })
        opticsCard.addView(UiBuilders.sliderRow(this, "Glass Opacity", { "$it%" }, 15, 90, AppPrefs.glassOpacity, dark) {
            AppPrefs.glassOpacity = it
            refreshPreviewStyle()
        })
        opticsCard.addView(UiBuilders.sliderRow(this, "Card Corner Radius", { "${it} dp" }, 12, 36, AppPrefs.cardCornerDp, dark) {
            AppPrefs.cardCornerDp = it
            refreshPreviewStyle()
        })
        opticsCard.addView(UiBuilders.sliderRow(this, "Background Dim", { "$it%" }, 0, 60, AppPrefs.dimBehindPercent, dark) {
            AppPrefs.dimBehindPercent = it
        })
        opticsCard.addView(UiBuilders.divider(this, dark))
        opticsCard.addView(TextView(this).apply {
            text = "Tint Preset"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 4f), 0, GlassHelper.dpInt(this@MainActivity, 4f))
        })
        opticsCard.addView(
            UiBuilders.chipRow(
                this,
                AppPrefs.GlassPreset.entries.map { it.id to it.label },
                AppPrefs.glassPreset.id,
                dark,
                accent
            ) { id ->
                AppPrefs.glassPreset = AppPrefs.GlassPreset.fromId(id)
                refreshPreviewStyle()
            }
        )
        opticsCard.addView(UiBuilders.switchRow(
            this,
            "Dark Frosted Glass",
            "Switch between Obsidian dark glass and Light glacier glass",
            AppPrefs.darkGlass,
            dark
        ) { isDark ->
            AppPrefs.darkGlass = isDark
            auroraBackdrop.setDarkTheme(isDark)
            topBarTitle.setTextColor(GlassHelper.primaryTextColor(isDark))
            topBarSubtitle.setTextColor(GlassHelper.secondaryTextColor(isDark))
            previewChip.setTextColor(GlassHelper.primaryTextColor(isDark))
            previewChip.background = GlassHelper.makePillGlass(this, active = false, dark = isDark)
            updateSystemBarsAppearance()
            dockContainer.background = GlassHelper.makeCardGlass(
                this, cornerDp = 30f, opacityPercent = if (isDark) 62 else 74, dark = isDark, elevated = true
            )
            rebuildDock()
            renderCurrentTab()
        })
        contentHost.addView(opticsCard)

        // Trigger Edge Controls
        contentHost.addView(UiBuilders.sectionLabel(this, "Top-Edge Trigger Zone", dark))
        val edgeCard = UiBuilders.glassCard(this, dark)
        edgeCard.addView(
            UiBuilders.chipRow(
                this,
                AppPrefs.EdgePosition.entries.map { it.id to it.label },
                AppPrefs.edgePosition.id,
                dark,
                accent
            ) { id ->
                AppPrefs.edgePosition = AppPrefs.EdgePosition.fromId(id)
            }
        )
        edgeCard.addView(UiBuilders.sliderRow(this, "Trigger Width", { "$it%" }, 25, 100, AppPrefs.triggerWidthPercent, dark) {
            AppPrefs.triggerWidthPercent = it
        })
        edgeCard.addView(UiBuilders.sliderRow(this, "Trigger Height", { "${it} dp" }, 10, 36, AppPrefs.triggerHeightDp, dark) {
            AppPrefs.triggerHeightDp = it
        })
        edgeCard.addView(UiBuilders.switchRow(
            this,
            "Show Edge Pill Hint",
            "Subtle frosted handle at the top edge",
            AppPrefs.showEdgePillHint,
            dark
        ) { AppPrefs.showEdgePillHint = it })
        contentHost.addView(edgeCard)

        // Extras
        contentHost.addView(UiBuilders.sectionLabel(this, "Shade Features", dark))
        val extraCard = UiBuilders.glassCard(this, dark)
        extraCard.addView(UiBuilders.switchRow(
            this,
            "Quick Control Center",
            "Wi-Fi, Data, Bluetooth, Torch, Rotate, DND & sliders",
            AppPrefs.showQuickControls,
            dark
        ) { AppPrefs.showQuickControls = it })
        extraCard.addView(UiBuilders.divider(this, dark))
        extraCard.addView(UiBuilders.switchRow(
            this,
            "Show Media Notifications",
            "Display active playback cards inside the shade",
            AppPrefs.showMediaCard,
            dark
        ) { AppPrefs.showMediaCard = it })
        extraCard.addView(UiBuilders.divider(this, dark))
        extraCard.addView(UiBuilders.switchRow(
            this,
            "Haptic Feedback",
            "Subtle tactile tick on pull & toggle taps",
            AppPrefs.hapticsEnabled,
            dark
        ) { AppPrefs.hapticsEnabled = it })
        extraCard.addView(UiBuilders.divider(this, dark))
        extraCard.addView(UiBuilders.switchRow(
            this,
            "Auto-Start on Reboot",
            "Restart edge trigger automatically after phone reboot",
            AppPrefs.autoStartOnBoot,
            dark
        ) { AppPrefs.autoStartOnBoot = it })
        contentHost.addView(extraCard)
    }

    // -------------------------------------------------------------------------
    // TAB 3: NATIVE SHIZUKU TWEAKS
    // -------------------------------------------------------------------------
    private fun buildTweaksTab() {
        val dark = AppPrefs.darkGlass
        val accent = GlassHelper.resolveTintColor(this, AppPrefs.glassPreset)

        // Honest technical banner
        val note = UiBuilders.glassCard(this, dark, elevated = true)
        note.addView(UiBuilders.badge(
            this,
            if (ShizukuBridge.isReady()) "SHIZUKU UID ${ShizukuBridge.getBoundUid()} ACTIVE" else "SHIZUKU REQUIRED",
            if (ShizukuBridge.isReady()) Color.rgb(16, 185, 129) else Color.rgb(245, 158, 11),
            dark
        ))
        note.addView(TextView(this).apply {
            text = "What Shizuku can change (no root)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 10f), 0, 0)
        })
        note.addView(TextView(this).apply {
            text = "Every tweak saves your exact previous value before writing, so Revert restores the original state (even deleting keys that did not exist). " +
                "Note: read-only Vivo ROM flags (ro.*) inside SystemUI cannot be edited without root — that's why OriginGlass pairs these tweaks with its own live Liquid Glass Shade."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(GlassHelper.dp(this@MainActivity, 2.5f), 1f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 5f), 0, 0)
        })
        contentHost.addView(note)

        contentHost.addView(UiBuilders.sectionLabel(this, "Reversible System Tweaks", dark))

        for (tweak in NativeBlurTweaks.ALL) {
            contentHost.addView(buildTweakCard(tweak, dark, accent))
        }

        val revertAll = UiBuilders.pillButton(this, "Revert All Tweaks to Original", primary = false, dark = dark) {
            if (!ShizukuBridge.isReady()) {
                toast("Start Shizuku first")
                return@pillButton
            }
            var remaining = NativeBlurTweaks.ALL.size
            for (t in NativeBlurTweaks.ALL) {
                NativeBlurTweaks.revert(t) { _, _ ->
                    remaining--
                    if (remaining == 0) {
                        toast("Reverted all tweaks!")
                        renderCurrentTab()
                    }
                }
            }
        }
        revertAll.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = GlassHelper.dpInt(this@MainActivity, 4f) }
        contentHost.addView(revertAll)
    }

    private fun buildTweakCard(tweak: TweakDef, dark: Boolean, accent: Int): View {
        val card = UiBuilders.glassCard(this, dark)
        card.addView(UiBuilders.badge(this, tweak.impactLabel, accent, dark))
        card.addView(TextView(this).apply {
            text = tweak.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 8f), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = tweak.description
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 4f), 0, 0)
        })

        val snapshot = AppPrefs.getSnapshot(tweak.id)
        val snapLabel = when {
            snapshot == null -> "Original: not captured yet"
            snapshot == AppPrefs.ABSENT_SENTINEL -> "Saved original: (absent key)"
            else -> "Saved original: $snapshot"
        }
        card.addView(TextView(this).apply {
            text = "${tweak.namespace}.${tweak.key} → ${tweak.targetValue}  |  $snapLabel"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            setTextColor(GlassHelper.subtleTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 8f), 0, GlassHelper.dpInt(this@MainActivity, 10f))
        })

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val applyBtn = UiBuilders.pillButton(this, "Apply", primary = true, dark = dark, accent = accent) {
            NativeBlurTweaks.apply(tweak) { ok, msg ->
                toast(msg)
                if (ok) renderCurrentTab()
            }
        }
        applyBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = GlassHelper.dpInt(this@MainActivity, 8f)
        }
        val revertBtn = UiBuilders.pillButton(this, "Revert", primary = false, dark = dark) {
            NativeBlurTweaks.revert(tweak) { ok, msg ->
                toast(msg)
                if (ok) renderCurrentTab()
            }
        }
        revertBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = GlassHelper.dpInt(this@MainActivity, 8f)
        }
        val cmdBtn = UiBuilders.pillButton(this, "Cmd", primary = false, dark = dark) {
            MaterialAlertDialogBuilder(this)
                .setTitle(tweak.title)
                .setMessage(
                    "Read first:\nadb shell ${tweak.readCommand}\n\n" +
                        "Apply:\nadb shell ${tweak.applyCommand}\n\n" +
                        "Revert:\nadb shell ${tweak.revertCommand()}"
                )
                .setPositiveButton("Close", null)
                .show()
        }
        btnRow.addView(applyBtn)
        btnRow.addView(revertBtn)
        btnRow.addView(cmdBtn)
        card.addView(btnRow)
        return card
    }

    // -------------------------------------------------------------------------
    // TAB 4: DIAGNOSTICS (ORIGINOS 6)
    // -------------------------------------------------------------------------
    private fun buildDiagTab() {
        val dark = AppPrefs.darkGlass
        val accent = GlassHelper.resolveTintColor(this, AppPrefs.glassPreset)
        val info = DeviceDiagnostics.collect(this)

        val card = UiBuilders.glassCard(this, dark, elevated = true)
        card.addView(TextView(this).apply {
            text = "Device & Blur Hardware"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
        })
        card.addView(TextView(this).apply {
            text = info.toSummaryText().trim()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setLineSpacing(GlassHelper.dp(this@MainActivity, 3f), 1f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setTextIsSelectable(true)
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 10f), 0, GlassHelper.dpInt(this@MainActivity, 12f))
        })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val scanBtn = UiBuilders.pillButton(this, "Scan OriginOS Blur Keys", primary = true, dark = dark, accent = accent) {
            if (!ShizukuBridge.isReady()) {
                toast("Start Shizuku first to run read-only scan")
                return@pillButton
            }
            toast("Scanning device properties & settings...")
            ShizukuBridge.scanDeviceBlurKeys { result ->
                lastScanOutput = result
                AppPrefs.lastScanReport = result
                renderCurrentTab()
                toast("Scan complete!")
            }
        }
        scanBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = GlassHelper.dpInt(this@MainActivity, 8f)
        }
        val copyBtn = UiBuilders.pillButton(this, "Copy Report", primary = false, dark = dark) {
            val full = buildString {
                appendLine(info.toSummaryText())
                if (lastScanOutput.isNotBlank()) {
                    appendLine()
                    appendLine(lastScanOutput)
                }
            }
            val cm = getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("OriginGlass Diagnostics", full))
            toast("Diagnostics copied to clipboard")
        }
        row.addView(scanBtn)
        row.addView(copyBtn)
        card.addView(row)
        contentHost.addView(card)

        if (lastScanOutput.isNotBlank()) {
            contentHost.addView(UiBuilders.sectionLabel(this, "Discovered Keys (Read-Only)", dark))
            val scanCard = UiBuilders.glassCard(this, dark)
            scanCard.addView(TextView(this).apply {
                text = lastScanOutput
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.MONOSPACE
                setTextColor(GlassHelper.secondaryTextColor(dark))
                setTextIsSelectable(true)
            })
            contentHost.addView(scanCard)
        }
    }

    // -------------------------------------------------------------------------
    // IN-APP LIVE BLUR PREVIEW (WORKS IMMEDIATELY WITHOUT PERMISSIONS)
    // -------------------------------------------------------------------------
    private fun showInAppBlurPreview() {
        if (inAppPreviewOverlay != null) return
        val dark = AppPrefs.darkGlass
        val blurPx = (AppPrefs.blurIntensity * 0.45f).coerceIn(0f, 45f)

        // Apply real hardware RenderEffect blur to the dashboard behind the preview!
        if (blurPx > 0.5f && AppPrefs.blurMode != AppPrefs.BlurMode.TINT_ONLY) {
            pageContainer.setRenderEffect(RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP))
        }

        val overlay = FrameLayout(this).apply {
            val tint = GlassHelper.resolveTintColor(this@MainActivity, AppPrefs.glassPreset)
            val base = if (dark) Color.rgb(7, 11, 22) else Color.rgb(225, 236, 255)
            setBackgroundColor(ColorUtils.setAlphaComponent(ColorUtils.blendARGB(base, tint, 0.14f), 96))
            setOnClickListener { dismissInAppPreview() }
            alpha = 0f
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                GlassHelper.dpInt(this@MainActivity, 18f),
                topInsetPx + GlassHelper.dpInt(this@MainActivity, 28f),
                GlassHelper.dpInt(this@MainActivity, 18f),
                bottomInsetPx + GlassHelper.dpInt(this@MainActivity, 24f)
            )
        }

        col.addView(TextView(this).apply {
            text = "19:30"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
        })
        col.addView(TextView(this).apply {
            text = "Live RenderEffect Preview • Tap anywhere to close"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, 0, 0, GlassHelper.dpInt(this@MainActivity, 20f))
        })

        for (demo in NotificationFeedService.createDemoNotifications()) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GlassHelper.makeCardGlass(this@MainActivity, dark = dark, elevated = demo.isMedia)
                val p = GlassHelper.dpInt(this@MainActivity, 15f)
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = GlassHelper.dpInt(this@MainActivity, 12f) }
            }
            card.addView(TextView(this).apply {
                text = "${demo.appName} • ${demo.subText}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(GlassHelper.secondaryTextColor(dark))
            })
            card.addView(TextView(this).apply {
                text = demo.title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(GlassHelper.primaryTextColor(dark))
                setPadding(0, GlassHelper.dpInt(this@MainActivity, 4f), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = demo.text
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(GlassHelper.secondaryTextColor(dark))
                setPadding(0, GlassHelper.dpInt(this@MainActivity, 3f), 0, 0)
            })
            col.addView(card)
        }

        overlay.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        rootFrame.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        inAppPreviewOverlay = overlay
        overlay.animate().alpha(1f).setDuration(200).start()
    }

    private fun dismissInAppPreview() {
        val ov = inAppPreviewOverlay ?: return
        inAppPreviewOverlay = null
        pageContainer.setRenderEffect(null)
        ov.animate().alpha(0f).setDuration(170).withEndAction {
            rootFrame.removeView(ov)
        }.start()
    }

    private fun handleShizukuAction(status: ShizukuBridge.Status) {
        when (status) {
            ShizukuBridge.Status.READY -> toast("Shizuku connected (uid ${ShizukuBridge.getBoundUid()})")
            ShizukuBridge.Status.NEEDS_PERMISSION -> ShizukuBridge.requestPermission()
            ShizukuBridge.Status.BINDING -> toast("Connecting to Shizuku...")
            ShizukuBridge.Status.NOT_RUNNING -> {
                val launch = packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)
                if (launch != null) startActivitySafe(launch)
                else toast("Open Shizuku and start via Wireless debugging")
            }
            ShizukuBridge.Status.NOT_INSTALLED -> {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Install Shizuku (No Root)")
                    .setMessage(
                        "1. Install Shizuku from Play Store or GitHub (shizuku.rikka.app).\n" +
                            "2. Settings → About phone → tap Software Version / Build Number 7 times.\n" +
                            "3. Developer options → Wireless debugging → ON.\n" +
                            "4. Open Shizuku → Start via Wireless debugging → pair once.\n" +
                            "5. Come back to OriginGlass and tap Grant."
                    )
                    .setPositiveButton("Got it", null)
                    .show()
            }
        }
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivitySafe(intent)
    }

    private fun startActivitySafe(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Throwable) {
            toast("Unable to open settings page on this ROM")
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
