package com.you.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Backup Google Drive YouAi — pola EmAil (OAuth PKCE + Drive API
 * scope drive.file, folder tetap "YouAi", file youai-backup.json).
 *
 * Ketuk Backup/Restore Drive -> pemilih akun Google muncul dulu
 * (prompt=select_account consent), Bos pilih akun Drive-nya, baru
 * upload/download jalan. Bukan SAF CreateDocument (v0.1.91, Bos:
 * "Drive ngga muncul").
 *
 * Butuh OAuth client Android sendiri di Google Cloud project
 * emai-517904: package com.you.ai, SHA-1 cert EC muse-multi
 * 05:25:86:37:98:15:BD:BE:85:4D:E0:CE:3A:48:98:C7:A9:6C:06:F4,
 * Custom URI scheme aktif. Client ID hasilnya tempel di CLIENT_ID.
 */
object DriveOAuthConfig {
    const val CLIENT_ID = "756923385864-91qvapnaoukogm11bl1ij0uhfkr2t5te.apps.googleusercontent.com"
    const val REDIRECT = "com.you.ai:/oauth2redirect"
    const val SCOPE = "https://www.googleapis.com/auth/drive.file openid email"
    val configured get() = CLIENT_ID.isNotBlank()
}

object DriveOAuth {
    private const val PREFS = "youai_drive_oauth"
    private const val FOLDER = "YouAi"
    private const val FILE = "youai-backup.zip"
    private const val FILE_OLD = "youai-backup.json"

