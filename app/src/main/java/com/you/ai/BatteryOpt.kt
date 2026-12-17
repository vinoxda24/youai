package com.you.ai

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Pengecualian optimasi baterai (v1.9.82): supaya service rotasi bisa
 * restart (START_STICKY) setelah aplikasi digeser dari recents. Tanpa
 * pengecualian ini, optimasi baterai agresif (khususnya TECNO/Infinix)
 * bisa menunda atau memblokir restart service.
 *
 * Izin REQUEST_IGNORE_BATTERY_OPTIMIZATIONS di manifest; aplikasi ini
 * dibagikan sebagai APK langsung, bukan lewat Play Store.
 */
object BatteryOpt {

    fun isExempt(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * v0.1.50 (Bos): buka pengaturan autostart OEM (TECNO/HiOS:
     * Phone Master Auto-start management) — tanpa ini bubble
     * tidak muncul kalau app belum dibuka/dibunuh sistem.
     * Komponen OEM tidak resmi, dicek resolve dulu, gagal ->
     * halaman info app.
     */
    fun openAutostartSettings(activity: Activity) {
        val candidates = listOf(
            ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        )
        for (component in candidates) {
            val intent = Intent().apply { this.component = component }
            if (activity.packageManager.resolveActivity(intent, 0) != null) {
                if (runCatching { activity.startActivity(intent) }.isSuccess) return
            }
        }
        runCatching {
            activity.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:" + activity.packageName)
                }
            )
        }
    }

    /** Membuka layar sistem "Abaikan optimasi baterai" untuk aplikasi ini. */
    fun requestExemption(activity: Activity) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:" + activity.packageName)
        }
        runCatching { activity.startActivity(intent) }
    }
}
