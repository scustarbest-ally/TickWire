package com.jin10telegraph.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jin10telegraph.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = SettingsStore(context).settingsFlow.first()
                if (settings.pushEnabled) {
                    NewsMonitorService.start(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
