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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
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
import com.you.ai.ui.AgentStore
import com.you.ai.ui.LocalGroupMessage
import com.you.ai.ui.GroupCard
import com.you.ai.ui.CreateGroupDialog
import com.you.ai.ui.GridDock
import com.you.ai.ui.NfdGroupChat
import com.you.ai.ui.NfdTheme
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
     * v0.1.52 (Bos): resize panel chat balik tepi atas/bawah
     * saja seperti v0.1.49, pojokan dihapus. BubbleMetadata
     * cuma bisa minta tinggi jendela ke sistem (lebar jendela
     * diatur sistem, tidak bisa di-resize user langsung), jadi
     * cara kerjanya disalin: jendela diminta setinggi layar +
     * transparan, panel chat di dalamnya yang ukuran dan
     * posisinya berubah langsung saat tepi atas/bawah diseret.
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
        // v0.1.50 (Bos): setting Kecil/Sedang/Besar dihapus,
        // default awal 78% layar, sesudah itu resize seret tepi atas/bawah.
        return (screenDp * 0.78f).toInt()
    }

    fun panelOffsetDp(context: Context): Int = runCatching {
        context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
            .getInt("panel_offset_dp_v4", 0)
    }.getOrDefault(0).coerceAtLeast(0)

    fun savePanelSize(context: Context, heightDp: Int, offsetDp: Int) {
        runCatching {
            val screenDp = screenHeightDp(context)
            context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
                .edit()
                .putInt("panel_height_dp_v4", heightDp.coerceIn(240, maxOf(240, screenDp)))
                .putInt("panel_offset_dp_v4", offsetDp.coerceAtLeast(0))
                .remove("panel_width_dp_v5")
                .remove("panel_offset_x_dp_v5")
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
                group.privateAccountId?.startsWith("bridge:") == true -> {
                    sendBridge(context, group, PrivateBridge.encode(group.name, outgoing), settings)
                }
                group.privateAccountId == null && group.transportMode == "bridge" -> {
                    sendBridge(context, group, outgoing, settings)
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
        // v0.1.68 (Bos: panel belakang jangan kek kemaren,
        // jangan kosong tembus): latar jendela OPAK, bukan
        // transparan — area di luar panel tidak tembus ke
        // app belakang.
        runCatching {
            window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(0xFF171423.toInt())
            )
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        setContent {
          // v0.1.52 (Bos): panel bubble samain kayak chat di app —
          // tema app yang sama, bukan tema mini sendiri.
          NfdTheme {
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
    onBack: () -> Unit,
    // v0.1.59 (Bos coba pakai Orbis): panel overlay sendiri —
    // panel mengisi jendela overlay persis, resize 1 panah
    // pojok bawah kanan lewat onOverlayResize (dx, dy, lepas).
    overlayPanel: Boolean = false,
    onOverlayResize: ((Float, Float, Boolean) -> Unit)? = null,
    // v0.1.62 (Bos: ikon Orbis muncul, cuma pesan bubble-nya
    // ilang): pesan grup masuk -> panel langsung buka chat
    // grup itu tampilkan pesannya, bukan daftar GRUP.
    // resetKey berubah tiap pesan masuk biar panel yang sudah
    // kebuka ikut pindah ke chat pesan terbaru.
    openChatDirectly: Boolean = false,
    resetKey: Int = 0
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // v0.1.35 (Bos): back di chat bubble kembali ke daftar chat
    // di dalam bubble (seperti di app), bubble tidak hilang.
    var currentGroupId by remember(groupId, resetKey) { mutableStateOf(groupId) }
    var currentGroupName by remember(groupId, resetKey) { mutableStateOf(groupName) }
    // v0.1.53 (Bos screenshot daftar GRUP app: masuknya sini
    // ajh) — klik bubble langsung masuk daftar GRUP saja.
    // v0.1.62: kecuali dibuka dari pesan grup masuk
    // (openChatDirectly) — langsung chat grup itu.
    var showList by remember(groupId, resetKey) {
        mutableStateOf(!openChatDirectly || groupId == null)
    }
    var messages by remember(currentGroupId) { mutableStateOf<List<LocalGroupMessage>>(emptyList()) }
    // v0.1.53 (Bos): daftar chat di panel bubble sama persis
    // daftar chat di app (kartu GroupCard yang sama: PP, nama,
    // preview pesan, waktu, badge belum-dibaca).
    var listGroups by remember { mutableStateOf<List<LocalGroup>>(emptyList()) }
    var listMessages by remember { mutableStateOf<List<LocalGroupMessage>>(emptyList()) }
    var showCreateGroup by remember { mutableStateOf(false) }
    val tampilanPrefs = remember {
        context.getSharedPreferences("elixir_tampilan", Context.MODE_PRIVATE)
    }
    var gridCols by remember {
        mutableStateOf(tampilanPrefs.getInt("grup_grid_cols", 1).coerceIn(1, 3))
    }
    var currentGroup by remember(currentGroupId) { mutableStateOf<LocalGroup?>(null) }
    val bubbleAccounts = remember {
        runCatching { AccountRepository(context).loadAccounts() }.getOrDefault(emptyList())
    }
    val bubbleAgents = remember {
        runCatching { AgentStore.load(context) }.getOrDefault(emptyList())
    }
    var draft by remember(currentGroupId) { mutableStateOf("") }
    // v0.1.41 (Bos): fokus input Balas awet — pesan baru masuk
    // (reload 3 detik) tidak boleh bikin keyboard/fokus hilang.
    val replyFocus = remember { FocusRequester() }
    var replyFocused by remember { mutableStateOf(false) }
    var sending by remember(currentGroupId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    // v0.1.52 (Bos): resize panel balik tepi atas/bawah saja
    // seperti v0.1.49, geter saat mulai, ukuran tersimpan.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    // v0.1.68 (Bos: jangan kosong tembus): panel sistem
    // mengisi penuh jendela bubble tiap dibuka (offset 0,
    // tinggi layar, di-clamp tinggi jendela saat gambar) —
    // tidak ada area kosong di bawah panel seperti
    // v0.1.53-58. Resize tepi atas/bawah tetap bisa seret
    // selama panel kebuka; latar di luar panel opak.
    var panelHeightDp by remember {
        mutableFloatStateOf(
            if (overlayPanel) BubbleChat.panelHeightDp(context).toFloat()
            else screenHeightDp.toFloat()
        )
    }
    var panelOffsetDp by remember {
        mutableFloatStateOf(
            if (overlayPanel) BubbleChat.panelOffsetDp(context).toFloat()
            else 0f
        )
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
            context, panelHeightDp.toInt(), panelOffsetDp.toInt()
        )
    }
    // Seret tepi atas/bawah: sisi seberang tetap, kayak
    // resize jendela sistem. dy dalam dp.
    fun applyResize(dy: Float, top: Boolean, bottom: Boolean) {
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
        top: Boolean = false, bottom: Boolean = false
    ): Modifier = this.pointerInput(top, bottom) {
        detectDragGestures(
            onDragStart = { resizing = true; vibrate() },
            onDragEnd = { resizing = false; savePanel() },
            onDragCancel = { resizing = false; savePanel() },
            onDrag = { change, drag ->
                change.consume()
                applyResize(
                    with(density) { drag.y.toDp().value },
                    top, bottom
                )
            }
        )
    }

    fun reload() {
        val repo = GroupRepository(context)
        listGroups = repo.loadGroups()
        listMessages = repo.loadMessages()
        if (currentGroupId == null) return
        currentGroup = listGroups.firstOrNull { it.id == currentGroupId }
        // Sama seperti app: semua pesan grup urut waktu.
        messages = listMessages
            .filter { it.groupId == currentGroupId }
            .sortedBy { it.epochMs }
    }

    // v0.1.66 (Bos: bubble chat gw ngga masuk): resetKey
    // berubah tiap pesan masuk — reload langsung saat itu
    // juga, jangan nunggu loop 3 detik / ganti grup. Panel
    // Orbis sekarang persisten (tidak recreate window),
    // jadi state ini yang membawa pesan baru masuk panel.
    LaunchedEffect(currentGroupId, resetKey) {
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

    // Luar panel transparan: klik area luar panel = tutup panel
    // balik ikon bubble, seperti jendela sistem.
    // v0.1.51 (Bos screenshot kotak merah area bawah panel: itu
    // yang diklik, area transparan jangan memblokir layar):
    // deteksi sentuh TURUN di luar batas panel pada pass Initial
    // dan langsung tutup saat jari menyentuh — cara lama
    // detectTapGestures di induk tidak pernah sampai (ketelan
    // panel/anak), jadi area transparan memblokir layar tanpa
    // menutup apa pun. Sentuh di dalam panel tidak diganggu.
    BoxWithConstraints(
        modifier = if (overlayPanel) Modifier.fillMaxSize() else Modifier
            .fillMaxSize()
            // v0.1.68 (Bos): latar belakang panel opak penuh,
            // tidak kosong tembus ke app belakang.
            .background(BubbleBg)
            .pointerInput(panelOffsetDp, panelHeightDp) {
                val topPx = panelOffsetDp.dp.toPx()
                val bottomPx = topPx + panelHeightDp.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val down = event.changes.firstOrNull {
                            it.pressed && !it.previousPressed
                        } ?: continue
                        val pos = down.position
                        if (pos.y < topPx || pos.y > bottomPx) {
                            onBack()
                        }
                    }
                }
            }
    ) {
    val availableHeight = maxHeight
    Box(
        modifier = (if (overlayPanel) Modifier.fillMaxSize() else Modifier
            .align(Alignment.TopCenter)
            .offset(y = panelOffsetDp.dp)
            .fillMaxWidth()
            .height(minOf(panelHeightDp.dp, availableHeight)))
            .clip(RoundedCornerShape(20.dp))
            .background(BubbleBg, RoundedCornerShape(20.dp))
            .border(
                if (resizing) 2.dp else 1.dp,
                if (resizing) BubbleAccent else BubblePanel,
                RoundedCornerShape(20.dp)
            )
    ) {
    // v0.1.52 (Bos): panel bubble = chat di app persis
    // (NfdGroupChat yang sama: header PP/nama/sedang bekerja,
    // chip anggota, pesan avatar, composer +/mic/kirim).
    // Bubble tidak dihapus, resize atas/bawah saja.
    val appGroup = currentGroup
    if (!showList && appGroup != null) {
        val pendingRuns by RelayRunStore.pendingRuns.collectAsState()
        val relayRunning = pendingRuns.any { it.groupId == appGroup.id } ||
            RelayRunStore.load(context)?.groupId == appGroup.id
        NfdGroupChat(
            group = appGroup,
            messages = messages,
            accounts = bubbleAccounts,
            agents = bubbleAgents,
            relayRunning = relayRunning,
            relayStatusText = "",
            onBack = { showList = true },
            onSend = { text, reply ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        BubbleReplySender.send(context, appGroup, text, reply)
                    }
                    reload()
                }
            },
            onToggleQa = { enabled ->
                val repo = GroupRepository(context)
                repo.saveGroups(repo.loadGroups().map {
                    if (it.id == appGroup.id) it.copy(qaMode = enabled) else it
                })
                reload()
            },
            onEditMessage = { message, text ->
                if (message.senderId == "user" && text.isNotBlank()) {
                    val repo = GroupRepository(context)
                    repo.saveMessages(repo.loadMessages().map {
                        if (it.id == message.id) it.copy(text = text.trim()) else it
                    })
                    reload()
                }
            },
            onDeleteMessage = { message ->
                if (message.senderId == "user") {
                    val repo = GroupRepository(context)
                    repo.saveMessages(repo.loadMessages().filterNot { it.id == message.id })
                    reload()
                }
            },
            onStopRelay = {
                RelayRunStore.clearQueue(context)
                RelayRunStore.clear(context)
                AutoRelayService.requestStop(context)
            },
            onSendMarkerText = { marker ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        TeamStore.sendMarker(context, marker)
                        BubbleReplySender.send(
                            context, appGroup, marker,
                            appendLocalMessage = false
                        )
                    }
                    reload()
                }
            },
            onAttachAction = { onOpenApp() },
            onCreatePoll = { question, options ->
                val marker = TeamStore.addPoll(
                    context, appGroup.id, appGroup.name, question, options
                )
                if (marker != null) {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            TeamStore.sendMarker(context, marker)
                            BubbleReplySender.send(
                                context, appGroup, marker,
                                appendLocalMessage = false
                            )
                        }
                        reload()
                    }
                }
            },
            onDeletePoll = { pollId ->
                val marker = TeamStore.deletePoll(context, pollId, appGroup.name)
                if (marker != null) {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            TeamStore.sendMarker(context, marker)
                            BubbleReplySender.send(
                                context, appGroup, marker,
                                appendLocalMessage = false
                            )
                        }
                        reload()
                    }
                }
            },
            onSetTransportMode = { mode ->
                val repo = GroupRepository(context)
                repo.saveGroups(repo.loadGroups().map {
                    if (it.id == appGroup.id) it.copy(transportMode = mode) else it
                })
                reload()
            },
            onSetRelayRounds = { rounds ->
                val repo = GroupRepository(context)
                repo.saveGroups(repo.loadGroups().map {
                    if (it.id == appGroup.id) {
                        it.copy(relayEnabled = rounds > 0, relayRounds = rounds.coerceAtLeast(1))
                    } else it
                })
                reload()
            },
            onOpenAccount = { onOpenApp() },
            showMemberChips = false
        )
    } else {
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
                onClick = { if (showList) onBack() else showList = true },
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
                // v0.1.51 (Bos): indikator sedang bekerja di header
                // bawah nama panel bubble juga — lari/antre relay
                // grup ini, hilang sendiri saat selesai.
                val pendingRuns by RelayRunStore.pendingRuns.collectAsState()
                val bubbleWorking = !showList &&
                    pendingRuns.any { it.groupId == currentGroupId }
                var bubbleDotTick by remember { mutableStateOf(0) }
                LaunchedEffect(bubbleWorking) {
                    while (bubbleWorking) {
                        delay(400)
                        bubbleDotTick = (bubbleDotTick + 1) % 4
                    }
                }
                Text(
                    if (showList) "GRUP" else currentGroupName,
                    color = BubbleText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (!showList) Text(
                    when {
                        bubbleWorking ->
                            "● sedang bekerja" + ".".repeat(bubbleDotTick)
                        else -> BubbleChat.sourceDetail(headerGroup)
                    },
                    color = if (bubbleWorking) BubbleAccent else BubbleMuted,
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
            // v0.1.53 (Bos screenshot daftar GRUP app: masuknya
            // sini ajh, tampilan sama persis) — daftar GRUP saja
            // seperti halaman GRUP di app: chip + Buat grup,
            // dock grid 1/2/3 (pilihan sama dengan app), kartu
            // GroupCard yang sama (PP, nama, preview pesan
            // terakhir, jam, badge), urutan pin lalu pesan
            // terakhir terbaru. Composer tidak tampil di daftar.
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Spacer(modifier = Modifier.weight(1f))
                GridDock(
                    gridCols = gridCols,
                    onPick = {
                        gridCols = it
                        tampilanPrefs.edit().putInt("grup_grid_cols", it).apply()
                    }
                )
            }
            val lastEpoch = listMessages.groupBy { it.groupId }
                .mapValues { (_, msgs) -> msgs.maxOf { it.epochMs } }
            val visibleGroups = listGroups.filter {
                it.privateAccountId == null
            }.sortedWith(
                compareByDescending<LocalGroup> { it.pinned }
                    .thenByDescending { lastEpoch[it.id] ?: 0L }
                    .thenBy { it.name }
            )
            val pendingRuns by RelayRunStore.pendingRuns.collectAsState()
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(
                    if (gridCols == 1) 8.dp else 14.dp
                )
            ) {
                if (visibleGroups.isEmpty()) {
                    item {
                        Text("Belum ada grup.",
                            color = BubbleMuted, fontSize = 14.sp)
                    }
                }
                items(visibleGroups.chunked(gridCols),
                    key = { row -> row.joinToString(",") { it.id } }) { rowGroups ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowGroups.forEach { group ->
                            val groupMessages =
                                listMessages.filter { it.groupId == group.id }
                            GroupCard(
                                modifier = Modifier.weight(1f),
                                group = group,
                                lastMessage = groupMessages
                                    .maxByOrNull { it.epochMs },
                                unreadCount = GroupReadStore.unreadCount(
                                    context, group.id, groupMessages
                                ),
                                accounts = bubbleAccounts,
                                relayRunning = pendingRuns
                                    .any { it.groupId == group.id },
                                onOpenGroupChat = { opened, _ ->
                                    currentGroupId = opened.id
                                    currentGroupName = opened.name
                                    showList = false
                                    GroupChatNavigation
                                        .saveLastOpenedGroup(context, opened.id)
                                },
                                onLongPress = { onOpenApp() },
                                onOpenMenu = { onOpenApp() },
                                gridCols = gridCols
                            )
                        }
                        repeat(gridCols - rowGroups.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            if (showCreateGroup) {
                CreateGroupDialog(
                    accounts = bubbleAccounts,
                    onDismiss = { showCreateGroup = false },
                    onCreate = { name, memberIds ->
                        showCreateGroup = false
                        val repo = GroupRepository(context)
                        val group = LocalGroup(
                            id = repo.newGroupId(),
                            name = name.trim(),
                            memberIds = memberIds,
                            createdAtEpochMs = System.currentTimeMillis()
                        )
                        repo.saveGroups(repo.loadGroups() + group)
                        reload()
                    }
                )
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
                            .widthIn(max = 320.dp)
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

        // v0.1.53 (Bos): composer Balas/Kirim hanya di dalam
        // chat, tidak tampil di daftar chat.
        if (!showList) Row(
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
    }
    if (overlayPanel) {
        // v0.1.59 (Bos coba pakai Orbis): 1 panah pojok bawah
        // kanan saja, seret resize lebar+tinggi + geter.
        // Satu grip = satu update jendela, tanpa dobel.
        Box(
            modifier = Modifier.align(Alignment.BottomEnd)
                .size(48.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { resizing = true; vibrate() },
                        onDragEnd = {
                            resizing = false
                            onOverlayResize?.invoke(0f, 0f, true)
                        },
                        onDragCancel = {
                            resizing = false
                            onOverlayResize?.invoke(0f, 0f, true)
                        },
                        onDrag = { change, drag ->
                            change.consume()
                            onOverlayResize?.invoke(
                                with(density) { drag.x.toDp().value },
                                with(density) { drag.y.toDp().value },
                                false
                            )
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                "\u2198",
                color = if (resizing) BubbleAccent else BubbleMuted,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
    } else {
    // v0.1.52 (Bos): resize tepi atas/bawah saja seperti
    // v0.1.49, pojokan + panah pojok dihapus. Garis pegangan
    // kecil tengah tepi, geter tetap.
    Box(
        modifier = Modifier.align(Alignment.TopCenter)
            .offset(y = panelOffsetDp.dp)
            .fillMaxWidth().height(26.dp)
            .resizeHandle(top = true),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.size(width = 44.dp, height = 5.dp)
                .background(
                    if (resizing) BubbleAccent else BubbleMuted,
                    RoundedCornerShape(999.dp)
                )
        )
    }
    Box(
        modifier = Modifier.align(Alignment.TopCenter)
            .offset(
                y = (panelOffsetDp +
                    minOf(panelHeightDp, availableHeight.value) - 26f).dp
            )
            .fillMaxWidth().height(26.dp)
            .resizeHandle(bottom = true),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.size(width = 44.dp, height = 5.dp)
                .background(
                    if (resizing) BubbleAccent else BubbleMuted,
                    RoundedCornerShape(999.dp)
                )
        )
    }
    }
    }
}
}
