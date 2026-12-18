package com.you.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * v0.1.34 (Bos): penanda pesan yang benar-benar dikirim dari app
 * YouAi di HP ini. Sebelumnya semua baris dengan sender ==
 * memberName dilewati sebagai "pesan sendiri" — padahal nama yang
 * sama juga dipakai NFD/rt.py dan perangkat lain, jadi pesan grup
 * asli tidak pernah jadi notifikasi/bubble. Sekarang yang dilewati
 * hanya baris yang cocok dengan catatan kirim lokal ini (id baris
 * dari respons POST, atau hash teks yang dicatat sebelum POST
 * buat jaga-jaga echo WebSocket datang lebih dulu).
 */
object OwnMessageStore {
    private const val PREFS = "youai_own_messages"
    private const val KEY_ENTRIES = "entries"
    private const val TTL_MS = 15 * 60 * 1000L
    private const val MAX_ENTRIES = 100

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.trim().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun load(context: Context): JSONArray {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null) ?: return JSONArray()
        return runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
    }

    private fun save(context: Context, entries: JSONArray) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ENTRIES, entries.toString()).apply()
    }

    private fun prune(entries: JSONArray): JSONArray {
        val now = System.currentTimeMillis()
        val kept = JSONArray()
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            if (now - entry.optLong("time") <= TTL_MS) kept.put(entry)
        }
        while (kept.length() > MAX_ENTRIES) kept.remove(0)
        return kept
    }

    /** Catat sebelum POST: echo bisa datang sebelum respons POST. */
    fun recordPending(context: Context, backend: String, room: String, text: String) {
        runCatching {
            val entries = prune(load(context))
            entries.put(
                JSONObject()
                    .put("backend", backend)
                    .put("room", room)
                    .put("hash", hash(text))
                    .put("time", System.currentTimeMillis())
            )
            save(context, prune(entries))
        }
    }

    /** Catat id baris sesudah POST berhasil. */
    fun recordRowId(context: Context, backend: String, room: String, rowId: Long) {
        if (rowId <= 0L) return
        runCatching {
            val entries = prune(load(context))
            entries.put(
                JSONObject()
                    .put("backend", backend)
                    .put("room", room)
                    .put("rowId", rowId)
                    .put("time", System.currentTimeMillis())
            )
            save(context, prune(entries))
        }
    }

    /**
     * True bila baris ini kiriman app ini sendiri. Catatan yang
     * cocok dikonsumsi (dihapus) supaya teks sama berikutnya dari
     * orang lain tidak ikut tertelan.
     */
    fun consumeOwn(context: Context, backend: String, row: RealtimeRow): Boolean {
        return runCatching {
            val entries = prune(load(context))
            var matched = false
            val kept = JSONArray()
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val samePlace = entry.optString("backend") == backend &&
                    entry.optString("room") == row.room
                val sameRow = samePlace && entry.optLong("rowId", -1L) == row.id
                val sameText = samePlace && !matched &&
                    entry.optString("hash").isNotEmpty() &&
                    entry.optString("hash") == hash(row.text)
                if (sameRow || sameText) {
                    matched = true
                } else {
                    kept.put(entry)
                }
            }
            if (matched) {
                // v0.3.76: tombstone id baris yang sudah
                // dikonsumsi. Wake FCM mengambil baris terakhir
                // lagi untuk memaksa bubble; tanpa ini echo
                // kiriman Bos sendiri bisa jadi bubble sesudah
                // catatan pending/rowId terhapus.
                kept.put(
                    JSONObject()
                        .put("backend", backend)
                        .put("room", row.room)
                        .put("rowId", row.id)
                        .put("consumed", true)
                        .put("time", System.currentTimeMillis())
                )
            }
            save(context, prune(kept))
            matched
        }.getOrDefault(false)
    }

    /** Cek tanpa mengonsumsi: baris ini kiriman app ini? */
    fun isOwnRow(context: Context, backend: String, row: RealtimeRow): Boolean {
        return runCatching {
            val entries = prune(load(context))
            (0 until entries.length()).any { i ->
                val entry = entries.optJSONObject(i) ?: return@any false
                val samePlace = entry.optString("backend") == backend &&
                    entry.optString("room") == row.room
                samePlace && (
                    entry.optLong("rowId", -1L) == row.id ||
                        entry.optString("hash") == hash(row.text)
                    )
            }
        }.getOrDefault(false)
    }
}
