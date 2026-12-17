package com.you.ai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * v0.1.50 (Bos): bubble tidak muncul kalau app tidak dibuka —
 * sesudah HP restart / app diperbarui / proses dibunuh sistem,
 * tidak ada yang menghidupkan service chat lagi sampai Bos
 * membuka app manual. Receiver ini menghidupkan
 * BridgePollingService saat boot + sesudah update app.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON" ->
                BridgePollingService.startIfNeeded(context)
        }
    }
}
