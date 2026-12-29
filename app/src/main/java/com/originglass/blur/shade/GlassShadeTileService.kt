package com.originglass.blur.shade

import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class GlassShadeTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = if (Settings.canDrawOverlays(this) || ShadeAccessibilityService.isEnabled()) {
                Tile.STATE_ACTIVE
            } else {
                Tile.STATE_INACTIVE
            }
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (Settings.canDrawOverlays(this) || ShadeAccessibilityService.isEnabled()) {
            GlassShadeService.openShade(this)
        }
    }
}
