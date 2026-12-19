package com.you.ai

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.you.ai.ui.LocalGroup
import com.you.ai.ui.LocalGroupMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * v0.1.31 (Bos): bubble chat per grup pola Messenger, Bubble API
 * resmi Android 11+ (konsep dari studi Bubble Notice, kode sendiri,
 * tanpa izin overlay — sistem yang menggambar lingkaran melayang).
 * Syarat bubble wajib semua: shortcut percakapan long-lived +
 * MessagingStyle/Person + kategori message + BubbleMetadata.
 * Kurang satu, cuma jadi notifikasi biasa (tetap aman di Android
 * lama / bubble dimatikan user di pengaturan notifikasi).
 */
object BubbleChat {
    const val ACTION_REPLY = "com.you.ai.action.BUBBLE_REPLY"
    const val KEY_REPLY_TEXT = "bubble_reply_text"

    // v0.1.35 (Bos): id baru biar shortcut lama berikon kotak
    // tidak nyangkut di sistem.
    fun shortcutId(groupId: String): String = "youai_group_v9_$groupId"

    /**
     * v0.1.38 (Bos): rincian sumber chat buat header bubble —
     * jelas pesan dari mana (grup/DM, jalur, room).
     */
    fun sourceDetail(group: LocalGroup?): String {
        if (group == null) return "You Ai"
        // Contoh Bos: baris 1 judul, baris 2 teks kecil jenis
        // chat — DM "Chat personal/DM", grup "grup".
        return if (group.privateAccountId != null) {
            "Chat personal/DM"
        } else {
            "grup"
        }
    }

    /**
     * v0.1.34 (Bos): ukuran jendela bubble bisa diatur —
     * Kecil/Sedang/Besar, default Sedang (600dp, ukuran lama).
     */
    fun screenHeightDp(context: Context): Int = runCatching {
        val metrics = context.resources.displayMetrics
        (metrics.heightPixels / metrics.density).toInt()
    }.getOrDefault(900)

    fun screenWidthDp(context: Context): Int = runCatching {
        val metrics = context.resources.displayMetrics
        (metrics.widthPixels / metrics.density).toInt()
    }.getOrDefault(400)

    /**
     * v0.3.58 (Bos): panel GRUP bubble benar-benar dibuang —
     * yang dipakai cuma heads-up + bubble, ketuk langsung chat
     * tujuan. v0.3.76: desired height balik standar Bubble API
     * 600dp (200dp di bawah contoh resmi dan bisa ditolak
     * sebagian SystemUI); ini bukan panel karena auto-expand
     * mati dan BubbleActivity langsung meneruskan ke app.
     */
    fun bubbleHeightDp(context: Context): Int = 600

    /**
     * v0.1.34 (Bos): ikon bubble bundar — logo robot di-crop
     * lingkaran, luar lingkaran transparan, tanpa kotak putih.
     * Adaptive bitmap supaya sistem tidak menaruhnya di bg putih.
     */
    fun bubbleIcon(context: Context): IconCompat {
        val bitmap = android.graphics.BitmapFactory.decodeResource(
            context.resources, R.drawable.ic_bubble_robot
        )
        return if (bitmap != null) {
            // v0.1.38 (Bos): ikon masih kotak putih di HiOS —
            // bitmap transparan diratakan putih + createWithBitmap
            // biasa. Sekarang bitmap opak full-bleed latar gelap
            // + adaptive bitmap, sistem masker lingkaran.
            IconCompat.createWithAdaptiveBitmap(bitmap)
        } else {
            IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        }
    }

    /** Intent membuka chat mini di dalam bubble. */
    fun bubbleIntent(context: Context, groupId: String, groupName: String): Intent =
        Intent(context, BubbleActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("musemulti://bubble/$groupId")
            putExtra(MuseNotificationHelper.EXTRA_GROUP_ID, groupId)
            putExtra(EXTRA_GROUP_NAME, groupName)
        }