    private fun b64url(b: ByteArray): String =
        Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Buka pemilih akun Google. action: "backup" atau "restore". */
    fun start(ctx: Context, action: String) {
        val v = ByteArray(32).also { SecureRandom().nextBytes(it) }
            .let { b64url(it) }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("verifier", v).putString("action", action).apply()
        val challenge = b64url(
            MessageDigest.getInstance("SHA-256")
                .digest(v.toByteArray(Charsets.US_ASCII))
        )
        val url = "https://accounts.google.com/o/oauth2/v2/auth" +
            "?client_id=${enc(DriveOAuthConfig.CLIENT_ID)}" +
            "&redirect_uri=${enc(DriveOAuthConfig.REDIRECT)}" +
            "&response_type=code" +
            "&scope=${enc(DriveOAuthConfig.SCOPE)}" +
            "&code_challenge=$challenge&code_challenge_method=S256" +
            "&access_type=offline&prompt=select_account%20consent"
        // Chrome Custom Tab dulu (balik ke app mulus sesudah izin),
        // fallback browser luar bila Custom Tab tak tersedia.
        runCatching {
            androidx.browser.customtabs.CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(ctx, Uri.parse(url))
        }.onFailure {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun postForm(params: Map<String, String>): JSONObject {
        val conn = URL("https://oauth2.googleapis.com/token")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000; conn.readTimeout = 30000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        val body = params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val json = JSONObject(stream.bufferedReader().readText())
        if (json.has("error")) throw Exception(
            "OAuth: ${json.optString("error")} ${json.optString("error_description")}".trim()
        )
        return json
    }

    /** Tukar code redirect jadi token; simpan refresh+email akun pilihan Bos. IO thread. */
    fun exchange(ctx: Context, code: String): String {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = postForm(
            mapOf(
                "client_id" to DriveOAuthConfig.CLIENT_ID,
                "code" to code,
                "code_verifier" to (prefs.getString("verifier", "") ?: ""),
                "grant_type" to "authorization_code",
                "redirect_uri" to DriveOAuthConfig.REDIRECT,
            )
        )
        val email = runCatching {
            val payload = json.optString("id_token").split(".")[1]
            JSONObject(
                String(Base64.decode(payload,
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
            ).optString("email")
        }.getOrDefault("")
        val refresh = json.optString("refresh_token")
        if (refresh.isBlank()) throw Exception(
            "Google tidak memberi refresh token. Cabut akses You Ai di myaccount.google.com/permissions lalu coba lagi."
        )
        prefs.edit().putString("refresh", refresh).putString("email", email)
            .remove("verifier").apply()
        return email
    }

    fun pendingAction(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("action", "backup") ?: "backup"

    private fun accessToken(ctx: Context): String {
        val refresh = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("refresh", "") ?: ""
        if (refresh.isBlank()) throw Exception("Belum login Google Drive")
        val json = postForm(
            mapOf(
                "client_id" to DriveOAuthConfig.CLIENT_ID,
                "refresh_token" to refresh,
                "grant_type" to "refresh_token",
            )
        )
        return json.optString("access_token")
            .ifBlank { throw Exception("OAuth: access token kosong") }
    }

    fun savedEmail(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("email", "") ?: ""

    // ---- Drive API (scope drive.file) ----

    private fun api(
        token: String, method: String, url: String,
        body: ByteArray? = null, contentType: String? = null,
    ): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000; conn.readTimeout = 60000
        conn.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            conn.doOutput = true
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
            conn.outputStream.use { it.write(body) }
        }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText() ?: ""
        if (conn.responseCode !in 200..299)
            throw Exception("Drive HTTP ${conn.responseCode}")
        return text
    }

    private fun apiBytes(token: String, url: String): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 15000; conn.readTimeout = 60000
        conn.setRequestProperty("Authorization", "Bearer $token")
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val bytes = stream?.readBytes() ?: ByteArray(0)
        if (conn.responseCode !in 200..299)
            throw Exception("Drive HTTP ${conn.responseCode}")
        return bytes
    }

    private fun findFile(token: String, query: String): String? {
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=${enc(query)}&fields=files(id,name)&pageSize=5"
        val files = JSONObject(api(token, "GET", url)).optJSONArray("files")
        return if (files != null && files.length() > 0)
            files.getJSONObject(0).optString("id") else null
    }

    private fun folderId(token: String): String {
        findFile(
            token,
            "name='$FOLDER' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        )?.let { return it }
        val meta = JSONObject().put("name", FOLDER)
            .put("mimeType", "application/vnd.google-apps.folder").toString()
        return JSONObject(
            api(token, "POST", "https://www.googleapis.com/drive/v3/files",
                meta.toByteArray(), "application/json")
        ).getString("id")
    }

    /** Upload backup zip ke folder YouAi akun pilihan Bos. IO thread. */
    fun upload(ctx: Context, bytes: ByteArray): String {
        val token = accessToken(ctx)
        val folder = folderId(token)
        val existing = findFile(
            token, "name='$FILE' and '$folder' in parents and trashed=false"
        )
        if (existing != null) {
            api(token, "PATCH",
                "https://www.googleapis.com/upload/drive/v3/files/$existing?uploadType=media",
                bytes, "application/zip")
        } else {
            val boundary = "youai-backup-boundary"
            val meta = JSONObject().put("name", FILE)
                .put("parents", JSONArray().put(folder)).toString()
            val head = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" +
                meta + "\r\n--$boundary\r\nContent-Type: application/zip\r\n\r\n")
                .toByteArray(Charsets.UTF_8)
            val tail = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            api(token, "POST",
                "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart",
                head + bytes + tail, "multipart/related; boundary=$boundary")
        }
        return savedEmail(ctx)
    }

    /** Download backup (zip baru, fallback JSON lama). IO thread. */
    fun download(ctx: Context): ByteArray {
        val token = accessToken(ctx)
        val folder = folderId(token)
        val id = findFile(
            token, "name='$FILE' and '$folder' in parents and trashed=false"
        ) ?: findFile(
            token, "name='$FILE_OLD' and '$folder' in parents and trashed=false"
        ) ?: throw Exception("File backup belum ada di Drive akun ini")
        return apiBytes(token,
            "https://www.googleapis.com/drive/v3/files/$id?alt=media")
    }
}
