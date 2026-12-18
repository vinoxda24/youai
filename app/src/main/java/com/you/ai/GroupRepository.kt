package com.you.ai

import android.content.Context
import com.you.ai.ui.LocalGroup
import com.you.ai.ui.LocalGroupMessage
import com.you.ai.ui.MessageAttachment
import com.you.ai.ui.effectiveAttachments
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class GroupRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadGroups(): List<LocalGroup> {
        val raw = prefs.getString(KEY_GROUPS, null) ?: return emptyList()
        val groups = runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val membersArray = obj.optJSONArray("memberIds") ?: JSONArray()
                    val members = buildList(membersArray.length()) {
                        for (j in 0 until membersArray.length()) {
                            add(membersArray.getString(j))
                        }
                    }
                    add(
                        LocalGroup(
                            id = obj.getString("id"),
                            name = obj.optString("name", "Grup"),
                            memberIds = members,
                            createdAtEpochMs = obj.optLong("createdAtEpochMs", 0L),
                            relayEnabled = obj.optBoolean("relayEnabled", false),
                            relayRounds = obj.optInt("relayRounds", 1).coerceIn(1, 100),
                            qaMode = obj.optBoolean("qaMode", false),
                            autoMaxTurns = obj.optInt("autoMaxTurns", 50).coerceIn(1, 100),
                            autoDelaySec = obj.optInt("autoDelaySec", 15).coerceIn(0, 120),
                            pinned = obj.optBoolean("pinned", false),
                            transportMode = normalizeTransport(
                                obj.optString("transportMode", "cloudflare"),
                                obj.optString("privateAccountId")
                            ),
                            privateAccountId = obj.optString("privateAccountId").takeIf { it.isNotEmpty() }
                        )
                    )
                }
            }.sortedWith(
                compareByDescending<LocalGroup> { it.pinned }.thenBy { it.createdAtEpochMs }
            )
        }.getOrDefault(emptyList())
        return ensureServerRooms(groups)
    }

    /** v0.1.96 (Bos 2026-12-18): grup server baru "rilis"
     *  (Cloudflare, Tanya Jawab) tidak muncul di app karena
     *  daftar grup hanya lokal dan server tidak punya endpoint
     *  daftar room. Tanam grup room server yang dikenal bila
     *  belum ada grup lokal yang slug-nya sama, supaya siklus
     *  realtime ikut dengar WebSocket + impor riwayat room-nya. */
    private fun ensureServerRooms(groups: List<LocalGroup>): List<LocalGroup> {
        if (groups.isEmpty()) return groups
        val known = listOf("Rilis" to true)
        val missing = known.filter { (name, _) ->
            groups.none {
                MuseRealtimeClient.roomForGroup(it.name) ==
                    MuseRealtimeClient.roomForGroup(name)
            }
        }
        if (missing.isEmpty()) return groups
        val added = missing.map { (name, qa) ->
            LocalGroup(
                id = newGroupId(),
                name = name,
                createdAtEpochMs = System.currentTimeMillis(),
                qaMode = qa,
                transportMode = "cloudflare"
            )
        }
        val merged = groups + added
        saveGroups(merged)
        return merged
    }

    /** v0.1.28 (Bos): grup biasa hanya Supabase/Cloudflare.
     *  Mode lama "realtime" mengikuti backend global lama,
     *  "webview"/"bridge" grup biasa jadi Supabase. Chat
     *  pribadi (privateAccountId terisi) tidak diubah. */
    private fun normalizeTransport(mode: String, privateAccountId: String): String {
        if (privateAccountId.isNotEmpty()) return mode
        // v0.1.92 (Bos 2026-12-18 pindah server): migrasi sekali
        // grup lama Supabase -> Cloudflare bila URL Worker sudah
        // terisi; sesudah flag terpasang pilihan panel dihormati
        // (Supabase tetap bisa dipilih manual sebagai backup).
        // Bila Cloudflare belum diatur, flag tidak dipasang dan
        // jalur lama tetap jalan sampai Bos mengisi Cloudflare.
        val cfReady = RealtimeBackend.cloudflareSettings(appContext) != null
        if (cfReady && !prefs.getBoolean(KEY_CF_MIGRATION_V92, false)) {
            prefs.edit().putBoolean(KEY_CF_MIGRATION_V92, true).apply()
            if (mode == "supabase" || mode == "realtime") return "cloudflare"
        }
        return when (mode) {
            "supabase", "cloudflare" -> mode
            "realtime" -> if (cfReady) "cloudflare" else "supabase"
            else -> if (cfReady) "cloudflare" else "supabase"
        }
    }

    fun saveGroups(groups: List<LocalGroup>) {
        val array = JSONArray()
        groups.forEach { group ->
            val members = JSONArray()
            group.memberIds.forEach { members.put(it) }
            array.put(
                JSONObject()
                    .put("id", group.id)
                    .put("name", group.name)
                    .put("memberIds", members)
                    .put("createdAtEpochMs", group.createdAtEpochMs)
                    .put("relayEnabled", group.relayEnabled)
                    .put("relayRounds", group.relayRounds)
                    .put("qaMode", group.qaMode)
                    .put("autoMaxTurns", group.autoMaxTurns)
                    .put("autoDelaySec", group.autoDelaySec)
                    .put("pinned", group.pinned)
                    .put("transportMode", group.transportMode)
                    .put("privateAccountId", group.privateAccountId)
            )
        }
        prefs.edit().putString(KEY_GROUPS, array.toString()).apply()
    }

    fun loadMessages(): List<LocalGroupMessage> {
        val raw = prefs.getString(KEY_MESSAGES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        LocalGroupMessage(
                            id = obj.getString("id"),
                            groupId = obj.getString("groupId"),
                            senderLabel = obj.optString("senderLabel", "Kamu"),
                            text = obj.optString("text", ""),
                            epochMs = obj.optLong("epochMs", 0L),
                            senderId = obj.optString(
                                "senderId",
                                if (obj.optString("senderLabel") == "Sistem") "system" else "user"
                            ),
                            attachmentUri = obj.optString("attachmentUri").takeIf { it.isNotEmpty() },
                            attachmentName = obj.optString("attachmentName").takeIf { it.isNotEmpty() },
                            attachmentMime = obj.optString("attachmentMime").takeIf { it.isNotEmpty() },
                            attachmentSize = obj.optLong("attachmentSize", 0L),
                            attachments = run {
                                val arr = obj.optJSONArray("attachments") ?: JSONArray()
                                buildList(arr.length()) {
                                    for (j in 0 until arr.length()) {
                                        val a = arr.optJSONObject(j) ?: continue
                                        val uri = a.optString("uri")
                                        if (uri.isNotEmpty()) add(
                                            MessageAttachment(
                                                uri = uri,
                                                name = a.optString("name").takeIf { it.isNotEmpty() },
                                                mime = a.optString("mime").takeIf { it.isNotEmpty() },
                                                size = a.optLong("size", 0L)
                                            )
                                        )
                                    }
                                }
                            },
                            replyToLabel = obj.optString("replyToLabel").takeIf { it.isNotEmpty() },
                            replyToText = obj.optString("replyToText").takeIf { it.isNotEmpty() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveMessages(messages: List<LocalGroupMessage>) {
        val array = JSONArray()
        messages.forEach { message ->
            val atts = message.effectiveAttachments()
            val attArray = JSONArray()
            atts.forEach { a ->
                attArray.put(
                    JSONObject()
                        .put("uri", a.uri)
                        .put("name", a.name)
                        .put("mime", a.mime)
                        .put("size", a.size)
                )
            }
            array.put(
                JSONObject()
                    .put("id", message.id)
                    .put("groupId", message.groupId)
                    .put("senderLabel", message.senderLabel)
                    .put("text", message.text)
                    .put("epochMs", message.epochMs)
                    .put("senderId", message.senderId)
                    .put("attachmentUri", atts.firstOrNull()?.uri)
                    .put("attachmentName", atts.firstOrNull()?.name)
                    .put("attachmentMime", atts.firstOrNull()?.mime)
                    .put("attachmentSize", atts.firstOrNull()?.size ?: 0L)
                    .put("attachments", attArray)
                    .put("replyToLabel", message.replyToLabel)
                    .put("replyToText", message.replyToText)
            )
        }
        prefs.edit().putString(KEY_MESSAGES, array.toString()).apply()
    }

    fun newGroupId(): String =
        "group_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    fun newMessageId(): String =
        "msg_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    companion object {
        private const val PREFS_NAME = "muse_multi_groups"
        private const val KEY_GROUPS = "groups_json"
        private const val KEY_MESSAGES = "group_messages_json"
        private const val KEY_CF_MIGRATION_V92 = "cf_migration_v92_done"
    }
}
