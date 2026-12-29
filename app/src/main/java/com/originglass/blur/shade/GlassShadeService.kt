package com.originglass.blur.shade

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.originglass.blur.OriginGlassApp
import com.originglass.blur.R
import com.originglass.blur.core.AppPrefs
import com.originglass.blur.glass.GlassHelper
import com.originglass.blur.shizuku.ShizukuBridge
import com.originglass.blur.ui.MainActivity

class GlassShadeService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var overlayController: ShadeOverlayController

    private var triggerView: View? = null
    private var triggerWm: WindowManager? = null

    private val prefsListener: () -> Unit = {
        mainHandler.post {
            if (AppPrefs.shadeEnabled) {
                rebindTriggerOverlay()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppPrefs.init(this)
        ShizukuBridge.init(this)
        overlayController = ShadeOverlayController(this)
        AppPrefs.addListener(prefsListener)
        startInForeground()
        rebindTriggerOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AppPrefs.shadeEnabled = false
                removeTriggerOverlay()
                overlayController.dismiss()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_OPEN_SHADE -> {
                mainHandler.post {
                    overlayController.show(previewIfEmpty = true)
                }
            }
            ACTION_TOGGLE_SHADE -> {
                mainHandler.post {
                    overlayController.toggle(previewIfEmpty = true)
                }
            }
            else -> {
                AppPrefs.shadeEnabled = true
                rebindTriggerOverlay()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        AppPrefs.removeListener(prefsListener)
        removeTriggerOverlay()
        overlayController.dismiss()
        if (instance === this) instance = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startInForeground() {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val previewIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, GlassShadeService::class.java).setAction(ACTION_TOGGLE_SHADE),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, GlassShadeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )

        val notif = Notification.Builder(this, OriginGlassApp.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_glass_tile)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Liquid Glass edge trigger is active")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Open Shade", previewIntent).build())
            .addAction(Notification.Action.Builder(null, "Stop", stopIntent).build())
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun rebindTriggerOverlay() {
        removeTriggerOverlay()
        if (!AppPrefs.shadeEnabled) return

        val ctx: Context = ShadeAccessibilityService.instance ?: this
        val useA11y = ShadeAccessibilityService.instance != null
        if (!useA11y && !Settings.canDrawOverlays(this)) return

        val wm = ctx.getSystemService(WindowManager::class.java) ?: return
        val dm = ctx.resources.displayMetrics
        val widthPx = when (AppPrefs.edgePosition) {
            AppPrefs.EdgePosition.FULL -> WindowManager.LayoutParams.MATCH_PARENT
            else -> ((dm.widthPixels * AppPrefs.triggerWidthPercent) / 100f).toInt().coerceAtLeast(GlassHelper.dpInt(ctx, 90f))
        }
        val heightPx = GlassHelper.dpInt(ctx, AppPrefs.triggerHeightDp.toFloat())

        val gravityH = when (AppPrefs.edgePosition) {
            AppPrefs.EdgePosition.LEFT -> Gravity.START
            AppPrefs.EdgePosition.RIGHT -> Gravity.END
            AppPrefs.EdgePosition.CENTER, AppPrefs.EdgePosition.FULL -> Gravity.CENTER_HORIZONTAL
        }

        val type = if (useA11y) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

        val lp = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or gravityH
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val strip = FrameLayout(ctx)
        if (AppPrefs.showEdgePillHint) {
            val pill = View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = GlassHelper.dp(ctx, 99f)
                    setColor(Color.argb(128, 255, 255, 255))
                    setStroke(GlassHelper.dpInt(ctx, 0.7f), Color.argb(95, 160, 210, 255))
                }
            }
            strip.addView(pill, FrameLayout.LayoutParams(
                GlassHelper.dpInt(ctx, 68f),
                GlassHelper.dpInt(ctx, 4f),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = GlassHelper.dpInt(ctx, 3f)
            })
        }

        var downY = 0f
        var opened = false
        val openSlop = GlassHelper.dp(ctx, 18f)

        strip.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    opened = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!opened && event.rawY - downY > openSlop) {
                        opened = true
                        overlayController.show(previewIfEmpty = true)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!opened && event.actionMasked == MotionEvent.ACTION_UP &&
                        kotlin.math.abs(event.rawY - downY) < openSlop
                    ) {
                        // Gentle tap opens shade too on OriginOS edge pill.
                        overlayController.show(previewIfEmpty = true)
                    }
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(strip, lp)
            triggerView = strip
            triggerWm = wm
        } catch (_: Throwable) {
            triggerView = null
            triggerWm = null
        }
    }

    private fun removeTriggerOverlay() {
        val v = triggerView
        val wm = triggerWm
        if (v != null && wm != null) {
            try {
                wm.removeView(v)
            } catch (_: Throwable) {
            }
        }
        triggerView = null
        triggerWm = null
    }

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_OPEN_SHADE = "com.originglass.blur.OPEN_SHADE"
        const val ACTION_TOGGLE_SHADE = "com.originglass.blur.TOGGLE_SHADE"
        const val ACTION_STOP = "com.originglass.blur.STOP_SERVICE"

        @Volatile
        var instance: GlassShadeService? = null
            private set

        fun start(context: Context) {
            val intent = Intent(context, GlassShadeService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, GlassShadeService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun openShade(context: Context) {
            val inst = instance
            if (inst != null) {
                inst.mainHandler.post { inst.overlayController.show(previewIfEmpty = true) }
            } else {
                val intent = Intent(context, GlassShadeService::class.java).setAction(ACTION_OPEN_SHADE)
                context.startForegroundService(intent)
            }
        }
    }
}
