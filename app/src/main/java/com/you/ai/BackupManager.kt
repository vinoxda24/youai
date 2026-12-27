package com.you.ai

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

// v0.4.27 (Bos): semua file publik YouAi rapi di satu folder
// Download/YouAi — APK hasil unduh + backup. Diterbitkan lewat
// MediaStore (API 29+, tanpa izin storage). Uri file yang pernah
// diterbitkan disimpan, jadi update berikutnya menimpa file yang
// sama, bukan bikin duplikat "(1)", "(2)" tiap kali. File lama
// milik Bos tidak dihapus/diutak-atik.
object PublicDownloads {
    private const val PREFS = "youai_public_downloads"
    private const val REL = "Download/YouAi"

    private fun rowSize(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.MediaStore.Downloads.SIZE),
            null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    }.getOrNull()

    private fun writeTo(context: Context, uri: Uri, file: java.io.File): Boolean =
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: return false
            true
        }.getOrDefault(false)

    fun exists(context: Context, name: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 29) {
            @Suppress("DEPRECATION")
            val dir = android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS,
            )
            return java.io.File(java.io.File(dir, "YouAi"), name).length() > 0
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(name, null)?.let { stored ->
            if ((rowSize(context, Uri.parse(stored)) ?: 0L) > 0L) return true
        }
        return runCatching {
            context.contentResolver.query(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(android.provider.MediaStore.Downloads._ID),
                "${android.provider.MediaStore.Downloads.DISPLAY_NAME}=? AND " +
                    "${android.provider.MediaStore.Downloads.RELATIVE_PATH}=?",
                arrayOf(name, "$REL/"), null,
            )?.use { it.moveToFirst() } ?: false
        }.getOrDefault(false)
    }

    fun publish(
        context: Context,
        file: java.io.File,
        name: String,
        mime: String,
        overwrite: Boolean,
    ): Boolean {
        if (file.length() <= 0) return false
        return runCatching {
            if (android.os.Build.VERSION.SDK_INT < 29) {
                @Suppress("DEPRECATION")
                val dir = java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_DOWNLOADS,
                    ),
                    "YouAi",
                ).apply { mkdirs() }
                val dest = java.io.File(dir, name)
                if (overwrite || dest.length() != file.length()) {
                    file.copyTo(dest, overwrite = true)
                }
                return@runCatching dest.length() == file.length()
            }
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val downloads = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
            // Kandidat file yang sama: uri tersimpan + baris MediaStore
            // bernama persis di Download/YouAi.
            val candidates = mutableListOf<Uri>()
            prefs.getString(name, null)?.let { candidates += Uri.parse(it) }
            runCatching {
                context.contentResolver.query(
                    downloads,
                    arrayOf(android.provider.MediaStore.Downloads._ID),
                    "${android.provider.MediaStore.Downloads.DISPLAY_NAME}=? AND " +
                        "${android.provider.MediaStore.Downloads.RELATIVE_PATH}=?",
                    arrayOf(name, "$REL/"), null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val uri = Uri.withAppendedPath(downloads, c.getLong(0).toString())
                        if (uri !in candidates) candidates += uri
                    }
                }
            }
            for (uri in candidates) {
                val size = rowSize(context, uri) ?: continue
                if (!overwrite && size == file.length()) {
                    prefs.edit().putString(name, uri.toString()).apply()
                    return@runCatching true
                }
                // File lama yang bukan milik app bisa gagal ditimpa;
                // coba kandidat berikutnya, terakhir insert baru.
                if (overwrite && writeTo(context, uri, file)) {
                    prefs.edit().putString(name, uri.toString()).apply()
                    return@runCatching true
                }
            }
            val uri = context.contentResolver.insert(
                downloads,
                android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, REL)
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                },
            ) ?: return@runCatching false
            try {
                if (!writeTo(context, uri, file)) error("stream Download/YouAi null")
                context.contentResolver.update(
                    uri,
                    android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                    },
                    null, null,
                )
            } catch (t: Throwable) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                throw t
            }
            prefs.edit().putString(name, uri.toString()).apply()
            true
        }.getOrDefault(false)
    }
}

object BackupManager {
    private val PREF_FILES = listOf(
        "muse_multi_accounts",
        "muse_multi_groups",
        "muse_multi_settings",
        "muse_floating_bar_prefs",
        "muse_multi_team",
        "nfd_agents",
        "nfd_prefs",
        // v0.4.5: prefs Elixir sendiri — dulu tidak ikut backup,
        // jadi restore kehilangan server/tampilan/gelar/reaksi.
        "elixir_server",
        "elixir_auto_approve",
        "elixir_tampilan",
        "elixir_drawer",
        "elixir_titles",
        "elixir_reactions",
        "elixir_drafts",
        "elixir_group_read",
        "elixir_hidden_tasks",
        "elixir_scroll",
        "muse_multi_profile_photos",
        "elixir_member_aliases",
        "muse_multi_usage",
        // v0.4.59: profil karyawan per anggota ikut backup.
        "youai_employee_profiles"
    )

