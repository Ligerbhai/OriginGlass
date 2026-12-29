package com.originglass.blur.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.originglass.blur.shade.GlassShadeService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            AppPrefs.init(context)
            if (AppPrefs.shadeEnabled && AppPrefs.autoStartOnBoot &&
                android.provider.Settings.canDrawOverlays(context)
            ) {
                GlassShadeService.start(context)
            }
        }
    }
}
