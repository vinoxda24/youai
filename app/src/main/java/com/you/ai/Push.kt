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
        FirebaseApp.getApps(ctx).isNotEmpty()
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
            runCatching {
                val c = java.net.URL(
                    "https://emai-push.vinoxda-24.workers.dev/register-youai"
                ).openConnection() as java.net.HttpURLConnection
                c.requestMethod = "POST"
                c.setRequestProperty("x-key", "d80396c803c255015ee8fd7289b8c7d8")
                c.setRequestProperty("content-type", "application/json")
                c.doOutput = true
                c.outputStream.use {
                    it.write(("{\"token\":\"" + token + "\"}").toByteArray())
                }
                if (c.responseCode in 200..299) {
                    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean("registered", true).apply()
                }
                c.disconnect()
            }
        }.start()
    }

    /** Minta token FCM lalu daftarkan. Aman tanpa Firebase aktif. */
    fun refreshToken(ctx: Context) {
        if (!firebaseReady(ctx)) return
        runCatching {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { t ->
                    if (!t.isNullOrBlank()) saveToken(ctx, t)
                }
        }
    }

    /** Bangunkan service chat yang sudah ada (bubble lama). */
    fun wakeNow(ctx: Context, sender: String) {
        // Pesan sendiri tidak perlu membangunkan apa pun.
        val own = runCatching { BridgeSettingsStore.load(ctx).memberName }
            .getOrDefault("")
        if (sender.isNotBlank() && sender == own) return
        runCatching { BridgePollingService.startIfNeeded(ctx) }
    }
}

class FcmWakeService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushWake.saveToken(this, token)
    }

    override fun onMessageReceived(msg: RemoteMessage) {
        PushWake.wakeNow(this, msg.data["sender"] ?: "")
    }
}
