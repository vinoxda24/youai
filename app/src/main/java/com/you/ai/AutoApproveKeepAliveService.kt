package com.you.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * v0.1.32 (Bos): Auto Approve L3 — full background keep-alive.
 * L2 (default, perilaku lama): semua WebView akun warm + scan
 * native 2 detik selama proses hidup; di background proses bisa
 * dibunuh sistem/TECNO dan scan berhenti.
 * L3: foreground service ini menjaga proses tetap hidup +
 * wake lock parsial (CPU tidak tidur) + tick 2 detik yang
 * resumeTimers/onResume semua WebView warm dan menjalankan scan
 * Auto Approve, jadi approval tetap ke-klik saat app di
 * background / layar mati. Harga: baterai lebih boros dan
 * notifikasi tetap tampil selama L3 menyala.
 */
class AutoApproveKeepAliveService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var ticking = false

    private val tick = object : Runnable {
        override fun run() {
            if (!AutoApproveStore.isEnabled(this@AutoApproveKeepAliveService) ||
                !AutoApproveStore.isLevel3(this@AutoApproveKeepAliveService)
            ) {
                stopSelf()
                return
            }
            runCatching { MuseWebViewManager.shared.keepAliveTick() }
            handler.postDelayed(this, 2000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val notification = buildNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    NOTIF_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIF_ID, notification)
            }
        }
        if (wakeLock?.isHeld != true) {
            wakeLock = runCatching {
                (getSystemService(POWER_SERVICE) as PowerManager)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "youai:auto-approve-l3")
                    .apply { setReferenceCounted(false); acquire() }
            }.getOrNull()
        }
        if (!ticking) {
            ticking = true
            handler.post(tick)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        ticking = false
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, "Auto Approve L3",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Menjaga Auto Approve tetap jalan di background"
                    setShowBadge(false)
                }
            )
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .setContentTitle("Auto Approve L3 aktif")
            .setContentText("WebView akun dijaga hidup di background")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "auto_approve_l3"
        private const val NOTIF_ID = 32032

        /** Nyalakan/matikan service mengikuti saklar + level. */
        fun sync(context: Context) {
            val ctx = context.applicationContext
            val shouldRun = AutoApproveStore.isEnabled(ctx) &&
                AutoApproveStore.isLevel3(ctx)
            val intent = Intent(ctx, AutoApproveKeepAliveService::class.java)
            runCatching {
                if (shouldRun) {
                    ContextCompat.startForegroundService(ctx, intent)
                } else {
                    ctx.stopService(intent)
                }
            }
        }
    }
}
