package com.originglass.blur.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.originglass.blur.R
import com.originglass.blur.core.AppPrefs
import com.originglass.blur.core.DeviceDiagnostics
import com.originglass.blur.glass.AuroraBackdropView
import com.originglass.blur.glass.GlassHelper
import com.originglass.blur.shizuku.NativeBlurTweaks
import com.originglass.blur.shizuku.ShizukuBridge
import com.originglass.blur.shizuku.SystemTweak

class MainActivity : AppCompatActivity() {

    private enum class Tab { SYSTEM, TWEAKS, DIAG }

    private var currentTab = Tab.SYSTEM
    private lateinit var rootFrame: FrameLayout
    private lateinit var auroraBackdrop: AuroraBackdropView
    private lateinit var mainCol: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var contentHost: LinearLayout
    private lateinit var dockContainer: LinearLayout
    private lateinit var topBarTitle: TextView
    private lateinit var topBarSubtitle: TextView

    private var liveValues: Map<String, String?> = emptyMap()
    private var lastScanOutput: String = ""
    private var busy = false

    private val shizukuListener: (ShizukuBridge.Status) -> Unit = { status ->
        runOnUiThread {
            updateTopSubtitle()
            if (status == ShizukuBridge.Status.READY) {
                refreshLiveValues()
            } else {
                renderCurrentTab()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        lastScanOutput = AppPrefs.lastScanReport

        buildShell()
        applyWindowInsets()
        ShizukuBridge.addListener(shizukuListener)
        renderCurrentTab()
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshStatus(autoBind = true)
        updateTopSubtitle()
        if (ShizukuBridge.isReady()) refreshLiveValues()
        else renderCurrentTab()
    }

    override fun onDestroy() {
        ShizukuBridge.removeListener(shizukuListener)
        super.onDestroy()
    }

    private fun refreshLiveValues() {
        NativeBlurTweaks.readAllCurrent { values ->
            liveValues = values
            renderCurrentTab()
        }
    }

    private fun buildShell() {
        val dark = AppPrefs.darkGlass
        rootFrame = FrameLayout(this)

        auroraBackdrop = AuroraBackdropView(this).apply { setDarkTheme(dark) }
        rootFrame.addView(
            auroraBackdrop,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        mainCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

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

        val refreshBtn = UiBuilders.pillButton(this, "Refresh", primary = false, dark = dark) {
            ShizukuBridge.refreshStatus(autoBind = true)
            if (ShizukuBridge.isReady()) refreshLiveValues() else renderCurrentTab()
        }
        header.addView(titleCol)
        header.addView(refreshBtn)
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
        scrollView.addView(
            contentHost,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        mainCol.addView(scrollView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        rootFrame.addView(
            mainCol,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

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
        rootFrame.addView(dockContainer, dockLp)

        setContentView(rootFrame)
        updateSystemBarsAppearance()
        updateTopSubtitle()
        rebuildDock()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            mainCol.setPadding(0, bars.top, 0, 0)
            val dockLp = dockContainer.layoutParams as FrameLayout.LayoutParams
            dockLp.bottomMargin = bars.bottom + GlassHelper.dpInt(this, 14f)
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
            ShizukuBridge.Status.READY -> "Shizuku active (uid ${ShizukuBridge.getBoundUid()})"
            ShizukuBridge.Status.BINDING -> "Connecting to Shizuku..."
            ShizukuBridge.Status.NEEDS_PERMISSION -> "Shizuku permission needed"
            ShizukuBridge.Status.NOT_RUNNING -> "Start Shizuku service"
            ShizukuBridge.Status.NOT_INSTALLED -> "Install Shizuku (no root)"
        }
        topBarSubtitle.text = "v2.0 System-Level • $shizukuText"
    }

    private fun rebuildDock() {
        val dark = AppPrefs.darkGlass
        dockContainer.removeAllViews()
        val entries = listOf(
            Triple(Tab.SYSTEM, "System", R.drawable.ic_home),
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
                    background = GlassHelper.makePillGlass(this@MainActivity, active = true, dark = dark)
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
            Tab.SYSTEM -> buildSystemTab()
            Tab.TWEAKS -> buildTweaksTab()
            Tab.DIAG -> buildDiagTab()
        }
    }

    // -------------------------------------------------------------------------
    // TAB 1: SYSTEM (PURE SYSTEM-LEVEL BLUR — NO SEPARATE CONTROL CENTER)
    // -------------------------------------------------------------------------
    private fun buildSystemTab() {
        val dark = AppPrefs.darkGlass
        val info = DeviceDiagnostics.collect(this)
        val ready = ShizukuBridge.isReady()

        // Hero Card
        val hero = UiBuilders.glassCard(this, dark, elevated = true, padDp = 18f)
        val badgeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        badgeRow.addView(
            UiBuilders.badge(
                this,
                if (ready) "SHIZUKU UID ${ShizukuBridge.getBoundUid()}" else "SETUP SHIZUKU",
                if (ready) Color.rgb(16, 185, 129) else Color.rgb(245, 158, 11),
                dark
            )
        )
        badgeRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(GlassHelper.dpInt(this@MainActivity, 8f), 1)
        })
        badgeRow.addView(
            UiBuilders.badge(
                this,
                if (info.crossWindowBlurEnabled) "GPU Blur ON" else "GPU Blur Locked",
                if (info.crossWindowBlurEnabled) Color.rgb(6, 182, 212) else Color.rgb(245, 158, 11),
                dark
            )
        )
        hero.addView(badgeRow)

        hero.addView(TextView(this).apply {
            text = "Native OriginOS System Blur"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 12f), 0, 0)
        })
        hero.addView(TextView(this).apply {
            text = "No separate control center overlay. OriginGlass v2 writes Vivo's real system flags (realtime_blur_state, launcher_widget_support_blur, disable_window_blurs) directly via Shizuku to enable native blur in your built-in OriginOS Control Center & widgets."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f)
            setLineSpacing(GlassHelper.dp(this@MainActivity, 2.5f), 1f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 6f), 0, GlassHelper.dpInt(this@MainActivity, 16f))
        })

