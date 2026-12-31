package com.watchbridge.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.watchbridge.app.R

/**
 * Handles action button taps from WatchBridge's forwarded navigation notification.
 */
class NavActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_STOP_NAVIGATION) return

        val exitedMaps = WatchBridgeListenerService.stopNavigationFromUser(context)
        val msg = if (exitedMaps) {
            context.getString(R.string.toast_nav_stopped_maps)
        } else {
            context.getString(R.string.toast_nav_cleared)
        }
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION_STOP_NAVIGATION = "com.watchbridge.app.ACTION_STOP_NAVIGATION"
    }
}
