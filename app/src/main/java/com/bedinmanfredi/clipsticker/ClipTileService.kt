package com.bedinmanfredi.clipsticker

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.os.Build

/** Riquadro "ClipSticker" nelle Impostazioni rapide. */
class ClipTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        if (RecorderService.isRunning) {
            RecorderService.stopFromTile(this)
            return
        }
        val intent = Intent(this, ProjectionRequestActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        tile.label = getString(R.string.app_name)
        when (RecorderService.state) {
            RecorderService.State.IDLE -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Registra area"
            }
            RecorderService.State.SELECTING -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = "Annulla"
            }
            RecorderService.State.RECORDING, RecorderService.State.FINISHING -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = "Stop"
            }
        }
        tile.updateTile()
    }
}
