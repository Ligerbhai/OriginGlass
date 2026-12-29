package com.originglass.blur.core

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.CopyOnWriteArraySet

object AppPrefs {
    private const val PREF_NAME = "originglass_prefs"
    private const val SNAPSHOT_PREFIX = "orig_"
    const val ABSENT_SENTINEL = "__ABSENT__"

    enum class BlurMode(val id: String, val label: String) {
        AUTO("auto", "Auto (Native + Shizuku)"),
        NATIVE("native", "Native GPU Blur"),
        SHIZUKU_FROST("shizuku_frost", "Shizuku Frost Blur"),
        TINT_ONLY("tint_only", "Pure Glass Tint");

        companion object {
            fun fromId(id: String?): BlurMode =
                entries.firstOrNull { it.id == id } ?: AUTO
        }
    }

    enum class GlassPreset(val id: String, val label: String, val tintHex: Int) {
        ADAPTIVE("adaptive", "Adaptive", 0xFF6EA8FF.toInt()),
        CLEAR_ICE("clear_ice", "Clear Ice", 0xFFEAF4FF.toInt()),
        OBSIDIAN("obsidian", "Obsidian", 0xFF0E1320.toInt()),
        ORIGIN_BLUE("origin_blue", "Origin Blue", 0xFF1D4ED8.toInt()),
        SUNSET("sunset", "Sunset Mist", 0xFF7C3AED.toInt());

        companion object {
            fun fromId(id: String?): GlassPreset =
                entries.firstOrNull { it.id == id } ?: ADAPTIVE
        }
    }

    enum class EdgePosition(val id: String, val label: String) {
        LEFT("left", "Left"),
        CENTER("center", "Center"),
        RIGHT("right", "Right"),
        FULL("full", "Full Top");

        companion object {
            fun fromId(id: String?): EdgePosition =
                entries.firstOrNull { it.id == id } ?: FULL
        }
    }

    private lateinit var prefs: SharedPreferences
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        listeners.forEach { it() }
    }

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            prefs.registerOnSharedPreferenceChangeListener(prefListener)
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    var shadeEnabled: Boolean
        get() = prefs.getBoolean("shade_enabled", false)
        set(value) = prefs.edit().putBoolean("shade_enabled", value).apply()

    var autoStartOnBoot: Boolean
        get() = prefs.getBoolean("auto_start_boot", true)
        set(value) = prefs.edit().putBoolean("auto_start_boot", value).apply()

    var blurMode: BlurMode
        get() = BlurMode.fromId(prefs.getString("blur_mode", BlurMode.AUTO.id))
        set(value) = prefs.edit().putString("blur_mode", value.id).apply()

    /** 0..100 mapped to blurBehindRadius (0..120 px) & frost blur radius */
    var blurIntensity: Int
        get() = prefs.getInt("blur_intensity", 78).coerceIn(0, 100)
        set(value) = prefs.edit().putInt("blur_intensity", value.coerceIn(0, 100)).apply()

    /** 15..90 % panel frost opacity */
    var glassOpacity: Int
        get() = prefs.getInt("glass_opacity", 48).coerceIn(15, 90)
        set(value) = prefs.edit().putInt("glass_opacity", value.coerceIn(15, 90)).apply()

    /** 12..36 dp notification card corner radius */
    var cardCornerDp: Int
        get() = prefs.getInt("card_corner_dp", 24).coerceIn(12, 36)
        set(value) = prefs.edit().putInt("card_corner_dp", value.coerceIn(12, 36)).apply()

    /** 0..60 % background dim behind shade */
    var dimBehindPercent: Int
        get() = prefs.getInt("dim_behind_pct", 24).coerceIn(0, 60)
        set(value) = prefs.edit().putInt("dim_behind_pct", value.coerceIn(0, 60)).apply()

    var glassPreset: GlassPreset
        get() = GlassPreset.fromId(prefs.getString("glass_preset", GlassPreset.ORIGIN_BLUE.id))
        set(value) = prefs.edit().putString("glass_preset", value.id).apply()

    var darkGlass: Boolean
        get() = prefs.getBoolean("dark_glass", true)
        set(value) = prefs.edit().putBoolean("dark_glass", value).apply()

    var edgePosition: EdgePosition
        get() = EdgePosition.fromId(prefs.getString("edge_position", EdgePosition.FULL.id))
        set(value) = prefs.edit().putString("edge_position", value.id).apply()

    /** 25..100 % width (used when position is not FULL) */
    var triggerWidthPercent: Int
        get() = prefs.getInt("trigger_width_pct", 65).coerceIn(25, 100)
        set(value) = prefs.edit().putInt("trigger_width_pct", value.coerceIn(25, 100)).apply()

    /** 10..36 dp height of top-edge gesture zone */
    var triggerHeightDp: Int
        get() = prefs.getInt("trigger_height_dp", 20).coerceIn(10, 36)
        set(value) = prefs.edit().putInt("trigger_height_dp", value.coerceIn(10, 36)).apply()

    var showEdgePillHint: Boolean
        get() = prefs.getBoolean("show_edge_pill", true)
        set(value) = prefs.edit().putBoolean("show_edge_pill", value).apply()

    var showQuickControls: Boolean
        get() = prefs.getBoolean("show_quick_controls", true)
        set(value) = prefs.edit().putBoolean("show_quick_controls", value).apply()

    var showMediaCard: Boolean
        get() = prefs.getBoolean("show_media_card", true)
        set(value) = prefs.edit().putBoolean("show_media_card", value).apply()

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean("haptics_enabled", true)
        set(value) = prefs.edit().putBoolean("haptics_enabled", value).apply()

    var lastScanReport: String
        get() = prefs.getString("last_scan_report", "") ?: ""
        set(value) = prefs.edit().putString("last_scan_report", value).apply()

    // Exact original-value snapshot helpers for safe revert.
    fun saveSnapshotIfAbsent(tweakId: String, originalValue: String?) {
        val key = SNAPSHOT_PREFIX + tweakId
        if (!prefs.contains(key)) {
            prefs.edit().putString(key, originalValue ?: ABSENT_SENTINEL).apply()
        }
    }

    fun getSnapshot(tweakId: String): String? =
        prefs.getString(SNAPSHOT_PREFIX + tweakId, null)

    fun clearSnapshot(tweakId: String) {
        prefs.edit().remove(SNAPSHOT_PREFIX + tweakId).apply()
    }

    fun hasSnapshot(tweakId: String): Boolean =
        prefs.contains(SNAPSHOT_PREFIX + tweakId)
}
