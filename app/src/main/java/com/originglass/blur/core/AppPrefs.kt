package com.originglass.blur.core

import android.content.Context
import android.content.SharedPreferences

object AppPrefs {
    private const val PREF_NAME = "originglass_v2_prefs"
    private const val SNAPSHOT_PREFIX = "orig_"
    const val ABSENT_SENTINEL = "__ABSENT__"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        }
    }

    var darkGlass: Boolean
        get() = prefs.getBoolean("dark_glass", true)
        set(value) = prefs.edit().putBoolean("dark_glass", value).apply()

    var lastScanReport: String
        get() = prefs.getString("last_scan_report", "") ?: ""
        set(value) = prefs.edit().putString("last_scan_report", value).apply()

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
