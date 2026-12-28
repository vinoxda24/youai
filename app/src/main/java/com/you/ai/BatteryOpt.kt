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

    private val autostartCandidates = listOf(
        ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
    )

    /**
     * v0.4.62 (Bos: "Auto star ngga ada di hp gw"): autostart OEM
     * tidak ada di semua HP — baris Autostart di halaman izin
     * cuma ditampilkan bila halaman autostart-nya benar-benar
     * tersedia di perangkat ini.
     */
    fun hasAutostartSettings(context: Context): Boolean =
        autostartCandidates.any { component ->
            val intent = Intent().apply { this.component = component }
            context.packageManager.resolveActivity(intent, 0) != null
        }

    /** Buka pengaturan autostart OEM yang tersedia di perangkat. */
    fun openAutostartSettings(activity: Activity) {
        for (component in autostartCandidates) {
            val intent = Intent().apply { this.component = component }
            if (activity.packageManager.resolveActivity(intent, 0) != null) {
                if (runCatching { activity.startActivity(intent) }.isSuccess) return
            }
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