    /**
     * Shortcut percakapan long-lived per grup — syarat Bubble API.
     * Dipanggil tiap notifikasi grup terbit supaya nama/ikon segar.
     */
    fun pushShortcut(context: Context, groupId: String, groupName: String) {
        runCatching {
            RelayLog.init(context)
            // v0.3.76: JANGAN removeAllDynamicShortcuts tiap
            // notifikasi. Shortcut percakapan yang sedang
            // dipilih Bos untuk bubble harus tetap hidup;
            // menghapusnya bisa memutus conversation/bubble
            // sistem. Pruning hanya bila push benar-benar
            // gagal (batas shortcut), dan shortcut grup ini
            // sendiri tidak ikut dihapus.
            val shortcut = ShortcutInfoCompat.Builder(context, shortcutId(groupId))
                .setShortLabel(groupName.ifBlank { "Grup" })
                .setLongLabel(groupName.ifBlank { "Grup You Ai" })
                .setIcon(bubbleIcon(context))
                .setIntent(bubbleIntent(context, groupId, groupName))
                .setLongLived(true)
                // v0.1.33: shortcut percakapan wajib Person, tanpa
                // ini sistem tidak menganggapnya percakapan bubble.
                .setPerson(
                    androidx.core.app.Person.Builder()
                        .setName(groupName.ifBlank { "Grup" })
                        .setKey(shortcutId(groupId))
                        .setIcon(bubbleIcon(context))
                        .build()
                )
                .setCategories(setOf("android.shortcut.conversation"))
                .build()
            var pushed = ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
            if (!pushed) {
                val staleIds = ShortcutManagerCompat.getDynamicShortcuts(context)
                    .map { it.id }
                    .filter { it != shortcutId(groupId) }
                if (staleIds.isNotEmpty()) {
                    ShortcutManagerCompat.removeDynamicShortcuts(context, staleIds)
                }
                pushed = ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
            }
            RelayLog.add(
                "BUBBLE",
                "shortcut grup=$groupName id=${shortcutId(groupId)} pushed=$pushed"
            )
        }.onFailure {
            RelayLog.add("BUBBLE", "shortcut gagal grup=$groupName: ${it.message}")
        }
    }

