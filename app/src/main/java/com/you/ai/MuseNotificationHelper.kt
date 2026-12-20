package com.you.ai

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.content.pm.ShortcutManagerCompat

object MuseNotificationHelper {
    const val EXTRA_ACCOUNT_ID = "extra_account_id"
    const val EXTRA_GROUP_ID = "extra_group_id"
    const val EXTRA_MESSAGE_ID = "extra_message_id"
    private const val CHANNEL_MESSAGES = "muse_incoming_messages"
    // v0.1.33: channel grup BARU — channel lama dibuat tanpa
    // setAllowBubbles(true) dan sesudah terbuat app tidak bisa
    // mengubahnya (hanya user), jadi bubble tidak pernah muncul.
    // v0.3.76 (Bos: v0.3.75 bubble tetap ngga muncul kalau
    // app ngga dibuka): BALIK ke channel v3. Di Android 11+
    // setAllowBubbles(true) tidak dihormati; izin bubble mode
    // "chat terpilih" disimpan sistem di conversation channel
    // turunan parent+shortcut. Channel v4 baru di v0.3.75
    // memutus pilihan bubble Bos, jadi notifikasi bisa masuk
    // tapi bubble ditolak sistem. v4 dibersihkan di bawah.
    // v0.3.96 (Bos: heads-up modar): channel BARU v5.
    // Channel yang sudah terbuat di HP tidak bisa dinaikkan
    // importance-nya oleh app — kalau v3 pernah turun
    // (diutak-atik sistem/user), heads-up tidak akan pernah
    // peek lagi walau kode minta HIGH. BubbleMetadata sudah
    // dibuang sejak v0.3.86, jadi ganti channel tidak lagi
    // memutus pilihan bubble seperti kasus v4 dulu.
    private const val CHANNEL_GROUP_BUBBLE = "muse_group_headsup_v6"
    private const val CHANNEL_GROUP_BUBBLE_OLD3 = "muse_group_headsup_v5"
    private const val CHANNEL_GROUP_BUBBLE_OLD = "muse_group_bubble_v4"
    private const val CHANNEL_GROUP_BUBBLE_OLD2 = "muse_group_bubble_v3"
    private const val CHANNEL_APPROVALS = "muse_approvals"
    private const val CHANNEL_MENTIONS = "muse_mentions"
    private const val MAX_RELAY_HISTORY = 7

    private data class RelayTurn(val sender: String, val text: String, val timeMs: Long)

    /** Riwayat giliran per grup (di memori) untuk gaya percakapan notifikasi. */
    private val relayHistories = mutableMapOf<String, MutableList<RelayTurn>>()

    /** Cache avatar notifikasi per warna ring (maks. preset aksen + default). */
    private val avatarCache = mutableMapOf<Int, Bitmap>()

    // v1.9.206 (P10): regex mention di-hoist — sebelumnya di-compile
    // ulang tiap pesan yang dicek mentionsBos.
    private val mentionRegex =
        Regex("(?i)(?<![A-Za-z0-9_.-])@(bos|all)(?![A-Za-z0-9_.-])")

    // v1.9.206 (P10): channel dibuat sekali per proses — sebelumnya
    // createNotificationChannel × 3 jalan tiap notifikasi masuk.
    @Volatile
    private var channelsEnsured = false

    /**
     * Avatar pengirim seperti di chat (v1.9.161): logo M Muse dengan ring
     * warna aksen/border akun, bukan lingkaran putih inisial bawaan sistem.
     * Pengirim tak dikenal memakai ring warna default tema.
     * v1.9.206 (P10): warna ring diambil dari peta yang dimuat SEKALI per
     * notifikasi (dulu loadAccounts() per pengirim, sampai 7× per notif).
     */
    private fun senderPerson(
        context: Context,
        sender: String,
        ringByLabel: Map<String, Int> = emptyMap()
    ): Person {
        val ringArgb = ringByLabel[sender.lowercase()] ?: android.graphics.Color.parseColor("#2DD4BF")
        return Person.Builder()
            .setName(sender)
            .setImportant(true)
            .setIcon(IconCompat.createWithBitmap(avatarBitmap(context, ringArgb)))
            .build()
    }

