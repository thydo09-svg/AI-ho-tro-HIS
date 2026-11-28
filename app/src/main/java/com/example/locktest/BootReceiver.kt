package com.example.locktest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        try {
            c.startForegroundService(Intent(c, SlotService::class.java))
        } catch (e: Exception) {
        }
    }
}
