package com.originglass.blur

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.originglass.blur.core.AppPrefs
import com.originglass.blur.shizuku.ShizukuBridge

class OriginGlassApp : Application() {

    override fun onCreate() {
        super.onCreate()
        AppPrefs.init(this)
        ShizukuBridge.init(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val serviceChannel = NotificationChannel(
            CHANNEL_SERVICE,
            getString(R.string.channel_service_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_service_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        nm.createNotificationChannel(serviceChannel)
    }

    companion object {
        const val CHANNEL_SERVICE = "originglass_service"
    }
}
