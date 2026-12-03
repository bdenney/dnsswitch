package dev.dnsswitch

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: on = Cloudflare DNS via the local VPN, off = network default DNS. */
class DnsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh(DnsVpnService.isRunning)
    }

    override fun onClick() {
        super.onClick()
        if (DnsVpnService.isRunning) {
            DnsVpnService.stop(this)
            refresh(false)
            return
        }
        if (VpnService.prepare(this) != null) {
            // First use: Android must show the "Allow VPN connection?" prompt, which needs
            // an activity. MainActivity shows it and then starts the VPN.
            openApp(startAfterConsent = true)
            return
        }
        DnsVpnService.start(this)
        refresh(true) // optimistic; the service refreshes the tile again once it's up
    }

    private fun refresh(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.subtitle = getString(if (on) R.string.tile_cloudflare else R.string.tile_default)
        tile.updateTile()
    }

    private fun openApp(startAfterConsent: Boolean) {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_START, startAfterConsent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
