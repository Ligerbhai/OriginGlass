package com.originglass.blur.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import java.util.concurrent.CopyOnWriteArraySet

class NotificationFeedService : NotificationListenerService() {

    private val appNameCache = LruCache<String, String>(60)
    private val appIconCache = LruCache<String, Drawable>(60)

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        refreshSnapshot()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshSnapshot()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshSnapshot()
    }

    fun refreshSnapshot() {
        val list = try {
            val active = activeNotifications ?: emptyArray()
            active
                .asSequence()
                .filter { sbn -> shouldDisplay(sbn) }
                .sortedByDescending { it.postTime }
                .take(40)
                .map { sbn -> mapNotification(sbn) }
                .toList()
        } catch (_: Throwable) {
            emptyList()
        }
        currentNotifications = list
        listeners.forEach { it(list) }
    }

    private fun shouldDisplay(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName == packageName) return false
        val notif = sbn.notification ?: return false
        // Skip empty group summary duplicates so the shade stays crisp like OriginOS 7.
        val isSummary = (notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val extras = notif.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        if (isSummary && text.isBlank() && bigText.isBlank()) return false
        if (title.isBlank() && text.isBlank() && bigText.isBlank()) return false
        return true
    }

    private fun mapNotification(sbn: StatusBarNotification): ShadeNotification {
        val notif = sbn.notification
        val extras = notif.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = bigText.ifBlank {
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

        val pkg = sbn.packageName
        val appName = getAppName(pkg)
        val icon = getAppIcon(pkg) ?: try {
            notif.smallIcon?.loadDrawable(this)
        } catch (_: Throwable) {
            null
        }
        val accent = if (notif.color != Notification.COLOR_DEFAULT) notif.color else Color.rgb(59, 130, 246)
        val isMedia = notif.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true

        val actions = notif.actions?.take(3)?.mapNotNull { action ->
            val pi = action.actionIntent ?: return@mapNotNull null
            val label = action.title?.toString()?.trim().orEmpty()
            if (label.isBlank()) null else ShadeNotificationAction(label, pi)
        } ?: emptyList()

        return ShadeNotification(
            key = sbn.key,
            packageName = pkg,
            appName = appName,
            title = title.ifBlank { appName },
            text = text,
            subText = subText,
            timestampMs = sbn.postTime,
            icon = icon,
            accentColor = accent,
            isClearable = sbn.isClearable,
            contentIntent = notif.contentIntent,
            actions = actions,
            isMedia = isMedia
        )
    }

    private fun getAppName(pkg: String): String {
        appNameCache.get(pkg)?.let { return it }
        val resolved = try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Throwable) {
            pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
        appNameCache.put(pkg, resolved)
        return resolved
    }

    private fun getAppIcon(pkg: String): Drawable? {
        appIconCache.get(pkg)?.let { return it }
        val resolved = try {
            packageManager.getApplicationIcon(pkg)
        } catch (_: Throwable) {
            null
        }
        if (resolved != null) appIconCache.put(pkg, resolved)
        return resolved
    }

    fun dismissNotification(key: String) {
        try {
            cancelNotification(key)
        } catch (_: Throwable) {
        }
    }

    fun clearAllClearable() {
        try {
            currentNotifications.filter { it.isClearable && !it.isDemo }.forEach {
                cancelNotification(it.key)
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        @Volatile
        var instance: NotificationFeedService? = null
            private set

        @Volatile
        var currentNotifications: List<ShadeNotification> = emptyList()
            private set

        private val listeners = CopyOnWriteArraySet<(List<ShadeNotification>) -> Unit>()

        fun addListener(listener: (List<ShadeNotification>) -> Unit) {
            listeners.add(listener)
            listener(currentNotifications)
        }

        fun removeListener(listener: (List<ShadeNotification>) -> Unit) {
            listeners.remove(listener)
        }

        fun isPermissionGranted(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            val target = ComponentName(context, NotificationFeedService::class.java).flattenToString()
            return flat.split(':').any { it.equals(target, ignoreCase = true) }
        }

        fun createDemoNotifications(): List<ShadeNotification> {
            val now = System.currentTimeMillis()
            return listOf(
                ShadeNotification(
                    key = "demo_1",
                    packageName = "com.originglass.blur",
                    appName = "OriginGlass",
                    title = "Liquid Glass Blur Active",
                    text = "This live frosted notification shade is tuned for OriginOS 6 budget devices — no root needed.",
                    subText = "Preview",
                    timestampMs = now - 60_000L,
                    icon = null,
                    accentColor = Color.rgb(59, 130, 246),
                    isClearable = true,
                    contentIntent = null,
                    isDemo = true
                ),
                ShadeNotification(
                    key = "demo_2",
                    packageName = "demo.messages",
                    appName = "Messages",
                    title = "Aarav",
                    text = "Bhai OriginOS 7 jaisa frosted glass blur mast lag raha hai!",
                    subText = "Sample",
                    timestampMs = now - 180_000L,
                    icon = null,
                    accentColor = Color.rgb(16, 185, 129),
                    isClearable = true,
                    contentIntent = null,
                    isDemo = true
                ),
                ShadeNotification(
                    key = "demo_3",
                    packageName = "demo.music",
                    appName = "Music",
                    title = "Late Night Synth",
                    text = "Liquid Glass Audio • Playing",
                    subText = "Sample",
                    timestampMs = now - 420_000L,
                    icon = null,
                    accentColor = Color.rgb(168, 85, 247),
                    isClearable = true,
                    contentIntent = null,
                    isMedia = true,
                    isDemo = true
                )
            )
        }
    }
}
