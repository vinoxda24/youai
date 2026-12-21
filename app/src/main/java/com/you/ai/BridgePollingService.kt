package com.you.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.you.ai.ui.LocalGroup
import com.you.ai.ui.LocalGroupMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * Penjaga chat Bridge di latar belakang (v1.9.94).
 *
 * Polling Bridge sebelumnya hidup di coroutine MainActivity, jadi chat
 * grup baru hanya masuk saat aplikasi terbuka dan tidak pernah memunculkan
 * notifikasi. Service foreground ini memeriksa ruangan tiap 12 detik,
 * menyimpan pesan ke grup Bridge, lalu memberi notifikasi chat bila grup
 * itu tidak sedang dibuka.
 */
class BridgePollingService : Service() {
    @Volatile private var lastNotificationMs = 0L
    // v1.9.139: polling di IO, BUKAN main thread. Sebelumnya scope
    // Main.immediate membuat parse JSON semua pesan, simpan ulang
    // semua pesan, dan impor marker tim jalan di main thread tiap
    // balasan grup masuk -> lag terasa di UI.
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null
    // v1.9.182: loop backend realtime (WebSocket + fallback poll)
    // untuk grup mode "realtime"; grup Bridge tetap polling lama.
    private var realtimeJob: Job? = null
    // v0.4.41 (Bos): cek update otomatis room rilis berkala.
    private var updateJob: Job? = null
    @Volatile
    private var realtimeSocket: MuseRealtimeSocket? = null
    // v0.3.13: relay Cloudflare satu socket per room grup realtime.
    @Volatile
    private var cloudflareSockets: List<CloudflareRelaySocket> = emptyList()
    // v0.1.50 (Bos): wake lock parsial selama service hidup —
    // tanpa ini CPU tidur, socket/heartbeat beku di TECNO dan
    // bubble tidak muncul walau baterai unrestricted sudah on.
    private var wakeLock: android.os.PowerManager.WakeLock? = null

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = runCatching {
            (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager)
                .newWakeLock(
                    android.os.PowerManager.PARTIAL_WAKE_LOCK,
                    "youai:bridge-polling"
                ).apply { setReferenceCounted(false); acquire() }
        }.getOrNull()
    }

    /** Jadwalkan service hidup lagi (watchdog/restart). */
    private fun scheduleRestart(delayMs: Long) {
        // Belum terkonfigurasi = memang boleh berhenti, jangan
        // restart berputar.
        val settings = runCatching { BridgeSettingsStore.load(this) }.getOrNull()
        val ready = settings?.isConfigured == true ||
            (RealtimeBackend.cloudflareSettings(this) != null &&
                settings?.memberName?.isNotBlank() == true)
        if (!ready) return
        runCatching {
            val restart = Intent(applicationContext, BridgePollingService::class.java)
            val pending = PendingIntent.getService(
                applicationContext, 9103, restart,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarm = getSystemService(Context.ALARM_SERVICE)
                as? android.app.AlarmManager
            alarm?.setAndAllowWhileIdle(
                android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + delayMs,
                pending
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        RelayLog.init(this)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // v0.1.34 (Bos): foreground TIDAK dilepas lagi. Cara lama
        // (v1.9.166: startForeground lalu langsung stopForeground)
        // membuat proses jadi cached biasa — di TECNO proses
        // dibekukan/dibunuh saat app background, WebSocket +
        // polling mati, pesan grup asli tidak pernah jadi bubble
        // (Tes Bubble jalan karena app sedang foreground).
        // Notifikasi FGS tetap senyap: channel IMPORTANCE_LOW +
        // VISIBILITY_SECRET + FOREGROUND_SERVICE_DEFERRED.
        runCatching { ensureChannel() }
        // v0.2.6: daftar token FCM juga dari service — bubble
        // tanpa buka app tidak boleh bergantung MainActivity.
        runCatching { PushWake.refreshToken(this) }
        acquireWakeLock()
        // Watchdog: kalau proses dibunuh sistem diam-diam, alarm
        // ini menghidupkan service lagi tanpa Bos membuka app.
        scheduleRestart(15 * 60_000L)
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    NOTIF_ID, buildNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIF_ID, buildNotification())
            }
        }
        if (intent?.action == ACTION_WAKE) {
            val room = intent.getStringExtra(EXTRA_WAKE_ROOM) ?: ""
            serviceScope.launch {
                runCatching { catchUpNow(room) }
                    .onFailure { RelayLog.add("FCM", "catch-up wake gagal: ${it.message}") }
            }
        }
        if (pollingJob?.isActive != true) {
            pollingJob = serviceScope.launch {
                while (isActive) {
                    // v1.9.169: exception polling tidak boleh crash app.
                    val active = runCatching { pollOnce() }.getOrDefault(true)
                    if (!active) {
                        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                        stopSelf()
                        break
                    }
                    delay(POLL_INTERVAL_MS)
                }
            }
        }
        if (realtimeJob?.isActive != true) {
            realtimeJob = serviceScope.launch {
                while (isActive) {
                    runCatching { realtimeCycle() }
                        .onFailure { error ->
                            RelayLog.add(
                                "REALTIME",
                                "loop gagal: ${error.message ?: error.javaClass.simpleName}"
                            )
                        }
                    delay(REALTIME_RETRY_MS)
                }
            }
        }
        if (updateJob?.isActive != true) {
            updateJob = serviceScope.launch {
                while (isActive) {
                    // v0.4.41 (Bos): update otomatis — cek room
                    // rilis, unduh+verifikasi sendiri, notif instal.
                    // Anggota tidak perlu update manual lagi.
                    runCatching { AutoUpdate.check(applicationContext) }
                        .onFailure { error ->
                            RelayLog.add(
                                "UPDATE",
                                "cek auto-update gagal: ${error.message ?: error.javaClass.simpleName}"
                            )
                        }
                    delay(UPDATE_CHECK_MS)
                }
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App digeser dari recents -> service tetap hidup lagi.
        scheduleRestart(5_000L)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        // Dimatikan sistem -> jadwalkan hidup lagi, bubble tetap jalan.
        scheduleRestart(5_000L)
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        pollingJob?.cancel()
        realtimeJob?.cancel()
        updateJob?.cancel()
        realtimeSocket?.close()
        realtimeSocket = null
        cloudflareSockets.forEach { it.close() }
        cloudflareSockets = emptyList()
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * v0.3.64 (Bos): FCM wake = ambil pesan baru sekarang juga
     * (kedua jalur realtime + polling Bridge), jangan menunggu
     * socket/heartbeat/catch-up berkala. Inilah yang memunculkan
     * heads-up+bubble tanpa Bos membuka app.
     */
    private suspend fun catchUpNow(room: String) {
        val settings = BridgeSettingsStore.load(this)
        val groups = GroupRepository(this).loadGroups()
        listOf(RealtimeBackend.CLOUDFLARE, RealtimeBackend.SUPABASE).forEach { backend ->
            val cf = if (backend == RealtimeBackend.CLOUDFLARE) {
                RealtimeBackend.cloudflareSettings(this)
            } else null
            if (backend == RealtimeBackend.CLOUDFLARE && cf == null) return@forEach
            if (cf != null) {
                if (settings.memberName.isBlank()) return@forEach
            } else if (!settings.isConfigured) return@forEach
            val targets = realtimeGroupsFor(backend, groups).filter { group ->
                room.isBlank() ||
                    MuseRealtimeClient.roomForGroup(group.name) == room
            }
            targets.forEach { group ->
                val cursor = BridgeSettingsStore.realtimeCursor(this, group.id, backend)
                val roomName = MuseRealtimeClient.roomForGroup(group.name)
                val fetched = runCatching {
                    if (cursor > 0L) {
                        if (cf != null) CloudflareRelayClient.fetchAfter(cf, cursor, roomName)
                        else MuseRealtimeClient.fetchAfter(settings, cursor, roomName)
                    } else {
                        // Belum ada cursor: ambil pesan terakhir saja
                        // dan proses sebagai pesan baru (bukan impor
                        // riwayat senyap) supaya bubble tetap muncul.
                        val latest = if (cf != null) {
                            CloudflareRelayClient.fetchLatest(cf, room = roomName)
                        } else {
                            MuseRealtimeClient.fetchLatest(settings, room = roomName)
                        }
                        latest.takeLast(1)
                    }
                }.onFailure {
                    RelayLog.add("FCM", "catch-up fetch gagal room=$roomName: ${it.message}")
                }.getOrNull().orEmpty()
                // v0.3.76 (Bos: app ngga dibuka bubble tetap
                // ngga muncul): wake FCM juga ambil baris
                // TERAKHIR room ini. Kalau socket/MainActivity
                // sudah memajukan cursor + menyimpan pesan tapi
                // bubble tertelan supresi foreground/dedupe,
                // fetchAfter kosong dan dulu tidak ada bubble
                // sama sekali. Baris terakhir dipaksa notify
                // sekali saja, dijaga lastBubbleRowId supaya
                // tidak dobel dengan bubble socket.
                val latest = if (cf != null) {
                    runCatching {
                        CloudflareRelayClient.fetchLatest(cf, limit = 1, room = roomName)
                    }.onFailure {
                        RelayLog.add("FCM", "catch-up latest gagal room=$roomName: ${it.message}")
                    }.getOrNull().orEmpty()
                } else emptyList()
                val rows = (fetched + latest)
                    .distinctBy { it.id }
                    .sortedBy { it.id }
                val forceNotifyRowIds = latest
                    .filter { row ->
                        row.id > BridgeSettingsStore.lastBubbleRowId(
                            this, group.id, backend
                        )
                    }
                    .map { it.id }
                    .toSet()
                RelayLog.add(
                    "FCM",
                    "catch-up room=$roomName cursor=$cursor fetched=${fetched.size} " +
                        "latest=${latest.lastOrNull()?.id} force=$forceNotifyRowIds"
                )
                if (rows.isNotEmpty()) {
                    processRealtimeRows(
                        rows, listOf(group), settings, emptySet(), backend,
                        forceNotifyRowIds = forceNotifyRowIds
                    )
                }
            }
        }
        // v0.3.75 (Bos: lag bubble): wake room realtime tidak
        // perlu polling Bridge sekalian — itu fetch dokumen
        // besar yang memperlambat bubble muncul.
        if (room.isBlank()) runCatching { pollOnce() }
    }

    /** True bila Bridge masih perlu dijaga; false bila service boleh berhenti. */
    private suspend fun pollOnce(): Boolean {
        val settings = BridgeSettingsStore.load(this)
        val groupRepository = GroupRepository(this)
        val realBridgeGroups = groupRepository.loadGroups().filter { it.transportMode == "bridge" }
        if (!settings.isConfigured) {
            // v0.3.13: mode Cloudflare murni (Supabase belum lengkap)
            // service tetap hidup untuk loop realtime; polling Bridge
            // dilewati, bukan stopSelf yang membunuh realtime juga.
            return RealtimeBackend.cloudflareSettings(this) != null &&
                settings.memberName.isNotBlank()
        }
        // v1.9.173: tanpa grup Bridge pun polling tetap jalan untuk
        // pesan pribadi [pribadi:bos] dari anggota.
        val bridgeGroups = realBridgeGroups.ifEmpty {
            listOf(
                com.you.ai.ui.LocalGroup(
                    id = "__private__", name = "Chat pribadi",
                    transportMode = "bridge"
                )
            )
        }

        // v1.9.139: satu fetch dokumen ruangan untuk semua grup Bridge
        // sekaligus, satu load + satu save semua pesan, satu broadcast.
        // Sebelumnya per grup: fetch+parse dokumen besar, load+save
        // semua pesan, broadcast (Activity parse ulang semua pesan) —
        // berlipat sebanyak grup Bridge.
        // v1.9.206 (P8/P10): fetch dokumen + parse DI LUAR mutex —
        // sebelumnya unduh + parse dokumen besar, bangun notifikasi,
        // dan unduh avatar (s.d. 45 detik) semua menahan kunci yang
        // juga dipakai jalur realtime. Kunci kini hanya untuk
        // load-modify-save pesan + cursor. Notifikasi + marker foto
        // dikumpulkan di dalam kunci, dijalankan sesudah kunci lepas.
        val cursors = bridgeGroups.associate { it.id to BridgeSettingsStore.cursor(this, it.id) }
        val results = runCatching {
            MuseTalkBridgeClient.syncCursors(settings = settings, cursors = cursors)
        }.onFailure { error ->
            RelayLog.add(
                "BRIDGE",
                "cek latar gagal: ${error.message ?: error.javaClass.simpleName}"
            )
        }.getOrNull() ?: return true

        val pendingNotifies = mutableListOf<() -> Unit>()
        val pendingMarkers = mutableListOf<BridgeIncomingMessage>()
        var anyVisible = false
        BridgeSyncLock.mutex.withLock {
            val notifiedMessageIds = mutableSetOf<Long>()
            var allMessages: MutableList<LocalGroupMessage>? = null
            var messageIds: MutableSet<String>? = null
            // v1.9.206 (P9): HashSet id pesan — sebelumnya
            // messages.none { it.id == ... } (scan O(n)) per pesan masuk.
            fun messages(): MutableList<LocalGroupMessage> {
                if (allMessages == null) {
                    allMessages = groupRepository.loadMessages().toMutableList()
                    messageIds = allMessages!!.mapTo(HashSet()) { it.id }
                }
                return allMessages!!
            }
            fun ids(): MutableSet<String> {
                messages()
                return messageIds!!
            }
            bridgeGroups.forEach { group ->
                val result = results[group.id] ?: return@forEach
                val cursor = cursors[group.id] ?: 0L
                // v1.9.127: marker fitur tim diimpor ke data lokal,
                // tidak ditampilkan sebagai chat.
                // v0.4.22: vote marker teks anggota diimpor, baris
                // marker disembunyikan, penjelasan tetap tampil.
                val nonTeamMessages = result.messages.mapNotNull { message ->
                    if (TeamStore.hasTextVoteMarker(message.text)) {
                        runCatching { TeamStore.importMarker(this, message.text, message.from) }
                        val stripped = TeamStore.stripTextVoteMarker(message.text)
                        if (stripped.isBlank()) null else message.copy(text = stripped)
                    } else if (TeamStore.isTeamMarker(message.text) &&
                        runCatching { TeamStore.importMarker(this, message.text, message.from) }.getOrDefault(true)
                    ) null else message
                }
                // v1.9.173: marker [pribadi:bos] masuk ruang Chat pribadi
                // pengirim, disembunyikan dari chat grup.
                val privateIncoming = nonTeamMessages.mapNotNull { message ->
                    PrivateBridge.toLocalMessage(this, message, settings.memberName)
                }
                if (privateIncoming.isNotEmpty()) {
                    val list = messages()
                    val idSet = ids()
                    val created = privateIncoming.filter { (_, local) ->
                        local.id !in idSet
                    }
                    if (created.isNotEmpty()) {
                        anyVisible = true
                        created.forEach { (_, local) ->
                            list.add(local)
                            idSet.add(local.id)
                        }
                        if (cursor != 0L) {
                            created.forEach { (privateGroup, local) ->
                                if (!(GroupChatNavigation.appInForeground &&
                                        GroupChatNavigation.openGroupId == privateGroup.id)
                                ) {
                                    pendingNotifies.add {
                                        runCatching {
                                            MuseNotificationHelper.showBridgeMessages(
                                                context = applicationContext,
                                                groupId = privateGroup.id,
                                                groupName = privateGroup.name,
                                                messages = listOf(local.senderLabel to local.text)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // v1.9.177: marker [foto-profil: URL] terakhir per
                // pengirim (termasuk yang sudah terlewat cursor);
                // id marker menjaga agar tidak diterapkan berulang.
                // v1.9.206 (P10): unduhan avatar jalan SESUDAH kunci
                // lepas — di dalam kunci bisa menahan poll s.d. 45 detik.
                pendingMarkers.addAll(result.profileMarkers)
                val visibleMessages = if (group.id == "__private__") {
                    emptyList()
                } else {
                    nonTeamMessages.filter {
                        PrivateBridge.parseToBos(it.text) == null &&
                            ProfilePhotoStore.parseMarkerUrl(it.text) == null &&
                            ProfilePhotoStore.parseNameMarker(it.text) == null
                    }
                }
                if (visibleMessages.isNotEmpty()) {
                    anyVisible = true
                    val list = messages()
                    val idSet = ids()
                    val localCreated = mutableListOf<LocalGroupMessage>()
                    visibleMessages.forEach { message ->
                        val quote = BridgeQuote.parse(message.text)
                        val local = LocalGroupMessage(
                                id = groupRepository.newMessageId(),
                                groupId = group.id,
                                senderLabel = message.from,
                                text = quote?.text ?: message.text,
                                epochMs = System.currentTimeMillis(),
                                senderId = "bridge:${message.from}",
                                attachmentUri = message.attachmentUri,
                                attachmentName = message.attachmentName,
                                attachmentMime = message.attachmentMime,
                                attachmentSize = message.attachmentSize,
                                attachments = message.attachments,
                                replyToLabel = quote?.label,
                                replyToText = quote?.quotedText
                            )
                        localCreated.add(local)
                        list.add(local)
                        idSet.add(local.id)
                        if (message.text.contains("skill-count", ignoreCase = true)) {
                            runCatching { TeamStore.importEmbeddedSkillCounts(this, message.text) }
                        }
                    }
                    // Cursor 0 = impor riwayat pertama; jangan banjiri
                    // notifikasi dengan chat lama. Satu pesan ruangan
                    // juga hanya dinotifikasikan sekali walau beberapa
                    // grup lokal memakai mode Bridge.
                    val fresh = if (cursor == 0L) {
                        emptyList()
                    } else {
                        visibleMessages.filter { notifiedMessageIds.add(it.id) }
                    }
                    if (cursor != 0L) {
                        localCreated.filter {
                            MuseNotificationHelper.mentionsBos(it.text)
                        }.forEach { local ->
                            pendingNotifies.add {
                                runCatching {
                                    MuseNotificationHelper.showMention(
                                        context = applicationContext,
                                        groupId = group.id,
                                        groupName = group.name,
                                        sender = local.senderLabel,
                                        text = local.text,
                                        localMessageId = local.id
                                    )
                                }
                            }
                        }
                    }
                    if (
                        fresh.isNotEmpty() &&
                        !(GroupChatNavigation.appInForeground &&
                            GroupChatNavigation.openGroupId == group.id)
                    ) {
                        val freshPairs = fresh.map { it.from to it.text }
                        pendingNotifies.add {
                            val notificationStart = SystemClock.elapsedRealtime()
                            MuseNotificationHelper.showBridgeMessages(
                                context = applicationContext,
                                groupId = group.id,
                                groupName = group.name,
                                messages = freshPairs
                            )
                            lastNotificationMs = SystemClock.elapsedRealtime() - notificationStart
                        }
                    }
                }
                if (result.cursor != cursor) {
                    BridgeSettingsStore.saveCursor(this, group.id, result.cursor)
                }
            }
            if (anyVisible) {
                allMessages?.let { groupRepository.saveMessages(it) }
            }
        }
        // v1.9.206 (P10): notifikasi + foto profil di luar mutex —
        // bangun notifikasi (load akun, render avatar) dan unduh
        // avatar tidak lagi menahan poll/realtime berikutnya.
        pendingNotifies.forEach { it() }
        var markersApplied = false
        pendingMarkers.forEach { marker ->
            if (ProfilePhotoStore.applyMarker(this, marker.from, marker.text, marker.id) ||
                ProfilePhotoStore.applyNameMarker(this, marker.from, marker.text, marker.id)
            ) {
                markersApplied = true
            }
        }
        if (anyVisible || markersApplied) {
            sendBroadcast(
                Intent(ACTION_BRIDGE_MESSAGES).apply {
                    setPackage(packageName)
                    putExtra(EXTRA_NOTIFICATION_MS, lastNotificationMs)
                }
            )
        }
        return true
    }


    /** v0.3.75: rescan marker PP/nama, async di luar jalur socket. */
    private suspend fun rescanProfileMarkers(
        realtimeGroups: List<LocalGroup>,
        settings: BridgeSettings,
        cf: CloudflareSettings?,
        backend: String
    ) {
        // v0.4.68: rescan marker profil (flag v0468_done). Cara
        // lama (semua marker di riwayat terakhir, markerId 0)
        // mengunduh ulang marker yang sama tiap siklus selama
        // satu fetch gagal dan flag tidak pernah terpasang —
        // yang 404 menyampah log Aktivitas tiap menit (laporan
        // Bos 2026-12-15). Sekarang hanya marker TERAKHIR per
        // pengirim (foto dan nama terpisah), dan dedup per URL
        // di ProfilePhotoStore membuat pengulangan diam.
        val rescanPrefs = getSharedPreferences(
            "elixir_marker_rescan", Context.MODE_PRIVATE
        )
        // v0.2.8 (Bos: PP harus otomatis): rescan berkala tiap
        // 6 jam, bukan sekali seumur app. Marker baru/gagal
        // download keambil sendiri tanpa update manual.
        val lastRescan = rescanPrefs.getLong("last_rescan_ms", 0L)
        // v0.3.65 (Bos: PP masih inisial): rescan tiap 30 menit
        // (async, tidak blokir socket; dedup URL mencegah unduh
        // ulang PP yang sudah tampil).
        if (System.currentTimeMillis() - lastRescan > 30 * 60 * 1000L) {
            var rescanApplied = false
            var rescanOk = true
            realtimeGroups.forEach { group ->
                // v0.1.26 (Bos: PP anggota belum kelihatan):
                // marker PP/nama anggota terkirim di Supabase,
                // app Bos jalan Cloudflare — rescan DUA jalur.
                // v0.3.65: marker PP lama tenggelam di bawah 100
                // pesan terakhir you-ai — ambil lebih dalam.
                val latestCf = runCatching {
                    if (cf != null) CloudflareRelayClient.fetchLatest(
                        cf, limit = 500,
                        room = MuseRealtimeClient.roomForGroup(group.name)
                    ) else MuseRealtimeClient.fetchLatest(settings, room = MuseRealtimeClient.roomForGroup(group.name))
                }
                    .onFailure { rescanOk = false }
                    .getOrNull().orEmpty()
                val otherCf = RealtimeBackend.cloudflareSettings(this)
                val latestSb = when {
                    cf != null && settings.isConfigured -> runCatching {
                        MuseRealtimeClient.fetchLatest(
                            settings,
                            room = MuseRealtimeClient.roomForGroup(group.name)
                        )
                    }.getOrNull().orEmpty()
                    cf == null && otherCf != null -> runCatching {
                        CloudflareRelayClient.fetchLatest(
                            otherCf,
                            room = MuseRealtimeClient.roomForGroup(group.name)
                        )
                    }.getOrNull().orEmpty()
                    else -> emptyList()
                }
                // v0.1.97 (Bos: PP Prabowo/megawati masih
                // inisial di HP): marker PP lama ada di room
                // elixir + riwayat Supabase lama, tidak masuk
                // 100 pesan terakhir you-ai. Rescan sekali lagi
                // (flag baru) termasuk elixir dua jalur dan
                // riwayat Supabase lebih dalam.
                val cfSettings = RealtimeBackend.cloudflareSettings(this)
                val elixirCf = if (cfSettings != null) runCatching {
                    CloudflareRelayClient.fetchLatest(
                        cfSettings, limit = 200, room = "elixir"
                    )
                }.getOrNull().orEmpty() else emptyList()
                val deepSb = if (settings.isConfigured) runCatching {
                    MuseRealtimeClient.fetchLatest(
                        settings, limit = 1000,
                        room = MuseRealtimeClient.roomForGroup(group.name)
                    ) + MuseRealtimeClient.fetchLatest(
                        settings, limit = 1000, room = "elixir"
                    )
                }.getOrNull().orEmpty() else emptyList()
                val latest = latestCf + latestSb + elixirCf + deepSb
                val markerRows = latest.filter { row ->
                    PrivateBridge.normalize(row.sender) !=
                        PrivateBridge.normalize(settings.memberName)
                }
                val lastFoto = markerRows
                    .filter { ProfilePhotoStore.parseMarkerUrl(it.text) != null }
                    .groupBy { PrivateBridge.normalize(it.sender) }
                    .values.mapNotNull { rows -> rows.maxByOrNull { it.id } }
                val lastNama = markerRows
                    .filter { ProfilePhotoStore.parseNameMarker(it.text) != null }
                    .groupBy { PrivateBridge.normalize(it.sender) }
                    .values.mapNotNull { rows -> rows.maxByOrNull { it.id } }
                (lastFoto + lastNama).sortedBy { it.id }.forEach { row ->
                    if (ProfilePhotoStore.applyMarker(
                            this, row.sender, row.text, 0L
                        ) ||
                        ProfilePhotoStore.applyNameMarker(
                            this, row.sender, row.text, 0L
                        )
                    ) {
                        rescanApplied = true
                    }
                }
            }
            if (rescanOk) {
                rescanPrefs.edit()
                    .putLong("last_rescan_ms", System.currentTimeMillis())
                    .apply()
            }
            if (rescanApplied) {
                sendBroadcast(
                    Intent(ACTION_BRIDGE_MESSAGES).apply {
                        setPackage(packageName)
                    }
                )
            }
        }
    }

    /**
     * v1.9.182: satu siklus backend realtime. Tanpa grup mode
     * "realtime" siklus langsung selesai dan loop memeriksa lagi
     * berkala, jadi mengganti mode grup tidak perlu restart app.
     * Urutan: impor pertama/catch-up REST, lalu WebSocket; bila
     * WebSocket putus, fallback poll ringan REST id>cursor sebelum
     * reconnect. Pesan sendiri dilewati (sudah tampil lokal).
     */
    /** v0.1.28 (Bos): jalur per grup — siklus Supabase dan
     *  Cloudflare jalan bersamaan, tiap grup dibaca dari jalur
     *  yang dipilih di panel Jalur kirim. */
    /** Grup siklus realtime per backend; DM presiden selalu
     *  masuk siklus Supabase (v0.1.74, Bos). */
    private fun realtimeGroupsFor(
        backend: String,
        groups: List<LocalGroup>
    ): List<LocalGroup> {
        // v0.1.92 (Bos pindah server): DM presiden ikut
        // Cloudflare bila terkonfigurasi, Supabase hanya
        // fallback bila Cloudflare belum diatur.
        val dmBackend = if (RealtimeBackend.cloudflareSettings(this) != null) {
            RealtimeBackend.CLOUDFLARE
        } else {
            RealtimeBackend.SUPABASE
        }
        return groups.filter { group ->
            (group.transportMode == backend && group.privateAccountId == null) ||
                (backend == dmBackend &&
                    MuseRealtimeClient.isPresidentDm(group.name))
        }
    }

    private suspend fun realtimeCycle() = coroutineScope {
        launch { realtimeCycleFor(RealtimeBackend.SUPABASE) }
        launch { realtimeCycleFor(RealtimeBackend.CLOUDFLARE) }
    }

    private suspend fun realtimeCycleFor(backend: String) {
        val settings = BridgeSettingsStore.load(this)
        val cf = if (backend == RealtimeBackend.CLOUDFLARE) {
            RealtimeBackend.cloudflareSettings(this)
        } else {
            null
        }
        if (backend == RealtimeBackend.CLOUDFLARE && cf == null) return
        if (cf != null) {
            if (settings.memberName.isBlank()) return
        } else if (!settings.isConfigured) {
            return
        }
        val groupRepository = GroupRepository(this)
        // v0.1.74 (Bos): DM presiden ikut siklus Supabase
        // WebSocket walau transport/private tersimpan bukan
        // supabase — room-nya nama presiden.
        val realtimeGroups = realtimeGroupsFor(backend, groupRepository.loadGroups())
        if (realtimeGroups.isEmpty()) return

        fun cursorOf(group: LocalGroup): Long =
            BridgeSettingsStore.realtimeCursor(this, group.id, backend)

        suspend fun fetchLatestOf(group: LocalGroup): List<RealtimeRow> =
            if (cf != null) {
                CloudflareRelayClient.fetchLatest(
                    cf, room = MuseRealtimeClient.roomForGroup(group.name)
                )
            } else {
                MuseRealtimeClient.fetchLatest(
                    settings, room = MuseRealtimeClient.roomForGroup(group.name)
                )
            }

        suspend fun fetchAfterOf(group: LocalGroup): List<RealtimeRow> =
            if (cf != null) {
                CloudflareRelayClient.fetchAfter(
                    cf, cursorOf(group),
                    MuseRealtimeClient.roomForGroup(group.name)
                )
            } else {
                MuseRealtimeClient.fetchAfter(
                    settings, cursorOf(group),
                    MuseRealtimeClient.roomForGroup(group.name)
                )
            }

        // Impor pertama per grup (cursor 0): riwayat terakhir tanpa
        // notifikasi, seperti impor pertama Bridge.
        val initialGroups = realtimeGroups.filter { cursorOf(it) == 0L }
        initialGroups.forEach { group ->
            val latest = runCatching { fetchLatestOf(group) }
                .onFailure { error ->
                    RelayLog.add(
                        "REALTIME",
                        "impor pertama $backend gagal: " +
                            (error.message ?: error.javaClass.simpleName)
                    )
                }.getOrNull()
            if (!latest.isNullOrEmpty()) {
                processRealtimeRows(
                    rows = latest,
                    groups = listOf(group),
                    settings = settings,
                    initialGroupIds = setOf(group.id),
                    backend = backend
                )
            }
        }
        // Catch-up grup yang sudah punya cursor.
        val existingGroups = realtimeGroups - initialGroups.toSet()
        existingGroups.forEach { group ->
            val rows = runCatching { fetchAfterOf(group) }.getOrNull()
            if (!rows.isNullOrEmpty()) {
                processRealtimeRows(rows, listOf(group), settings, emptySet(), backend)
            }
        }
        // v0.3.75 (Bos: bubble ngga muncul + lag): rescan PP
        // benar-benar async sekarang. Sebelumnya launch-nya
        // kosong dan rescan (fetch 500-1000 riwayat per grup,
        // dua backend) jalan sinkron di dalam forEach sebelum
        // socket connect — socket telat, bubble telat/hilang.
        serviceScope.launch {
            runCatching {
                rescanProfileMarkers(realtimeGroups, settings, cf, backend)
            }
        }
        val disconnected = CompletableDeferred<String>()
        fun onRow(row: RealtimeRow) {
            serviceScope.launch {
                runCatching {
                    val groupsNow = GroupRepository(this@BridgePollingService)
                        .loadGroups()
                        .let { realtimeGroupsFor(backend, it) }
                    if (groupsNow.isNotEmpty()) {
                        processRealtimeRows(
                            listOf(row), groupsNow, settings, emptySet(), backend
                        )
                    }
                }.onFailure { error ->
                    RelayLog.add(
                        "REALTIME",
                        "proses pesan $backend gagal: " +
                            (error.message ?: error.javaClass.simpleName)
                    )
                }
            }
        }
        fun onDisconnected(reason: String) {
            if (!disconnected.isCompleted) disconnected.complete(reason)
        }

        // Supabase: satu socket Phoenix semua room. Cloudflare:
        // satu socket per room grup realtime unik (DO per room);
        // satu putus -> semua ditutup, fallback poll, reconnect.
        var supabaseSocket: MuseRealtimeSocket? = null
        var cfSockets: List<CloudflareRelaySocket> = emptyList()
        if (cf != null) {
            val rooms = realtimeGroups
                .map { MuseRealtimeClient.roomForGroup(it.name) }
                .distinct()
            cfSockets = rooms.map { room ->
                CloudflareRelaySocket(cf, room, ::onRow, ::onDisconnected)
            }
            cloudflareSockets = cfSockets
            RelayLog.add(
                "REALTIME",
                "menyambung WebSocket Cloudflare relay (${rooms.size} room)"
            )
            cfSockets.forEach { it.connect() }
        } else {
            val socket = MuseRealtimeSocket(settings, ::onRow, ::onDisconnected)
            supabaseSocket = socket
            realtimeSocket = socket
            RelayLog.add("REALTIME", "menyambung WebSocket Supabase Realtime")
            socket.connect()
        }
        try {
            // Heartbeat tiap 10 detik; WebSocket jalur utama, catch-up REST cadangan ~20 detik (v0.1.51).
            var heartbeatTick = 0
            while (!disconnected.isCompleted) {
                val reason = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    disconnected.await()
                }
                if (reason != null) {
                    RelayLog.add("REALTIME", "WebSocket $backend putus: $reason")
                    break
                }
                val heartbeatOk = supabaseSocket?.heartbeat()
                    ?: cfSockets.all { it.heartbeat() }
                if (!heartbeatOk) {
                    RelayLog.add("REALTIME", "heartbeat $backend gagal, reconnect")
                    break
                }
                // v0.1.34 (Bos): catch-up REST berkala (~50 detik)
                // walau socket kelihatan hidup — socket bisa mati
                // diam-diam (proses dibekukan TECNO) dan heartbeat
                // lokal tetap "berhasil", pesan grup hilang tanpa
                // notifikasi. Dedupe id lokal menjaga tidak dobel.
                heartbeatTick++
                if (heartbeatTick % 2 == 0) {
                    val groupsNow = groupRepository.loadGroups()
                        .let { realtimeGroupsFor(backend, it) }
                    groupsNow.filter { cursorOf(it) > 0L }.forEach { group ->
                        val rows = runCatching { fetchAfterOf(group) }.getOrNull()
                        if (!rows.isNullOrEmpty()) {
                            processRealtimeRows(
                                rows, listOf(group), settings, emptySet(), backend
                            )
                        }
                    }
                }
            }
        } finally {
            supabaseSocket?.close()
            if (realtimeSocket === supabaseSocket) realtimeSocket = null
            cfSockets.forEach { it.close() }
            if (cloudflareSockets === cfSockets) cloudflareSockets = emptyList()
        }

        // Fallback poll ringan sekali sebelum reconnect (loop luar
        // memberi jeda REALTIME_RETRY_MS).
        val groupsNow = realtimeGroupsFor(backend, groupRepository.loadGroups())
        val cursored = groupsNow.filter { cursorOf(it) > 0L }
        cursored.forEach { group ->
            val rows = runCatching { fetchAfterOf(group) }.getOrNull()
            if (!rows.isNullOrEmpty()) {
                processRealtimeRows(rows, listOf(group), settings, emptySet(), backend)
            }
        }
    }

    /**
     * Simpan baris realtime ke grup mode realtime + notifikasi sama
     * seperti Bridge. Marker teks lama tetap jalan: [tim:] diimpor,
     * [pribadi:bos] ke Chat pribadi pengirim, [foto-profil:] ganti
     * foto, quote/mention di text. Id lokal deterministik per grup
     * supaya WebSocket + fallback poll tidak menggandakan.
     */
    private suspend fun processRealtimeRows(
        rows: List<RealtimeRow>,
        groups: List<LocalGroup>,
        settings: BridgeSettings,
        initialGroupIds: Set<String>,
        backend: String = RealtimeBackend.SUPABASE,
        forceNotifyRowIds: Set<Long> = emptySet()
    ) {
        if (rows.isEmpty() || groups.isEmpty()) return
        val groupRepository = GroupRepository(this)
        // Kunci sama dengan polling Bridge: keduanya load-modify-save
        // daftar pesan yang sama, tidak boleh balapan.
        // v1.9.206 (P8/P10): kunci hanya untuk load-modify-save +
        // cursor; notifikasi + unduh avatar jalan sesudah kunci lepas.
        val pendingNotifies = mutableListOf<() -> Unit>()
        val pendingMarkers = mutableListOf<RealtimeRow>()
        var anyVisible = false
        BridgeSyncLock.mutex.withLock {
            val cursors = groups.associate {
                it.id to BridgeSettingsStore.realtimeCursor(this, it.id, backend)
            }
            var allMessages: MutableList<LocalGroupMessage>? = null
            var messageIds: MutableSet<String>? = null
            fun messages(): MutableList<LocalGroupMessage> =
                allMessages ?: groupRepository.loadMessages().toMutableList()
                    .also {
                        allMessages = it
                        // v1.9.206 (P9): HashSet id pesan, bukan scan
                        // list.any { it.id == ... } per baris masuk.
                        messageIds = it.mapTo(HashSet()) { msg -> msg.id }
                    }
            fun ids(): MutableSet<String> {
                messages()
                return messageIds!!
            }
            val notifiedRowIds = mutableSetOf<Long>()

            rows.sortedBy { it.id }.forEach { row ->
                val matchingGroups = groups.filter {
                    MuseRealtimeClient.roomForGroup(it.name) == row.room
                }
                if (matchingGroups.isEmpty()) return@forEach
                val ownName =
                    PrivateBridge.normalize(row.sender) ==
                        PrivateBridge.normalize(settings.memberName)
                // v0.1.34 (Bos): nama sama != pasti kiriman sendiri.
                // NFD/rt.py dan perangkat lain memakai nama yang
                // sama; yang dilewati hanya kiriman app ini sendiri
                // (OwnMessageStore). Impor riwayat pertama tetap
                // melewati nama sendiri supaya tidak dobel dengan
                // salinan lokal "Kamu".
                val isInitialRow = matchingGroups.all { it.id in initialGroupIds }
                if (ownName && (isInitialRow ||
                        OwnMessageStore.consumeOwn(this, backend, row) ||
                        (row.id in forceNotifyRowIds &&
                            OwnMessageStore.isOwnRow(this, backend, row)))
                ) return@forEach
                // v0.4.22: vote marker teks anggota diimpor; baris
                // marker tidak tampil, penjelasan sesudahnya tampil
                // (dipotong saat pesan lokal dibuat di bawah).
                if (TeamStore.hasTextVoteMarker(row.text)) {
                    runCatching { TeamStore.importMarker(this, row.text, row.sender) }
                    if (TeamStore.stripTextVoteMarker(row.text).isBlank()) return@forEach
                } else if (TeamStore.isTeamMarker(row.text) &&
                    // Marker fitur tim: impor, tidak tampil sebagai chat.
                    runCatching { TeamStore.importMarker(this, row.text, row.sender) }
                        .getOrDefault(true)
                ) {
                    return@forEach
                }
                // Foto profil: markerId 0 karena ruang id realtime beda
                // dari Bridge; baris hanya diproses sekali berkat cursor.
                // v1.9.206 (P10): unduhan avatar sesudah kunci lepas.
                if (ProfilePhotoStore.parseMarkerUrl(row.text) != null ||
                    ProfilePhotoStore.parseNameMarker(row.text) != null
                ) {
                    pendingMarkers.add(row)
                    return@forEach
                }
                // Pesan pribadi untuk Bos: ke ruang Chat pribadi pengirim.
                // Id digeser supaya tidak bentrok id pesan Bridge lama;
                // Cloudflare digeser dua kali supaya tidak bentrok
                // baris pribadi Supabase dengan id room yang sama.
                val privatePair = PrivateBridge.toLocalMessage(
                    this,
                    BridgeIncomingMessage(
                        id = row.id + PRIVATE_ID_OFFSET *
                            if (backend == RealtimeBackend.CLOUDFLARE) 2 else 1,
                        from = row.sender,
                        text = row.text,
                        attachmentUri = row.attachments.firstOrNull()?.uri,
                        attachmentName = row.attachments.firstOrNull()?.name,
                        attachmentMime = row.attachments.firstOrNull()?.mime,
                        attachmentSize = row.attachments.firstOrNull()?.size ?: 0L,
                        attachments = row.attachments
                    ),
                    settings.memberName
                )
                if (privatePair != null) {
                    val (privateGroup, local) = privatePair
                    val list = messages()
                    val idSet = ids()
                    if (local.id in idSet && row.id in forceNotifyRowIds &&
                        matchingGroups.none { it.id in initialGroupIds } &&
                        !(GroupChatNavigation.appInForeground &&
                            GroupChatNavigation.openGroupId == privateGroup.id)
                    ) {
                        BridgeSettingsStore.saveLastBubbleRowId(
                            this, privateGroup.id, row.id, backend
                        )
                        pendingNotifies.add {
                            runCatching {
                                MuseNotificationHelper.showBridgeMessages(
                                    context = applicationContext,
                                    groupId = privateGroup.id,
                                    groupName = privateGroup.name,
                                    messages = listOf(local.senderLabel to local.text)
                                )
                            }
                        }
                    }
                    if (local.id !in idSet) {
                        list.add(local)
                        idSet.add(local.id)
                        anyVisible = true
                        val isInitial = matchingGroups.all { it.id in initialGroupIds }
                        if (!isInitial &&
                            !(GroupChatNavigation.appInForeground &&
                                GroupChatNavigation.openGroupId == privateGroup.id)
                        ) {
                            BridgeSettingsStore.saveLastBubbleRowId(
                                this, privateGroup.id, row.id, backend
                            )
                            pendingNotifies.add {
                                runCatching {
                                    MuseNotificationHelper.showBridgeMessages(
                                        context = applicationContext,
                                        groupId = privateGroup.id,
                                        groupName = privateGroup.name,
                                        messages = listOf(local.senderLabel to local.text)
                                    )
                                }
                            }
                        }
                    }
                    return@forEach
                }
                if (row.text.isBlank() && row.attachments.isEmpty()) return@forEach

                matchingGroups.forEach { group ->
                    // Id lokal per backend: id Cloudflare per room
                    // mulai 1, tidak boleh tertelan dedupe Supabase.
                    val localId = if (backend == RealtimeBackend.CLOUDFLARE) {
                        "rt_cf_msg_${group.id}_${row.id}"
                    } else {
                        "rt_msg_${group.id}_${row.id}"
                    }
                    val list = messages()
                    val idSet = ids()
                    val alreadyKnown =
                        row.id <= (cursors[group.id] ?: 0L) || localId in idSet
                    if (alreadyKnown) {
                        // v0.3.76: pesan sudah tersimpan/cursor
                        // maju tapi bubble belum pernah terbit
                        // (wake FCM) — posting heads-up+bubble
                        // sekali, jangan simpan pesan dobel.
                        if (row.id in forceNotifyRowIds &&
                            group.id !in initialGroupIds &&
                            notifiedRowIds.add(row.id) &&
                            !(GroupChatNavigation.appInForeground &&
                                GroupChatNavigation.openGroupId == group.id)
                        ) {
                            BridgeSettingsStore.saveLastBubbleRowId(
                                this, group.id, row.id, backend
                            )
                            pendingNotifies.add {
                                runCatching {
                                    val notificationStart = SystemClock.elapsedRealtime()
                                    MuseNotificationHelper.showBridgeMessages(
                                        context = applicationContext,
                                        groupId = group.id,
                                        groupName = group.name,
                                        messages = listOf(row.sender to row.text)
                                    )
                                    lastNotificationMs =
                                        SystemClock.elapsedRealtime() - notificationStart
                                }
                            }
                        }
                        return@forEach
                    }
                    val quote = BridgeQuote.parse(row.text)
                    // v0.1.74: impor pertama DM presiden — riwayat
                    // yang sudah ada lokal (jalur lama) jangan
                    // didobel; cocokkan pengirim (alias presiden)
                    // + isi persis.
                    if (group.id in initialGroupIds) {
                        val incomingText =
                            TeamStore.stripTextVoteMarker(quote?.text ?: row.text).trim()
                        val duplicate = list.any { existing ->
                            existing.groupId == group.id &&
                                existing.text.trim() == incomingText &&
                                MemberIdentity.samePerson(
                                    existing.senderLabel, row.sender
                                )
                        }
                        if (duplicate) return@forEach
                    }
                    val local = LocalGroupMessage(
                        id = localId,
                        groupId = group.id,
                        senderLabel = row.sender,
                        text = TeamStore.stripTextVoteMarker(quote?.text ?: row.text),
                        epochMs = System.currentTimeMillis(),
                        senderId = "bridge:${row.sender}",
                        attachmentUri = row.attachments.firstOrNull()?.uri,
                        attachmentName = row.attachments.firstOrNull()?.name,
                        attachmentMime = row.attachments.firstOrNull()?.mime,
                        attachmentSize = row.attachments.firstOrNull()?.size ?: 0L,
                        attachments = row.attachments,
                        replyToLabel = quote?.label,
                        replyToText = quote?.quotedText
                    )
                    list.add(local)
                    idSet.add(local.id)
                    anyVisible = true
                    if (row.text.contains("skill-count", ignoreCase = true)) {
                        runCatching {
                            TeamStore.importEmbeddedSkillCounts(this, row.text)
                        }
                    }
                    if (group.id !in initialGroupIds) {
                        if (MuseNotificationHelper.mentionsBos(local.text)) {
                            pendingNotifies.add {
                                runCatching {
                                    MuseNotificationHelper.showMention(
                                        context = applicationContext,
                                        groupId = group.id,
                                        groupName = group.name,
                                        sender = local.senderLabel,
                                        text = local.text,
                                        localMessageId = local.id
                                    )
                                }
                            }
                        }
                        if (notifiedRowIds.add(row.id) &&
                            !(GroupChatNavigation.appInForeground &&
                                GroupChatNavigation.openGroupId == group.id)
                        ) {
                            BridgeSettingsStore.saveLastBubbleRowId(
                                this, group.id, row.id, backend
                            )
                            pendingNotifies.add {
                                runCatching {
                                    val notificationStart = SystemClock.elapsedRealtime()
                                    MuseNotificationHelper.showBridgeMessages(
                                        context = applicationContext,
                                        groupId = group.id,
                                        groupName = group.name,
                                        messages = listOf(row.sender to row.text)
                                    )
                                    lastNotificationMs = SystemClock.elapsedRealtime() - notificationStart
                                }
                            }
                        }
                    }
                }
            }

            groups.forEach { group ->
                val room = MuseRealtimeClient.roomForGroup(group.name)
                val maxRowId = rows.filter { it.room == room }.maxOfOrNull { it.id }
                    ?: return@forEach
                val cursor = cursors[group.id] ?: 0L
                if (maxRowId > cursor) {
                    BridgeSettingsStore.saveRealtimeCursor(
                        this, group.id, maxRowId, backend
                    )
                }
            }
            if (anyVisible) {
                allMessages?.let { groupRepository.saveMessages(it) }
            }
        }
        // v1.9.206 (P10): notifikasi + foto profil di luar mutex.
        pendingNotifies.forEach { it() }
        var markersApplied = false
        pendingMarkers.forEach { row ->
            if (ProfilePhotoStore.applyMarker(this, row.sender, row.text, 0L) ||
                ProfilePhotoStore.applyNameMarker(this, row.sender, row.text, 0L)
            ) {
                markersApplied = true
            }
        }
        if (anyVisible || markersApplied) {
            sendBroadcast(
                Intent(ACTION_BRIDGE_MESSAGES).apply {
                    setPackage(packageName)
                    putExtra(EXTRA_NOTIFICATION_MS, lastNotificationMs)
                }
            )
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
        // v1.9.164: notifikasi foreground "Menunggu chat Bridge baru"
        // masih tampil di lock screen Bos. Kepentingan channel yang
        // sudah dibuat tidak bisa diturunkan, jadi hapus channel lama
        // dan pakai ID baru IMPORTANCE_MIN + VISIBILITY_SECRET.
        // Notifikasi pesan grup asli memakai channel terpisah
        // (HIGH/PUBLIC di MuseNotificationHelper), tetap muncul.
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        runCatching { manager.deleteNotificationChannel(PREV_CHANNEL_ID) }
        runCatching { manager.deleteNotificationChannel(OLD_CHANNEL_ID) }
        // v0.4.50 (Bos): channel v4 IMPORTANCE_MIN masih nongol di
        // lock screen TECNO. Android memang tidak menganjurkan MIN
        // buat foreground service; sistem bisa menaikkan tampilannya.
        // Pakai ID v5 baru IMPORTANCE_LOW + VISIBILITY_SECRET:
        // kategori terpisah, senyap, tidak tampil di lock screen,
        // service tetap foreground/hidup. Kategori ini juga bisa
        // dimatikan Bos sendiri tanpa mematikan notif pesan/Auto Acc.
        runCatching { manager.deleteNotificationChannel(V3_CHANNEL_ID) }
        // v1.9.169: channel notifikasi startForeground WAJIB ada.
        // v1.9.166 menghapus CHANNEL_ID di sini lalu buildNotification
        // memakainya -> "Bad notification for startForeground"
        // RemoteServiceException dari sistem, FC pas app dibuka dan
        // tidak tertangkap runCatching. Buat channel MIN/SECRET baru,
        // notifikasi tetap dilepas di onStartCommand.
        runCatching {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Penjaga Chat Grup",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Penjaga chat grup di latar belakang. Boleh dimatikan, service tetap jalan"
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    lockscreenVisibility = Notification.VISIBILITY_SECRET
                }
            )
        }
        // Channel lama dibuang sesudah v5 siap, biar kategori di
        // pengaturan HP tidak dobel dan notif lama tidak nyangkut.
        runCatching { manager.deleteNotificationChannel(V4_CHANNEL_ID) }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // v0.4.48 (Bos): notif penjaga ini wajib ada selama service
        // foreground hidup (aturan Android, tidak bisa dihapus total
        // tanpa mematikan penjaga chat). Disembunyikan semaksimal
        // mungkin: channel LOW + VISIBILITY_SECRET (tidak tampil di
        // lock screen), senyap, tanpa badge, dan TIDAK ongoing lagi
        // supaya bisa digeser hilang dari shade (Android 14+ service
        // tetap jalan). Notifikasi pesan asli channel terpisah,
        // tidak ikut berubah.
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .setContentTitle("You Ai • Chat grup")
            .setContentText("Menunggu chat grup baru")
            .setOngoing(false)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setLocalOnly(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .setContentIntent(openPending)
            .build()
    }

    companion object {
        const val ACTION_BRIDGE_MESSAGES = "com.you.ai.ACTION_BRIDGE_MESSAGES"
        const val EXTRA_NOTIFICATION_MS = "notification_ms"
        const val EXTRA_GROUP_ID = "bridge_group_id"

        private const val CHANNEL_ID = "bridge_guardian_secret_v5"
        private const val V4_CHANNEL_ID = "bridge_polling_hidden_v4"
        private const val V3_CHANNEL_ID = "bridge_polling_hidden_v3"
        private const val OLD_CHANNEL_ID = "bridge_polling_hidden_v2"
        private const val PREV_CHANNEL_ID = "bridge_polling_min"
        private const val LEGACY_CHANNEL_ID = "bridge_polling"
        private const val NOTIF_ID = 9102
        private const val POLL_INTERVAL_MS = 5_000L // v0.1.51: 12dtk -> 5dtk
        // Jeda antar siklus realtime (cek grup baru / reconnect +
        // fallback poll). WebSocket sehat = siklus tidak selesai.
        private const val REALTIME_RETRY_MS = 3_000L // v0.1.51: reconnect 12dtk -> 3dtk
        private const val UPDATE_CHECK_MS = 10 * 60_000L // v0.4.41: cek update tiap 10 menit
        private const val PRIVATE_ID_OFFSET = 1_000_000_000_000L

        const val ACTION_WAKE = "com.you.ai.ACTION_FCM_WAKE"
        const val EXTRA_WAKE_ROOM = "wake_room"

        /** FCM wake: hidupkan service + catch-up pesan sekarang. */
        fun wake(context: Context, room: String) {
            val settings = runCatching { BridgeSettingsStore.load(context) }.getOrNull() ?: return
            val cloudflareReady = RealtimeBackend.cloudflareSettings(context) != null &&
                settings.memberName.isNotBlank()
            if (!settings.isConfigured && !cloudflareReady) return
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, BridgePollingService::class.java).apply {
                        action = ACTION_WAKE
                        putExtra(EXTRA_WAKE_ROOM, room)
                    }
                )
            }.onFailure { error ->
                RelayLog.add(
                    "FCM",
                    "wake service gagal mulai: ${error.message ?: error.javaClass.simpleName}"
                )
            }
        }

        fun startIfNeeded(context: Context) {
            val settings = runCatching { BridgeSettingsStore.load(context) }.getOrNull() ?: return
            // v1.9.173: cukup Bridge terkonfigurasi — pesan pribadi
            // anggota harus tetap masuk walau tidak ada grup Bridge.
            // v0.3.13: mode Cloudflare cukup URL Worker + nama anggota.
            val cloudflareReady = RealtimeBackend.cloudflareSettings(context) != null &&
                settings.memberName.isNotBlank()
            if (!settings.isConfigured && !cloudflareReady) return
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, BridgePollingService::class.java)
                )
            }.onFailure { error ->
                RelayLog.add(
                    "BRIDGE",
                    "service notifikasi gagal mulai: ${error.message ?: error.javaClass.simpleName}"
                )
            }
        }
    }
}
