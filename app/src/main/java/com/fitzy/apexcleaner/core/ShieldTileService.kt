package com.fitzy.apexcleaner.core

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.fitzy.apexcleaner.MainActivity
import com.fitzy.apexcleaner.net.AdBlock
import com.fitzy.apexcleaner.net.ApexVpnService
import com.fitzy.apexcleaner.net.ShieldStats

/** Quick Settings switch for ad blocking: tap to turn the shield on or off, or to end a pause. */
class ShieldTileService : TileService() {
    override fun onStartListening() {
        AdBlock.ensureLoaded(this)
        show(ShieldStats.running.value && !AdBlock.isPaused())
    }

    override fun onClick() {
        AdBlock.ensureLoaded(this)
        val running = ShieldStats.running.value
        val paused = running && AdBlock.isPaused()
        AdBlock.resume(this)
        val done = runCatching {
            when {
                paused -> true
                running -> { ApexVpnService.stop(this); true }
                // The first time, Android asks for VPN permission, which only the app screen can show.
                VpnService.prepare(this) == null -> { ApexVpnService.start(this); true }
                else -> false
            }
        }.getOrDefault(false)
        if (!done) return openApp()
        show(paused || !running)
        Notifier.refresh(this, force = true)
    }

    private fun show(on: Boolean) {
        qsTile?.apply { state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; label = "Apex Shield"; updateTile() }
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        else startActivityAndCollapse(i)
    }
}
