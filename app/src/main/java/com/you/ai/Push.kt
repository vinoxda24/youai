package com.you.ai

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * v0.1.99 (Bos Gas FCM 2026-12-18): bubble muncul tanpa buka app.
 * Pola EmAil: FCM data-only prioritas tinggi {wake,room,sender}
 * dari Worker emai-push (dipicu elixir-relay tiap pesan grup/DM
 * masuk) membangungkan BridgePollingService yang sudah ada —
 * bubble/panel tetap satu jalur lama, bukan layout kedua.
 * Isi pesan tidak lewat FCM; service ambil sendiri via relay.
 *
 * Tanpa google-services.json (app com.you.ai di Firebase project
 * email-87ad3) Firebase tidak terinisialisasi: semua panggilan
 * dijaga runCatching/getApps, app jalan seperti sebelumnya.
 */
object PushWake {
    private const val PREFS = "youai_push"

    fun firebaseReady(ctx: Context): Boolean = runCatching {
        // v0.2.6: inisialisasi eksplisit — v0.2.2 token tidak
        // pernah terdaftar di server (ytok kosong, wake sent=0)
        // walau google_app_id ada di APK. Jangan andalkan
        // FirebaseInitProvider saja.
        if (FirebaseApp.getApps(ctx).isEmpty()) {
            FirebaseApp.initializeApp(ctx.applicationContext)
        }
        FirebaseApp.getApps(ctx).isNotEmpty()
    }.onFailure {
        RelayLog.add("FCM", "Firebase init gagal: ${it.message}")
    }.getOrDefault(false)

    fun saveToken(ctx: Context, token: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("fcm_token", token).apply()
        register(ctx, token)
    }

    /** Daftarkan token FCM ke Worker emai-push (prefix ytok:). */
    fun register(ctx: Context, token: String) {
        if (token.isBlank()) return
        Thread {
            // v0.2.6: coba 3x + catat hasil — dulu gagal diam-diam.
            var attempt = 0
            var done = false
            while (!done && attempt < 3) {
                attempt++
                done = runCatching {
                val c = java.net.URL(
                    "https://emai-push.vinoxda-24.workers.dev/register-youai"
                ).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 10_000
                c.readTimeout = 10_000
                c.setRequestProperty("User-Agent", "YouAi-Android")
                c.requestMethod = "POST"
                c.setRequestProperty("x-key", "d80396c803c255015ee8fd7289b8c7d8")
                c.setRequestProperty("content-type", "application/json")
                c.doOutput = true
                c.outputStream.use {
                    it.write(("{\"token\":\"" + token + "\"}").toByteArray())
                }
                val code = c.responseCode
                RelayLog.add("FCM", "register token HTTP $code (coba $attempt)")
                if (code in 200..299) {
                    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean("registered", true)
                        .putLong("registered_at", System.currentTimeMillis())
                        .apply()
                }
                c.disconnect()
                code in 200..299
                }.onFailure {
                    RelayLog.add("FCM", "register gagal: ${it.message}")
                }.getOrDefault(false)
                if (!done && attempt < 3) Thread.sleep(3_000L * attempt)
            }
        }.start()
    }

    @Volatile private var lastRefreshMs = 0L

    /** Minta token FCM lalu daftarkan. Aman tanpa Firebase aktif.
     *  v0.2.6: dipanggil MainActivity + BridgePollingService;
     *  throttle 5 menit kecuali belum pernah terdaftar. */
    fun refreshToken(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val registered = prefs.getBoolean("registered", false)
        val now = System.currentTimeMillis()
        if (registered && now - lastRefreshMs < 5 * 60_000L) return
        lastRefreshMs = now
        if (!firebaseReady(ctx)) {
            RelayLog.add("FCM", "Firebase belum siap, token dilewati")
            return
        }
        runCatching {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { t ->
                    if (!t.isNullOrBlank()) {
                        RelayLog.add("FCM", "token diterima, daftar ke server")
                        saveToken(ctx, t)
                    } else {
                        RelayLog.add("FCM", "token kosong dari Firebase")
                    }
                }
                .addOnFailureListener { e ->
                    RelayLog.add("FCM", "ambil token gagal: ${e.message}")
                    // Coba lagi sekali sesudah 30 detik.
                    Thread {
                        Thread.sleep(30_000L)
                        lastRefreshMs = 0L
                        refreshToken(ctx)
                    }.start()
                }
        }.onFailure { RelayLog.add("FCM", "refreshToken gagal: ${it.message}") }
    }

    /** Bangunkan service chat yang sudah ada (bubble lama). */
    fun wakeNow(ctx: Context, sender: String, room: String = "") {
        // v0.3.75 (Bos: bubble ngga muncul tes langsung): wake
        // JANGAN ditelan gara-gara sender == memberName. Nama
        // yang sama dipakai NFD/rt.py + app, jadi tes bubble
        // dari rt.py tidak pernah membangunkan app. Echo pesan
        // sendiri sudah disaring OwnMessageStore di
        // processRealtimeRows, catch-up tetap aman.
        // v0.3.64 (Bos: bubble ngga muncul kalau app ngga
        // dibuka): wake FCM harus catch-up SEKARANG, bukan cuma
        // start service — service yang sudah jalan tapi socket
        // mati diam-diam tidak mengambil pesan baru sama sekali.
        runCatching { BridgePollingService.wake(ctx, room) }
    }
}

class FcmWakeService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushWake.saveToken(this, token)
    }

    override fun onMessageReceived(msg: RemoteMessage) {
        RelayLog.init(this)
        RelayLog.add(
            "FCM",
            "wake diterima room=${msg.data["room"]} dari=${msg.data["sender"]} " +
                "priority=${msg.priority} originalPriority=${msg.originalPriority}"
        )
        PushWake.wakeNow(this, msg.data["sender"] ?: "", msg.data["room"] ?: "")
    }
}
