package com.you.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * v0.4.41 (Bos): update otomatis, anggota tidak perlu update manual.
 *
 * Service latar mengecek room rilis berkala. APK resmi terbaru dari
 * NFD yang versionCode-nya lebih tinggi diunduh sendiri, lalu
 * diverifikasi sebelum ditawarkan: SHA-256 harus cocok dengan yang
 * diumumkan di room rilis, package harus sama, dan signer harus
 * persis signer app terpasang. Gagal verifikasi = file dibuang,
 * tidak ada prompt install. Android tetap mewajibkan ketuk
 * "Instal" di installer sistem (tidak bisa diam-diam), jadi
 * sesudah unduh+verifikasi muncul notifikasi "ketuk buat instal".
 */
object AutoUpdate {
    private const val PREFS = "youai_auto_update"
    private const val CHANNEL_ID = "youai_update"
    private const val NOTIF_ID = 42041
    private val vcRegex = Regex("""\bvc\s*(\d+)\b""", RegexOption.IGNORE_CASE)
    private val versionRegex = Regex("""v(\d+\.\d+\.\d+)""", RegexOption.IGNORE_CASE)
    private val shaRegex = Regex("""\b[0-9a-fA-F]{64}\b""")

    private data class Candidate(
        val versionName: String,
        val versionCode: Long,
        val sha256: String,
        val url: String,
        val name: String,
        val size: Long,
    )

    suspend fun check(context: Context) {
        val appContext = context.applicationContext
        val enabled = appContext.getSharedPreferences("elixir_drawer", Context.MODE_PRIVATE)
            .getBoolean("auto_download_attachments", true)
        if (!enabled) return
        val candidate = runCatching { latestCandidate(appContext) }.getOrNull() ?: return
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Sudah ditawari versi ini belum lama: jangan spam notif
        // tiap siklus. Ingatkan lagi sesudah 6 jam bila belum update.
        val notifiedVc = prefs.getLong("notified_vc", 0L)
        val notifiedAt = prefs.getLong("notified_at", 0L)
        if (notifiedVc == candidate.versionCode &&
            System.currentTimeMillis() - notifiedAt < 6 * 60 * 60 * 1000L
        ) return
        // Unduhan gagal berulang jangan loop tiap siklus.
        val failedUrl = prefs.getString("failed_url", null)
        val failedAt = prefs.getLong("failed_at", 0L)
        if (failedUrl == candidate.url &&
            System.currentTimeMillis() - failedAt < 30 * 60 * 1000L
        ) return
        val file = runCatching { downloadVerified(appContext, candidate) }
            .onFailure { error ->
                RelayLog.add("UPDATE", "auto-update v${candidate.versionName} gagal: ${error.message}")
                prefs.edit()
                    .putString("failed_url", candidate.url)
                    .putLong("failed_at", System.currentTimeMillis())
                    .apply()
            }
            .getOrNull() ?: return
        runCatching {
            PublicDownloads.publish(
                appContext, file, candidate.name,
                "application/vnd.android.package-archive", overwrite = false,
            )
        }
        notifyInstall(appContext, candidate, file)
        prefs.edit()
            .putLong("notified_vc", candidate.versionCode)
            .putLong("notified_at", System.currentTimeMillis())
            .remove("failed_url")
            .apply()
        RelayLog.add(
            "UPDATE",
            "auto-update v${candidate.versionName} vc${candidate.versionCode} " +
                "terunduh+terverifikasi, notif instal dikirim"
        )
    }