        val primaryBtn = if (ready) {
            UiBuilders.pillButton(
                this,
                if (busy) "Applying..." else "Enable Native System Blur",
                primary = true,
                dark = dark
            ) {
                if (busy) return@pillButton
                MaterialAlertDialogBuilder(this)
                    .setTitle("Apply System Blur Pack")
                    .setMessage(
                        "This saves your original values first, then writes:\n" +
                            "• system.realtime_blur_state = 1\n" +
                            "• secure.launcher_widget_support_blur = 1\n" +
                            "• global.disable_window_blurs = 0\n" +
                            "• global.accessibility_reduce_transparency = 0\n\n" +
                            "Reload SystemUI & Launcher after applying? (Brief screen flash; Vivo may refresh wallpaper/AOD.)"
                    )
                    .setPositiveButton("Apply + Reload") { _, _ -> runApplyCore(true) }
                    .setNeutralButton("Apply Only") { _, _ -> runApplyCore(false) }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        } else {
            val label = when (ShizukuBridge.status) {
                ShizukuBridge.Status.NEEDS_PERMISSION -> "Grant Shizuku Permission"
                ShizukuBridge.Status.NOT_RUNNING -> "Open Shizuku to Start"
                ShizukuBridge.Status.BINDING -> "Connecting to Shizuku..."
                else -> "How to Setup Shizuku"
            }
            UiBuilders.pillButton(this, label, primary = true, dark = dark) {
                handleShizukuAction(ShizukuBridge.status)
            }
        }
        primaryBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        hero.addView(primaryBtn)

        if (ready) {
            val reloadRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = GlassHelper.dpInt(this@MainActivity, 10f) }
            }
            val sysUiBtn = UiBuilders.pillButton(this, "Reload SystemUI", primary = false, dark = dark) {
                NativeBlurTweaks.restartPackage(NativeBlurTweaks.PKG_SYSTEMUI, "SystemUI") { _, msg -> toast(msg) }
            }
            sysUiBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = GlassHelper.dpInt(this@MainActivity, 8f)
            }
            val launchBtn = UiBuilders.pillButton(this, "Reload Launcher", primary = false, dark = dark) {
                NativeBlurTweaks.restartPackage(NativeBlurTweaks.PKG_LAUNCHER, "Launcher") { _, msg -> toast(msg) }
            }
            launchBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            reloadRow.addView(sysUiBtn)
            reloadRow.addView(launchBtn)
            hero.addView(reloadRow)
        }
        contentHost.addView(hero)

        // Live Native Flag Status Card
        contentHost.addView(UiBuilders.sectionLabel(this, "Live System Flags", dark))
        val statusCard = UiBuilders.glassCard(this, dark, padDp = 16f)
        val coreItems = listOf(
            Triple("realtime_blur_state", "Stock Control Center & Shade Blur", "1"),
            Triple("launcher_widget_support_blur", "OriginOS Home Widgets Blur", "1"),
            Triple("disable_window_blurs", "Cross-Window GPU Blur (0 = ON)", "0"),
            Triple("accessibility_reduce_transparency", "Glass Transparency (0 = ON)", "0")
        )
        coreItems.forEachIndexed { idx, (key, subtitle, desired) ->
            val current = liveValues[key] ?: when (key) {
                "realtime_blur_state" -> info.realtimeBlurSetting
                "launcher_widget_support_blur" -> info.widgetBlurSetting
                "disable_window_blurs" -> info.disableWindowBlursSetting
                else -> info.reduceTransparencySetting
            }
            val isOn = current == desired
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, GlassHelper.dpInt(this@MainActivity, 4f), 0, GlassHelper.dpInt(this@MainActivity, 4f))
            }
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = GlassHelper.dpInt(this@MainActivity, 8f)
                }
            }
            col.addView(TextView(this).apply {
                text = subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(GlassHelper.primaryTextColor(dark))
            })
            col.addView(TextView(this).apply {
                text = key
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.MONOSPACE
                setTextColor(GlassHelper.subtleTextColor(dark))
            })
            row.addView(col)
            row.addView(
                UiBuilders.badge(
                    this,
                    if (isOn) "ON ($current)" else current.ifBlank { "not set" },
                    if (isOn) Color.rgb(16, 185, 129) else Color.rgb(148, 163, 184),
                    dark
                )
            )
            statusCard.addView(row)
            if (idx != coreItems.lastIndex) statusCard.addView(UiBuilders.divider(this, dark))
        }
        contentHost.addView(statusCard)

        // Honest Technical Reality Note
        contentHost.addView(UiBuilders.sectionLabel(this, "Important Note (No Root)", dark))
        val noteCard = UiBuilders.glassCard(this, dark, padDp = 16f)
        noteCard.addView(TextView(this).apply {
            text = "How far no-root can go on OriginOS 6"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
        })
        noteCard.addView(TextView(this).apply {
            text = "These flags unlock real built-in Gaussian blur & glow on OriginOS devices whose SystemUI still checks them. " +
                "If your budget phone's firmware completely strips the OriginOS 7 liquid refraction shader inside closed SystemUI code (read-only ro.* flags), no non-root app can patch that APK — only root + LSPosed can. " +
                "Use the Diag tab to scan your exact phone's hidden blur keys!"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
            setLineSpacing(GlassHelper.dp(this@MainActivity, 2.5f), 1f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 5f), 0, 0)
        })
        noteCard.addView(TextView(this).apply {
            text = "100% Offline • No separate overlay • No INTERNET permission"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f)
            setTextColor(Color.rgb(52, 211, 153))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 10f), 0, 0)
        })
        contentHost.addView(noteCard)
    }

    private fun runApplyCore(reloadSystemUi: Boolean) {
        busy = true
        renderCurrentTab()
        NativeBlurTweaks.applyCoreBlurPack(reloadSystemUi) { _, msg ->
            busy = false
            toast(msg)
            refreshLiveValues()
        }
    }

    // -------------------------------------------------------------------------
    // TAB 2: TWEAKS (INDIVIDUAL CONTROLS + LOCK SCREEN GLASS FLAG)
    // -------------------------------------------------------------------------
    private fun buildTweaksTab() {
        val dark = AppPrefs.darkGlass

        contentHost.addView(UiBuilders.sectionLabel(this, "OriginOS System-Level Tweaks", dark))
        for (tweak in NativeBlurTweaks.ALL) {
            contentHost.addView(buildTweakCard(tweak, dark))
        }

        // Dedicated Lock Screen Clock Glass Flag
        contentHost.addView(UiBuilders.sectionLabel(this, "Experimental • Lock Screen Glass", dark))
        val lockCard = UiBuilders.glassCard(this, dark)
        val lockGlassVal = liveValues[NativeBlurTweaks.SNAPSHOT_LOCK_GLASS]
        lockCard.addView(
            UiBuilders.badge(
                this,
                if (lockGlassVal == "1") "glass = 1" else "glass = ${lockGlassVal ?: "unknown"}",
                if (lockGlassVal == "1") Color.rgb(16, 185, 129) else Color.rgb(245, 158, 11),
                dark
            )
        )
        lockCard.addView(TextView(this).apply {
            text = "OriginOS Lock Screen Clock Glass"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 8f), 0, 0)
        })
        lockCard.addView(TextView(this).apply {
            text = "Reads your existing lock_screen_theme_id_os JSON, backs it up verbatim, and flips only time_view.glass → 1 without changing your font, layout, or colors."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 4f), 0, GlassHelper.dpInt(this@MainActivity, 10f))
        })
        val lRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val onBtn = UiBuilders.pillButton(this, "Enable Glass", primary = true, dark = dark) {
            NativeBlurTweaks.toggleLockScreenGlassFlag(this, true) { _, msg ->
                toast(msg)
                refreshLiveValues()
            }
        }
        onBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = GlassHelper.dpInt(this@MainActivity, 8f)
        }
        val offBtn = UiBuilders.pillButton(this, "Disable (0)", primary = false, dark = dark) {
            NativeBlurTweaks.toggleLockScreenGlassFlag(this, false) { _, msg ->
                toast(msg)
                refreshLiveValues()
            }
        }
        offBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lRow.addView(onBtn)
        lRow.addView(offBtn)
        lockCard.addView(lRow)
        contentHost.addView(lockCard)

        // Revert All
        val revertAll = UiBuilders.pillButton(this, "Revert All Changes to Original", primary = false, dark = dark) {
            if (!ShizukuBridge.isReady()) {
                toast("Start Shizuku first")
                return@pillButton
            }
            MaterialAlertDialogBuilder(this)
                .setTitle("Revert All Settings")
                .setMessage("Restores every modified setting back to its exact captured original value (or deletes absent keys).")
                .setPositiveButton("Revert + Reload") { _, _ ->
                    NativeBlurTweaks.revertAll(true) { _, msg ->
                        toast(msg)
                        refreshLiveValues()
                    }
                }
                .setNeutralButton("Revert Only") { _, _ ->
                    NativeBlurTweaks.revertAll(false) { _, msg ->
                        toast(msg)
                        refreshLiveValues()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        revertAll.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = GlassHelper.dpInt(this@MainActivity, 12f) }
        contentHost.addView(revertAll)

        // Appearance Switch
        val themeCard = UiBuilders.glassCard(this, dark)
        themeCard.addView(
            UiBuilders.switchRow(
                this,
                "Dark Glass App Theme",
                "Switch OriginGlass app UI between Dark and Light glass",
                AppPrefs.darkGlass,
                dark
            ) { isDark ->
                AppPrefs.darkGlass = isDark
                auroraBackdrop.setDarkTheme(isDark)
                topBarTitle.setTextColor(GlassHelper.primaryTextColor(isDark))
                topBarSubtitle.setTextColor(GlassHelper.secondaryTextColor(isDark))
                dockContainer.background = GlassHelper.makeCardGlass(
                    this, cornerDp = 30f, opacityPercent = if (isDark) 62 else 74, dark = isDark, elevated = true
                )
                updateSystemBarsAppearance()
                rebuildDock()
                renderCurrentTab()
            }
        )
        contentHost.addView(themeCard)
    }

    private fun buildTweakCard(tweak: SystemTweak, dark: Boolean): View {
        val card = UiBuilders.glassCard(this, dark)
        val cur = liveValues[tweak.id]
        val isActive = cur == tweak.targetValue

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(UiBuilders.badge(this, tweak.impactLabel, GlassHelper.ORIGIN_BLUE, dark))
        topRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        if (cur != null) {
            topRow.addView(
                UiBuilders.badge(
                    this,
                    if (isActive) "Active: $cur" else "Current: $cur",
                    if (isActive) Color.rgb(16, 185, 129) else Color.rgb(148, 163, 184),
                    dark
                )
            )
        }
        card.addView(topRow)

        card.addView(TextView(this).apply {
            text = tweak.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 8f), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = tweak.description + if (tweak.note.isNotBlank()) "\nNote: ${tweak.note}" else ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 4f), 0, 0)
        })

        val snapshot = AppPrefs.getSnapshot(tweak.id)
        val snapLabel = when {
            snapshot == null -> "Original: not saved yet"
            snapshot == AppPrefs.ABSENT_SENTINEL -> "Original: (absent)"
            else -> "Original: $snapshot"
        }
        card.addView(TextView(this).apply {
            text = "${tweak.namespace}.${tweak.key} → ${tweak.targetValue}  |  $snapLabel"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f)
            typeface = Typeface.MONOSPACE
            setTextColor(GlassHelper.subtleTextColor(dark))
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 7f), 0, GlassHelper.dpInt(this@MainActivity, 10f))
        })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val applyBtn = UiBuilders.pillButton(
            this,
            if (tweak.restartPackage != null) "Apply + Reload" else "Apply",
            primary = true,
            dark = dark
        ) {
            NativeBlurTweaks.applyTweak(tweak, restartAfter = tweak.restartPackage != null) { _, msg ->
                toast(msg)
                refreshLiveValues()
            }
        }
        applyBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply {
            marginEnd = GlassHelper.dpInt(this@MainActivity, 6f)
        }
        val revertBtn = UiBuilders.pillButton(this, "Revert", primary = false, dark = dark) {
            NativeBlurTweaks.revertTweak(tweak, restartAfter = tweak.restartPackage != null) { _, msg ->
                toast(msg)
                refreshLiveValues()
            }
        }
        revertBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f).apply {
            marginEnd = GlassHelper.dpInt(this@MainActivity, 6f)
        }
        val cmdBtn = UiBuilders.pillButton(this, "Cmd", primary = false, dark = dark) {
            val extra = if (tweak.restartPackage != null) "\n\nReload target:\nadb shell am force-stop ${tweak.restartPackage}" else ""
            MaterialAlertDialogBuilder(this)
                .setTitle(tweak.title)
                .setMessage(
                    "Read:\nadb shell ${tweak.readCommand}\n\n" +
                        "Apply (typed content URI):\nadb shell ${tweak.applyCommand}\n\n" +
                        "Revert:\nadb shell ${tweak.revertCommand()}$extra"
                )
                .setPositiveButton("Close", null)
                .show()
        }
        row.addView(applyBtn)
        row.addView(revertBtn)
        row.addView(cmdBtn)
        card.addView(row)
        return card
    }

    // -------------------------------------------------------------------------
    // TAB 3: DIAGNOSTICS & KEY SCANNER
    // -------------------------------------------------------------------------
    private fun buildDiagTab() {
        val dark = AppPrefs.darkGlass
        val info = DeviceDiagnostics.collect(this)

        val card = UiBuilders.glassCard(this, dark, elevated = true)
        card.addView(TextView(this).apply {
            text = "OriginOS 6 Device Diagnostics"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(GlassHelper.primaryTextColor(dark))
        })
        card.addView(TextView(this).apply {
            text = info.toSummaryText().trim()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f)
            typeface = Typeface.MONOSPACE
            setLineSpacing(GlassHelper.dp(this@MainActivity, 3f), 1f)
            setTextColor(GlassHelper.secondaryTextColor(dark))
            setTextIsSelectable(true)
            setPadding(0, GlassHelper.dpInt(this@MainActivity, 10f), 0, GlassHelper.dpInt(this@MainActivity, 12f))
        })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val scanBtn = UiBuilders.pillButton(this, "Scan Blur Keys", primary = true, dark = dark) {
            if (!ShizukuBridge.isReady()) {
                toast("Start Shizuku first to scan")
                return@pillButton
            }
            toast("Scanning system/secure/global & props...")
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
            getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText("OriginGlass Diagnostics", full))
            toast("Diagnostics copied!")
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
                    .setTitle("Setup Shizuku (No Root)")
                    .setMessage(
                        "1. Install Shizuku (shizuku.rikka.app).\n" +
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

    private fun startActivitySafe(intent: Intent) {
        try { startActivity(intent) } catch (_: Throwable) { toast("Cannot open app") }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
