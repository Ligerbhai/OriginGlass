package com.originglass.blur.core

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import com.originglass.blur.shizuku.ShizukuBridge
import java.util.Locale

data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val originOsBuild: String,
    val socHardware: String,
    val totalRamGb: String,
    val refreshRateHz: Int,
    val crossWindowBlurEnabled: Boolean,
    val realtimeBlurSetting: String,
    val widgetBlurSetting: String,
    val disableWindowBlursSetting: String,
    val reduceTransparencySetting: String,
    val shizukuStatus: ShizukuBridge.Status,
    val shizukuUid: Int
) {
    fun toSummaryText(): String = buildString {
        appendLine("OriginGlass v2.0 Diagnostics")
        appendLine("Device: $manufacturer $model")
        appendLine("Android: $androidVersion (API $sdkInt)")
        appendLine("ROM / OriginOS: $originOsBuild")
        appendLine("SoC / Hardware: $socHardware")
        appendLine("RAM: $totalRamGb GB | Peak Refresh: ${refreshRateHz}Hz")
        appendLine("Cross-Window Blur Active: $crossWindowBlurEnabled")
        appendLine("system.realtime_blur_state: $realtimeBlurSetting")
        appendLine("secure.launcher_widget_support_blur: $widgetBlurSetting")
        appendLine("global.disable_window_blurs: $disableWindowBlursSetting")
        appendLine("global.accessibility_reduce_transparency: $reduceTransparencySetting")
        appendLine("Shizuku: ${shizukuStatus.name} (uid=$shizukuUid)")
    }
}

object DeviceDiagnostics {
    fun collect(context: Context): DeviceInfo {
        val wm = context.getSystemService(WindowManager::class.java)
        val dm = context.getSystemService(DisplayManager::class.java)
        val am = context.getSystemService(ActivityManager::class.java)

        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val ramGb = String.format(Locale.US, "%.1f", memInfo.totalMem / (1024.0 * 1024.0 * 1024.0))

        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val peakHz = display?.supportedModes?.maxOfOrNull { it.refreshRate }?.toInt() ?: 60

        val crossWindowBlur = try { wm?.isCrossWindowBlurEnabled == true } catch (_: Throwable) { false }

        fun readSys(ns: String, key: String): String = try {
            when (ns) {
                "system" -> Settings.System.getString(context.contentResolver, key)
                "secure" -> Settings.Secure.getString(context.contentResolver, key)
                else -> Settings.Global.getString(context.contentResolver, key)
            } ?: "not set"
        } catch (_: Throwable) {
            "unknown"
        }

        val originOs = readSystemProp("ro.vivo.os.build.display.id")
            .ifBlank { readSystemProp("ro.vivo.product.version") }
            .ifBlank { Build.DISPLAY }

        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim().ifBlank { Build.HARDWARE }
        } else {
            Build.HARDWARE
        }

        return DeviceInfo(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            originOsBuild = originOs,
            socHardware = soc,
            totalRamGb = ramGb,
            refreshRateHz = peakHz,
            crossWindowBlurEnabled = crossWindowBlur,
            realtimeBlurSetting = readSys("system", "realtime_blur_state"),
            widgetBlurSetting = readSys("secure", "launcher_widget_support_blur"),
            disableWindowBlursSetting = readSys("global", "disable_window_blurs"),
            reduceTransparencySetting = readSys("global", "accessibility_reduce_transparency"),
            shizukuStatus = ShizukuBridge.status,
            shizukuUid = ShizukuBridge.getBoundUid()
        )
    }

    private fun readSystemProp(key: String): String = try {
        val clazz = Class.forName("android.os.SystemProperties")
        val method = clazz.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String)?.trim() ?: ""
    } catch (_: Throwable) {
        ""
    }
}
