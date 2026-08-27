package com.clipvault.manager.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.clipvault.manager.data.PreferencesManager
import com.clipvault.manager.data.dataStore
import com.clipvault.manager.service.ClipboardMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED || intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val prefs = context.dataStore.data.first()
                    val enabled = prefs[PreferencesManager.MONITOR_ENABLED_KEY] ?: true
                    if (enabled) {
                        ClipboardMonitorService.start(context)
                    }
                } catch (_: Exception) {
                    try { ClipboardMonitorService.start(context) } catch (_: Exception) {}
                }
            }
        }
    }
}
