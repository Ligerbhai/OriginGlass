package com.originglass.blur.shizuku

import android.content.Context
import android.provider.Settings
import com.originglass.blur.core.AppPrefs
import org.json.JSONObject

data class SystemTweak(
    val id: String,
    val title: String,
    val description: String,
    val namespace: String,
    val key: String,
    val targetValue: String,
    val bindType: String, // "i" or "s"
    val impactLabel: String,
    val restartPackage: String? = null,
    val restartLabel: String? = null,
    val note: String = ""
) {
    val applyCommand: String
        get() = "content insert --uri content://settings/$namespace --bind name:s:$key --bind value:$bindType:$targetValue"

    val readCommand: String
        get() = "settings get $namespace $key"

    fun revertCommand(): String {
        val prev = AppPrefs.getSnapshot(id)
        return if (prev == null || prev == AppPrefs.ABSENT_SENTINEL) {
            "settings delete $namespace $key"
        } else {
            "content insert --uri content://settings/$namespace --bind name:s:$key --bind value:$bindType:$prev"
        }
    }
}

object NativeBlurTweaks {
    const val PKG_SYSTEMUI = "com.android.systemui"
    const val PKG_LAUNCHER = "com.bbk.launcher2"
    const val KEY_LOCK_THEME = "lock_screen_theme_id_os"
    const val SNAPSHOT_LOCK_GLASS = "lock_screen_theme_glass_json"

    val ALL: List<SystemTweak> = listOf(
        SystemTweak(
            id = "realtime_blur_state",
            title = "OriginOS Realtime Blur & Glow",
            description = "Forces Vivo's built-in SystemUI Gaussian blur & glow flag ON inside the stock Control Center and Notification Shade.",
            namespace = "system",
            key = "realtime_blur_state",
            targetValue = "1",
            bindType = "i",
            impactLabel = "Core • Stock Control Center",
            restartPackage = PKG_SYSTEMUI,
            restartLabel = "Reload SystemUI",
            note = "Reloading SystemUI briefly flashes the wallpaper/AOD on OriginOS 6."
        ),
        SystemTweak(
            id = "launcher_widget_support_blur",
            title = "Launcher Widget Blur & Glass",
            description = "Unlocks native translucent blur behind stock OriginOS launcher widgets without changing your launcher.",
            namespace = "secure",
            key = "launcher_widget_support_blur",
            targetValue = "1",
            bindType = "i",
            impactLabel = "Core • Home Widgets",
            restartPackage = PKG_LAUNCHER,
            restartLabel = "Reload Launcher"
        ),
        SystemTweak(
            id = "disable_window_blurs",
            title = "Cross-Window GPU Blur",
            description = "Turns ON Android's native SurfaceFlinger window blur switch so system panels and dialogs can render real blur.",
            namespace = "global",
            key = "disable_window_blurs",
            targetValue = "0",
            bindType = "i",
            impactLabel = "Core • System GPU"
        ),
        SystemTweak(
            id = "accessibility_reduce_transparency",
            title = "System Glass Transparency",
            description = "Disables reduced transparency so translucent OriginOS panels do not fall back to flat solid grey.",
            namespace = "global",
            key = "accessibility_reduce_transparency",
            targetValue = "0",
            bindType = "i",
            impactLabel = "Core • Clarity"
        ),
        SystemTweak(
            id = "animator_duration_scale",
            title = "Fluid Animator Scale (0.85x)",
            description = "Gives OriginOS 6 slightly snappier spring transitions closer to OriginOS 7 fluid feel.",
            namespace = "global",
            key = "animator_duration_scale",
            targetValue = "0.85",
            bindType = "s",
            impactLabel = "Optional • Motion"
        ),
        SystemTweak(
            id = "transition_animation_scale",
            title = "Fluid Transition Scale (0.85x)",
            description = "Quickens app open/close and panel pull-down timing on budget chipsets.",
            namespace = "global",
            key = "transition_animation_scale",
            targetValue = "0.85",
            bindType = "s",
            impactLabel = "Optional • Motion"
        )
    )

