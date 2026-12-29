package com.originglass.blur.shade

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Optional privacy-first Accessibility overlay host.
 * Declares canRetrieveWindowContent=false in XML so it reads zero screen content.
 */
class ShadeAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        GlassShadeService.instance?.rebindTriggerOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally unused — we only hold this service to display the overlay above the status bar.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
            GlassShadeService.instance?.rebindTriggerOverlay()
        }
    }

    companion object {
        @Volatile
        var instance: ShadeAccessibilityService? = null
            private set

        fun isEnabled(): Boolean = instance != null
    }
}
