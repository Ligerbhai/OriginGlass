package com.originglass.blur

import android.app.Application
import com.originglass.blur.core.AppPrefs
import com.originglass.blur.shizuku.ShizukuBridge

class OriginGlassApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppPrefs.init(this)
        ShizukuBridge.init(this)
    }
}
