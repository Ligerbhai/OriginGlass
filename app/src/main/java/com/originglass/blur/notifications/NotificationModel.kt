package com.originglass.blur.notifications

import android.app.PendingIntent
import android.graphics.drawable.Drawable

data class ShadeNotificationAction(
    val title: String,
    val intent: PendingIntent
)

data class ShadeNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val subText: String,
    val timestampMs: Long,
    val icon: Drawable?,
    val accentColor: Int,
    val isClearable: Boolean,
    val contentIntent: PendingIntent?,
    val actions: List<ShadeNotificationAction> = emptyList(),
    val isMedia: Boolean = false,
    val isDemo: Boolean = false
)
