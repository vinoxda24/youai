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

    // v0.4.61 (Bos: restore zip mengaku selesai tapi akun/grup/
    // chat kosong): hasil restore membawa hitungan akun+grup
    // supaya toast jujur, dan backup berisi 0 akun + 0 grup
    // ditolak SEBELUM prefs sekarang dihapus.
    data class RestoreResult(
        val ok: Boolean,
        val accounts: Int,
        val groups: Int,
        val message: String,
    )

    private fun countJsonArray(raw: String?): Int = runCatching {
        if (raw.isNullOrBlank()) 0 else JSONArray(raw).length()
    }.getOrDefault(0)

    /** Hitung akun/grup di dalam prefs backup (sebelum diterapkan). */
    private fun backupCounts(prefsJson: JSONObject): Pair<Int, Int> {
        fun value(prefsName: String, key: String): String? =
            prefsJson.optJSONObject(prefsName)
                ?.optJSONObject(key)
                ?.optString("value")
        return countJsonArray(value("muse_multi_accounts", "accounts_json")) to
            countJsonArray(value("muse_multi_groups", "groups_json"))
    }

    /** Hitung akun/grup yang benar-benar ada di prefs sekarang. */
    private fun currentCounts(context: Context): Pair<Int, Int> {
        val accounts = context.getSharedPreferences(
            "muse_multi_accounts", Context.MODE_PRIVATE)
            .getString("accounts_json", null)
        val groups = context.getSharedPreferences(
            "muse_multi_groups", Context.MODE_PRIVATE)
            .getString("groups_json", null)
        return countJsonArray(accounts) to countJsonArray(groups)
    }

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
        val root = prefsJson(context)
        val (accountCount, groupCount) =
            backupCounts(root.optJSONObject("prefs") ?: JSONObject())
        // v0.4.61: backup 0 akun + 0 grup tidak diterbitkan —
        // dulu zip kosong bisa menimpa backup bagus, lalu restore
        // mengaku selesai padahal tidak ada data yang kembali.
        if (accountCount == 0 && groupCount == 0) return false
        val out = context.contentResolver.openOutputStream(uri, "wt")
            ?: return false
        java.util.zip.ZipOutputStream(out).use { zip ->
            zip.setLevel(9)
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            add("backup.json", root.toString().toByteArray(Charsets.UTF_8))
            val wallpaper = java.io.File(context.filesDir, "elixir_wallpaper.jpg")
            if (wallpaper.exists()) add("wallpaper.jpg", wallpaper.readBytes())
            // v0.4.60 (Bos: PP hilang sesudah restore): file foto
            // profil ikut backup zip — dulu cuma URI file:// di
            // prefs yang ikut, file-nya tertinggal dan sesudah
            // uninstall semua PP jadi inisial. Kumpulkan semua
            // file:// di bawah filesDir yang dirujuk prefs
            // (photos_json anggota/grup + avatarUri akun Bos).
            val photoFiles = linkedSetOf<java.io.File>()
            val fileUriRegex = Regex("file://[^\"\\s]+")
            PREF_FILES.forEach { name ->
                context.getSharedPreferences(name, Context.MODE_PRIVATE)
                    .all.values.filterIsInstance<String>().forEach { value ->
                        fileUriRegex.findAll(value).forEach { match ->
                            val path = runCatching {
                                Uri.parse(match.value).path
                            }.getOrNull()
                            if (path != null) {
                                val f = java.io.File(path)
                                if (f.isFile && f.length() > 0L &&
                                    f.canonicalPath.startsWith(
                                        context.filesDir.canonicalPath
                                    )
                                ) photoFiles += f
                            }
                        }
                    }
            }
            // Jaring pengaman: folder PP yang dikenal ikut semua.
            listOf("avatars", "group_photos").forEach { dirName ->
                java.io.File(context.filesDir, dirName).listFiles()
                    ?.filter { it.isFile && it.length() > 0L }
                    ?.forEach { photoFiles += it }
            }
            val usedNames = mutableSetOf<String>()
            photoFiles.forEach { f ->
                if (usedNames.add(f.name)) {
                    add("profile-photos/" + f.name, f.readBytes())
                }
            }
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
        val (accountCount, groupCount) = currentCounts(context)
        if (accountCount <= 1 && groupCount == 0) return false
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
    fun importBytes(context: Context, bytes: ByteArray): RestoreResult =
        runCatching {
            val tmp = java.io.File(context.cacheDir, "youai-restore-drive.bin")
            tmp.writeBytes(bytes)
            importFrom(context, Uri.fromFile(tmp))
        }.getOrDefault(
            RestoreResult(false, 0, 0, "Restore gagal dibaca")
        )

    fun importFrom(context: Context, uri: Uri): RestoreResult = runCatching {
        fun openStream() = context.contentResolver.openInputStream(uri)
        // v0.4.61: streaming dua pass. Dulu seluruh zip (59 MB di
        // HP Bos) + semua entry WebView dimuat ke memori sekaligus
        // sebelum prefs diterapkan. Pass 1 hanya mengambil
        // backup.json; pass 2 mengekstrak file sesi/PP/wallpaper
        // langsung ke disk. JSON lama tetap jalan.
        val first = openStream() ?: return RestoreResult(
            false, 0, 0, "Restore gagal: file tidak bisa dibuka")
        val buffered = java.io.BufferedInputStream(first)
        buffered.mark(4)
        val magic = ByteArray(2)
        val magicRead = buffered.read(magic)
        buffered.reset()
        val isZip = magicRead == 2 &&
            magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte()
        val text: String
        if (isZip) {
            var jsonText: String? = null
            java.util.zip.ZipInputStream(buffered).use { zip ->
                var entry = zip.nextEntry
                while (entry != null && jsonText == null) {
                    if (!entry.isDirectory && entry.name == "backup.json") {
                        jsonText = zip.readBytes().toString(Charsets.UTF_8)
                    }
                    entry = zip.nextEntry
                }
            }
            text = jsonText ?: return RestoreResult(
                false, 0, 0, "Restore gagal: backup.json tidak ada di zip")
        } else {
            text = buffered.use { it.readBytes().toString(Charsets.UTF_8) }
        }
        val root = JSONObject(text)
        if (root.optString("app") != "muse-multi") return RestoreResult(
            false, 0, 0, "Restore gagal: bukan file backup You Ai")
        val prefsJson = root.optJSONObject("prefs") ?: return RestoreResult(
            false, 0, 0, "Restore gagal: backup tidak berisi data")
        val (backupAccounts, backupGroups) = backupCounts(prefsJson)
        // v0.4.61: backup kosong ditolak sebelum menghapus data
        // sekarang — jangan mengaku selesai kalau tidak ada
        // akun/grup yang bisa kembali.
        if (backupAccounts == 0 && backupGroups == 0) return RestoreResult(
            false, 0, 0,
            "Restore dibatalkan: backup berisi 0 akun dan 0 grup, " +
                "data sekarang tidak diubah")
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
            // commit() sinkron: proses direstart sesudah restore,
            // apply() async bisa hilang sebelum tertulis ke disk.
            if (!editor.commit()) return RestoreResult(
                false, backupAccounts, backupGroups,
                "Restore gagal menulis data $name")
        }
        // Verifikasi: hitung ulang dari prefs yang baru ditulis.
        val (restoredAccounts, restoredGroups) = currentCounts(context)
        if (restoredAccounts == 0 && restoredGroups == 0) return RestoreResult(
            false, backupAccounts, backupGroups,
            "Restore gagal: data backup tidak terbaca sesudah ditulis")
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
        // File sesi WebView format lama (base64 di JSON).
        runCatching {
            val zipB64 = root.optString("webSessionZipBase64", "")
            if (zipB64.isNotBlank()) {
                val sessionBytes = android.util.Base64.decode(
                    zipB64, android.util.Base64.DEFAULT)
                java.util.zip.ZipInputStream(
                    java.io.ByteArrayInputStream(sessionBytes)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val target = java.io.File(context.dataDir, entry.name)
                            if (target.canonicalPath.startsWith(
                                    context.dataDir.canonicalPath)) {
                                target.parentFile?.mkdirs()
                                target.outputStream().use { zip.copyTo(it) }
                            }
                        }
                        entry = zip.nextEntry
                    }
                }
            }
        }
        // Pass 2 zip: ekstrak file mentah langsung ke disk.
        val profilePhotoRemap = mutableMapOf<String, String>()
        if (isZip) {
            openStream()?.let { raw ->
                java.util.zip.ZipInputStream(
                    java.io.BufferedInputStream(raw)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            when {
                                entry.name == "wallpaper.jpg" -> runCatching {
                                    java.io.File(
                                        context.filesDir, "elixir_wallpaper.jpg")
                                        .outputStream().use { zip.copyTo(it) }
                                    com.you.ai.ui.CustomWallpaper.reload(context)
                                }
                                entry.name.startsWith("webview/") -> runCatching {
                                    val rel = entry.name.removePrefix("webview/")
                                    val target = java.io.File(context.dataDir, rel)
                                    if (target.canonicalPath.startsWith(
                                            context.dataDir.canonicalPath)) {
                                        target.parentFile?.mkdirs()
                                        target.outputStream().use { zip.copyTo(it) }
                                    }
                                }
                                entry.name.startsWith("profile-photos/") ->
                                    runCatching {
                                        val safeName = java.io.File(
                                            entry.name.removePrefix(
                                                "profile-photos/")).name
                                        if (safeName.isNotBlank()) {
                                            val dirName =
                                                if (safeName.startsWith("group_"))
                                                    "group_photos" else "avatars"
                                            val dir = java.io.File(
                                                context.filesDir, dirName)
                                                .apply { mkdirs() }
                                            val target =
                                                java.io.File(dir, safeName)
                                            target.outputStream()
                                                .use { zip.copyTo(it) }
                                            profilePhotoRemap[safeName] =
                                                Uri.fromFile(target).toString()
                                        }
                                    }
                            }
                        }
                        entry = zip.nextEntry
                    }
                }
            }
        }
        // PP dari zip: remap URI file:// lama ke path baru.
        runCatching {
            if (profilePhotoRemap.isNotEmpty()) {
                val fileUriRegex = Regex("file://[^\"\\s]+")
                PREF_FILES.forEach { name ->
                    val prefs = context.getSharedPreferences(
                        name, Context.MODE_PRIVATE)
                    val editor = prefs.edit()
                    var changed = false
                    prefs.all.forEach { (key, value) ->
                        if (value is String && value.contains("file://")) {
                            val replaced = fileUriRegex.replace(value) { m ->
                                val base = runCatching {
                                    java.io.File(
                                        Uri.parse(m.value).path ?: ""
                                    ).name
                                }.getOrDefault("")
                                profilePhotoRemap[base] ?: m.value
                            }
                            if (replaced != value) {
                                editor.putString(key, replaced)
                                changed = true
                            }
                        }
                    }
                    if (changed) editor.commit()
                }
            }
            // PP yang file-nya tetap tidak ada (restore JSON lama):
            // bersihkan dedup marker supaya rescan mengunduh ulang
            // [foto-profil:] anggota.
            val photosPrefs = context.getSharedPreferences(
                "muse_multi_profile_photos", Context.MODE_PRIVATE)
            val photosRaw = photosPrefs.getString("photos_json", null)
            val anyMissing = photosRaw != null && runCatching {
                val obj = JSONObject(photosRaw)
                obj.keys().asSequence().any { key ->
                    val uri = obj.optString(key)
                    uri.startsWith("file://") && runCatching {
                        val path = Uri.parse(uri).path
                        path == null || !java.io.File(path).exists()
                    }.getOrDefault(true)
                }
            }.getOrDefault(false)
            if (anyMissing) {
                photosPrefs.edit()
                    .remove("applied_marker_url_json")
                    .remove("failed_marker_url_json")
                    .remove("applied_marker_ids_json")
                    .commit()
            }
        }
        val wallpaperB64 = root.optString("wallpaperJpegBase64", "")
        if (wallpaperB64.isNotBlank()) {
            runCatching {
                java.io.File(context.filesDir, "elixir_wallpaper.jpg")
                    .writeBytes(android.util.Base64.decode(
                        wallpaperB64, android.util.Base64.DEFAULT))
                com.you.ai.ui.CustomWallpaper.reload(context)
            }
        }
        RestoreResult(
            true, restoredAccounts, restoredGroups,
            "Restore selesai: $restoredAccounts akun, " +
                "$restoredGroups grup — memuat ulang data…")
    }.getOrDefault(
        RestoreResult(false, 0, 0, "Restore gagal: file rusak/tidak terbaca")
    )
}