    /**
     * BubbleMetadata buat notifikasi grup. Null di bawah Android 11
     * (API 30) — notifikasi jalan seperti biasa tanpa bubble.
     */
    fun bubbleMetadata(
        context: Context,
        groupId: String,
        groupName: String,
        autoExpand: Boolean = false
    ): NotificationCompat.BubbleMetadata? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        // v0.3.76: metadata berbasis shortcut percakapan
        // long-lived yang sama dengan setShortcutId notifikasi.
        // Ini jalur resmi Android 11+; intent+ikon diambil
        // sistem dari shortcut, jadi validasi bubble tidak
        // bergantung PendingIntent terpisah.
        return NotificationCompat.BubbleMetadata.Builder(shortcutId(groupId))
            .setDesiredHeight(bubbleHeightDp(context))
            .setAutoExpandBubble(autoExpand)
            .setSuppressNotification(false)
            .build()
    }

    /** Aksi balas cepat RemoteInput dari notifikasi/bubble. */
    fun replyAction(
        context: Context,
        groupId: String,
        groupName: String
    ): NotificationCompat.Action {
        val remoteInput = RemoteInput.Builder(KEY_REPLY_TEXT)
            .setLabel("Balas ke $groupName")
            .build()
        val intent = Intent(context, BubbleReplyReceiver::class.java).apply {
            action = ACTION_REPLY
            data = Uri.parse("musemulti://bubble-reply/$groupId")
            putExtra(MuseNotificationHelper.EXTRA_GROUP_ID, groupId)
            putExtra(EXTRA_GROUP_NAME, groupName)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            ("bubble_reply_$groupId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        return NotificationCompat.Action.Builder(0, "Balas", pending)
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(false)
            .build()
    }

    const val EXTRA_GROUP_NAME = "extra_group_name"
}

/**
 * Kirim balasan bubble/RemoteInput tanpa membuka MainActivity,
 * jalur sama seperti sendGroupMessage: Supabase/Cloudflare per
 * grup, Bridge buat ruang pribadi/transport bridge. Gagal jaringan
 * masuk OutboxStore (retry diam-diam seperti kirim biasa).
 * Chat pribadi akun lokal (relay WebView) tidak bisa dari latar —
 * pesan disimpan lokal + antre, terkirim saat app dibuka.
 */
object BubbleReplySender {

    /** Simpan pesan sendiri ke data lokal grup (tampil di chat). */
    fun appendLocal(
        context: Context, group: LocalGroup, text: String,
        replyTo: LocalGroupMessage? = null
    ) {
        val repo = GroupRepository(context)
        val message = LocalGroupMessage(
            id = repo.newMessageId(),
            groupId = group.id,
            senderLabel = "Kamu",
            text = text,
            epochMs = System.currentTimeMillis(),
            senderId = "user",
            replyToLabel = replyTo?.senderLabel,
            replyToText = replyTo?.let { BridgeQuote.displayText(it.text) }
        )
        repo.saveMessages(repo.loadMessages() + message)
    }

    suspend fun send(
        context: Context, group: LocalGroup, text: String,
        replyTo: LocalGroupMessage? = null,
        appendLocalMessage: Boolean = true
    ): Boolean {
        val clean = text.trim()
        if (clean.isBlank()) return false
        if (appendLocalMessage) appendLocal(context, group, clean, replyTo)
        // v0.1.52: kutipan Balas dari panel (chat app) ikut terkirim
        // marker yang sama seperti sendGroupMessage di app.
        val outgoing = replyTo?.let {
            BridgeQuote.encode(it.senderLabel, BridgeQuote.displayText(it.text), clean)
        } ?: clean
        val settings = BridgeSettingsStore.load(context)
        return runCatching {
            when {
                // v0.1.74 (Bos): DM presiden dari panel juga
                // langsung Supabase, bukan Bridge/relay.
                !MuseRealtimeClient.isPresidentDm(group.name) &&
                    group.privateAccountId?.startsWith("bridge:") == true -> {
                    sendBridge(context, group, PrivateBridge.encode(group.name, outgoing), settings)
                }
                !MuseRealtimeClient.isPresidentDm(group.name) &&
                    group.privateAccountId == null && group.transportMode == "bridge" -> {
                    sendBridge(context, group, outgoing, settings)
                }
                MuseRealtimeClient.isPresidentDm(group.name) ||
                    (group.privateAccountId == null &&
                    group.transportMode in setOf("supabase", "cloudflare", "realtime")) -> {
                    // v0.1.92 (Bos pindah server): DM presiden
                    // Cloudflare bila terkonfigurasi.
                    val useCloudflare = if (
                        MuseRealtimeClient.isPresidentDm(group.name)
                    ) {
                        RealtimeBackend.cloudflareSettings(context) != null
                    } else {
                        group.transportMode == "cloudflare" ||
                            (group.transportMode == "realtime" &&
                                RealtimeBackend.cloudflare(context) != null)
                    }
                    val cf = if (useCloudflare) {
                        RealtimeBackend.cloudflareSettings(context)
                    } else {
                        null
                    }
                    // v0.1.34 (Bos): tandai kiriman sendiri (lihat
                    // OwnMessageStore) — echo balas bubble jangan
                    // memunculkan bubble baru.
                    val room = MuseRealtimeClient.roomForGroup(group.name)
                    val backend = if (cf != null) {
                        RealtimeBackend.CLOUDFLARE
                    } else {
                        RealtimeBackend.SUPABASE
                    }
                    OwnMessageStore.recordPending(context, backend, room, outgoing)
                    val rowId = if (cf != null) {
                        CloudflareRelayClient.post(
                            cf, settings.memberName, outgoing, null, room
                        )
                    } else {
                        MuseRealtimeClient.post(settings, outgoing, null, room)
                    }
                    OwnMessageStore.recordRowId(context, backend, room, rowId)
                    BridgePollingService.startIfNeeded(context)
                }
                else -> {
                    // Chat pribadi relay WebView: antre, app yang
                    // melanjutkan saat dibuka (tidak bisa dari latar).
                    OutboxStore.enqueue(context, "realtime", group.id, group.name, outgoing, emptyList())
                }
            }
            true
        }.getOrElse { error ->
            RelayLog.add(
                "BUBBLE",
                "balas bubble gagal: ${error.message ?: error.javaClass.simpleName}"
            )
            val kind = if (group.transportMode == "bridge" ||
                group.privateAccountId?.startsWith("bridge:") == true
            ) {
                "bridge"
            } else {
                "realtime"
            }
            OutboxStore.enqueue(context, kind, group.id, group.name, outgoing, emptyList())
            false
        }
    }

    private suspend fun sendBridge(
        context: Context,
        group: LocalGroup,
        text: String,
        settings: BridgeSettings
    ) {
        BridgeSyncLock.mutex.withLock {
            val cursor = BridgeSettingsStore.cursor(context, group.id)
            val result = MuseTalkBridgeClient.sync(
                settings = settings,
                cursor = cursor,
                outgoingText = text
            )
            BridgeSettingsStore.saveCursor(context, group.id, result.cursor)
        }
        BridgePollingService.startIfNeeded(context)
    }
}

/** Terima teks RemoteInput, kirim, lalu perbarui notifikasi grup
 *  (wajib sesudah RemoteInput supaya spinner berhenti; bubble
 *  tetap tampil dengan pesan sendiri di riwayat). */
class BubbleReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BubbleChat.ACTION_REPLY) return
        val groupId = intent.getStringExtra(MuseNotificationHelper.EXTRA_GROUP_ID) ?: return
        val groupName = intent.getStringExtra(BubbleChat.EXTRA_GROUP_NAME) ?: "Grup"
        val text = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(BubbleChat.KEY_REPLY_TEXT)?.toString()?.trim()
        if (text.isNullOrBlank()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val group = GroupRepository(context).loadGroups()
                    .firstOrNull { it.id == groupId }
                if (group != null) {
                    BubbleReplySender.send(context, group, text)
                }
                withContext(Dispatchers.Main) {
                    MuseNotificationHelper.showOwnBubbleReply(
                        context, groupId, group?.name ?: groupName, text
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * v0.3.55 (Bos): panel dibuang — yang dipakai cuma heads-up
 * sama bubble saja. Ketuk bubble langsung masuk chat grup
 * tujuan di app, tanpa panel/daftar GRUP di dalam bubble.
 * Activity ini tetap ada sebagai target BubbleMetadata
 * (syarat Bubble API), isinya cuma meneruskan ke MainActivity
 * yang membuka chat grup tujuan (EXTRA_GROUP_ID).
 */
class BubbleActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openChat(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openChat(intent)
    }

    private fun openChat(intent: Intent?) {
        val groupId =
            intent?.getStringExtra(MuseNotificationHelper.EXTRA_GROUP_ID)
        // Chat yang dibuka dari bubble = chat terakhir.
        groupId?.let { GroupChatNavigation.saveLastOpenedGroup(this, it) }
        // v0.3.60 (Bos/V200): panel GRUP separuh + area kosong
        // + chip Kelola sistem itu jendela bubble yang masih
        // terbuka sesudah ketuk. Batalkan notifikasi grupnya
        // sebelum meneruskan ke app: bubble + panel kosong +
        // chip Kelola hilang sekaligus, tidak ghost/dobel.
        // Bubble tetap sistem basis v0.1.58 (bukan bubble
        // bikinan/panel custom); heads-up + bubble muncul
        // lagi di chat masuk berikutnya.
        groupId?.let { MuseNotificationHelper.cancelRelayNotification(this, it) }
        val target = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NO_ANIMATION
            if (groupId != null) {
                data = Uri.parse("musemulti://group/$groupId")
                putExtra(MuseNotificationHelper.EXTRA_GROUP_ID, groupId)
            }
        }
        startActivity(target)
        // v0.3.58 (Bos): task bubble dibuang sekalian supaya
        // jendela panel bubble tidak tertinggal/terbuka lagi —
        // ketuk bubble langsung chat di app, cuma heads-up +
        // bubble yang dipakai.
        finishAndRemoveTask()
    }
}
