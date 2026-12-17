package com.alek.dynamicbar.service

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.alek.dynamicbar.settings.SettingsStore

/** Quick Settings tile that turns the island on and off. */
class IslandTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        SettingsStore.init(this)
        refresh()
    }

    override fun onClick() {
        super.onClick()
        SettingsStore.init(this)
        SettingsStore.update { it.copy(islandEnabled = !it.islandEnabled) }
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = SettingsStore.current.islandEnabled
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (on) "On" else "Off"
        tile.updateTile()
    }

    companion object {
        /** Asks Android to redraw the tile after the switch is flipped in the app. */
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, IslandTileService::class.java))
            }
        }
    }
}