    /** Peta label/detectedName (lowercase) -> warna ring ARGB, sekali muat. */
    private fun loadRingColors(context: Context): Map<String, Int> {
        val accounts = runCatching { AccountRepository(context).loadAccounts() }
            .getOrNull() ?: return emptyMap()
        return buildMap {
            accounts.forEach { account ->
                val argb = account.accentColor?.toArgb() ?: android.graphics.Color.parseColor("#2DD4BF")
                put(account.label.lowercase(), argb)
                account.detectedName?.takeIf { it.isNotBlank() }?.let { name ->
                    put(name.lowercase(), argb)
                }
            }
        }
    }

    private fun avatarBitmap(context: Context, ringArgb: Int): Bitmap =
        avatarCache.getOrPut(ringArgb) {
            val size = 192
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            // Logo M memenuhi lingkaran (padding 2dp dari 30dp seperti chat).
            val inset = size * 2f / 30f
            val clip = Path().apply {
                addCircle(size / 2f, size / 2f, size / 2f - inset, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clip)
            BitmapFactory.decodeResource(context.resources, R.drawable.ic_muse_logo)?.let { logo ->
                canvas.drawBitmap(
                    logo, null,
                    RectF(inset, inset, size - inset, size - inset),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                )
            }
            canvas.restore()
            // Ring border 2dp dari 30dp seperti avatar chat.
            val stroke = size * 2f / 30f
            canvas.drawCircle(
                size / 2f, size / 2f, size / 2f - stroke / 2f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    color = ringArgb
                }
            )
            bitmap
        }

    fun ensureChannels(context: Context) {
        RelayLog.init(context)
        if (channelsEnsured) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "Pesan Masuk Muse",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifikasi balasan atau pesan baru dari akun Muse AI"
        }

        val approvalChannel = NotificationChannel(
            CHANNEL_APPROVALS,
            "Persetujuan Muse",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifikasi permintaan persetujuan (Approvals) yang menunggu tindakan"
        }