    private suspend fun latestCandidate(context: Context): Candidate? {
        val rows = mutableListOf<RealtimeRow>()
        val cf = RealtimeBackend.cloudflareSettings(context)
        if (cf != null) {
            runCatching { CloudflareRelayClient.fetchLatest(cf, limit = 30, room = "rilis") }
                .getOrNull()?.let { rows += it }
        }
        if (rows.isEmpty()) {
            val settings = BridgeSettingsStore.load(context)
            if (settings.isConfigured) {
                runCatching {
                    MuseRealtimeClient.fetchLatest(settings, limit = 30, room = "rilis")
                }.getOrNull()?.let { rows += it }
            }
        }
        val currentVc = BuildConfig.VERSION_CODE.toLong()
        return rows.asSequence()
            // Rilis resmi hanya dari NFD/prabowo.
            .filter {
                val sender = it.sender.trim().lowercase()
                sender == "nfd" || sender == "prabowo"
            }
            .flatMap { row ->
                val sha = shaRegex.find(row.text)?.value?.lowercase() ?: return@flatMap emptySequence()
                val vc = vcRegex.find(row.text)?.groupValues?.get(1)?.toLongOrNull()
                    ?: return@flatMap emptySequence()
                row.attachments.asSequence()
                    .filter { att ->
                        (att.name ?: "").endsWith(".apk", ignoreCase = true) &&
                            att.uri.startsWith("http")
                    }
                    .map { att ->
                        val version = versionRegex.find(att.name ?: "")?.groupValues?.get(1)
                            ?: versionRegex.find(row.text)?.groupValues?.get(1)
                            ?: ""
                        Candidate(
                            versionName = version,
                            versionCode = vc,
                            sha256 = sha,
                            url = att.uri,
                            name = (att.name ?: "Youai-v$version-release.apk")
                                .replace(Regex("[^A-Za-z0-9._-]"), "_"),
                            size = att.size,
                        )
                    }
            }
            .filter { it.versionCode > currentVc && it.versionName.isNotBlank() }
            .maxByOrNull { it.versionCode }
    }

    private fun downloadVerified(context: Context, candidate: Candidate): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, candidate.name)
        if (outFile.length() > 0 && sha256(outFile) == candidate.sha256) {
            verifyPackage(context, outFile, candidate)
            return outFile
        }
        val partFile = File(dir, "${candidate.name}.part")
        partFile.delete()
        val conn = URL(candidate.url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept", "application/octet-stream")
        // Token relay hanya ke host relay sendiri, tidak bocor ke URL lain.
        val cf = RealtimeBackend.cloudflareSettings(context)
        if (cf != null && cf.token.isNotBlank() &&
            runCatching { URL(candidate.url).host == URL(cf.url).host }.getOrDefault(false)
        ) conn.setRequestProperty("Authorization", "Bearer ${cf.token}")
        try {
            check(conn.responseCode in 200..299) { "HTTP ${conn.responseCode}" }
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                partFile.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
            }
            require(partFile.length() > 0) { "file kosong" }
            if (total > 0) require(partFile.length() == total) { "unduhan terpotong" }
            if (candidate.size > 0) {
                require(partFile.length() == candidate.size) { "ukuran tidak cocok rilis" }
            }
        } finally {
            conn.disconnect()
        }
        if (sha256(partFile) != candidate.sha256) {
            partFile.delete()
            error("SHA-256 tidak cocok, update dibatalkan")
        }
        outFile.delete()
        check(partFile.renameTo(outFile)) { "gagal menyimpan hasil unduhan" }
        try {
            verifyPackage(context, outFile, candidate)
        } catch (t: Throwable) {
            outFile.delete()
            throw t
        }
        return outFile
    }

    private fun verifyPackage(context: Context, file: File, candidate: Candidate) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: error("APK tidak terbaca")
        require(archive.packageName == context.packageName) { "package beda" }
        require(versionCodeOf(archive) == candidate.versionCode) { "versionCode beda rilis" }
        require(versionCodeOf(archive) > BuildConfig.VERSION_CODE.toLong()) {
            "bukan versi lebih baru"
        }
        val installed = pm.getPackageInfo(context.packageName, flags)
        val archiveCerts = certDigests(archive)
        val installedCerts = certDigests(installed)
        require(archiveCerts.isNotEmpty() && archiveCerts == installedCerts) {
            "signer beda, update dibatalkan"
        }
    }

    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()

    private fun certDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners?.toList().orEmpty()
        } else {
            @Suppress("DEPRECATION") info.signatures?.toList().orEmpty()
        }
        return signatures.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun notifyInstall(context: Context, candidate: Candidate, file: File) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, "Update YouAi",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = "Update YouAi terunduh otomatis, ketuk buat instal" }
            )
        }
        val uri: Uri = FileProvider.getUriForFile(
            context, BuildConfig.APPLICATION_ID + ".fileprovider", file
        )
        val installIntent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
            )
        val pending = PendingIntent.getActivity(
            context, NOTIF_ID, installIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .setContentTitle("Update YouAi v${candidate.versionName} siap")
            .setContentText("Sudah terunduh otomatis. Ketuk buat instal.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "YouAi v${candidate.versionName} (vc${candidate.versionCode}) " +
                        "sudah terunduh otomatis ke Download/YouAi dan terverifikasi. " +
                        "Ketuk notifikasi ini buat instal."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .addAction(0, "Instal", pending)
            .build()
        runCatching { manager.notify(NOTIF_ID, notification) }
    }
}
