package com.originglass.blur.shizuku

import com.originglass.blur.core.AppPrefs

data class TweakDef(
    val id: String,
    val title: String,
    val description: String,
    val namespace: String,
    val key: String,
    val targetValue: String,
    val impactLabel: String
) {
    val applyCommand: String
        get() = "settings put $namespace $key $targetValue"

    val readCommand: String
        get() = "settings get $namespace $key"

    fun revertCommand(): String {
        val prev = AppPrefs.getSnapshot(id)
        return if (prev == null || prev == AppPrefs.ABSENT_SENTINEL) {
            "settings delete $namespace $key"
        } else {
            "settings put $namespace $key $prev"
        }
    }
}

object NativeBlurTweaks {
    val ALL: List<TweakDef> = listOf(
        TweakDef(
            id = "disable_window_blurs",
            title = "Enable Cross-Window Blur",
            description = "Sets Android's global blur switch to ON so SurfaceFlinger allows live blur behind overlays & system shades.",
            namespace = "global",
            key = "disable_window_blurs",
            targetValue = "0",
            impactLabel = "High • Core Blur"
        ),
        TweakDef(
            id = "reduce_transparency",
            title = "Enable Glass Transparency",
            description = "Turns off accessibility reduced transparency so translucent panels render frosted instead of solid grey.",
            namespace = "global",
            key = "accessibility_reduce_transparency",
            targetValue = "0",
            impactLabel = "High • Clarity"
        ),
        TweakDef(
            id = "animator_duration_scale",
            title = "Fluid Animator Scale (0.85x)",
            description = "Slightly snappier spring animations inspired by OriginOS 7 fluid motion without feeling rushed.",
            namespace = "global",
            key = "animator_duration_scale",
            targetValue = "0.85",
            impactLabel = "Optional • Motion"
        ),
        TweakDef(
            id = "transition_animation_scale",
            title = "Fluid Transition Scale (0.85x)",
            description = "Quickens window opening and shade transition timing for smoother budget-phone responsiveness.",
            namespace = "global",
            key = "transition_animation_scale",
            targetValue = "0.85",
            impactLabel = "Optional • Motion"
        )
    )

    fun apply(tweak: TweakDef, callback: (Boolean, String) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(false, "Start Shizuku and grant access first.")
            return
        }
        // Snapshot exact previous value before writing anything.
        ShizukuBridge.readSetting(tweak.namespace, tweak.key) { previous ->
            AppPrefs.saveSnapshotIfAbsent(tweak.id, previous)
            ShizukuBridge.putSetting(tweak.namespace, tweak.key, tweak.targetValue) { ok, out ->
                if (ok) {
                    val prevLabel = previous ?: "not set"
                    callback(true, "Applied (${tweak.targetValue}). Saved original: $prevLabel")
                } else {
                    callback(false, "Failed: $out")
                }
            }
        }
    }

    fun revert(tweak: TweakDef, callback: (Boolean, String) -> Unit) {
        if (!ShizukuBridge.isReady()) {
            callback(false, "Start Shizuku and grant access first.")
            return
        }
        val snapshot = AppPrefs.getSnapshot(tweak.id)
        if (snapshot == null || snapshot == AppPrefs.ABSENT_SENTINEL) {
            ShizukuBridge.deleteSetting(tweak.namespace, tweak.key) { ok, out ->
                if (ok) {
                    AppPrefs.clearSnapshot(tweak.id)
                    callback(true, "Reverted (key removed, matching original absent state).")
                } else {
                    callback(false, "Revert failed: $out")
                }
            }
        } else {
            ShizukuBridge.putSetting(tweak.namespace, tweak.key, snapshot) { ok, out ->
                if (ok) {
                    AppPrefs.clearSnapshot(tweak.id)
                    callback(true, "Restored exact original value: $snapshot")
                } else {
                    callback(false, "Revert failed: $out")
                }
            }
        }
    }
}