    // v0.4.59 (Bos): backup ramping = ZIP beneran, bukan JSON
    // base64. Isi: backup.json (prefs+cookie, ringkas tanpa
    // indent), wallpaper.jpg mentah, webview/<path> file sesi
    // mentah — semua DEFLATED. Data sama persis, cuma kompres:
    // base64 (+33%) dan indent hilang, teks riwayat chat ikut
    // terkompresi. Restore JSON lama tetap jalan (importFrom).
    private fun prefsJson(context: Context): JSONObject {
        val root = JSONObject()
        root.put("app", "muse-multi")
        root.put("backupVersion", 2)
        val prefsJson = JSONObject()
        PREF_FILES.forEach { name ->
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val entries = JSONObject()
            prefs.all.forEach { (key, value) ->
                val entry = JSONObject()
                when (value) {
                    is String -> { entry.put("type", "string"); entry.put("value", value) }
                    is Boolean -> { entry.put("type", "boolean"); entry.put("value", value) }
                    is Int -> { entry.put("type", "int"); entry.put("value", value) }
                    is Long -> { entry.put("type", "long"); entry.put("value", value) }
                    is Float -> { entry.put("type", "float"); entry.put("value", value.toDouble()) }
                    is Set<*> -> {
                        entry.put("type", "stringSet")
                        entry.put("value", JSONArray(value.map { it.toString() }))
                    }
                    else -> return@forEach
                }
                entries.put(key, entry)
            }
            prefsJson.put(name, entries)
        }
        root.put("prefs", prefsJson)
        runCatching {
            val cm = android.webkit.CookieManager.getInstance()
            val cookies = JSONObject()
            listOf("https://muse.ai", "https://www.muse.ai").forEach { url ->
                cm.getCookie(url)?.takeIf { it.isNotBlank() }?.let { cookies.put(url, it) }
            }
            if (cookies.length() > 0) root.put("webCookies", cookies)
        }
        return root
    }

