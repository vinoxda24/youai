package com.you.ai

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.you.ai.ui.LocalGroup
import com.you.ai.ui.LocalGroupMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
        if (group == null) return "YouAi"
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
     * v0.1.50 (Bos): resize panel chat langsung kayak sistem,
     * semua sisi atas/bawah/kiri/kanan + pojok. BubbleMetadata
     * cuma bisa minta tinggi jendela ke sistem (lebar jendela
     * diatur sistem, tidak bisa di-resize user langsung), jadi
     * cara kerjanya disalin: jendela diminta setinggi layar +
     * transparan, panel chat di dalamnya yang ukuran dan
     * posisinya berubah langsung saat tepi mana pun diseret.
     */
    fun bubbleHeightDp(context: Context): Int = screenHeightDp(context)

    /** Tinggi panel chat: hasil resize tersimpan, atau default
     *  dari setting Kecil/Sedang/Besar. */
    fun panelHeightDp(context: Context): Int {
        val screenDp = screenHeightDp(context)
        val custom = runCatching {
            context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
                .getInt("panel_height_dp_v4", 0)
        }.getOrDefault(0)
        if (custom > 0) return custom.coerceIn(240, maxOf(240, screenDp))
        return when (bubbleSize(context)) {
            "kecil" -> (screenDp * 0.55f).toInt()
            "besar" -> (screenDp * 0.92f).toInt()
            else -> (screenDp * 0.78f).toInt()
        }
    }

    fun panelOffsetDp(context: Context): Int = runCatching {
        context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
            .getInt("panel_offset_dp_v4", 0)
    }.getOrDefault(0).coerceAtLeast(0)

    /** Lebar panel chat: hasil resize tersimpan, atau selebar layar. */
    fun panelWidthDp(context: Context): Int {
        val screenDp = screenWidthDp(context)
        val custom = runCatching {
            context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
                .getInt("panel_width_dp_v5", 0)
        }.getOrDefault(0)
        if (custom > 0) return custom.coerceIn(220, maxOf(220, screenDp))
        return screenDp
    }

    fun panelOffsetXDp(context: Context): Int = runCatching {
        context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
            .getInt("panel_offset_x_dp_v5", 0)
    }.getOrDefault(0).coerceAtLeast(0)

    fun savePanelSize(
        context: Context, heightDp: Int, offsetDp: Int,
        widthDp: Int, offsetXDp: Int
    ) {
        runCatching {
            val screenDp = screenHeightDp(context)
            val screenWDp = screenWidthDp(context)
            context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
                .edit()
                .putInt("panel_height_dp_v4", heightDp.coerceIn(240, maxOf(240, screenDp)))
                .putInt("panel_offset_dp_v4", offsetDp.coerceAtLeast(0))
                .putInt("panel_width_dp_v5", widthDp.coerceIn(220, maxOf(220, screenWDp)))
                .putInt("panel_offset_x_dp_v5", offsetXDp.coerceAtLeast(0))
                .apply()
        }
    }

    fun bubbleSize(context: Context): String =
        runCatching {
            context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
                .getString("bubble_size", "sedang") ?: "sedang"
        }.getOrDefault("sedang")

    fun setBubbleSize(context: Context, size: String) {
        runCatching {
            val screenDp = screenHeightDp(context)
            val height = when (size) {
                "kecil" -> (screenDp * 0.55f).toInt()
                "besar" -> (screenDp * 0.92f).toInt()
                else -> (screenDp * 0.78f).toInt()
            }
            context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
                .edit().putString("bubble_size", size)
                // Setting = tinggi awal panel; sesudah itu resize
                // seret tepi tetap bebas, tidak kekunci setting.
                .putInt("panel_height_dp_v4", height)
                .putInt("panel_offset_dp_v4", 0)
                .putInt("panel_width_dp_v5", screenWidthDp(context))
                .putInt("panel_offset_x_dp_v5", 0)
                .remove("bubble_height_dp_v2")
                .remove("bubble_height_dp_v3")
                .apply()
        }
    }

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
            // v0.1.35: buang shortcut id lama (ikon kotak).
            runCatching {
                ShortcutManagerCompat.removeDynamicShortcuts(
                    context, listOf("youai_group_$groupId", "youai_group_v2_$groupId", "youai_group_v3_$groupId", "youai_group_v4_$groupId", "youai_group_v5_$groupId", "youai_group_v6_$groupId", "youai_group_v7_$groupId", "youai_group_v8_$groupId")
                )
            }
            val shortcut = ShortcutInfoCompat.Builder(context, shortcutId(groupId))
                .setShortLabel(groupName.ifBlank { "Grup" })
                .setLongLabel(groupName.ifBlank { "Grup Youai" })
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
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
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
        val pending = PendingIntent.getActivity(
            context,
            ("bubble_$groupId").hashCode(),
            bubbleIntent(context, groupId, groupName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        return NotificationCompat.BubbleMetadata.Builder(
            pending,
            bubbleIcon(context)
        )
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
    fun appendLocal(context: Context, group: LocalGroup, text: String) {
        val repo = GroupRepository(context)
        val message = LocalGroupMessage(
            id = repo.newMessageId(),
            groupId = group.id,
            senderLabel = "Kamu",
            text = text,
            epochMs = System.currentTimeMillis(),
            senderId = "user"
        )
        repo.saveMessages(repo.loadMessages() + message)
    }

    suspend fun send(context: Context, group: LocalGroup, text: String): Boolean {
        val clean = text.trim()
        if (clean.isBlank()) return false
        appendLocal(context, group, clean)
        val settings = BridgeSettingsStore.load(context)
        return runCatching {
            when {
                group.privateAccountId?.startsWith("bridge:") == true -> {
                    sendBridge(context, group, PrivateBridge.encode(group.name, clean), settings)
                }
                group.privateAccountId == null && group.transportMode == "bridge" -> {
                    sendBridge(context, group, clean, settings)
                }
                group.privateAccountId == null &&
                    group.transportMode in setOf("supabase", "cloudflare", "realtime") -> {
                    val useCloudflare = group.transportMode == "cloudflare" ||
                        (group.transportMode == "realtime" &&
                            RealtimeBackend.cloudflare(context) != null)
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
                    OwnMessageStore.recordPending(context, backend, room, clean)
                    val rowId = if (cf != null) {
                        CloudflareRelayClient.post(
                            cf, settings.memberName, clean, null, room
                        )
                    } else {
                        MuseRealtimeClient.post(settings, clean, null, room)
                    }
                    OwnMessageStore.recordRowId(context, backend, room, rowId)
                    BridgePollingService.startIfNeeded(context)
                }
                else -> {
                    // Chat pribadi relay WebView: antre, app yang
                    // melanjutkan saat dibuka (tidak bisa dari latar).
                    OutboxStore.enqueue(context, "realtime", group.id, group.name, clean, emptyList())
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
            OutboxStore.enqueue(context, kind, group.id, group.name, clean, emptyList())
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
 * Chat mini di dalam bubble (allowEmbedded). Menampilkan pesan
 * grup terakhir dari data lokal + kolom balas; kirim lewat jalur
 * yang sama dengan RemoteInput. Permukaan solid, tanpa glass.
 */
class BubbleActivity : ComponentActivity() {

    private var groupIdState = mutableStateOf<String?>(null)
    private var groupNameState = mutableStateOf("Grup")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readIntent(intent)
        // v0.1.50 (Bos): satu panel bubble, jendela transparan
        // setinggi layar, panel di-resize seret semua tepi.
        runCatching {
            window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            )
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        setContent {
          androidx.compose.material3.MaterialTheme(
            colorScheme = androidx.compose.material3.darkColorScheme()
          ) {
            val groupId by groupIdState
            val groupName by groupNameState
            BubbleChatScreen(
                groupId = groupId,
                groupName = groupName,
                onOpenApp = { openFullApp(groupId) },
                onBack = { finish() }
            )
          }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        groupIdState.value =
            intent?.getStringExtra(MuseNotificationHelper.EXTRA_GROUP_ID)
        groupNameState.value =
            intent?.getStringExtra(BubbleChat.EXTRA_GROUP_NAME) ?: "Grup"
        // v0.1.35 (Bos): chat bubble yang dibuka = chat terakhir.
        groupIdState.value?.let { GroupChatNavigation.saveLastOpenedGroup(this, it) }
    }

    private fun openFullApp(groupId: String?) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (groupId != null) {
                data = Uri.parse("musemulti://group/$groupId")
                putExtra(MuseNotificationHelper.EXTRA_GROUP_ID, groupId)
            }
        }
        startActivity(intent)
        finish()
    }
}

private val BubbleBg = Color(0xFF171423)
private val BubblePanel = Color(0xFF211C33)
private val BubbleAccent = Color(0xFFB7A6FF)
private val BubbleText = Color(0xFFECE9F7)
private val BubbleMuted = Color(0xFFA79FC4)

@Composable
fun BubbleChatScreen(
    groupId: String?,
    groupName: String,
    onOpenApp: () -> Unit,
    onBack: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // v0.1.35 (Bos): back di chat bubble kembali ke daftar chat
    // di dalam bubble (seperti di app), bubble tidak hilang.
    var currentGroupId by remember(groupId) { mutableStateOf(groupId) }
    var currentGroupName by remember(groupId) { mutableStateOf(groupName) }
    var showList by remember(groupId) { mutableStateOf(false) }
    var messages by remember(currentGroupId) { mutableStateOf<List<LocalGroupMessage>>(emptyList()) }
    var draft by remember(currentGroupId) { mutableStateOf("") }
    // v0.1.41 (Bos): fokus input Balas awet — pesan baru masuk
    // (reload 3 detik) tidak boleh bikin keyboard/fokus hilang.
    val replyFocus = remember { FocusRequester() }
    var replyFocused by remember { mutableStateOf(false) }
    var sending by remember(currentGroupId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    // v0.1.50 (Bos): resize panel langsung kayak sistem —
    // seret semua tepi atas/bawah/kiri/kanan + pojok, geter
    // saat mulai, ukuran + posisi tersimpan.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    var panelHeightDp by remember {
        mutableFloatStateOf(BubbleChat.panelHeightDp(context).toFloat())
    }
    var panelOffsetDp by remember {
        mutableFloatStateOf(BubbleChat.panelOffsetDp(context).toFloat())
    }
    var panelWidthDp by remember {
        mutableFloatStateOf(BubbleChat.panelWidthDp(context).toFloat())
    }
    var panelOffsetXDp by remember {
        mutableFloatStateOf(BubbleChat.panelOffsetXDp(context).toFloat())
    }
    var resizing by remember { mutableStateOf(false) }
    fun vibrate() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
                    as? android.os.VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    android.os.VibrationEffect.createOneShot(
                        35L, android.os.VibrationEffect.DEFAULT_AMPLITUDE
                    )
                )
            } else {
                @Suppress("DEPRECATION") vibrator?.vibrate(35L)
            }
        }
    }
    fun savePanel() {
        BubbleChat.savePanelSize(
            context, panelHeightDp.toInt(), panelOffsetDp.toInt(),
            panelWidthDp.toInt(), panelOffsetXDp.toInt()
        )
    }
    // Seret tepi/pojok mana pun: sisi seberang tetap, kayak
    // resize jendela sistem. dx/dy dalam dp.
    fun applyResize(
        dx: Float, dy: Float,
        left: Boolean, right: Boolean, top: Boolean, bottom: Boolean
    ) {
        if (left) {
            val maxW = maxOf(220f, panelOffsetXDp + panelWidthDp)
            val newW = (panelWidthDp - dx).coerceIn(220f, maxW)
            panelOffsetXDp += panelWidthDp - newW
            panelWidthDp = newW
        }
        if (right) {
            val maxW = maxOf(220f, screenWidthDp - panelOffsetXDp)
            panelWidthDp = (panelWidthDp + dx).coerceIn(220f, maxW)
        }
        if (top) {
            val maxH = maxOf(240f, panelOffsetDp + panelHeightDp)
            val newH = (panelHeightDp - dy).coerceIn(240f, maxH)
            panelOffsetDp += panelHeightDp - newH
            panelHeightDp = newH
        }
        if (bottom) {
            val maxH = maxOf(240f, screenHeightDp - panelOffsetDp)
            panelHeightDp = (panelHeightDp + dy).coerceIn(240f, maxH)
        }
    }

    fun Modifier.resizeHandle(
        left: Boolean = false, right: Boolean = false,
        top: Boolean = false, bottom: Boolean = false
    ): Modifier = this.pointerInput(left, right, top, bottom) {
        detectDragGestures(
            onDragStart = { resizing = true; vibrate() },
            onDragEnd = { resizing = false; savePanel() },
            onDragCancel = { resizing = false; savePanel() },
            onDrag = { change, drag ->
                change.consume()
                applyResize(
                    with(density) { drag.x.toDp().value },
                    with(density) { drag.y.toDp().value },
                    left, right, top, bottom
                )
            }
        )
    }

    fun reload() {
        if (currentGroupId == null) return
        messages = GroupRepository(context).loadMessages()
            .filter { it.groupId == currentGroupId }
            .takeLast(50)
    }

    LaunchedEffect(currentGroupId) {
        reload()
        // Pesan baru dari service polling tampil tanpa tutup bubble.
        while (true) {
            delay(3_000L)
            reload()
        }
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
        // Kembalikan fokus ke Balas kalau tadi sedang ngetik.
        if (replyFocused) runCatching { replyFocus.requestFocus() }
    }

    // Luar panel transparan: tap di luar = tutup panel
    // (balik ke ikon bubble), seperti jendela sistem.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onBack() })
            }
    ) {
    val availableHeight = maxHeight
    val availableWidth = maxWidth
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset(x = panelOffsetXDp.dp, y = panelOffsetDp.dp)
            .width(minOf(panelWidthDp.dp, availableWidth))
            .height(minOf(panelHeightDp.dp, availableHeight))
            .background(BubbleBg, RoundedCornerShape(20.dp))
            .border(
                if (resizing) 2.dp else 1.dp,
                if (resizing) BubbleAccent else BubblePanel,
                RoundedCornerShape(20.dp)
            )
            // Tap di dalam panel jangan tembus ke penutup luar.
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // v0.1.34 (Bos): tombol kembali bundar pojok kiri atas.
            Button(
                onClick = { showList = true },
                modifier = Modifier.size(28.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BubblePanel,
                    contentColor = BubbleAccent
                ),
                shape = androidx.compose.foundation.shape.CircleShape
            ) {
                Text("‹", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            // v0.1.38 (Bos): nama + rincian sumber pesan di
            // tengah header bubble.
            val headerGroup = remember(currentGroupId, showList) {
                runCatching {
                    GroupRepository(context).loadGroups()
                        .firstOrNull { it.id == currentGroupId }
                }.getOrNull()
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (showList) "Chat" else currentGroupName,
                    color = BubbleText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Text(
                    if (showList) "Pilih chat" else BubbleChat.sourceDetail(headerGroup),
                    color = BubbleMuted,
                    fontSize = 11.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
            Button(
                onClick = onOpenApp,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BubblePanel,
                    contentColor = BubbleAccent
                ),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text("Buka Youai", fontSize = 13.sp)
            }
        }

        if (showList) {
            val groups = remember(showList) {
                runCatching { GroupRepository(context).loadGroups() }
                    .getOrDefault(emptyList())
            }
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groups, key = { it.id }) { group ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BubblePanel, RoundedCornerShape(16.dp))
                            .pointerInput(group.id) {
                                detectTapGestures(onTap = {
                                    currentGroupId = group.id
                                    currentGroupName = group.name
                                    showList = false
                                    GroupChatNavigation.saveLastOpenedGroup(context, group.id)
                                })
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            group.name,
                            color = BubbleText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Text(
                        "Belum ada pesan di grup ini.",
                        color = BubbleMuted,
                        fontSize = 14.sp
                    )
                }
            }
            items(messages.indices.toList(), key = { i -> "$i-${messages[i].id}" }) { idx -> val message = messages[idx]
                val own = message.senderId == "user" || message.senderLabel == "Kamu"
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (own) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 280.dp)
                            .background(
                                if (own) BubbleAccent else BubblePanel,
                                RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (!own) {
                            Text(
                                message.senderLabel,
                                color = BubbleAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            BridgeQuote.displayText(message.text)
                                .ifBlank { "[lampiran]" },
                            color = if (own) BubbleBg else BubbleText,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f)
                    .focusRequester(replyFocus)
                    .onFocusChanged { replyFocused = it.isFocused },
                placeholder = { Text("Balas...", color = BubbleMuted) },
                shape = RoundedCornerShape(999.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = BubbleText,
                    unfocusedTextColor = BubbleText,
                    focusedBorderColor = BubbleAccent,
                    unfocusedBorderColor = BubblePanel,
                    focusedContainerColor = BubblePanel,
                    unfocusedContainerColor = BubblePanel,
                    cursorColor = BubbleAccent
                ),
                maxLines = 3
            )
            Button(
                onClick = {
                    val text = draft.trim()
                    if (text.isBlank() || currentGroupId == null || sending) return@Button
                    sending = true
                    draft = ""
                    scope.launch {
                        val group = withContext(Dispatchers.IO) {
                            GroupRepository(context).loadGroups()
                                .firstOrNull { it.id == currentGroupId }
                        }
                        if (group != null) {
                            withContext(Dispatchers.IO) {
                                BubbleReplySender.send(context, group, text)
                            }
                        }
                        reload()
                        sending = false
                    }
                },
                enabled = !sending,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BubbleAccent,
                    contentColor = BubbleBg
                ),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(if (sending) "…" else "Kirim", fontWeight = FontWeight.Bold)
            }
        }
    }
    // Semua tepi + pojok bisa diseret kayak jendela sistem:
    // atas/bawah ubah tinggi, kiri/kanan ubah lebar, pojok
    // dua-duanya. Geter saat mulai, garis ungu selama resize.
    // Tepi atas
    Box(
        modifier = Modifier.align(Alignment.TopCenter)
            .fillMaxWidth(0.7f).height(22.dp).resizeHandle(top = true),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(width = 44.dp, height = 5.dp).background(
            if (resizing) BubbleAccent else BubbleMuted, RoundedCornerShape(999.dp)))
    }
    // Tepi bawah
    Box(
        modifier = Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth(0.7f).height(22.dp).resizeHandle(bottom = true),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(width = 44.dp, height = 5.dp).background(
            if (resizing) BubbleAccent else BubbleMuted, RoundedCornerShape(999.dp)))
    }
    // Tepi kiri
    Box(
        modifier = Modifier.align(Alignment.CenterStart)
            .fillMaxHeight(0.7f).width(22.dp).resizeHandle(left = true),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(width = 5.dp, height = 44.dp).background(
            if (resizing) BubbleAccent else BubbleMuted, RoundedCornerShape(999.dp)))
    }
    // Tepi kanan
    Box(
        modifier = Modifier.align(Alignment.CenterEnd)
            .fillMaxHeight(0.7f).width(22.dp).resizeHandle(right = true),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(width = 5.dp, height = 44.dp).background(
            if (resizing) BubbleAccent else BubbleMuted, RoundedCornerShape(999.dp)))
    }
    // Pojok: seret diagonal ubah lebar + tinggi sekaligus.
    Box(Modifier.align(Alignment.TopStart).size(28.dp)
        .resizeHandle(left = true, top = true))
    Box(Modifier.align(Alignment.TopEnd).size(28.dp)
        .resizeHandle(right = true, top = true))
    Box(Modifier.align(Alignment.BottomStart).size(28.dp)
        .resizeHandle(left = true, bottom = true))
    Box(Modifier.align(Alignment.BottomEnd).size(28.dp)
        .resizeHandle(right = true, bottom = true))
    }
    }
}