        val mentionChannel = NotificationChannel(
            CHANNEL_MENTIONS,
            "Mention Bos",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifikasi saat anggota men-tag @bos atau @all"
        }
        val groupBubbleChannel = NotificationChannel(
            CHANNEL_GROUP_BUBBLE,
            "Chat Grup You Ai",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Pesan grup, muncul sebagai heads-up"
            // v0.4.0 (Bos: heads-up tetap ngga jalan di v0.3.99):
            // channel v5 dibuat tanpa bunyi/getar eksplisit —
            // di HP Bos (Tecno) notifikasi HIGH tanpa bunyi/getar
            // tidak di-peek sistem. v6 pasang keduanya dari awal.
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 180, 80, 180)
            enableLights(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setShowBadge(true)
        }
        // Hapus channel lama v3/v4 + notifikasi nyangkutnya;
        // heads-up pindah ke channel v5 importance tinggi.
        runCatching { manager.deleteNotificationChannel(CHANNEL_GROUP_BUBBLE_OLD) }
        runCatching { manager.deleteNotificationChannel(CHANNEL_GROUP_BUBBLE_OLD2) }
        runCatching { manager.deleteNotificationChannel(CHANNEL_GROUP_BUBBLE_OLD3) }
        manager.createNotificationChannel(groupBubbleChannel)
        manager.createNotificationChannel(msgChannel)
        manager.createNotificationChannel(approvalChannel)
        manager.createNotificationChannel(mentionChannel)
        channelsEnsured = true
    }


    fun showBroadcast(
        context: Context,
        sender: String,
        text: String,
        broadcastId: String,
        groupName: String = ""
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        // v1.9.154: broadcast dari grup tertentu membuka ruangan grup itu.
        val groupId = if (groupName.isBlank()) null else runCatching {
            GroupRepository(context).loadGroups()
                .firstOrNull { it.name.equals(groupName, ignoreCase = true) }?.id
        }.getOrNull()
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
            .apply {
                if (groupId != null) {
                    data = Uri.parse("musemulti://group/$groupId")
                    putExtra(EXTRA_GROUP_ID, groupId)
                }
            }
        val pending = PendingIntent.getActivity(
            context, ("bc_$broadcastId").hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // v0.3.19 (Bos): format notifikasi sama seperti chat/pratinjau,
        // marker [kutip: Nama|isi] tidak tampil mentah.
        val cleanText = BridgeQuote.displayText(text)
        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .setContentTitle("Broadcast • $sender")
            .setContentText(cleanText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cleanText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context)
                .notify(("bc_$broadcastId").hashCode(), notification)
        }
    }

    fun showIncomingMessage(
        context: Context,
        accountId: String,
        accountLabel: String,
        preview: String
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val contentText = BridgeQuote.displayText(preview).trim()
            .ifEmpty { "Ada pesan baru di akun $accountLabel" }
        val pendingIntent = buildAccountPendingIntent(context, accountId, requestCodeOffset = 100)

        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .setContentTitle("$accountLabel • Pesan Baru")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(("msg_$accountId").hashCode(), notification)
        }
    }

    /**
     * Notifikasi satu giliran rotasi (v1.9.0): muncul seperti notifikasi chat
     * (MessagingStyle) — satu notifikasi per grup, diperbarui tiap giliran,
     * terlihat di lock screen (VISIBILITY_PUBLIC, channel HIGH). Ketuk untuk
     * membuka grup; tombol Berhenti menghentikan rotasi/otomatis.
     */
    fun showRelayTurn(
        context: Context,
        groupId: String,
        groupName: String,
        senderLabel: String,
        replyText: String
    ) = showGroupMessages(
        context = context,
        groupId = groupId,
        groupName = groupName,
        messages = listOf(senderLabel to replyText),
        showStopAction = true
    )

    /** Notifikasi chat Bridge baru di grup (v1.9.94), tanpa tombol Berhenti. */
    fun showBridgeMessages(
        context: Context,
        groupId: String,
        groupName: String,
        messages: List<Pair<String, String>>
    ) = showGroupMessages(
        context = context,
        groupId = groupId,
        groupName = groupName,
        messages = messages,
        showStopAction = false
    )

    /**
     * v0.1.31 (Bos): sesudah balas cepat RemoteInput dari bubble,
     * notifikasi grup diperbarui dengan pesan sendiri (spinner
     * berhenti, bubble tetap tampil pola Messenger).
     */
    fun showOwnBubbleReply(
        context: Context,
        groupId: String,
        groupName: String,
        text: String
    ) = showGroupMessages(
        context = context,
        groupId = groupId,
        groupName = groupName,
        messages = listOf("Kamu" to text),
        showStopAction = false
    )

    private fun showGroupMessages(
        context: Context,
        groupId: String,
        groupName: String,
        messages: List<Pair<String, String>>,
        showStopAction: Boolean,
        autoExpandBubble: Boolean = false,
        appendHistory: Boolean = true,
        silentRestore: Boolean = false,
        force: Boolean = false
    ) {
        if (messages.isEmpty() || !canPostNotifications(context)) return
        // v0.3.62 (Bos): bubble ghost dobel + chip Kelola masih
        // muncul di dalam app. Chat tujuan sedang dibuka di
        // foreground = jangan posting bubble lagi (repost dari
        // service sesudah cancel di BubbleActivity yang bikin
        // ghost); heads-up+bubble muncul lagi di chat masuk
        // berikutnya saat app di latar. Tes Bubble dipaksa.
        if (!force && GroupChatNavigation.appInForeground &&
            GroupChatNavigation.openGroupId == groupId
        ) {
            RelayLog.add("BUBBLE", "supresi foreground grup=$groupName")
            return
        }
        ensureChannels(context)

        // v1.9.206 (P10): akun dimuat sekali per notifikasi, bukan per
        // pengirim + sekali lagi untuk large icon.
        val ringByLabel = loadRingColors(context)

        val history = relayHistories.getOrPut(groupId) { mutableListOf() }
        if (appendHistory) messages.forEach { (senderLabel, replyText) ->
            val text = BridgeQuote.displayText(replyText).trim().take(800)
                .ifEmpty { "mengirim chat di grup $groupName" }
            history.add(RelayTurn(senderLabel, text, System.currentTimeMillis()))
        }
        while (history.size > MAX_RELAY_HISTORY) history.removeAt(0)

        // JANGAN pakai .apply { } di sini: NotificationCompat.Style punya
        // metode Java apply(NotificationBuilderWithBuilderAccessor) yang
        // menabrak scope function apply() Kotlin (build 1.9.0 gagal karena ini).
        val style = NotificationCompat.MessagingStyle(
            Person.Builder().setName("Kamu").build()
        )
        style.setConversationTitle("$groupName")
        style.setGroupConversation(true)
        history.forEach { turn ->
            style.addMessage(
                NotificationCompat.MessagingStyle.Message(
                    turn.text,
                    turn.timeMs,
                    senderPerson(context, turn.sender, ringByLabel)
                )
            )
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            // Data unik per grup: PendingIntent tidak tertukar antar grup
            // (extras tidak ikut membedakan identitas PendingIntent).
            data = Uri.parse("musemulti://group/$groupId")
            putExtra(EXTRA_GROUP_ID, groupId)
        }
        val openPending = PendingIntent.getActivity(
            context, groupId.hashCode(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getBroadcast(
            context, ("stop_all_$groupId").hashCode(),
            Intent(AutoRelayService.ACTION_STOP_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val lastSender = history.lastOrNull()?.sender
        // v0.1.31 (Bos): bubble chat per grup pola Messenger —
        // shortcut percakapan long-lived + BubbleMetadata +
        // RemoteInput balas cepat. Syarat Bubble API wajib semua;
        // di bawah Android 11 / bubble dimatikan user, notifikasi
        // ini tetap tampil biasa.
        // v0.3.86 (Bos): panel bubble dihapus. Tanpa
        // BubbleMetadata/shortcut percakapan, sistem tidak
        // menggambar panel kosong + chip Kelola dan ikon
        // robot tidak numpuk. Shortcut lama dibersihkan;
        // heads-up tetap, ketuk langsung chat tujuan.
        runCatching { ShortcutManagerCompat.removeAllDynamicShortcuts(context) }
        val quiet = silentRestore
        val notification = NotificationCompat.Builder(context, CHANNEL_GROUP_BUBBLE)
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .apply {
                if (lastSender != null) {
                    setLargeIcon(
                        avatarBitmap(
                            context,
                            ringByLabel[lastSender.lowercase()] ?: android.graphics.Color.parseColor("#2DD4BF")
                        )
                    )
                }
            }
            .setStyle(style)
            // v0.1.38 (Bos): notifikasi macet — id sama tiap
            // update tanpa when/alert bikin sistem anggap update
            // senyap. Paksa alert + waktu baru tiap pesan, plus
            // rincian sumber (grup/DM · jalur · room).
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            // v0.1.44: restore ikon / panel kebuka = senyap,
            // jangan bunyi + heads-up dobel.
            .setOnlyAlertOnce(quiet)
            .setSilent(quiet)
            .setSubText(
                BubbleChat.sourceDetail(
                    runCatching {
                        GroupRepository(context).loadGroups()
                            .firstOrNull { it.id == groupId }
                    }.getOrNull()
                )
            )
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setDefaults(
                if (quiet) 0 else NotificationCompat.DEFAULT_SOUND or
                    NotificationCompat.DEFAULT_VIBRATE
            )
            .setVibrate(if (quiet) null else longArrayOf(0, 180, 80, 180))
            .setTicker(
                if (quiet) null else history.lastOrNull()?.let { "${it.sender}: ${it.text}" }
            )
            .setPriority(
                if (quiet) NotificationCompat.PRIORITY_DEFAULT
                else NotificationCompat.PRIORITY_HIGH
            )
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // v0.3.75 (Bos: bubble ngga muncul): jangan
            // auto-cancel — heads-up hilang/digeser ikut
            // membunuh bubble. Bubble dibersihkan saat ketuk
            // (BubbleActivity) / app foreground (onResume),
            // jadi tidak ghost/dobel.
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .apply {
                if (lastSender != null) {
                    addPerson(senderPerson(context, lastSender, ringByLabel))
                }
                // v0.3.86 (Bos): jangan setBubbleMetadata —
                // itu yang memunculkan panel kosong + Kelola.
                addAction(BubbleChat.replyAction(context, groupId, groupName))
                if (showStopAction) addAction(0, "Berhenti", stopPending)
            }
            .build()

        runCatching {
            // Bos: bubble kadang 2 numpuk. Satu bubble saja:
            // batalkan notifikasi bubble grup lain yang masih
            // aktif (termasuk sisa versi lama) sebelum posting.
            // v0.4.0: ID BARU tiap posting. Cancel lalu notify
            // ID yang sama persis ditelan/coalesce sistem di HP
            // Bos, jadi heads-up tidak peek walau channel HIGH.
            val notifId = (System.currentTimeMillis() and 0x3fffffff).toInt()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as? NotificationManager
            nm?.activeNotifications?.forEach { active ->
                val shortcut = if (Build.VERSION.SDK_INT >= 29) {
                    active.notification.shortcutId ?: ""
                } else ""
                if (active.id != notifId &&
                    (shortcut.startsWith("youai_group") ||
                        active.notification.channelId == CHANNEL_GROUP_BUBBLE)
                ) {
                    nm.cancel(active.id)
                }
            }
            // v0.3.96 (Bos: heads-up modar): update notifikasi
            // ID yang sama tidak peek lagi di banyak HP —
            // batalkan yang lama dulu biar posting ini dianggap
            // baru dan heads-up muncul lagi tiap pesan.
            NotificationManagerCompat.from(context)
                .notify(notifId, notification)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as? NotificationManager
            val channel = manager?.getNotificationChannel(CHANNEL_GROUP_BUBBLE)
            val preference = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                manager?.bubblePreference
            } else null
            RelayLog.add(
                "BUBBLE",
                "posting grup=$groupName channel=$CHANNEL_GROUP_BUBBLE " +
                    "pref=$preference importance=${channel?.importance} " +
                    "canBubble=${channel?.canBubble()} " +
                    "notifEnabled=${manager?.areNotificationsEnabled()}"
            )
        }.onFailure {
            RelayLog.add("BUBBLE", "posting gagal grup=$groupName: ${it.message}")
        }
    }

    /** v0.4.0: diagnosis heads-up buat kartu Pengaturan. */
    fun headsUpStatus(context: Context): String {
        ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return "Status heads-up tidak terbaca"
        val channel = manager.getNotificationChannel(CHANNEL_GROUP_BUBBLE)
        val dnd = manager.currentInterruptionFilter
        return "Notif ${if (manager.areNotificationsEnabled()) "ON" else "OFF"} · " +
            "channel importance ${channel?.importance ?: "-"} (4=tinggi) · " +
            "bunyi ${if (channel?.sound != null) "ada" else "tidak ada"} · " +
            "getar ${if (channel?.shouldVibrate() == true) "ON" else "OFF"} · " +
            "DND filter $dnd (1=semua lolos)"
    }

    /** v0.1.33 (Bos): status izin bubble buat kartu Pengaturan. */
    fun bubbleStatus(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "Android di bawah 11: bubble tidak didukung"
        ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return "Status bubble tidak terbaca"
        // v0.3.76: tampilkan mode izin sistem apa adanya.
        // SELECTED = hanya conversation yang Bos pilih di
        // notifikasi/pengaturan yang boleh jadi bubble; app
        // tidak bisa mengubah pilihan itu sendiri.
        return when (manager.bubblePreference) {
            NotificationManager.BUBBLE_PREFERENCE_ALL ->
                "Bubble diizinkan sistem (semua chat)"
            NotificationManager.BUBBLE_PREFERENCE_SELECTED ->
                "Bubble diizinkan sistem (chat terpilih)"
            else -> "Bubble belum diizinkan buat You Ai"
        }
    }

    /**
     * v0.1.33 (Bos): tes bubble tanpa nunggu pesan grup.
     * v0.1.34 (Bos): default bubble = chat terakhir yang dibuka
     * Bos; belum ada -> grup pertama.
     */
    fun showTestBubble(context: Context) {
        val groups = runCatching { GroupRepository(context).loadGroups() }
            .getOrDefault(emptyList())
        val lastId = GroupChatNavigation.lastOpenedGroupId(context)
        // v0.1.35 (Bos): default bubble = chat terakhir Bos buka
        // (termasuk DM), bukan DM NFD/grup pertama. Belum ada
        // catatan -> grup dengan pesan paling baru.
        val group = groups.firstOrNull { it.id == lastId }
            ?: runCatching {
                val latest = GroupRepository(context).loadMessages()
                    .maxByOrNull { it.epochMs }
                groups.firstOrNull { it.id == latest?.groupId }
            }.getOrNull()
            ?: groups.firstOrNull()
        // v0.3.96 (Bos: heads-up modar): sistem menahan peek
        // heads-up selagi app sendiri di foreground, jadi tes
        // dari Pengaturan selalu kelihatan mati. Tunda 5 detik
        // biar Bos sempat keluar app, baru heads-up muncul.
        val appContext = context.applicationContext
        val groupId = group?.id ?: "tes-bubble"
        val groupName = group?.name ?: "Tes Heads-up"
        Handler(Looper.getMainLooper()).postDelayed({
            showGroupMessages(
                context = appContext,
                groupId = groupId,
                groupName = groupName,
                messages = listOf("NFD" to "Tes heads-up You Ai — ketuk langsung masuk chat tujuan Bos"),
                showStopAction = false,
                force = true
                // v0.3.58 (Bos): tidak ada auto-expand panel bubble
                // lagi, termasuk tes — cuma heads-up + bubble.
            )
        }, 5_000L)
    }

    /** v1.9.166: @bos/@all (case-insensitive) di teks pesan. */
    fun mentionsBos(text: String): Boolean = runCatching {
        mentionRegex.containsMatchIn(text.take(4000))
    }.getOrDefault(false)

    /** Notifikasi mention khusus; ketuk membuka grup + pesan mention. */
    fun showMention(
        context: Context,
        groupId: String,
        groupName: String,
        sender: String,
        text: String,
        localMessageId: String
    ) {
        runCatching {
            showMentionInternal(context, groupId, groupName, sender, text, localMessageId)
        }
    }

    private fun showMentionInternal(
        context: Context,
        groupId: String,
        groupName: String,
        sender: String,
        text: String,
        localMessageId: String
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            data = Uri.parse("musemulti://group/$groupId/mention/$localMessageId")
            putExtra(EXTRA_GROUP_ID, groupId)
            putExtra(EXTRA_MESSAGE_ID, localMessageId)
        }
        val pending = PendingIntent.getActivity(
            context, ("mention_$localMessageId").hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cleanText = BridgeQuote.displayText(text)
        val notification = NotificationCompat.Builder(context, CHANNEL_MENTIONS)
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .setContentTitle("$sender men-tag kamu • $groupName")
            .setContentText(cleanText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cleanText))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
            .setVibrate(longArrayOf(0, 180, 80, 180))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context)
                .notify(("mention_$localMessageId").hashCode(), notification)
        }
    }

    /**
     * v0.3.62 (Bos): masuk app = semua bubble grup dibersihkan
     * sekaligus (ghost dobel dari grup lain + jendela bubble
     * kosong chip Kelola ikut hilang). Bubble muncul lagi di
     * chat masuk berikutnya saat app di latar.
     */
    fun cancelAllBubbleNotifications(context: Context) {
        relayHistories.clear()
        runCatching {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as? NotificationManager ?: return
            // v0.3.89 (Bos): ikon robot bubble numpuk nutup
            // teks — bersihkan juga notifikasi bubble sisa
            // versi lama (channel turunan percakapan/shortcut
            // youai_group/bubbleMetadata), bukan cuma channel
            // induk. Shortcut lama ikut dihapus.
            runCatching { ShortcutManagerCompat.removeAllDynamicShortcuts(context) }
            manager.activeNotifications
                .filter {
                    val n = it.notification
                    n.channelId == CHANNEL_GROUP_BUBBLE ||
                        n.channelId == CHANNEL_GROUP_BUBBLE_OLD ||
                        n.channelId == CHANNEL_GROUP_BUBBLE_OLD2 ||
                        n.channelId == CHANNEL_GROUP_BUBBLE_OLD3 ||
                        (Build.VERSION.SDK_INT >= 29 &&
                            (n.shortcutId?.startsWith("youai_group") == true)) ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                            n.bubbleMetadata != null)
                }
                .forEach { manager.cancel(it.id) }
        }
    }

    /** Hapus notifikasi obrolan grup saat rotasi/otomatis berakhir. */
    fun cancelRelayNotification(context: Context, groupId: String) {
        relayHistories.remove(groupId)
        // v0.4.0: ID posting unik, jadi bersihkan channel-nya.
        cancelAllBubbleNotifications(context)
    }

    fun showApprovalAlert(
        context: Context,
        accountId: String,
        accountLabel: String,
        count: Int
    ) {
        if (count <= 0 || !canPostNotifications(context)) return
        ensureChannels(context)

        val contentText = "$count permintaan persetujuan menunggu di $accountLabel"
        val pendingIntent = buildAccountPendingIntent(context, accountId, requestCodeOffset = 200)

        val notification = NotificationCompat.Builder(context, CHANNEL_APPROVALS)
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .setContentTitle("$accountLabel • Approval Dibutuhkan")
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(("appr_$accountId").hashCode(), notification)
        }
    }

    private fun buildAccountPendingIntent(
        context: Context,
        accountId: String,
        requestCodeOffset: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ACCOUNT_ID, accountId)
        }
        return PendingIntent.getActivity(
            context,
            accountId.hashCode() + requestCodeOffset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }
}
