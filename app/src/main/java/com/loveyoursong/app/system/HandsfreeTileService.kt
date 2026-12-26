package com.loveyoursong.app.system

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.loveyoursong.app.LoveYourSongApp
import com.loveyoursong.app.R

/** Bloco rápido "Handsfree": liga/desliga o modo tela sempre ativa do app. */
class HandsfreeTileService : TileService() {

    private val controller get() = (application as LoveYourSongApp).controller

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        controller.toggleHandsFree()
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val active = controller.handsFree.value
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Handsfree"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_notif_handsfree)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "Tela sempre ativa" else "Desligado"
        }
        tile.updateTile()
    }
}
