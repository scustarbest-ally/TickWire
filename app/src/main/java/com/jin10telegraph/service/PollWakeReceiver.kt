package com.jin10telegraph.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class PollWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        NewsMonitorService.triggerPollTick(context)
    }
}
