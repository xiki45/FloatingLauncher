package com.ouo.launcher.trigger

import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.ouo.launcher.overlay.OverlayHostService

/**
 * Quick Settings Tile trigger as a secondary way to summon the floating launcher panel.
 */
class LauncherTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先在悬浮启动器中开启悬浮窗权限", Toast.LENGTH_SHORT).show()
            return
        }
        OverlayHostService.togglePanel(this)
        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        tile.state = if (OverlayHostService.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