    fun exportTo(context: Context, uri: Uri): Boolean = runCatching {
        val out = context.contentResolver.openOutputStream(uri, "wt")
            ?: return false
        java.util.zip.ZipOutputStream(out).use { zip ->
            zip.setLevel(9)
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            add("backup.json", prefsJson(context).toString().toByteArray(Charsets.UTF_8))
            val wallpaper = java.io.File(context.filesDir, "elixir_wallpaper.jpg")
            if (wallpaper.exists()) add("wallpaper.jpg", wallpaper.readBytes())
            runCatching { android.webkit.CookieManager.getInstance().flush() }
            context.dataDir.listFiles()?.filter {
                it.isDirectory && it.name.startsWith("app_webview")
            }?.forEach { dir ->
                dir.walkTopDown().filter { f ->
                    f.isFile && !f.path.contains("Cache") && !f.name.endsWith("-journal")
                }.forEach { f ->
                    val rel = f.relativeTo(context.dataDir).path
                    zip.putNextEntry(java.util.zip.ZipEntry("webview/" + rel))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        true
    }.getOrDefault(false)

    // v0.4.27 (Bos): backup file langsung ke Download/YouAi saja,
    // tanpa pemilih lokasi. Nama tetap, ditimpa tiap backup baru,
    // tidak bikin duplikat.
    fun exportToDownloads(context: Context, name: String = "youai-backup.zip"): Boolean {
        val tmp = java.io.File(context.filesDir, name)
        if (!exportTo(context, Uri.fromFile(tmp))) return false
        return PublicDownloads.publish(context, tmp, name, "application/zip", overwrite = true)
    }

    // v0.1.91 (Bos): backup offline otomatis mingguan ke
    // Download/YouAi. v0.4.27: nama baru youai-backup-otomatis.json
    // (file lama youai-backup-auto.json + duplikatnya di HP Bos
    // tidak bisa ditimpa app dan bikin backup baru tidak masuk),
    // file hilang = langsung dibuat lagi walau belum seminggu, dan
    // timestamp hanya maju kalau file benar-benar terbit.
    fun autoBackupIfDue(context: Context): Boolean {
        val prefs = context.getSharedPreferences("youai_backup", Context.MODE_PRIVATE)
        val last = prefs.getLong("last_auto_ms", 0L)
        val name = "youai-backup-otomatis.zip"
        val due = last == 0L ||
            System.currentTimeMillis() - last >= 7L * 24 * 3600_000L ||
            !PublicDownloads.exists(context, name)
        if (!due) return false
        val ok = exportToDownloads(context, name)
        if (ok) prefs.edit().putLong("last_auto_ms", System.currentTimeMillis()).apply()
        return ok
    }

    /** Backup sebagai bytes zip (buat upload Drive). */
    fun exportBytes(context: Context): ByteArray? = runCatching {
        val tmp = java.io.File(context.cacheDir, "youai-backup-drive.zip")
        if (!exportTo(context, Uri.fromFile(tmp))) return null
        tmp.readBytes()
    }.getOrNull()

    /** Restore dari bytes (zip baru atau JSON lama dari Drive). */
    fun importBytes(context: Context, bytes: ByteArray): Boolean = runCatching {
        val tmp = java.io.File(context.cacheDir, "youai-restore-drive.bin")
        tmp.writeBytes(bytes)
        importFrom(context, Uri.fromFile(tmp))
    }.getOrDefault(false)

    fun importFrom(context: Context, uri: Uri): Boolean = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use {
            it.readBytes()
        } ?: return false
        // v0.4.59: zip baru dibongkar dulu; JSON lama langsung jalan.
        var zipWallpaper: ByteArray? = null
        val zipWebView = mutableListOf<Pair<String, ByteArray>>()
        val text: String
        if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() &&
            bytes[1] == 'K'.code.toByte()
        ) {
            var jsonText: String? = null
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val data = zip.readBytes()
                        when {
                            entry.name == "backup.json" ->
                                jsonText = data.toString(Charsets.UTF_8)
                            entry.name == "wallpaper.jpg" -> zipWallpaper = data
                            entry.name.startsWith("webview/") ->
                                zipWebView += entry.name.removePrefix("webview/") to data
                        }
                    }
                    entry = zip.nextEntry
                }
            }
            text = jsonText ?: return false
        } else {
            text = bytes.toString(Charsets.UTF_8)
        }
        val root = JSONObject(text)
        if (root.optString("app") != "muse-multi") return false
        val prefsJson = root.optJSONObject("prefs") ?: return false
        PREF_FILES.forEach { name ->
            if (!prefsJson.has(name)) return@forEach
            val entries = prefsJson.optJSONObject(name) ?: return@forEach
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            editor.clear()
            entries.keys().forEach { key ->
                val entry = entries.optJSONObject(key) ?: return@forEach
                when (entry.optString("type")) {
                    "string" -> editor.putString(key, entry.optString("value"))
                    "boolean" -> editor.putBoolean(key, entry.optBoolean("value"))
                    "int" -> editor.putInt(key, entry.optInt("value"))
                    "long" -> editor.putLong(key, entry.optLong("value"))
                    "float" -> editor.putFloat(key, entry.optDouble("value").toFloat())
                    "stringSet" -> {
                        val arr = entry.optJSONArray("value") ?: JSONArray()
                        val set = mutableSetOf<String>()
                        for (i in 0 until arr.length()) set.add(arr.optString(i))
                        editor.putStringSet(key, set)
                    }
                }
            }
            // v0.4.5: commit() sinkron. Dulu apply() (async) lalu
            // proses langsung exit(0) untuk restart — prefs hasil
            // restore hilang sebelum sempat tertulis ke disk.
            if (!editor.commit()) return false
        }
        // v0.3.6 (Bos): wallpaper dari backup dipulihkan +
        // langsung dimuat ulang tanpa restart app.
        // v0.3.49 (Bos): cookie sesi dipulihkan.
        runCatching {
            val cookies = root.optJSONObject("webCookies")
            if (cookies != null) {
                val cm = android.webkit.CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cookies.keys().forEach { url ->
                    cookies.optString(url).split(";").forEach { part ->
                        val c = part.trim()
                        if (c.isNotEmpty()) cm.setCookie(url, c)
                    }
                }
                cm.flush()
            }
        }
        // v0.3.50 (Bos): file sesi WebView dipulihkan.
        runCatching {
            val zipB64 = root.optString("webSessionZipBase64", "")
            if (zipB64.isNotBlank()) {
                val bytes = android.util.Base64.decode(zipB64, android.util.Base64.DEFAULT)
                java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.isDirectory) { entry = zip.nextEntry; continue }
                        val target = java.io.File(context.dataDir, entry.name)
                        if (target.canonicalPath.startsWith(context.dataDir.canonicalPath)) {
                            target.parentFile?.mkdirs()
                            target.writeBytes(zip.readBytes())
                        }
                        entry = zip.nextEntry
                    }
                }
            }
        }
        // File mentah dari zip baru (kalau backup-nya format zip).
        zipWebView.forEach { (rel, data) ->
            runCatching {
                val target = java.io.File(context.dataDir, rel)
                if (target.canonicalPath.startsWith(context.dataDir.canonicalPath)) {
                    target.parentFile?.mkdirs()
                    target.writeBytes(data)
                }
            }
        }
        if (zipWallpaper != null) {
            runCatching {
                java.io.File(context.filesDir, "elixir_wallpaper.jpg")
                    .writeBytes(zipWallpaper!!)
                com.you.ai.ui.CustomWallpaper.reload(context)
            }
        }
        val wallpaperB64 = root.optString("wallpaperJpegBase64", "")
        if (wallpaperB64.isNotBlank()) {
            runCatching {
                java.io.File(context.filesDir, "elixir_wallpaper.jpg")
                    .writeBytes(android.util.Base64.decode(wallpaperB64, android.util.Base64.DEFAULT))
                com.you.ai.ui.CustomWallpaper.reload(context)
            }
        }
        true
    }.getOrDefault(false)
}