    fun readAllCurrent(callback: (Map<String, String?>) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(emptyMap())
            return
        }
        ShizukuBridge.runAsync {
            val map = mutableMapOf<String, String?>()
            for (tweak in ALL) {
                map[tweak.id] = ShizukuBridge.readSettingBlocking(tweak.namespace, tweak.key)
            }
            val lockRaw = ShizukuBridge.readSettingBlocking("secure", KEY_LOCK_THEME)
            map[SNAPSHOT_LOCK_GLASS] = try {
                if (!lockRaw.isNullOrBlank()) {
                    val glassVal = JSONObject(lockRaw).optJSONObject("time_view")?.optInt("glass", -1)
                    if (glassVal != null && glassVal >= 0) glassVal.toString() else null
                } else null
            } catch (_: Throwable) {
                null
            }
            ShizukuBridge.postMain { callback(map) }
        }
    }

    fun applyTweak(tweak: SystemTweak, restartAfter: Boolean, callback: (Boolean, String) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(false, "Start Shizuku and grant access first.")
            return
        }
        ShizukuBridge.runAsync {
            val prev = ShizukuBridge.readSettingBlocking(tweak.namespace, tweak.key)
            AppPrefs.saveSnapshotIfAbsent(tweak.id, prev)
            val writeRes = ShizukuBridge.writeSettingBlocking(
                tweak.namespace, tweak.key, tweak.targetValue, tweak.bindType
            )
            if (!writeRes.isSuccess) {
                ShizukuBridge.postMain { callback(false, "Write failed: ${writeRes.output}") }
                return@runAsync
            }
            val verify = ShizukuBridge.readSettingBlocking(tweak.namespace, tweak.key)
            if (restartAfter && tweak.restartPackage != null) {
                ShizukuBridge.execBlocking("am force-stop ${tweak.restartPackage}")
            }
            val verifiedMsg = when {
                verify == tweak.targetValue -> "Applied & verified (${tweak.key}=${verify})."
                verify != null -> "Written; current read-back: $verify"
                else -> "Command sent (ROM hides read-back)."
            }
            val extra = if (restartAfter && tweak.restartPackage != null) " Reloaded ${tweak.restartLabel}." else ""
            ShizukuBridge.postMain { callback(true, "$verifiedMsg$extra") }
        }
    }

    fun applyCoreBlurPack(restartSystemUi: Boolean, callback: (Boolean, String) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(false, "Start Shizuku and grant access first.")
            return
        }
        val core = ALL.filter { it.impactLabel.startsWith("Core") }
        ShizukuBridge.runAsync {
            var okCount = 0
            val failures = mutableListOf<String>()
            for (t in core) {
                val prev = ShizukuBridge.readSettingBlocking(t.namespace, t.key)
                AppPrefs.saveSnapshotIfAbsent(t.id, prev)
                val res = ShizukuBridge.writeSettingBlocking(t.namespace, t.key, t.targetValue, t.bindType)
                if (res.isSuccess) okCount++ else failures.add("${t.key}: ${res.output}")
            }
            if (restartSystemUi) {
                ShizukuBridge.execBlocking("am force-stop $PKG_SYSTEMUI")
                ShizukuBridge.execBlocking("am force-stop $PKG_LAUNCHER")
            }
            val summary = if (failures.isEmpty()) {
                "Enabled all $okCount native system blur flags!" +
                    if (restartSystemUi) " SystemUI & Launcher reloaded." else ""
            } else {
                "Applied $okCount/${core.size}. Issues: ${failures.joinToString("; ")}"
            }
            ShizukuBridge.postMain { callback(failures.isEmpty(), summary) }
        }
    }

    fun revertTweak(tweak: SystemTweak, restartAfter: Boolean, callback: (Boolean, String) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(false, "Start Shizuku and grant access first.")
            return
        }
        ShizukuBridge.runAsync {
            val prev = AppPrefs.getSnapshot(tweak.id)
            val res = if (prev == null || prev == AppPrefs.ABSENT_SENTINEL) {
                ShizukuBridge.deleteSettingBlocking(tweak.namespace, tweak.key)
            } else {
                ShizukuBridge.writeSettingBlocking(tweak.namespace, tweak.key, prev, tweak.bindType)
            }
            if (res.isSuccess) {
                AppPrefs.clearSnapshot(tweak.id)
                if (restartAfter && tweak.restartPackage != null) {
                    ShizukuBridge.execBlocking("am force-stop ${tweak.restartPackage}")
                }
                val detail = if (prev == null || prev == AppPrefs.ABSENT_SENTINEL) {
                    "Reverted (removed ${tweak.key} to match original)."
                } else {
                    "Restored ${tweak.key} to $prev."
                }
                ShizukuBridge.postMain { callback(true, detail) }
            } else {
                ShizukuBridge.postMain { callback(false, "Revert failed: ${res.output}") }
            }
        }
    }

    fun revertAll(restartSystemUi: Boolean, callback: (Boolean, String) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(false, "Start Shizuku and grant access first.")
            return
        }
        ShizukuBridge.runAsync {
            for (t in ALL) {
                val prev = AppPrefs.getSnapshot(t.id) ?: continue
                if (prev == AppPrefs.ABSENT_SENTINEL) {
                    ShizukuBridge.deleteSettingBlocking(t.namespace, t.key)
                } else {
                    ShizukuBridge.writeSettingBlocking(t.namespace, t.key, prev, t.bindType)
                }
                AppPrefs.clearSnapshot(t.id)
            }
            val lockOrig = AppPrefs.getSnapshot(SNAPSHOT_LOCK_GLASS)
            if (lockOrig != null) {
                if (lockOrig == AppPrefs.ABSENT_SENTINEL) {
                    ShizukuBridge.deleteSettingBlocking("secure", KEY_LOCK_THEME)
                } else {
                    ShizukuBridge.writeSettingBlocking("secure", KEY_LOCK_THEME, lockOrig, "s")
                }
                AppPrefs.clearSnapshot(SNAPSHOT_LOCK_GLASS)
            }
            if (restartSystemUi) {
                ShizukuBridge.execBlocking("am force-stop $PKG_SYSTEMUI")
                ShizukuBridge.execBlocking("am force-stop $PKG_LAUNCHER")
            }
            ShizukuBridge.postMain { callback(true, "All captured settings reverted to original.") }
        }
    }

    /**
     * Safely flips ONLY `time_view.glass` inside the device's existing OriginOS lock screen JSON
     * while preserving the user's chosen clock style, font, layout, and colors verbatim.
     */
    fun toggleLockScreenGlassFlag(context: Context, enable: Boolean, callback: (Boolean, String) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(false, "Start Shizuku and grant access first.")
            return
        }
        ShizukuBridge.runAsync {
            val raw = ShizukuBridge.readSettingBlocking("secure", KEY_LOCK_THEME)
            if (raw.isNullOrBlank()) {
                ShizukuBridge.postMain {
                    callback(false, "lock_screen_theme_id_os not present on this ROM build.")
                }
                return@runAsync
            }
            try {
                val json = JSONObject(raw)
                val timeView = json.optJSONObject("time_view")
                if (timeView == null || !timeView.has("glass")) {
                    ShizukuBridge.postMain {
                        callback(false, "Current lock screen theme does not expose a 'glass' flag.")
                    }
                    return@runAsync
                }
                AppPrefs.saveSnapshotIfAbsent(SNAPSHOT_LOCK_GLASS, raw)
                timeView.put("glass", if (enable) 1 else 0)
                val updated = json.toString().replace("\\/", "/")

                // Grant WRITE_SECURE_SETTINGS to ourselves via Shizuku so Settings.Secure writes JSON cleanly.
                ShizukuBridge.execBlocking("pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS")
                val ok = try {
                    Settings.Secure.putString(context.contentResolver, KEY_LOCK_THEME, updated)
                } catch (_: Throwable) {
                    false
                }
                if (ok) {
                    ShizukuBridge.postMain {
                        callback(true, "Set lock screen glass=${if (enable) 1 else 0}. Lock & wake screen to check.")
                    }
                } else {
                    ShizukuBridge.postMain {
                        callback(false, "Settings.Secure write refused on this build.")
                    }
                }
            } catch (e: Throwable) {
                ShizukuBridge.postMain {
                    callback(false, "Could not parse lock screen JSON: ${e.message}")
                }
            }
        }
    }

    fun restartPackage(pkg: String, label: String, callback: (Boolean, String) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(false, "Start Shizuku first.")
            return
        }
        ShizukuBridge.exec("am force-stop $pkg") { res ->
            if (res.isSuccess) callback(true, "$label restarted.")
            else callback(false, "Failed: ${res.output}")
        }
    }
}
