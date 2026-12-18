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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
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
    // v0.1.70 (Bos: bubble ngga jalan): id segar v10 — bubble
    // percakapan lama yang pernah dibuang/dimatikan sistem
    // tidak nyangkut, percakapan dianggap baru lagi.
    fun shortcutId(groupId: String): String = "youai_group_v10_$groupId"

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

    fun screenHeightDp(context: Context): Int = runCatching {
        val metrics = context.resources.displayMetrics
        (metrics.heightPixels / metrics.density).toInt()
    }.getOrDefault(900)

    /**
     * v0.1.71 (Bos: ukuran bubble bikin slide saja): tinggi
     * jendela bubble dari slider persen layar (desiredHeight),
     * menggantikan pilihan Kecil/Sedang/Besar v0.1.69.
     * Panel mengisi jendela persis, tidak ada kosong bawah.
     */
    fun bubbleHeightDp(context: Context): Int =
        (screenHeightDp(context) * bubbleSizePercent(context) / 100f).toInt()

    /** Persen tinggi layar 50–100; pilihan lama dimigrasi. */
    fun bubbleSizePercent(context: Context): Int =
        runCatching {
            val prefs = context.getSharedPreferences(
                "youai_bubble", Context.MODE_PRIVATE
            )
            if (prefs.contains("bubble_size_percent")) {
                prefs.getInt("bubble_size_percent", 78)
            } else when (prefs.getString("bubble_size", "sedang")) {
                "kecil" -> 55
                "besar" -> 100
                else -> 78
            }.coerceIn(50, 100)
        }.getOrDefault(78)

    fun setBubbleSizePercent(context: Context, percent: Int) {
        runCatching {
            context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
                .edit()
                .putInt("bubble_size_percent", percent.coerceIn(50, 100))
                .remove("bubble_size")
                // Bersihkan sisa ukuran custom resize lama.
                .remove("bubble_height_dp_v2")
                .remove("bubble_height_dp_v3")
                .remove("panel_height_dp_v4")
                .remove("panel_offset_dp_v4")
                .remove("panel_width_dp_v5")
                .remove("panel_offset_x_dp_v5")
                .commit()
        }
    }

    /**
     * v0.1.34 (Bos): ikon bubble bundar — logo robot di-crop
     * lingkaran, luar lingkaran transparan, tanpa kotak putih.
     * Adaptive bitmap supaya sistem tidak menaruhnya di bg putih.
     */
    fun bubbleIcon(
        context: Context,
        groupId: String? = null,
        groupName: String? = null
    ): IconCompat {
        // v0.1.77 (Bos): ikon bubble sistem pakai foto yang
        // sama dengan panel/app (resolver ProfilePhotoStore),
        // bukan robot statis terus. Gagal baca foto -> robot.
        val photoUri = ProfilePhotoStore.resolveAvatarUri(
            context,
            label = groupName.orEmpty(),
            photoKey = groupId?.let { "grup-$it" }
        )
        val photoBitmap = photoUri?.let { uriString ->
            runCatching {
                val raw = when {
                    uriString.startsWith("content://") ||
                        uriString.startsWith("file://") ->
                        context.contentResolver
                            .openInputStream(Uri.parse(uriString))
                            ?.use { android.graphics.BitmapFactory.decodeStream(it) }
                    uriString.startsWith("/") ->
                        android.graphics.BitmapFactory.decodeFile(uriString)
                    else -> null
                } ?: return@runCatching null
                val side = minOf(raw.width, raw.height)
                android.graphics.Bitmap.createBitmap(
                    raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side
                )
            }.getOrNull()
        }
        if (photoBitmap != null) {
            return IconCompat.createWithAdaptiveBitmap(photoBitmap)
        }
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
                    context, listOf("youai_group_$groupId", "youai_group_v2_$groupId", "youai_group_v3_$groupId", "youai_group_v4_$groupId", "youai_group_v5_$groupId", "youai_group_v6_$groupId", "youai_group_v7_$groupId", "youai_group_v8_$groupId", "youai_group_v9_$groupId")
                )
            }
            val shortcut = ShortcutInfoCompat.Builder(context, shortcutId(groupId))
                .setShortLabel(groupName.ifBlank { "Grup" })
                .setLongLabel(groupName.ifBlank { "Grup Youai" })
                .setIcon(bubbleIcon(context, groupId, groupName))
                .setIntent(bubbleIntent(context, groupId, groupName))
                .setLongLived(true)
                // v0.1.33: shortcut percakapan wajib Person, tanpa
                // ini sistem tidak menganggapnya percakapan bubble.
                .setPerson(
                    androidx.core.app.Person.Builder()
                        .setName(groupName.ifBlank { "Grup" })
                        .setKey(shortcutId(groupId))
                        .setIcon(bubbleIcon(context, groupId, groupName))
                        .build()
                )
                .setCategories(setOf("android.shortcut.conversation"))
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
        }.onFailure { error ->
            // v0.1.70: shortcut gagal = bubble tidak muncul,
            // jangan senyap.
            RelayLog.add(
                "BUBBLE",
                "pushShortcut $groupName gagal: " +
                    (error.message ?: error.javaClass.simpleName)
            )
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
            bubbleIcon(context, groupId, groupName)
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

    /**
     * v0.1.73 (Bos paket Kelola): Kelola di-anchor di header
     * dalam panel — ketuk membuka setelan bubble app ini
     * (tujuan sama tombol Kelola sistem; bar sistem di bawah
     * panel itu UI Android, app tidak bisa memindah/
     * menghilangkannya).
     */
    fun openManageSettings(context: Context) {
        val bubbleSettings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS)
                .putExtra(
                    android.provider.Settings.EXTRA_APP_PACKAGE,
                    context.packageName
                )
        } else null
        val opened = bubbleSettings != null && runCatching {
            context.startActivity(
                bubbleSettings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(
                            android.provider.Settings.EXTRA_APP_PACKAGE,
                            context.packageName
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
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
        // v0.1.78 (Bos: bg belakang panel ganggu): panel
        // sekarang bisa di-resize lebih kecil dari jendela,
        // jadi latar jendela TRANSPARAN — yang kelihatan
        // cuma panelnya melayang, bukan kotak bg besar.
        runCatching {
            window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(0x00000000)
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
    // v0.1.62 (Bos: ikon Orbis muncul, cuma pesan bubble-nya
    // ilang): pesan grup masuk -> panel langsung buka chat
    // grup itu tampilkan pesannya, bukan daftar GRUP.
    // resetKey berubah tiap pesan masuk biar panel yang sudah
    // kebuka ikut pindah ke chat pesan terbaru.
    openChatDirectly: Boolean = false,
    resetKey: Int = 0,
    // v0.2.5 (Bos): tombol close panel, bubble ikut hilang.
    onClose: () -> Unit = onBack,
    onPanelSize: (Float, Float) -> Unit = { _, _ -> }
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
        mutableStateOf(4)
    }
    var currentGroup by remember(currentGroupId) { mutableStateOf<LocalGroup?>(null) }
    // v0.1.73: akun/agen panel dimuat ulang tiap marker PP
    // berubah (revision) — dulu remember sekali, panel
    // memegang avatarUri basi selamanya.
    val photoRevision = ProfilePhotoStore.revision
    val bubbleAccounts = remember(photoRevision) {
        runCatching { AccountRepository(context).loadAccounts() }.getOrDefault(emptyList())
    }
    val bubbleAgents = remember(photoRevision) {
        runCatching { AgentStore.load(context) }.getOrDefault(emptyList())
    }
    // v0.1.73: draft composer panel awet rotasi/minimize.
    var draft by rememberSaveable(currentGroupId) { mutableStateOf("") }
    // v0.1.41 (Bos): fokus input Balas awet — pesan baru masuk
    // (reload 3 detik) tidak boleh bikin keyboard/fokus hilang.
    val replyFocus = remember { FocusRequester() }
    var replyFocused by remember { mutableStateOf(false) }
    var sending by remember(currentGroupId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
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

    // v0.1.76 (Bos: panel kebesaran, ngga bisa di-resize
    // sesuka gw): panel bisa ditarik dari handle pojok
    // kanan bawah — lebar+tinggi panel berubah, ukuran
    // kesimpan, text+icon ikut mengecil proporsional
    // (density scaling dari ukuran panel, bukan jendela).
    // Jendela bubble tetap dari slider ukuran; area di
    // luar panel opak warna dasar, tidak tembus.
    val bubblePrefs = remember {
        context.getSharedPreferences("youai_bubble", Context.MODE_PRIVATE)
    }
    var panelWFrac by remember {
        mutableFloatStateOf(
            bubblePrefs.getFloat("panel_w_frac_v6", 1f).coerceIn(0.22f, 1f)
        )
    }
    // v0.1.84 (Bos): klik tahan panel -> getar -> border
    // resize keluar. Di luar mode resize border samar dan
    // handle sembunyi.
    var resizeMode by remember { mutableStateOf(false) }
    // v0.1.90 (Bos: ngga bisa dikunci kah?): ukuran panel bisa
    // dikunci. Ketuk 2x bagian atas panel = kunci/buka kunci.
    // Terkunci: klik tahan tidak membuka mode resize, ukuran
    // panel tetap. Status kesimpan.
    var panelLocked by remember {
        mutableStateOf(bubblePrefs.getBoolean("panel_locked", false))
    }
    val haptic = LocalHapticFeedback.current
    var panelHFrac by remember {
        mutableFloatStateOf(
            bubblePrefs.getFloat("panel_h_frac_v6", 1f).coerceIn(0.12f, 1f)
        )
    }
    // v0.2.3 (Bos): ukuran panel kesimpan terus tiap berubah,
    // ditutup-dibuka tidak balik semula.
    LaunchedEffect(panelWFrac, panelHFrac) {
        onPanelSize(panelWFrac, panelHFrac)
        bubblePrefs.edit()
            .putFloat("panel_w_frac_v6", panelWFrac)
            .putFloat("panel_h_frac_v6", panelHFrac)
            .commit()
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // v0.1.73: composer dikunci IME insets — panel
            // menyusut di atas keyboard (adjustResize),
            // composer tetap dasar, tidak crop/reset.
            .imePadding()
    ) {
    val baseDensity = LocalDensity.current
    // v0.1.80 (Bos: layout kurang stabil): skala dikuantisasi
    // per 0,02 supaya text/icon tidak reflow tiap piksel drag.
    val panelScale = (minOf(
        (maxHeight.value * panelHFrac) / 640f,
        (maxWidth.value * panelWFrac) / 400f
    ).coerceIn(0.4f, 1f) * 50f).toInt() / 50f
    val panelMaxW = maxWidth
    val panelMaxH = maxHeight
    Box(modifier = Modifier.fillMaxSize()) {
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .width(panelMaxW * panelWFrac)
            .height(panelMaxH * panelHFrac)
            .clip(RoundedCornerShape(20.dp))
            .background(BubbleBg, RoundedCornerShape(20.dp))
            .border(
                if (resizeMode) 2.dp else 1.dp,
                if (resizeMode) BubbleAccent else BubblePanel,
                RoundedCornerShape(20.dp)
            )
    ) {
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density * panelScale,
            fontScale = baseDensity.fontScale
        )
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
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
            showMemberChips = false,
            onManageClick = { BubbleChat.openManageSettings(context) },
            imeTranslationEnabled = false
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
            // v0.3.8 (Bos): Buka Youai ganti tombol kembali.
            Button(
                onClick = onOpenApp,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BubblePanel,
                    contentColor = BubbleAccent
                ),
                shape = RoundedCornerShape(999.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 10.dp, vertical = 0.dp
                )
            ) {
                Text("YouAi", fontSize = 13.sp)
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
                    if (showList) "CHAT" else currentGroupName,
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
            Spacer(modifier = Modifier.size(28.dp))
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
                                gridCols = gridCols,
                                compact = true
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
    }
    // v0.3.18 (Bos): ikon minimize + close selalu muncul
    // pojok kanan atas panel, ganti Kelola.
    Row(
        modifier = Modifier.align(Alignment.TopEnd)
            .padding(end = 8.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
                Box(
                    modifier = Modifier.size(28.dp)
                        .background(BubblePanel, RoundedCornerShape(999.dp))
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { onBack() })
                        },
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_panel_minimize),
                        contentDescription = "Minimize",
                        modifier = Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    )
                }
                Box(
                    modifier = Modifier.size(28.dp)
                        .background(BubblePanel, RoundedCornerShape(999.dp))
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { onClose() })
                        },
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_panel_close),
                        contentDescription = "Close",
                        modifier = Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    )
                }
            }

    // Strip atas panel: klik tahan di sini masuk mode resize.
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .width(
                (panelMaxW * panelWFrac * 0.55f)
                    .coerceAtLeast(72.dp)
            )
            .height(56.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    // v0.2.0 (Bos: ngga bisa resize): ketuk strip
                    // sekali juga masuk mode resize, ngga wajib
                    // klik tahan.
                    onTap = {
                        if (!panelLocked) {
                            haptic.performHapticFeedback(
                                HapticFeedbackType.LongPress
                            )
                            resizeMode = !resizeMode
                        }
                    },
                    onLongPress = {
                        if (!panelLocked) {
                            haptic.performHapticFeedback(
                                HapticFeedbackType.LongPress
                            )
                            resizeMode = !resizeMode
                        }
                    },
                    onDoubleTap = {
                        haptic.performHapticFeedback(
                            HapticFeedbackType.LongPress
                        )
                        panelLocked = !panelLocked
                        if (panelLocked) resizeMode = false
                        bubblePrefs.edit()
                            .putBoolean("panel_locked", panelLocked)
                            .commit()
                    }
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        // v0.1.97 (Bos): strip atas dikasih garis kelihatan
        // biar ketahuan area klik tahan resize / ketuk 2x kunci.
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .width(56.dp)
                .height(5.dp)
                .background(
                    if (resizeMode) BubbleAccent
                    else BubbleAccent.copy(alpha = 0.55f),
                    RoundedCornerShape(999.dp)
                )
        )
    }

    if (panelLocked) {
        // v0.3.28 (Bos video v0.3.24: panel ngga bisa
        // dikecilin): kalau ternyata terkunci, kasih tahu
        // jelas + cara bukanya, bukan ikon kunci kecil saja.
        Text(
            "🔒 terkunci — ketuk 2x strip atas buat buka",
            color = BubbleText,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 58.dp)
                .background(BubblePanel, RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
    } // CompositionLocalProvider (density panel)
    } // Box panel

    // v0.3.28 (Bos video v0.3.24: panel ngga bisa dikecilin):
    // handle tepi/pojok SEKARANG di luar Box panel, sejajar
    // tepi panel asli. Dulu handle di dalam panel tapi rumus
    // padding-nya buat di luar panel, jadi pas panel
    // mengecil handle lari menjauh 2x lebih cepat dari jari
    // dan drag lepas terus — panel terasa ngga bisa dikecilin.
    // Di sini tepi panel bergerak persis sejauh jari:
    // panel di tengah, lebar berubah 2x geseran tepi,
    // tinggi berubah 1x geseran tepi bawah.
    if (!panelLocked) {
        var edgeStartW by remember { mutableFloatStateOf(1f) }
        var edgeStartH by remember { mutableFloatStateOf(1f) }
        fun savePanelSize() {
            bubblePrefs.edit()
                .putFloat("panel_w_frac_v6", panelWFrac)
                .putFloat("panel_h_frac_v6", panelHFrac)
                .commit()
        }
        val edgeW = minOf(32.dp, panelMaxW * panelWFrac / 4f)
        val edgeH = minOf(36.dp, panelMaxH * panelHFrac / 4f)
        val sideH = (panelMaxH * panelHFrac - 64.dp)
            .coerceAtLeast(0.dp)
        // Tepi kiri: lebar (tarik kiri = membesar)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(
                    start = (panelMaxW * (1f - panelWFrac) / 2f)
                        .coerceAtLeast(0.dp),
                    top = 64.dp
                )
                .width(edgeW)
                .height(sideH)
                .pointerInput(panelMaxW) {
                    detectDragGestures(
                        onDragStart = { edgeStartW = panelWFrac },
                        onDragEnd = { savePanelSize() },
                        onDragCancel = { savePanelSize() }
                    ) { change, dragAmount ->
                        change.consume()
                        panelWFrac = (edgeStartW -
                            dragAmount.x / panelMaxW.toPx() * 2f)
                            .coerceIn(0.22f, 1f)
                        edgeStartW = panelWFrac
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            if (resizeMode) Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(56.dp)
                    .background(
                        BubbleAccent, RoundedCornerShape(999.dp)
                    )
            )
        }
        // Tepi kanan: lebar (tarik kiri = mengecil)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    end = (panelMaxW * (1f - panelWFrac) / 2f)
                        .coerceAtLeast(0.dp),
                    top = 64.dp
                )
                .width(edgeW)
                .height(sideH)
                .pointerInput(panelMaxW) {
                    detectDragGestures(
                        onDragStart = { edgeStartW = panelWFrac },
                        onDragEnd = { savePanelSize() },
                        onDragCancel = { savePanelSize() }
                    ) { change, dragAmount ->
                        change.consume()
                        panelWFrac = (edgeStartW +
                            dragAmount.x / panelMaxW.toPx() * 2f)
                            .coerceIn(0.22f, 1f)
                        edgeStartW = panelWFrac
                    }
                },
            contentAlignment = Alignment.CenterEnd
        ) {
            if (resizeMode) Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(56.dp)
                    .background(
                        BubbleAccent, RoundedCornerShape(999.dp)
                    )
            )
        }
        // Tepi bawah: tinggi (tarik atas = mengecil)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    bottom = (panelMaxH * (1f - panelHFrac))
                        .coerceAtLeast(0.dp)
                )
                .width(panelMaxW * panelWFrac)
                .height(edgeH)
                .pointerInput(panelMaxH) {
                    detectDragGestures(
                        onDragStart = { edgeStartH = panelHFrac },
                        onDragEnd = { savePanelSize() },
                        onDragCancel = { savePanelSize() }
                    ) { change, dragAmount ->
                        change.consume()
                        panelHFrac = (edgeStartH +
                            dragAmount.y / panelMaxH.toPx())
                            .coerceIn(0.12f, 1f)
                        edgeStartH = panelHFrac
                    }
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            if (resizeMode) Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(5.dp)
                    .background(
                        BubbleAccent, RoundedCornerShape(999.dp)
                    )
            )
        }
        // Pojok kanan bawah: lebar + tinggi sekaligus.
        // Ketuk dua kali pojok: panel balik penuh.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = (panelMaxW * (1f - panelWFrac) / 2f)
                        .coerceAtLeast(0.dp),
                    bottom = (panelMaxH * (1f - panelHFrac))
                        .coerceAtLeast(0.dp)
                )
                .size(
                    minOf(
                        56.dp,
                        panelMaxW * panelWFrac / 2f,
                        panelMaxH * panelHFrac / 2f
                    )
                )
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        panelWFrac = 1f
                        panelHFrac = 1f
                        savePanelSize()
                    })
                }
                .pointerInput(panelMaxW, panelMaxH) {
                    val winW = with(baseDensity) {
                        panelMaxW.toPx()
                    }
                    val winH = with(baseDensity) {
                        panelMaxH.toPx()
                    }
                    var startW = panelWFrac
                    var startH = panelHFrac
                    var totalX = 0f
                    var totalY = 0f
                    detectDragGestures(
                        onDragStart = {
                            startW = panelWFrac
                            startH = panelHFrac
                            totalX = 0f
                            totalY = 0f
                        },
                        onDragEnd = { savePanelSize() },
                        onDragCancel = { savePanelSize() }
                    ) { change, dragAmount ->
                        change.consume()
                        totalX += dragAmount.x
                        totalY += dragAmount.y
                        panelWFrac = (startW + 2f * totalX / winW)
                            .coerceIn(0.22f, 1f)
                        panelHFrac = (startH + totalY / winH)
                            .coerceIn(0.12f, 1f)
                    }
                },
            contentAlignment = Alignment.BottomEnd
        ) {
            if (resizeMode) Box(
                modifier = Modifier
                    .padding(end = 4.dp, bottom = 4.dp)
                    .size(18.dp)
                    .border(
                        3.dp, BubbleAccent,
                        androidx.compose.foundation.shape.CircleShape
                    )
            )
        }
    }
    } // Box luar
    } // BoxWithConstraints
}
