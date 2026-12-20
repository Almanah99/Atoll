package com.atoll.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat

class AtollBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED && intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val prefs = context.getSharedPreferences("atoll", Context.MODE_PRIVATE)
        val room = prefs.getString("room", "").orEmpty()
        val enabled = prefs.getBoolean("overlay_enabled", false)
        if (OverlayStartupPolicy.shouldRestore(enabled, room, Settings.canDrawOverlays(context))) {
            val service = Intent(context, AtollOverlayService::class.java)
                .putExtra(AtollOverlayService.EXTRA_ROOM, room)
            runCatching { ContextCompat.startForegroundService(context, service) }
        }
    }
}
