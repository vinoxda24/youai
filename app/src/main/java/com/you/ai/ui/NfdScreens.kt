package com.you.ai.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.Build
import android.widget.Toast
import com.you.ai.BridgeQuote
import com.you.ai.R
import com.you.ai.ProfilePhotoStore
import com.you.ai.ProxyManager
import com.you.ai.ProfileExtras
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

// ======================================================================
// LAYAR UTAMA NFD — tata letak persis file desain Baru 6:
// topbar pil kaca, hero, 4 kartu statistik, 5 halaman, dock kaca bawah.
// ======================================================================

// v0.4.22: ikon Dazzle Line Icons (acc Bos atas simulasi).
enum class NfdTab(val label: String, val icon: Int) {
    // v0.3.1 (Bos): menu Chat = daftar chat (Chat pribadi/Grup/
    // Semua), daftar akun jadi menu Akun tersendiri.
    CHAT("Chat", R.drawable.ic_dz_message_circle),
    AKUN("Akun", R.drawable.ic_dz_circle_user),
    GRUP("Grup", R.drawable.ic_dz_users),
    AGEN("Agen", R.drawable.ic_dz_user),
    AKTIVITAS("Tools", R.drawable.ic_dz_chart_column),
    PENGATURAN("Pengaturan", R.drawable.ic_dz_gear),
    OBROLAN("Obrolan", R.drawable.ic_dz_message_square),
}

enum class NfdAccountFilter(val label: String) {
    SEMUA("All"), AKTIF("Aktif"), BATAS("Dekat batas"), ISTIRAHAT("Istirahat"),
}

data class FeedItem(val time: String, val who: String, val text: String)

/** Status akun untuk filter (file desain: aktif / batas / istirahat). */
fun accountStatusOf(a: MuseAccount): String = when {
    a.sessionExpired || a.status == AccountStatus.NEW -> "istirahat"
    (a.usageQuota?.weeklyUsedPercent ?: 0) >= 85 -> "batas"
    else -> "aktif"
}

fun hexColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex)).copy(alpha = 0.35f)
}.getOrDefault(Color(0xFFA87C2A))

/** Semua aksi layar → mesin (MainActivity). */
class NfdActions(
    val onSyncQuotas: () -> Unit,
    val onOpenAccount: (MuseAccount) -> Unit,
    val onAddAccount: (String, String) -> Unit,
    val onRenameAccount: (MuseAccount, String) -> Unit,
    val onDeleteAccount: (MuseAccount) -> Unit,
    val onResetAccount: (MuseAccount) -> Unit,
    val onAgentsChanged: (List<NfdAgent>) -> Unit,
    val onSendGroupMessage: (LocalGroup, String) -> Unit,
    val onRunQa: (LocalGroup, String) -> Unit,
    val onSetQaMode: (LocalGroup, Boolean) -> Unit,
    val onCreateGroup: (String, List<String>) -> Unit,
    val onUpdateGroup: (LocalGroup, String, List<String>) -> Unit = { _, _, _ -> },
    val onDeleteGroup: (LocalGroup) -> Unit = {},
    val onToggleGroupPin: (LocalGroup) -> Unit = {},
    val onSetRelayRounds: (LocalGroup, Int) -> Unit = { _, _ -> },
    val onSetTransportMode: (LocalGroup, String) -> Unit = { _, _ -> },
    val onStartAutoMode: (LocalGroup) -> Unit = {},
    val onStopAutoMode: () -> Unit = {},
    val onEditGroupMessage: (LocalGroup, LocalGroupMessage, String) -> Unit = { _, _, _ -> },
    val onExportBackup: () -> Unit = {},
    val onImportBackup: () -> Unit = {},
    val onDriveBackup: () -> Unit = {},
    val onDriveRestore: () -> Unit = {},
    val onOpenGroupChat: (LocalGroup, String?) -> Unit,
    val onChangeAccountPhoto: (MuseAccount) -> Unit = {},
    val onChangeGroupPhoto: (LocalGroup) -> Unit = {},
    val onChangeSenderPhoto: (String) -> Unit = {},
    val onSendAgentMessage: (NfdAgent, String) -> Unit,
    val onRunDiscussion: (String) -> Unit,
    val onClearAgentLog: (NfdAgent) -> Unit,
    val onStopRelay: () -> Unit,
    // v0.4.12 (Bos): Broadcast halaman Chat → kirim masal ke
    // chat pribadi akun terpilih (broadcastPrivate MainActivity).
    val onBroadcastPrivate: (List<String>, String) -> Unit = { _, _ -> },
    val onSetWebViewPower: (Boolean) -> Unit = {},
    // v0.3.94 (Bos): profil tidur/bangun + logout per profil.
    val onSleepAccount: (MuseAccount) -> Unit = {},
    val onWakeAccount: (MuseAccount) -> Unit = {},
    val onLogoutAccount: (MuseAccount) -> Unit = {},
)

// ======================================================================
// ELIXIR v0.2.0 — SHELL DRAWER (spek simulasi drawer Bos):
// drawer Push dari kiri (isi ikut bergeser persis selebar drawer,
// tanpa overlay), lebar 44% maks 168dp, tanpa dock bawah.
// Menu: Chat, Grup, Agen, Aktivitas & Tools, Pengaturan.
// Klik item langsung membuka halamannya selagi drawer menutup.
// Top bar: lingkaran kaca 34dp semua sama — logo api (glyph kecil,
// background tetap), judul ELIXIR, sinkron kuota ikon saja;
// di layar Chat sinkron diganti ikon pencarian yang mengembang
// dan judul ELIXIR dibuang (hanya di chat).
// ======================================================================

@Composable
fun NfdHome(
    accounts: List<MuseAccount>,
    agents: List<NfdAgent>,
    groups: List<LocalGroup>,
    groupMessages: List<LocalGroupMessage>,
    dailyActivity: List<DailyActivityPoint>,
    feedItems: List<FeedItem>,
    selectedTab: NfdTab,
    onTabSelected: (NfdTab) -> Unit,
    syncing: Boolean,
    relayRunningGroupId: String?,
    autoRunningGroupId: String? = null,
    relayStatusText: String,
    telemetry: HomeTelemetry = HomeTelemetry(),
    actions: NfdActions,
) {
    val p = NfdColors
    val hazeState = LocalHazeState.current
    val lab = LocalGlassLab.current
    // v0.4.17 (Bos: blur dialog ilang): dialog halaman
    // dirender host di akar ini, konten di belakangnya
    // di-blur langsung (sumber Haze hanya wallpaper, isi
    // halaman tidak pernah ter-blur oleh kaca dialog).
    val dialogHost = remember { GlassDialogHost() }
    var showGlassLab by remember { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) }
    // v0.3.81 (Bos): drawer dua mode — Samping (default, persis
    // sekarang) / Bawah (bottom bar). Setting di Pengaturan.
    val homeContext = LocalContext.current
    val drawerModePrefs = remember {
        homeContext.getSharedPreferences("elixir_drawer", android.content.Context.MODE_PRIVATE)
    }
    var drawerBawah by remember {
        mutableStateOf(drawerModePrefs.getString("drawer_mode", "samping") == "bawah")
    }
    // v0.3.97 (Bos): tampilan tab bottom bar — Ikon (default,
    // pil aktif ikon di tengah saja) / Nama / Ikon+Nama.
    var tabStyle by remember {
        mutableStateOf(drawerModePrefs.getString("bottom_tab_style", "ikon") ?: "ikon")
    }
    var lainnyaOpen by remember { mutableStateOf(false) }
    var chatSearchOpen by remember { mutableStateOf(false) }
    var chatQuery by remember { mutableStateOf("") }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    // v0.2.5 (verdict Bos: "Keliatan garisnya?"): slot +10dp
    // supaya panel drawer punya celah kanan 10dp dari batas
    // konten — tepi panel tidak lagi segaris dengan tepi
    // konten (garis vertikal kelihatan). Lebar isi panel sama.
    val drawerWidthDp = minOf(screenWidthDp * ElixirSpec.DrawerWidthFraction, 184f) + 10f
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (drawerOpen && !drawerBawah) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 420,
            easing = androidx.compose.animation.core.CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f),
        ),
        label = "drawerProgress",
    )
    Box(modifier = Modifier.fillMaxSize()) {
        // Elixir v0.2.1 — AKAR blur modar (verdict Bos: blur hanya
        // di panel Lab Kaca): sumber Haze dulu membungkus SELURUH
        // kotak konten, termasuk kartu kaca di dalamnya. Haze
        // hanya blur untuk hazeChild DI LUAR sumbernya — panel Lab
        // Kaca duduk di luar kotak konten, makanya cuma dia yang
        // blur; semua kartu/top bar di dalam sumber tidak pernah
        // dapat blur. Kini sumber Haze HANYA lapisan latar layar
        // penuh; drawer, konten, dan panel semua hazeChild di
        // luar sumber.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hazeState != null) Modifier.haze(state = hazeState) else Modifier),
        ) {
            NfdBackground()
        }
        // v0.2.2 GHOSTING (video Bos): drawer dulu selalu
        // tergambar penuh di belakang lembar konten TEMBUS
        // (tint alpha 0.15-0.40); selama animasi Push bagian
        // kanan drawer berada di bawah konten dan teks menu
        // tembus bertumpuk dengan teks halaman = bayangan dobel.
        // Kini drawer di-clip persis selebar yang terbuka
        // (tidak pernah di bawah konten) dan lembar konten
        // tanpa tint tembus — bersih seperti Salt.
        val dialogBlurDp = if (dialogHost.entry != null || showGlassLab) {
            lab.materialBlur() ?: 0f
        } else 0f
        Box(
            modifier = Modifier
                .width((drawerWidthDp * progress).dp)
                .fillMaxHeight()
                .then(if (dialogBlurDp > 0f) Modifier.blur(dialogBlurDp.dp) else Modifier)
                .clipToBounds(),
        ) {
        ElixirDrawer(
            widthDp = drawerWidthDp,
            selectedTab = selectedTab,
            accountsCount = accounts.size,
            groupsCount = groups.count { it.privateAccountId == null },
            onSelect = { tab ->
                onTabSelected(tab)
                drawerOpen = false
            },
        )
        }
        // Konten utama: geser persis selebar drawer × progress,
        // radius konten maks 28 saat terbuka, scrim tipis.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (dialogBlurDp > 0f) Modifier.blur(dialogBlurDp.dp) else Modifier)
                // graphicsLayer: geser tanpa relayout tiap frame
                // (offset lama + blur Haze = frame berat/smear).
                .graphicsLayer {
                    translationX = drawerWidthDp.dp.toPx() * progress
                }
                // v0.2.1 (koreksi Bos: "Sambugin ajah jangan di
                // round", "Atas sam bawah itu"): panel konten TANPA
                // lengkungan sudut atas/bawah — rata menyambung ke
                // tepi layar saat drawer terbuka.
                // Tanpa tint tembus: halaman langsung di atas
                // latar gambar; kartu kaca mem-blur gambar itu.
                // Seret dari tepi kiri (≤30dp) membuka, seret balik menutup.
                .pointerInput(drawerOpen, drawerBawah) {
                    if (drawerBawah) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = { },
                        onHorizontalDrag = { change, dragAmount ->
                            val startX = change.position.x - dragAmount
                            if (!drawerOpen && startX <= 30.dp.toPx() && dragAmount > 24f) {
                                drawerOpen = true
                            } else if (drawerOpen && dragAmount < -24f) {
                                drawerOpen = false
                            }
                        },
                    )
                },
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalDrawerShiftDp provides drawerWidthDp * progress,
                LocalGlassDialogHost provides dialogHost,
            ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                ElixirTopBar(
                    selectedTab = selectedTab,
                    // v0.3.82 (Bos): mode Bawah hamburger atas hilang,
                    // pindah menggantikan titik tiga di bottom bar.
                    showBurger = !drawerBawah,
                    drawerOpen = if (drawerBawah) lainnyaOpen else drawerOpen,
                    onToggleDrawer = {
                        if (drawerBawah) lainnyaOpen = !lainnyaOpen
                        else drawerOpen = !drawerOpen
                    },
                    onSyncQuotas = actions.onSyncQuotas,
                    syncing = syncing,
                    searchOpen = chatSearchOpen,
                    searchQuery = chatQuery,
                    onSearchToggle = {
                        if (chatSearchOpen) chatQuery = ""
                        chatSearchOpen = !chatSearchOpen
                    },
                    onSearchChange = { chatQuery = it },
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            start = 16.dp, end = 16.dp, top = 8.dp,
                            bottom = if (drawerBawah) 76.dp else 0.dp,
                        ),
                ) {
                    when (selectedTab) {
                        NfdTab.AKUN -> AkunPage(
                            accounts = accounts,
                            onOpenAccount = actions.onOpenAccount,
                            onSyncQuotas = actions.onSyncQuotas,
                            syncing = syncing,
                            onAddAccount = actions.onAddAccount,
                            onRenameAccount = actions.onRenameAccount,
                            onDeleteAccount = actions.onDeleteAccount,
                            onResetAccount = actions.onResetAccount,
                            onSleepAccount = actions.onSleepAccount,
                            onWakeAccount = actions.onWakeAccount,
                            onLogoutAccount = actions.onLogoutAccount,
                            onChangeAccountPhoto = actions.onChangeAccountPhoto,
                            onExportBackup = actions.onExportBackup,
                            onImportBackup = actions.onImportBackup,
                            onOpenGlassLab = { showGlassLab = true },
                            searchQuery = chatQuery,
                        )
                        NfdTab.CHAT -> GrupPage(
                            groups = groups,
                            groupMessages = groupMessages,
                            agents = agents,
                            accounts = accounts,
                            relayRunningGroupId = relayRunningGroupId,
                            autoRunningGroupId = autoRunningGroupId,
                            relayStatusText = relayStatusText,
                            onSendGroupMessage = actions.onSendGroupMessage,
                            onRunQa = actions.onRunQa,
                            onSetQaMode = actions.onSetQaMode,
                            onCreateGroup = actions.onCreateGroup,
                            onUpdateGroup = actions.onUpdateGroup,
                            onDeleteGroup = actions.onDeleteGroup,
                            onToggleGroupPin = actions.onToggleGroupPin,
                            onSetRelayRounds = actions.onSetRelayRounds,
                            onSetTransportMode = actions.onSetTransportMode,
                            onStartAutoMode = actions.onStartAutoMode,
                            onStopAutoMode = actions.onStopAutoMode,
                            onOpenGroupChat = actions.onOpenGroupChat,
                            onChangeGroupPhoto = actions.onChangeGroupPhoto,
                            onStopRelay = actions.onStopRelay,
                            onOpenGlassLab = { showGlassLab = true },
                            searchQuery = chatQuery,
                            pageTitle = "Chat",
                            initialFilter = "pribadi",
                            onBroadcastPrivate = actions.onBroadcastPrivate,
                        )
                        NfdTab.GRUP -> GrupPage(
                            groups = groups,
                            groupMessages = groupMessages,
                            agents = agents,
                            accounts = accounts,
                            relayRunningGroupId = relayRunningGroupId,
                            autoRunningGroupId = autoRunningGroupId,
                            relayStatusText = relayStatusText,
                            onSendGroupMessage = actions.onSendGroupMessage,
                            onRunQa = actions.onRunQa,
                            onSetQaMode = actions.onSetQaMode,
                            onCreateGroup = actions.onCreateGroup,
                            onUpdateGroup = actions.onUpdateGroup,
                            onDeleteGroup = actions.onDeleteGroup,
                            onToggleGroupPin = actions.onToggleGroupPin,
                            onSetRelayRounds = actions.onSetRelayRounds,
                            onSetTransportMode = actions.onSetTransportMode,
                            onStartAutoMode = actions.onStartAutoMode,
                            onStopAutoMode = actions.onStopAutoMode,
                            onOpenGroupChat = actions.onOpenGroupChat,
                            onChangeGroupPhoto = actions.onChangeGroupPhoto,
                            onStopRelay = actions.onStopRelay,
                            onOpenGlassLab = { showGlassLab = true },
                            searchQuery = "",
                        )
                        NfdTab.AGEN -> AgenPage(
                            agents = agents,
                            accounts = accounts,
                            onAgentsChanged = actions.onAgentsChanged,
                            onChangeAccountPhoto = actions.onChangeAccountPhoto,
                            onOpenGlassLab = { showGlassLab = true },
                            searchQuery = "",
                        )
                        NfdTab.AKTIVITAS -> AktivitasPage(
                            accounts = accounts,
                            agents = agents,
                            groupMessages = groupMessages,
                            dailyActivity = dailyActivity,
                            feedItems = feedItems,
                            telemetry = telemetry,
                            onOpenGlassLab = { showGlassLab = true },
                            searchQuery = "",
                            onSyncQuotas = actions.onSyncQuotas,
                            onOpenObrolan = { onTabSelected(NfdTab.OBROLAN) },
                            onExportBackup = actions.onExportBackup,
                            onImportBackup = actions.onImportBackup,
                            onSetWebViewPower = actions.onSetWebViewPower,
                        )
                        NfdTab.OBROLAN -> ObrolanPage(
                            agents = agents,
                            accounts = accounts,
                            groups = groups,
                            groupMessages = groupMessages,
                            onSendAgentMessage = actions.onSendAgentMessage,
                            onRunDiscussion = actions.onRunDiscussion,
                            onClearAgentLog = actions.onClearAgentLog,
                            onOpenGlassLab = { showGlassLab = true },
                            searchQuery = "",
                        )
                        NfdTab.PENGATURAN -> PengaturanPage(
                            tabStyle = tabStyle,
                            onTabStyleChange = { style ->
                                tabStyle = style
                                drawerModePrefs.edit()
                                    .putString("bottom_tab_style", style)
                                    .apply()
                            },
                            drawerBawah = drawerBawah,
                            onDrawerBawahChange = { bawah ->
                                drawerBawah = bawah
                                drawerOpen = false
                                lainnyaOpen = false
                                drawerModePrefs.edit()
                                    .putString("drawer_mode", if (bawah) "bawah" else "samping")
                                    .apply()
                            },
                            accounts = accounts,
                            onOpenGlassLab = { showGlassLab = true },
                            onExportBackup = actions.onExportBackup,
                            onImportBackup = actions.onImportBackup,
                            onDriveBackup = actions.onDriveBackup,
                            onDriveRestore = actions.onDriveRestore,
                        )
                    }
                }
            }
            }
            if (drawerBawah) {
                BottomDrawerBar(
                    tabStyle = tabStyle,
                    selectedTab = selectedTab,
                    onSelect = { tab ->
                        onTabSelected(tab)
                        lainnyaOpen = false
                    },
                    lainnyaOpen = lainnyaOpen,
                    onLainnyaOpenChange = { lainnyaOpen = it },
                )
            }
            // v0.3.8 (Bos video): penangkap ketuk transparan
            // di atas konten DIBUANG — dia memblokir scroll
            // konten saat drawer terbuka. Konten tetap bisa
            // di-scroll/diklik; tutup drawer via hamburger,
            // geser kiri, atau pilih menu.
        }
        // Dialog ter-host: di atas konten ter-blur, dialognya
        // sendiri tetap tajam berkaca seperti semula.
        dialogHost.entry?.second?.invoke()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ElixirDrawer(
    widthDp: Float,
    selectedTab: NfdTab,
    accountsCount: Int,
    groupsCount: Int,
    onSelect: (NfdTab) -> Unit,
) {
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    val p = NfdColors
    val lab = LocalGlassLab.current
    val hazeState = LocalHazeState.current
    val dark = lab.darkMode || lab.followSystem
    Column(
        modifier = Modifier
            .width(widthDp.dp)
            // v0.2.4 (verdict Bos "Ketinggian"): drawer panel
            // MELAYANG ala Salt — margin kiri/atas/bawah, tinggi
            // mengikuti isi, tidak membentang penuh layar.
            // Push tetap: slot selebar drawer mendorong isi,
            // panel di dalamnya menyisakan celah tepi.
            .statusBarsPadding()
            // v0.2.5: celah kanan 10dp juga (dulu 0 — tepi kanan
            // panel rata persis di batas konten, border-nya jadi
            // garis lurus kelihatan). Slot dilebarkan 10dp di
            // pemanggil, lebar isi panel tidak berubah.
            .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 16.dp)
            .clip(RoundedCornerShape(ElixirSpec.DrawerRadius))
            // v0.2.1: drawer ikut blur beneran — sumber Haze kini
            // latar layar penuh di belakang drawer, blur ikut
            // slider Besar blur. v0.3.6 (Bos: "Tuh masih ijo"):
            // tint panel navy-teal #101921 diganti solid Salt
            // gelap keunguan (solidBackground #15121B) di semua
            // mode material — drawer tidak hijau/teal lagi.
            .then(
                if (lab.materialBlur() == null) {
                    Modifier // Youai (Bos): bg drawer luar dibuang, tiap grup panel sendiri
                } else if (hazeState != null) {
                    Modifier.hazeChild(state = hazeState) {
                        blurRadius = lab.materialBlur()!!.dp
                        backgroundColor = p.solidBackground.copy(alpha = 0.62f)
                        noiseFactor = 0.03f
                        inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                    }
                } else Modifier.background(p.solidBackground.copy(alpha = 0.72f))
            )
            .padding(top = 16.dp, start = 8.dp, end = 8.dp, bottom = 14.dp),
    ) {
        // Head drawer: avatar + nama + sub.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.glass)
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val logoFile = java.io.File(buzzCtx.filesDir, "elixir_logo.jpg")
            var logoTick by remember { mutableStateOf(0) }
            val pickLogo = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.GetContent(),
            ) { uri ->
                if (uri != null) {
                    runCatching {
                        buzzCtx.contentResolver.openInputStream(uri)?.use { input ->
                            logoFile.outputStream().use { input.copyTo(it) }
                        }
                    }
                    logoTick++
                }
            }
            val logoBitmap = remember(logoTick) {
                if (logoFile.exists()) android.graphics.BitmapFactory.decodeFile(logoFile.absolutePath) else null
            }
            if (logoBitmap != null) {
                Image(
                    bitmap = logoBitmap.asImageBitmap(),
                    contentDescription = "Logo Elixir",
                    modifier = Modifier.size(38.dp).clip(CircleShape)
                        .combinedClickable(onClick = {}, onLongClick = { pickLogo.launch("image/*") }),
                    contentScale = ContentScale.Crop,
                )
            } else {
                // v0.4.70: logo bawaan native vector, tint aksen
                // dinamis; tekan lama tetap bisa ganti foto sendiri.
                Box(
                    modifier = Modifier.size(38.dp)
                        .nfdGlass(CircleShape, p.glassStrong)
                        .combinedClickable(onClick = {}, onLongClick = { pickLogo.launch("image/*") }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_logo_robot),
                        contentDescription = "Logo Elixir",
                        tint = logoRobotTint(),
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Column {
                Text(
                    text = "YOUAI",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                    fontSize = 16.sp, color = Color(0xFFEEF4F6), maxLines = 1,
                )
            }
        }
        // v0.2.6: garis pemisah di bawah kepala drawer DIBUANG
        // (garis horizontal kelihatan di area atas drawer;
        // Salt tidak memakainya, grup menu sudah terpisah kartu).
        Spacer(modifier = Modifier.height(8.dp))
        // v0.2.3 (perbandingan Bos vs Salt): menu drawer dalam
        // kartu kaca berkelompok, ikon tiap menu berwarna dalam
        // chip, jarak antar grup rapi — rasa Salt, urutan tetap.
        data class DrawerItem(val tab: NfdTab, val label: String, val badge: String?, val color: Color)
        val itemByTab = mapOf(
            NfdTab.CHAT to DrawerItem(NfdTab.CHAT, "Chat", null, p.btn),
            // v0.3.24 (Bos): label "SKY" bawaan desain awal
            // di menu Grup dihilangkan, tidak ada fungsi.
            NfdTab.GRUP to DrawerItem(NfdTab.GRUP, "Grup", null, p.btn),
            NfdTab.AGEN to DrawerItem(NfdTab.AGEN, "Agen", null, p.btn),
            NfdTab.AKUN to DrawerItem(NfdTab.AKUN, "Akun", accountsCount.takeIf { it > 0 }?.toString(), p.btn),
            NfdTab.AKTIVITAS to DrawerItem(NfdTab.AKTIVITAS, "Tools", null, p.btn),
            NfdTab.PENGATURAN to DrawerItem(NfdTab.PENGATURAN, "Pengaturan", null, p.btn),
        )
        // v0.3.23 (Bos): menu drawer tekan lama + seret untuk
        // mengatur urutan sesuai keinginan. Slot kartu grup
        // tetap 4+1+1 seperti sebelumnya, item bebas pindah
        // slot lintas kartu. Urutan tersimpan persisten.
        val context = LocalContext.current
        val drawerPrefs = remember {
            context.getSharedPreferences("elixir_drawer", android.content.Context.MODE_PRIVATE)
        }
        val defaultOrder = listOf(
            NfdTab.CHAT, NfdTab.GRUP, NfdTab.AGEN, NfdTab.AKUN,
            NfdTab.AKTIVITAS, NfdTab.PENGATURAN,
        )
        var menuOrder by remember {
            val saved = drawerPrefs.getString("menu_order", null)
                ?.split(",")
                ?.mapNotNull { name -> NfdTab.entries.firstOrNull { it.name == name } }
                ?.distinct()
            mutableStateOf(
                if (saved != null && saved.size == defaultOrder.size &&
                    saved.containsAll(defaultOrder)
                ) saved else defaultOrder
            )
        }
        var draggingTab by remember { mutableStateOf<NfdTab?>(null) }
        var dragOffsetPx by remember { mutableStateOf(0f) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        val rowHeightsPx = remember { mutableMapOf<NfdTab, Float>() }
        // Posisi atas tiap slot (px) mengikuti kartu 4+1+1:
        // padding kartu 4dp, pemisah 1dp, jarak antar kartu 12dp.
        fun slotTops(order: List<NfdTab>): List<Float> {
            val pad = with(density) { 4.dp.toPx() }
            val divider = with(density) { 1.dp.toPx() }
            val gap = with(density) { 12.dp.toPx() }
            val defaultH = with(density) { ElixirSpec.MenuRowMinHeight.toPx() }
            val tops = mutableListOf<Float>()
            var y = 0f
            val cardSizes = listOf(4, 2)
            var idx = 0
            cardSizes.forEachIndexed { cardIndex, size ->
                if (cardIndex > 0) y += gap
                y += pad
                repeat(size) { i ->
                    if (i > 0) y += divider
                    tops += y
                    y += rowHeightsPx[order[idx]] ?: defaultH
                    idx++
                }
                y += pad
            }
            return tops
        }
        fun saveOrder(order: List<NfdTab>) {
            drawerPrefs.edit()
                .putString("menu_order", order.joinToString(",") { it.name })
                .apply()
        }
        val cardSizes = listOf(4, 2)
        var slotIndex = 0
        cardSizes.forEachIndexed { cardIndex, size ->
            if (cardIndex > 0) Spacer(modifier = Modifier.height(12.dp))
            Column(
                // Youai (Bos): tiap grup menu panel bg sendiri
                // terpisah ala Salt (Aktivitas & Pengaturan pisah).
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.glass)
                    .padding(4.dp),
            ) {
                repeat(size) { indexInCard ->
                    val mySlot = slotIndex++
                    val tab = menuOrder[mySlot]
                    val item = itemByTab.getValue(tab)
                    key(tab) {
                        val selected = item.tab == selectedTab ||
                            (item.tab == NfdTab.AKTIVITAS && selectedTab == NfdTab.OBROLAN)
                        val isTools = item.tab == NfdTab.AKTIVITAS
                        val dragging = draggingTab == tab
                        if (indexInCard > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 46.dp, end = 8.dp)
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.07f)),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = ElixirSpec.MenuRowMinHeight)
                                .onSizeChanged { rowHeightsPx[tab] = it.height.toFloat() }
                                .zIndex(if (dragging) 1f else 0f)
                                .graphicsLayer {
                                    if (dragging) {
                                        translationY = dragOffsetPx
                                        scaleX = 1.03f
                                        scaleY = 1.03f
                                        // v0.3.90 (Bos): tanpa shadow, drag bersih tanpa kotak hitam
                                    }
                                }
                                .clip(RoundedCornerShape(16.dp))
                                // v0.3.23 (Bos): background/pil aktif
                                // item drawer tingginya dikecilin —
                                // lebar tetap penuh, inset vertikal
                                // 7dp, teks+ikon tetap, area
                                // ketuk/seret tetap sebesar baris.
                                .drawBehind {
                                    val pillColor = when {
                                        dragging -> p.ok
                                        selected -> p.ok
                                        else -> null
                                    }
                                    if (pillColor != null) {
                                        val insetY = 7.dp.toPx()
                                        drawRoundRect(
                                            color = pillColor,
                                            topLeft = Offset(0f, insetY),
                                            size = Size(
                                                this.size.width,
                                                this.size.height - insetY * 2,
                                            ),
                                            cornerRadius = CornerRadius(12.dp.toPx()),
                                        )
                                        drawRoundRect(
                                            color = p.edgeSoft,
                                            topLeft = Offset(0f, insetY),
                                            size = Size(
                                                this.size.width,
                                                this.size.height - insetY * 2,
                                            ),
                                            cornerRadius = CornerRadius(12.dp.toPx()),
                                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                                        )
                                    }
                                }
                                .pointerInput(tab) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            buzzLongPress(buzzCtx)
                                            draggingTab = tab
                                            dragOffsetPx = 0f
                                        },
                                        onDragEnd = {
                                            saveOrder(menuOrder)
                                            draggingTab = null
                                            dragOffsetPx = 0f
                                        },
                                        onDragCancel = {
                                            saveOrder(menuOrder)
                                            draggingTab = null
                                            dragOffsetPx = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetPx += dragAmount.y
                                            // Tukar slot bila tengah item
                                            // yang diseret melewati tengah
                                            // slot tetangganya.
                                            var guard = 0
                                            while (guard++ < 8) {
                                                val order = menuOrder
                                                val cur = order.indexOf(tab)
                                                if (cur < 0) break
                                                val tops = slotTops(order)
                                                val h = rowHeightsPx[tab]
                                                    ?: with(density) {
                                                        ElixirSpec.MenuRowMinHeight.toPx()
                                                    }
                                                val center = tops[cur] + h / 2f + dragOffsetPx
                                                val target = when {
                                                    cur < order.lastIndex && center >
                                                        tops[cur + 1] +
                                                        (rowHeightsPx[order[cur + 1]] ?: h) / 2f ->
                                                        cur + 1
                                                    cur > 0 && center <
                                                        tops[cur - 1] +
                                                        (rowHeightsPx[order[cur - 1]] ?: h) / 2f ->
                                                        cur - 1
                                                    else -> break
                                                }
                                                val newOrder = order.toMutableList()
                                                newOrder.removeAt(cur)
                                                newOrder.add(target, tab)
                                                menuOrder = newOrder
                                                // Jaga posisi visual item
                                                // tetap di jari setelah
                                                // slotnya berpindah.
                                                dragOffsetPx += tops[cur] - slotTops(newOrder)[target]
                                            }
                                        },
                                    )
                                }
                                .clickable { onSelect(item.tab) }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isTools) 6.dp else 8.dp),
                        ) {
                            // Youai (Bos): background ikon drawer dihapus.
                            Box(
                                modifier = Modifier.size(28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(item.tab.icon),
                                    contentDescription = item.label,
                                    tint = if (selected) p.btnInk else item.color,
                                    modifier = Modifier.size(if (isTools) 16.dp else 17.dp),
                                )
                            }
                            Text(
                                text = item.label,
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = if (isTools) ElixirSpec.ToolsMenuText else ElixirSpec.MenuText,
                                color = if (selected) p.btnInk else p.ink,
                                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (item.badge != null) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = item.badge,
                                        fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                        fontSize = 11.2.sp, color = p.gold2, maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ======================================================================
// v0.3.81 (Bos): DRAWER BAWAH — bottom bar tetap, tab aktif pil
// ikon+label, tab lain ikon saja. Semua menu bisa dipindah
// letak/urutan tekan lama (goyang) lalu geser, termasuk naik ke
// bar / turun ke Lainnya (maks 5 ikon + Lainnya, min 2).
// Kotak Lainnya slide ke atas dari bar, bukan popup: lebar pres
// ikut isi, background sama persis bar, strip kecil pres rapat
// di atasnya bisa digeser turun buat nutup.
// ======================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BottomDrawerBar(
    tabStyle: String = "ikon",
    selectedTab: NfdTab,
    onSelect: (NfdTab) -> Unit,
    lainnyaOpen: Boolean,
    onLainnyaOpenChange: (Boolean) -> Unit,
) {
    val p = NfdColors
    val context = LocalContext.current
    val density = LocalDensity.current
    val prefs = remember {
        context.getSharedPreferences("elixir_drawer", android.content.Context.MODE_PRIVATE)
    }
    val defaultOrder = listOf(
        NfdTab.CHAT, NfdTab.GRUP, NfdTab.AKUN,
        NfdTab.AGEN, NfdTab.AKTIVITAS, NfdTab.PENGATURAN,
    )
    var order by remember {
        val saved = prefs.getString("bottom_order", null)
            ?.split(",")
            ?.mapNotNull { name -> NfdTab.entries.firstOrNull { it.name == name } }
            ?.distinct()
        mutableStateOf(
            if (saved != null && saved.size == defaultOrder.size &&
                saved.containsAll(defaultOrder)
            ) saved else defaultOrder
        )
    }
    var barCount by remember {
        mutableStateOf(prefs.getInt("bottom_count", 3).coerceIn(2, 4))
    }
    // v0.3.93 (Bos): semua tab bebas dipindah, Grup tidak
    // lagi dikunci di bar dan menu tidak ngikut Grup.
    // v0.3.83 (Bos): hamburger Lainnya ikut bisa dipindah
    // urutannya di bar, tidak terkunci pojok kanan.
    // Posisi 0..barCount di antara ikon bar.
    var lainnyaPos by remember {
        mutableStateOf(prefs.getInt("bottom_lainnya_pos", 3).coerceIn(0, 5))
    }
    var lainnyaDragX by remember { mutableStateOf(0f) }
    var lainnyaDragY by remember { mutableStateOf(0f) }
    var lainnyaWidthPx by remember { mutableStateOf(0f) }
    var draggingLainnya by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var draggingTab by remember { mutableStateOf<NfdTab?>(null) }
    var dragX by remember { mutableStateOf(0f) }
    var dragY by remember { mutableStateOf(0f) }
    val itemWidthsPx = remember { mutableMapOf<NfdTab, Float>() }

    fun save() {
        prefs.edit()
            .putString("bottom_order", order.joinToString(",") { it.name })
            .putInt("bottom_count", barCount)
            .putInt("bottom_lainnya_pos", lainnyaPos.coerceIn(0, barCount))
            .apply()
    }
    fun isActive(tab: NfdTab): Boolean =
        tab == selectedTab || (tab == NfdTab.AKTIVITAS && selectedTab == NfdTab.OBROLAN)

    // v0.3.88 (Bos): goyang mode edit lembut pelan, jangan
    // goyang dangdut — amplitudo kecil, tempo santai.
    val wiggle = androidx.compose.animation.core.rememberInfiniteTransition(label = "wiggle")
    val wiggleDeg by wiggle.animateFloat(
        initialValue = -0.8f, targetValue = 0.8f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(
                650,
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            ),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "wiggleDeg",
    )

    // Geser item: kiri/kanan tukar urutan di bar, atas/bawah
    // pindah bar <-> Lainnya, vertikal di Lainnya tukar urutan.
    fun onDrag(tab: NfdTab, dx: Float, dy: Float) {
        dragX += dx
        dragY += dy
        var guard = 0
        while (guard++ < 8) {
            val cur = order.indexOf(tab)
            if (cur < 0) break
            val inBar = cur < barCount
            val w = itemWidthsPx[tab] ?: with(density) { 56.dp.toPx() }
            val rowH = with(density) { 46.dp.toPx() }
            val vertThreshold = with(density) { 24.dp.toPx() }
            when {
                // v0.3.93 (Bos): tab pojok kiri digeser naik =
                // menu L di pojok kiri naik bertahap, siapa pun
                // tabnya; tab pojok kiri tetap di bar.
                inBar && cur == 0 && dragY < -vertThreshold -> {
                    onLainnyaOpenChange(true)
                    dragY = 0f
                }
                // Bar -> Lainnya (geser naik).
                inBar && dragY < -vertThreshold && barCount > 2 -> {
                    val newOrder = order.toMutableList()
                    newOrder.removeAt(cur)
                    newOrder.add(barCount - 1, tab)
                    order = newOrder
                    barCount -= 1
                    lainnyaPos = lainnyaPos.coerceIn(0, barCount)
                    dragY = 0f
                    save()
                }
                // Lainnya -> bar (geser turun).
                !inBar && dragY > vertThreshold && barCount < 4 -> {
                    val newOrder = order.toMutableList()
                    newOrder.removeAt(cur)
                    newOrder.add(barCount, tab)
                    order = newOrder
                    barCount += 1
                    lainnyaPos = lainnyaPos.coerceIn(0, barCount)
                    dragY = 0f
                    save()
                }
                // Tukar kiri/kanan di bar.
                inBar && dragX > w / 3f && cur < barCount - 1 -> {
                    val newOrder = order.toMutableList()
                    newOrder.removeAt(cur)
                    newOrder.add(cur + 1, tab)
                    order = newOrder
                    dragX -= w
                    save()
                }
                inBar && dragX < -w / 3f && cur > 0 -> {
                    val newOrder = order.toMutableList()
                    newOrder.removeAt(cur)
                    newOrder.add(cur - 1, tab)
                    order = newOrder
                    dragX += w
                    save()
                }
                // Tukar atas/bawah di Lainnya.
                !inBar && dragY > rowH / 2f && cur < order.lastIndex -> {
                    val newOrder = order.toMutableList()
                    newOrder.removeAt(cur)
                    newOrder.add(cur + 1, tab)
                    order = newOrder
                    dragY -= rowH
                    save()
                }
                !inBar && dragY < -rowH / 2f && cur > barCount -> {
                    val newOrder = order.toMutableList()
                    newOrder.removeAt(cur)
                    newOrder.add(cur - 1, tab)
                    order = newOrder
                    dragY += rowH
                    save()
                }
                else -> break
            }
        }
    }

    fun Modifier.draggableMenu(tab: NfdTab): Modifier = this
        .zIndex(if (draggingTab == tab) 2f else 0f)
        .graphicsLayer {
            if (draggingTab == tab) {
                translationX = dragX
                translationY = dragY
                scaleX = 1.08f
                scaleY = 1.08f
                                        // v0.3.90 (Bos): tanpa shadow, drag bersih tanpa kotak hitam
            } else if (editing) {
                rotationZ = wiggleDeg
            }
        }
        .pointerInput(tab) {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    buzzSoft(context)
                    if (!editing) {
                        editing = true
                        onLainnyaOpenChange(true)
                    }
                    draggingTab = tab
                    dragX = 0f
                    dragY = 0f
                },
                onDragEnd = {
                    save()
                    draggingTab = null
                    dragX = 0f
                    dragY = 0f
                },
                onDragCancel = {
                    save()
                    draggingTab = null
                    dragX = 0f
                    dragY = 0f
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    onDrag(tab, dragAmount.x, dragAmount.y)
                },
            )
        }

    val barTabs = order.take(barCount)
    val trayTabs = order.drop(barCount)
    val selectedInTray = trayTabs.any { isActive(it) }
    // v0.3.92 (Bos): menu naik bertahap satu-satu (stagger),
    // bukan keluar bersamaan. menuShown dinyalakan sesudah
    // kotak muncul supaya tiap item animasi masuk sendiri.
    var menuShown by remember { mutableStateOf(false) }
    LaunchedEffect(lainnyaOpen, editing) {
        if (lainnyaOpen || editing) {
            menuShown = false
            delay(16)
            menuShown = true
        } else {
            menuShown = false
        }
    }
    // v0.3.85 (Bos): BG bottom bar + kotak Lainnya sama
    // persis BG utama app (p.bgEnd), jangan beda tingkat.
    val barBg = p.bgEnd

    Box(modifier = Modifier.fillMaxSize()) {
        // Klik luar nutup kotak Lainnya.
        if ((lainnyaOpen || editing) && draggingTab == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (editing) {
                            editing = false
                            save()
                        }
                        onLainnyaOpenChange(false)
                    },
            )
        }
        // Kotak Lainnya: slide ke atas dari bar, lebar pres isi,
        // background sama persis bar, strip pres rapat.
        AnimatedVisibility(
            visible = lainnyaOpen || editing,
            enter = fadeIn(tween(80)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                // v0.3.93 (Bos): menu tetap di pojok kiri bentuk
                // L di atas bar, siapa pun tab di bawahnya,
                // tidak ngikut posisi Grup/tab mana pun.
                .padding(start = 12.dp, bottom = 82.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(190.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 16.dp, topEnd = 16.dp,
                            bottomStart = 6.dp, bottomEnd = 6.dp,
                        )
                    )
                    .background(barBg)
                    .padding(horizontal = 4.dp, vertical = 3.dp),
            ) {
                // Strip pegangan: geser turun nutup.
                var stripDrag by remember { mutableStateOf(0f) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = { stripDrag = 0f },
                                onDragCancel = { stripDrag = 0f },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    stripDrag += dragAmount
                                    if (stripDrag > 36.dp.toPx()) {
                                        editing = false
                                        save()
                                        onLainnyaOpenChange(false)
                                        stripDrag = 0f
                                    }
                                },
                            )
                        }
                        .padding(vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(p.inkSoft.copy(alpha = 0.55f)),
                    )
                }
                if (editing) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Atur urutan ikon",
                            fontFamily = NeueEinstellung,
                            fontSize = 11.5.sp, color = p.inkSoft, maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(p.ok)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    editing = false
                                    save()
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "Simpan",
                                fontFamily = NeueEinstellung,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp, color = p.btnInk, maxLines = 1,
                            )
                        }
                    }
                }
                // v0.3.93 (Bos): isi menu pojok kiri =
                // Grup/Tools/Akun/Pengaturan (+ tab tray lain
                // mis. Agen/Chat bila sedang di tray, biar
                // tetap bisa dibuka). Mode edit: tray saja.
                val menuTabs = if (editing) trayTabs
                    else (listOf(
                        NfdTab.GRUP, NfdTab.AKTIVITAS,
                        NfdTab.AKUN, NfdTab.PENGATURAN,
                    ) + trayTabs).distinct()
                menuTabs.forEachIndexed { menuIndex, tab ->
                    key(tab) {
                      AnimatedVisibility(
                        visible = menuShown,
                        enter = slideInVertically(
                            animationSpec = tween(280, delayMillis = menuIndex * 70),
                            initialOffsetY = { it / 3 },
                        ) + fadeIn(tween(280, delayMillis = menuIndex * 70)),
                        exit = fadeOut(tween(100)),
                      ) {
                        val active = isActive(tab)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (editing) Modifier.draggableMenu(tab)
                                    else Modifier
                                )
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    enabled = !editing,
                                ) { onSelect(tab) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(tab.icon),
                                contentDescription = tab.label,
                                tint = p.btn,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = tab.label,
                                fontFamily = NeueEinstellung,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = p.ink,
                                maxLines = 1, softWrap = false,
                            )
                        }
                      }
                    }
                }
            }
        }
        // v0.3.87 (Bos): tombol Simpan cukup di dalam kotak
        // Lainnya, jangan dobel nutupin konten di bawah.
        // Bottom bar tetap.
        // v0.3.84 (Bos): kelompok ikon benar-benar di tengah
        // layar, seimbang kiri-kanan. Kotak bar full lebar,
        // baris ikon dibungkus pas isi lalu ditaruh persis
        // di tengah kotak — bukan arrangement di Row full
        // lebar yang kemarin hasilnya ngumpul di kanan.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(barBg)
                .navigationBarsPadding()
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
        // v0.3.85 (Bos presisi): Row full lebar, tiap slot
        // weight(1f) sama lebar persis. Ikon selalu di tengah
        // slotnya, jadi jarak antar ikon sama dan sumbu bar
        // tepat di tengah layar berapa pun jumlah slot.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // v0.3.93 (Bos): bottom maks 4 slot presisi.
            // Semua tab bebas dipindah (tekan lama geser).
            // Menu L hanya keluar dari pojok kiri: ketuk tab
            // pojok kiri yang sedang aktif (pil satu-satunya)
            // = menu naik bertahap di pojok kiri, ketuk lagi
            // = tutup. Tab pojok kiri yang belum aktif
            // diketuk = pindah ke halamannya dulu.
            barTabs.forEachIndexed { slotIndex, tab ->
                key(tab) {
                    // Pil aktif SATU saja: hanya tab halaman
                    // yang sedang dibuka, menu kebuka tidak
                    // bikin pil kedua.
                    val active = isActive(tab) && !editing
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .onSizeChanged { itemWidthsPx[tab] = it.width.toFloat() }
                            .draggableMenu(tab)
                            .height(48.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = !editing,
                            ) {
                                when {
                                    slotIndex == 0 && lainnyaOpen ->
                                        onLainnyaOpenChange(false)
                                    slotIndex == 0 && isActive(tab) ->
                                        onLainnyaOpenChange(true)
                                    else -> onSelect(tab)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                      Box(
                        modifier = Modifier
                            // v0.3.92 (Bos): BG aktif dipresisikan
                            // dilebarin dikit, pas slotnya
                            // (margin 4dp), bukan pil sempit.
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .height(48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .then(
                                if (active) {
                                    Modifier.background(p.ok)
                                } else Modifier
                            )
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                      ) {
                        // v0.3.97 (Bos): tampilan tab dari
                        // Pengaturan. Default Ikon: pil aktif
                        // ikon saja persis di tengah slot.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (tabStyle != "nama") {
                                Icon(
                                    painter = painterResource(tab.icon),
                                    contentDescription = tab.label,
                                    tint = if (active) p.btnInk else p.inkSoft,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            if (tabStyle == "nama" || tabStyle == "ikon_nama") {
                                Text(
                                    text = tab.label,
                                    fontFamily = NeueEinstellung,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = if (tabStyle == "nama") 13.5.sp else 12.sp,
                                    color = if (active) p.btnInk else p.inkSoft,
                                    maxLines = 1, softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                      }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ElixirTopBar(
    selectedTab: NfdTab,
    showBurger: Boolean = true,
    drawerOpen: Boolean,
    onToggleDrawer: () -> Unit,
    onSyncQuotas: () -> Unit,
    syncing: Boolean,
    searchOpen: Boolean,
    searchQuery: String,
    onSearchToggle: () -> Unit,
    onSearchChange: (String) -> Unit,
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val isChat = selectedTab == NfdTab.CHAT || selectedTab == NfdTab.AKUN
    // v0.2.3 (kotak merah Bos): latar bilah judul dulu hanya
    // menutup baris ELIXIR di BAWAH status bar, gradasi
    // Progresif alpha 0,65 — status bar + bar kelihatan strip
    // hitam pekat terpisah dari latar ter-blur di bawahnya.
    // Kini latar bilah menutup status bar + bar sekaligus
    // (statusBarsPadding di dalam), Progresif lebih tipis dan
    // memudar bertahap, jadi menyambung dengan latar blur.
    // v0.2.6 (Bos: "Garis atas masih keliatan"): latar bilah
    // judul dulu berhenti persis di tepi bawah bar — gradasi
    // Progresif/Mask berakhir keras di satu garis horizontal
    // di atas latar ter-blur. Kini latar bilah diperpanjang
    // 44dp ke bawah bar dan memudar bertahap sampai transparan,
    // jadi tidak ada tepi/garis di mana pun; Mask tetap kaca
    // blur di area bar, strip di bawahnya pudar tint-nya.
    var barHeightPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val fadeDp = 44.dp
    // v0.2.7 DARURAT: tinggi bar diukur dari Row saja, BUKAN Box
    // luar. v0.2.6 mengukur Box luar yang ikut memuat strip pudar
    // setinggi bar+44dp -> barHeightPx membesar 44dp tiap
    // recomposition (umpan balik) sampai bilah judul menelan
    // seluruh layar dan konten halaman hilang kosong.
    Box(modifier = Modifier.fillMaxWidth()) {
        if (lab.titleBarBg != 0 && barHeightPx > 0) {
            val barDp = with(density) { barHeightPx.toDp() }
            val totalDp = barDp + fadeDp
            val barFrac = (barDp / totalDp).coerceIn(0f, 1f)
            if (lab.titleBarBg == 1) {
                // Mask: kaca blur rata setinggi bar saja.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barDp)
                        .nfdGlass(RoundedCornerShape(0.dp), p.glass),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // Strip pudar digambar bar+44dp tapi dilaporkan
                    // setinggi bar saja supaya tidak mendorong/
                    // menelan konten di bawah bilah judul.
                    .layout { measurable, constraints ->
                        val totalPx = totalDp.roundToPx()
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = totalPx, maxHeight = totalPx),
                        )
                        layout(placeable.width, barHeightPx) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .background(
                        if (lab.titleBarBg == 2) {
                            Brush.verticalGradient(
                                0f to p.bgEnd.copy(alpha = 0.30f),
                                barFrac * 0.65f to p.bgEnd.copy(alpha = 0.16f),
                                barFrac to p.bgEnd.copy(alpha = 0.07f),
                                1f to Color.Transparent,
                            )
                        } else {
                            // Strip pudar Mask di bawah bar.
                            val tint = lab.scaledGlassAlpha(p.glass)
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                barFrac to tint,
                                1f to Color.Transparent,
                            )
                        },
                    ),
            )
        }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { if (it.height != barHeightPx) barHeightPx = it.height }
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Logo api: lingkaran kaca bilah atas (42), glyph proporsional.
        // v0.3.82 (Bos): mode Bawah hamburger ini tidak tampil,
        // sudah pindah ke ikon Lainnya di bottom bar.
        if (showBurger) {
            GlassCircleButton(onClick = onToggleDrawer) {
                FlameGlyph(open = drawerOpen)
            }
        }
        // v0.3.3 (Bos): bilah atas teks nama halaman (AGEN dst),
        // judul besar di bawahnya dihapus di semua halaman.
        Text(
            text = selectedTab.label.uppercase(),
            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
            fontSize = 23.2.sp, color = p.ink, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // v0.3.8 (Bos): weight fill=true + tanpa Spacer —
            // fill=false menyisakan ruang kosong di kanan bar
            // sehingga ikon pencarian/sinkron tidak rapat tepi.
            modifier = Modifier.weight(1f),
        )
        if (isChat) {
            // Chat: pencarian mengembang di samping ikonnya.
            if (searchOpen) {
                val lab = LocalGlassLab.current
                val hazeState = LocalHazeState.current
                Row(
                    modifier = Modifier
                        .width(minOf(182, (LocalConfiguration.current.screenWidthDp * 0.44f).toInt()).dp)
                        .height(ElixirSpec.GlassCircle)
                        .clip(RoundedCornerShape(999.dp))
                        .then(
                            if (hazeState != null) {
                                Modifier.hazeChild(state = hazeState) {
                                    blurRadius = lab.blurDpEfektif.dp
                                    backgroundColor = lab.scaledGlassAlpha(p.glass)
                                    noiseFactor = 0.03f
                                    inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                                }
                            } else Modifier.background(lab.scaledGlassAlpha(p.glass), RoundedCornerShape(999.dp))
                        )
                        .padding(start = 16.dp, end = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = NeueEinstellung,
                            fontSize = 13.12.sp, color = p.ink,
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(p.btn),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Cari akun…",
                                    fontFamily = NeueEinstellung,
                                    fontSize = 13.12.sp, color = p.inkSoft,
                                )
                            }
                            inner()
                        },
                    )
                    if (searchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .clickable { onSearchChange("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_dz_xmark),
                                contentDescription = "Hapus pencarian",
                                tint = p.inkSoft,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
            GlassCircleButton(onClick = onSearchToggle) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_search),
                    contentDescription = "Cari",
                    tint = if (searchOpen) p.gold2 else p.ink,
                    modifier = Modifier.size(ElixirSpec.TopIcon),
                )
            }
            // v0.3.5 (Bos): ikon pencarian + sinkron rapat ke
            // kanan bilah atas, sejajar rapi.
            GlassCircleButton(onClick = { if (!syncing) onSyncQuotas() }) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_rotate),
                    contentDescription = if (syncing) "Menyinkron…" else "Sinkron kuota",
                    tint = if (syncing) p.gold2 else p.ink,
                    modifier = Modifier.size(ElixirSpec.TopIcon),
                )
            }
        } else {
            // Sinkron kuota: ikon saja.
            GlassCircleButton(onClick = { if (!syncing) onSyncQuotas() }) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_rotate),
                    contentDescription = if (syncing) "Menyinkron…" else "Sinkron kuota",
                    tint = if (syncing) p.gold2 else p.ink,
                    modifier = Modifier.size(ElixirSpec.TopIcon),
                )
            }
        }
    }
    }
}

// ======================================================================
// PENGATURAN (spek drawer): Tema (Hitam/Putih, Sistem, Dynamic),
// Glass Lab, Server Muse Talk, Backup & Restore. Tanpa Tentang,
// tanpa Fnatyx.
// ======================================================================

@Composable
private fun PengaturanPage(
    tabStyle: String = "ikon",
    onTabStyleChange: (String) -> Unit = {},
    drawerBawah: Boolean = false,
    onDrawerBawahChange: (Boolean) -> Unit = {},
    accounts: List<MuseAccount> = emptyList(),
    onOpenGlassLab: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onDriveBackup: () -> Unit = {},
    onDriveRestore: () -> Unit = {},
) {
    val p = NfdColors
    val context = LocalContext.current
    val lab = GlassLabState.current
    // v0.3.6 (Bos): Server Muse Talk menyambung beneran —
    // Supabase disimpan ke BridgeSettingsStore (dipakai koneksi
    // realtime/Bridge), Cloudflare & Telegram disimpan di prefs
    // elixir_server; Simpan = simpan + tes koneksi sungguhan.
    val bridgeInit = remember { com.you.ai.BridgeSettingsStore.load(context) }
    val serverPrefs = remember {
        context.getSharedPreferences("elixir_server", android.content.Context.MODE_PRIVATE)
    }
    val drawerPrefsForAuto = remember {
        context.getSharedPreferences("elixir_drawer", android.content.Context.MODE_PRIVATE)
    }
    var serverName by remember { mutableStateOf(serverPrefs.getString("name", "") ?: "") }
    var serverType by remember {
        mutableStateOf(
            serverPrefs.getString("type", null)
                ?: if (bridgeInit.isConfigured) "Supabase" else "Telegram"
        )
    }
    var supaUrl by remember { mutableStateOf(bridgeInit.supabaseUrl) }
    var supaAnon by remember { mutableStateOf(bridgeInit.anonKey) }
    var supaMember by remember { mutableStateOf(bridgeInit.memberName) }
    var supaToken by remember { mutableStateOf(bridgeInit.token) }
    var cfUrl by remember { mutableStateOf(serverPrefs.getString("cf_url", "") ?: "") }
    var solareUrl by remember { mutableStateOf(serverPrefs.getString("solare_url", "") ?: "") }
    var solareToken by remember { mutableStateOf(serverPrefs.getString("solare_token", "") ?: "") }
    var cfToken by remember { mutableStateOf(serverPrefs.getString("cf_token", "") ?: "") }
    var chatId by remember { mutableStateOf(serverPrefs.getString("tg_chat", "") ?: "") }
    var botToken by remember { mutableStateOf(serverPrefs.getString("tg_token", "") ?: "") }
    var tokenVisible by remember { mutableStateOf(false) }
    var serverStatus by remember {
        mutableStateOf(
            if (bridgeInit.isConfigured) "Terhubung · Supabase" else "Belum diatur"
        )
    }
    var serverBusy by remember { mutableStateOf(false) }
    var showServerPanel by remember { mutableStateOf(false) }
    var showProxyPanel by remember { mutableStateOf(false) }
    var autoApproveLevel by remember {
        mutableStateOf(com.you.ai.AutoApproveStore.level(context))
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Youai: fitur glass (Material/Glass Lab/Wallpaper) dihapus full.
        // --- Tema + Tes Bubble sebaris kanan-kiri (Bos v0.3.82) ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        GlassCard(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(ElixirSpec.CardRadius),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 15.dp),
            ) {
                Text(
                    text = "Tema",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.2.sp, color = p.ink, maxLines = 1,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (lab.darkMode) "Hitam" else "Putih",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 13.6.sp, color = p.ink, maxLines = 1,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    PillSwitch(
                        checked = lab.darkMode,
                        enabled = !lab.followSystem,
                        onCheckedChange = { GlassLabState.update(context, lab.copy(darkMode = it)) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Sistem",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 13.6.sp, color = p.ink, maxLines = 1,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    PillSwitch(
                        checked = lab.followSystem,
                        onCheckedChange = { GlassLabState.update(context, lab.copy(followSystem = it)) },
                    )
                }
            }
        }
        // --- Bubble Chat / Tes Bubble (Bos v0.1.33) ---
        GlassCard(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(ElixirSpec.CardRadius),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp)) {
                Text(
                    text = "Heads-up",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.2.sp, color = p.ink,
                )
                // v0.3.83 (Bos): rincian Bubble Chat dihapus biar
                // presisi — cukup judul + tombol Tes Bubble.
                Spacer(modifier = Modifier.height(10.dp))
                WideButton(text = "Tes Heads-up (5 dtk, keluar app dulu)", primary = false, withBg = true, onClick = {
                    com.you.ai.MuseNotificationHelper.showTestBubble(context)
                })
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = com.you.ai.MuseNotificationHelper.headsUpStatus(context),
                    fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink,
                )
            }
        }
        }
        // --- Drawer Samping/Bawah (Bos v0.3.81) ---
        GlassCard(shape = RoundedCornerShape(ElixirSpec.CardRadius)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp)) {
                Text(
                    text = "Drawer",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.2.sp, color = p.ink,
                )
                // v0.3.82 (Bos): pilihan Samping/Bawah sebaris
                // kanan-kiri, jangan bertumpuk ke bawah.
                Row(modifier = Modifier.fillMaxWidth()) {
                    SettingRadioRow(
                        label = "Samping",
                        selected = !drawerBawah,
                        modifier = Modifier.weight(1f),
                        onClick = { onDrawerBawahChange(false) },
                    )
                    SettingRadioRow(
                        label = "Bawah",
                        selected = drawerBawah,
                        modifier = Modifier.weight(1f),
                        onClick = { onDrawerBawahChange(true) },
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tampilan tab",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.6.sp, color = p.ink, maxLines = 1,
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    SettingRadioRow(
                        label = "Ikon",
                        selected = tabStyle == "ikon",
                        modifier = Modifier.weight(1f),
                        onClick = { onTabStyleChange("ikon") },
                    )
                    SettingRadioRow(
                        label = "Nama",
                        selected = tabStyle == "nama",
                        modifier = Modifier.weight(1f),
                        onClick = { onTabStyleChange("nama") },
                    )
                    SettingRadioRow(
                        label = "Ikon+Nama",
                        selected = tabStyle == "ikon_nama",
                        modifier = Modifier.weight(1f),
                        onClick = { onTabStyleChange("ikon_nama") },
                    )
                }
                // v0.3.99 (Bos): ON/OFF download otomatis lampiran/APK.
                var autoDownload by remember {
                    mutableStateOf(drawerPrefsForAuto.getBoolean("auto_download_attachments", true))
                }
                SettingSwitchRow(
                    label = "Download otomatis lampiran/APK",
                    sub = "ON: APK terunduh sendiri, klik langsung instal. OFF: unduh pas diklik.",
                    checked = autoDownload,
                    onChange = { on ->
                        autoDownload = on
                        drawerPrefsForAuto.edit().putBoolean("auto_download_attachments", on).apply()
                    },
                )
                Text(
                    text = "Mode Bawah: bar bawah maks 4 slot, ketuk tab pojok kiri yang aktif buat menu Grup/Tools/Akun/Pengaturan di pojok kiri, tekan lama ikon buat atur letaknya.",
                    fontFamily = NeueEinstellung, fontSize = 12.16.sp, color = p.inkSoft,
                )
            }
        }
        // --- Server Muse Talk ---
        GlassCard(shape = RoundedCornerShape(ElixirSpec.CardRadius)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp)) {
                Text(
                    text = "Server Muse Talk",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.2.sp, color = p.ink,
                )
                Text(
                    text = "$serverStatus · $serverType",
                    fontFamily = NeueEinstellung, fontSize = 12.48.sp, color = p.inkSoft,
                )
                Spacer(modifier = Modifier.height(10.dp))
                WideButton(text = "Buka Server Muse Talk", primary = false, withBg = true, onClick = { showServerPanel = true })
            }
        }
        // --- Auto Approve L2/L3 (Bos v0.1.32) ---
        GlassCard(shape = RoundedCornerShape(ElixirSpec.CardRadius)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp)) {
                Text(
                    text = "Auto Approve",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.2.sp, color = p.ink,
                )
                // v0.3.82 (Bos): L2/L3 sebaris kanan-kiri,
                // rincian di bawahnya dihapus.
                Row(modifier = Modifier.fillMaxWidth()) {
                    SettingRadioRow(
                        label = "L2",
                        selected = autoApproveLevel == 2,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            autoApproveLevel = 2
                            com.you.ai.AutoApproveStore.setLevel(context, 2)
                            com.you.ai.AutoApproveKeepAliveService.sync(context)
                        },
                    )
                    SettingRadioRow(
                        label = "L3",
                        selected = autoApproveLevel == 3,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            autoApproveLevel = 3
                            com.you.ai.AutoApproveStore.setLevel(context, 3)
                            com.you.ai.AutoApproveKeepAliveService.sync(context)
                            Toast.makeText(
                                context,
                                "L3 nyala: WebView dijaga hidup di background, baterai lebih boros",
                                Toast.LENGTH_LONG,
                            ).show()
                        },
                    )
                }
            }
        }
        // --- Proxy per Akun (Bos v0.1.32) ---
        GlassCard(shape = RoundedCornerShape(ElixirSpec.CardRadius)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp)) {
                Text(
                    text = "Proxy per Akun",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.2.sp, color = p.ink,
                )
                val proxyOnCount = accounts.count {
                    ProxyManager.accountEnabled(context, it.id) &&
                        ProxyManager.accountHost(context, it.id).isNotBlank()
                }
                Text(
                    text = if (proxyOnCount > 0) "$proxyOnCount akun pakai proxy"
                    else "Belum ada akun pakai proxy",
                    fontFamily = NeueEinstellung, fontSize = 12.48.sp, color = p.inkSoft,
                )
                Spacer(modifier = Modifier.height(10.dp))
                WideButton(text = "Buka Proxy per Akun", primary = false, withBg = true, onClick = { showProxyPanel = true })
            }
        }
        // --- Backup & Restore (Bos v0.1.91, v0.3.82 dipindah paling bawah): online Drive + offline file ---
        GlassCard(shape = RoundedCornerShape(ElixirSpec.CardRadius)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp)) {
                Text(
                    text = "Backup & Restore",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.2.sp, color = p.ink,
                )
                Text(
                    text = "Semua akun + sesi login. Drive: pilih akun Google dulu sebelum backup. Offline: file lokal, otomatis mingguan ke Download/YouAi.",
                    fontFamily = NeueEinstellung, fontSize = 12.48.sp, color = p.inkSoft,
                )
                Spacer(modifier = Modifier.height(10.dp))
                // v0.3.82 (Bos): 4 tombol jadi 2 baris, 2 per baris kanan-kiri.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WideButton(text = "Backup Drive", primary = true, modifier = Modifier.weight(1f), onClick = onDriveBackup)
                    WideButton(text = "Restore Drive", primary = false, withBg = true, modifier = Modifier.weight(1f), onClick = onDriveRestore)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WideButton(text = "Backup File", primary = false, withBg = true, modifier = Modifier.weight(1f), onClick = onExportBackup)
                    WideButton(text = "Restore File", primary = false, withBg = true, modifier = Modifier.weight(1f), onClick = onImportBackup)
                }
            }
        }
        Spacer(modifier = Modifier.height(28.dp))
    }
    if (showProxyPanel) {
        ProxyPerAccountDialog(accounts = accounts, onDismiss = { showProxyPanel = false })
    }
    // v0.4.76 (Bos): Server Muse Talk seperti Glass Lab — di
    // Pengaturan hanya kartu + tombol, klik baru muncul panelnya.
    if (showServerPanel) {
        GlassDialog(
            onDismiss = { showServerPanel = false },
            title = "Server Muse Talk",
            widthFraction = 0.92f,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "$serverStatus · $serverType",
                    fontFamily = NeueEinstellung, fontSize = 12.48.sp, color = p.inkSoft,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Supabase", "Cloudflare", "Telegram", "Solare").forEach { type ->
                        val on = type == serverType
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .sizeIn(minHeight = 40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .nfdGlass(
                                    RoundedCornerShape(999.dp),
                                    if (on) p.glassStrong else p.glassSoft,
                                )
                                .clickable { serverType = type },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = type,
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                fontSize = 11.52.sp,
                                color = if (on) p.ink else p.ink,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                ServerField(label = "Nama", value = serverName, onChange = { serverName = it })
                if (serverType == "Supabase") {
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(label = "URL Supabase", value = supaUrl, onChange = { supaUrl = it })
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(label = "Kunci anon", value = supaAnon, onChange = { supaAnon = it }, password = !tokenVisible)
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(label = "Nama anggota", value = supaMember, onChange = { supaMember = it })
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(label = "Token anggota", value = supaToken, onChange = { supaToken = it }, password = !tokenVisible)
                } else if (serverType == "Cloudflare") {
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(label = "URL Worker", value = cfUrl, onChange = { cfUrl = it })
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(label = "Token", value = cfToken, onChange = { cfToken = it }, password = !tokenVisible)
                } else if (serverType == "Solare") {
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(label = "URL Server Solare", value = solareUrl, onChange = { solareUrl = it })
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(label = "Token", value = solareToken, onChange = { solareToken = it }, password = !tokenVisible)
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(
                        label = "Chat ID Grup (opsional)",
                        value = chatId, onChange = { chatId = it },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ServerField(
                        label = "Token Bot",
                        value = botToken, onChange = { botToken = it },
                        password = !tokenVisible,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Bot harus jadi admin grup dan privacy mode dimatikan lewat BotFather.",
                        fontFamily = NeueEinstellung, fontSize = 12.16.sp, color = p.inkSoft,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                WideButton(
                    text = if (serverBusy) "Menghubungkan…" else "Simpan dan Hubungkan",
                    primary = true,
                    onClick = {
                        if (serverBusy) return@WideButton
                        serverBusy = true
                        val type = serverType
                        val name = serverName
                        val sUrl = supaUrl; val sAnon = supaAnon
                        val sMember = supaMember; val sToken = supaToken
                        val cUrl = cfUrl; val cToken = cfToken
                        val soUrl = solareUrl; val soToken = solareToken
                        val tChat = chatId; val tToken = botToken
                        Thread {
                            val result = runCatching {
                                fun httpGet(url: String, headers: Map<String, String>): Int {
                                    val conn = java.net.URL(url).openConnection()
                                        as java.net.HttpURLConnection
                                    conn.connectTimeout = 10000
                                    conn.readTimeout = 10000
                                    headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                                    val code = conn.responseCode
                                    conn.disconnect()
                                    return code
                                }
                                when (type) {
                                    "Supabase" -> {
                                        require(sUrl.isNotBlank() && sAnon.isNotBlank() &&
                                            sMember.isNotBlank() && sToken.isNotBlank()) {
                                            "Isi URL, kunci anon, nama anggota, dan token"
                                        }
                                        com.you.ai.BridgeSettingsStore.save(
                                            context,
                                            com.you.ai.BridgeSettings(
                                                supabaseUrl = sUrl, anonKey = sAnon,
                                                memberName = sMember, token = sToken,
                                            ),
                                        )
                                        val code = httpGet(
                                            sUrl.trim().trimEnd('/') + "/rest/v1/",
                                            mapOf("apikey" to sAnon.trim(),
                                                "Authorization" to "Bearer " + sAnon.trim()),
                                        )
                                        require(code in 200..299) { "Supabase menjawab $code" }
                                        "Terhubung · Supabase"
                                    }
                                    "Cloudflare" -> {
                                        require(cUrl.isNotBlank()) { "Isi URL Worker" }
                                        val code = httpGet(
                                            cUrl.trim(),
                                            if (cToken.isBlank()) emptyMap()
                                            else mapOf("Authorization" to "Bearer " + cToken.trim()),
                                        )
                                        require(code != 401 && code != 403) {
                                            "Cloudflare menolak token ($code)"
                                        }
                                        "Terhubung · Cloudflare"
                                    }
                                    "Solare" -> {
                                        require(soUrl.isNotBlank()) { "Isi URL Server Solare" }
                                        val code = httpGet(
                                            soUrl.trim(),
                                            if (soToken.isBlank()) emptyMap()
                                            else mapOf("Authorization" to "Bearer " + soToken.trim()),
                                        )
                                        require(code != 401 && code != 403) {
                                            "Solare menolak token ($code)"
                                        }
                                        "Terhubung · Solare"
                                    }
                                    else -> {
                                        require(tToken.isNotBlank()) { "Isi Token Bot" }
                                        val code = httpGet(
                                            "https://api.telegram.org/bot" + tToken.trim() + "/getMe",
                                            emptyMap(),
                                        )
                                        require(code in 200..299) {
                                            "Telegram menolak token ($code)"
                                        }
                                        "Terhubung · Telegram"
                                    }
                                }
                            }
                            serverPrefs.edit()
                                .putString("type", type)
                                .putString("name", name)
                                .putString("cf_url", cUrl)
                                .putString("cf_token", cToken)
                                .putString("tg_chat", tChat)
                                .putString("tg_token", tToken)
                                .putString("solare_url", soUrl)
                                .putString("solare_token", soToken)
                                .apply()
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                serverBusy = false
                                result.onSuccess { msg ->
                                    serverStatus = msg
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }.onFailure { e ->
                                    serverStatus = "Gagal terhubung"
                                    Toast.makeText(
                                        context,
                                        e.message ?: "Gagal terhubung",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }.start()
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))
                WideButton(
                    text = "Atur Ulang Server",
                    primary = false,
                    onClick = {
                        serverName = ""; chatId = ""; botToken = ""
                        supaUrl = ""; supaAnon = ""; supaMember = ""; supaToken = ""
                        cfUrl = ""; cfToken = ""
                        solareUrl = ""; solareToken = ""
                        com.you.ai.BridgeSettingsStore.save(
                            context, com.you.ai.BridgeSettings(),
                        )
                        serverPrefs.edit().clear().apply()
                        serverStatus = "Belum diatur"
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingRadioRow(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = NfdColors
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(2.dp, if (selected) p.ok else p.edge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(p.ok),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
            fontSize = 14.4.sp, color = p.ink,
        )
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    sub: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val p = NfdColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                fontSize = 14.4.sp, color = p.ink,
            )
            Text(
                text = sub,
                fontFamily = NeueEinstellung, fontSize = 12.16.sp, color = p.inkSoft,
            )
        }
        PillSwitch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun WideButton(text: String, primary: Boolean, withBg: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = NfdColors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            // v0.1.35 (Bos): bg harus KELIHATAN — glassSoft
            // sama persis warna kartu (surfaceContainer) jadi
            // tombol kelihatan text doang di HP. Pil solid
            // campuran permukaan terang + aksen, border edge.
            .then(
                if (withBg) Modifier
                    .background(lerp(p.glassStrong.copy(alpha = 1f), p.btn, 0.22f), RoundedCornerShape(999.dp))
                    .border(1.dp, p.edge, RoundedCornerShape(999.dp))
                else Modifier
            )
            .then(
                if (withBg) Modifier
                else Modifier.nfdGlass(RoundedCornerShape(999.dp), if (primary) p.glassStrong else p.glassSoft)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
            fontSize = 14.88.sp,
            color = if (primary) p.ink else p.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun ServerField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    password: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = NfdColors
    Column {
        Text(
            text = label,
            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
            fontSize = 13.28.sp, color = p.inkSoft,
        )
        Spacer(modifier = Modifier.height(5.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 44.dp)
                .clip(RoundedCornerShape(16.dp))
                .nfdGlass(RoundedCornerShape(16.dp), p.glassSoft)
                .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                visualTransformation = if (password) {
                    androidx.compose.ui.text.input.PasswordVisualTransformation()
                } else {
                    androidx.compose.ui.text.input.VisualTransformation.None
                },
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = NeueEinstellung, fontSize = 14.4.sp, color = p.ink,
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(p.btn),
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
    }
}

/** Judul halaman + rincian sebaris baseline (spek drawer). */
@Composable
fun PageHead(title: String, sub: String) {
    val p = NfdColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
            fontSize = ElixirSpec.PageTitle, color = p.ink, maxLines = 1,
        )
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                fontFamily = NeueEinstellung,
                fontSize = ElixirSpec.PageSub,
                color = p.ink.copy(alpha = 0.58f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
    }
}

/** Ikon grid kepadatan Agen (kotak-kotak kecil, tanpa teks). */
@Composable
private fun GridGlyph(cols: Int, tint: Color) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(cols) {
                    Box(
                        modifier = Modifier
                            .size(if (cols >= 4) 3.dp else 4.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(tint),
                    )
                }
            }
        }
    }
}

/** Dock setting grid 1/2/3 (pil kaca ikon saja). */
@Composable
fun GridDock(gridCols: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier, cellWidth: androidx.compose.ui.unit.Dp = 36.dp) {
    val p = NfdColors
    Row(
        modifier = modifier
            .height(40.dp)
            // v0.4.56: permukaan dock sama persis pil yang sudah
            // ada (NfdChip/GroupFilterPill off): nfdGlass
            // glassSoft + border edgeSoft.
            .clip(RoundedCornerShape(999.dp))
            .background(p.glassSoft)
            .nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        listOf(1, 2, 3, 4).forEach { cols ->
            val on = cols == gridCols
            Box(
                modifier = Modifier
                    .size(width = cellWidth, height = 34.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .then(
                        if (on) Modifier.background(p.glassStrong).nfdGlass(RoundedCornerShape(999.dp), p.glassStrong).border(1.dp, p.edge, RoundedCornerShape(999.dp))
                        else Modifier
                    )
                    .clickable { onPick(cols) },
                contentAlignment = Alignment.Center,
            ) {
                GridGlyph(cols = cols, tint = if (on) p.ink else p.inkSoft)
            }
        }
    }
}

@Composable
private fun AgenPage(
    agents: List<NfdAgent>,
    accounts: List<MuseAccount>,
    onAgentsChanged: (List<NfdAgent>) -> Unit,
    onChangeAccountPhoto: (MuseAccount) -> Unit = {},
    onOpenGlassLab: () -> Unit = {},
    searchQuery: String = "",
) {
    val p = NfdColors
    val context = LocalContext.current
    // v0.4.6 (Bos): saklar Auto Approve di halaman Agen; v0.4.51 aktif.
    var autoApprove by remember {
        mutableStateOf(com.you.ai.AutoApproveStore.isEnabled(context))
    }
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    var pickedColor by remember { mutableStateOf(AGENT_COLORS[0]) }
    var pickedAccount by remember { mutableStateOf(accounts.firstOrNull()?.label ?: "") }
    var deleteTarget by remember { mutableStateOf<NfdAgent?>(null) }
    // v0.1.8: pencarian top bar — filter kartu agen by nama/peran.
    val shownAgents = agents.filter {
        searchQuery.isBlank() ||
            it.name.contains(searchQuery, ignoreCase = true) ||
            it.role.contains(searchQuery, ignoreCase = true)
    }
    // Menu long-press kartu agen: Edit, Hapus, Tambah (satu-satunya
    // penempatan menu opsi — bukan tombol titik tiga di header).
    var menuAgent by remember { mutableStateOf<NfdAgent?>(null) }
    // v0.4.52 (Bos): form Agen baru tidak memenuhi halaman
    // terus — muncul saat tombol Tambah agen di atas diketuk.
    var showAgentForm by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<NfdAgent?>(null) }
    // Spek drawer: kepadatan grid Agen 1x1-4x4, ikon saja.
    var gridCols by remember { mutableStateOf(2) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(if (gridCols == 1) 8.dp else 10.dp),
    ) {
        // v0.4.45 (Bos: "Itu kenapa Malah di bawah njir"): tab
        // AGEN — Auto Approve kecil sejajar dock grid di ATAS
        // halaman, sebaris kanan atas; bukan kartu besar,
        // bukan di bawah.
        // v0.4.56 (Bos: "Padahal lu tinngal ambil yg udah ada"):
        // pil atas AGEN pakai komponen pil glass yang sudah ada
        // dan sudah benar (pil AKUN/CHAT): Tambah agen = NfdChip
        // persis, Auto Approve + dock permukaan yang sama persis
        // dengan NfdChip/GroupFilterPill keadaan off (clip 999 +
        // nfdGlass glassSoft + border edgeSoft, teks 13sp).
        // Tinggi ketiganya 40dp, satu baris lurus CenterVertically.
        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // v0.4.52 (Bos: "Tambah agen-- auto approve---"):
            // tombol Tambah agen di atas, urutan pertama,
            // lalu Auto Approve, dock grid tetap kanan.
            NfdChip(
                text = "Tambah agen",
                on = false,
                onClick = {
                    if (showAgentForm && editTarget == null) {
                        showAgentForm = false
                    } else {
                        name = ""; role = ""; editTarget = null
                        showAgentForm = true
                    }
                },
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .height(40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Auto Approve",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = p.ink, maxLines = 1, softWrap = false,
                )
                PillSwitch(
                    checked = autoApprove,
                    onCheckedChange = {
                        autoApprove = it
                        com.you.ai.AutoApproveStore.setEnabled(context, it)
                        com.you.ai.AutoApproveKeepAliveService.sync(context)
                    },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            GridDock(
                gridCols = gridCols,
                onPick = { gridCols = it },
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
        shownAgents.chunked(gridCols).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(
                    when (gridCols) { 1 -> 12.dp; 2 -> 10.dp; 3 -> 9.dp; else -> 8.dp }
                )
            ) {
                row.forEach { agent ->
                    AgentCard(
                        agent = agent,
                        mappedAccount = accounts.firstOrNull { canonicalMemberKey(it.label) == canonicalMemberKey(agent.accountLabel) },
                        onToggle = {
                            onAgentsChanged(agents.map { if (it.id == agent.id) it.copy(on = !it.on) else it })
                        },
                        onLongPress = { menuAgent = agent },
                        onAvatarClick = {
                            accounts.firstOrNull { canonicalMemberKey(it.label) == canonicalMemberKey(agent.accountLabel) }?.let { onChangeAccountPhoto(it) }
                        },
                        gridCols = gridCols,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(gridCols - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
        // Form tambah agen (file: .addpanel) — v0.4.52 hanya
        // tampil saat tombol Tambah agen di atas diketuk
        // (atau Edit dari menu tekan lama).
        if (showAgentForm) GlassCard(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                SerifTitle("Agen ", "baru")
                Spacer(modifier = Modifier.height(10.dp))
                Text("Nama agen", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.inkSoft, letterSpacing = 0.5.sp)
                Spacer(modifier = Modifier.height(5.dp))
                NfdField(value = name, onValueChange = { if (it.length <= 24) name = it }, placeholder = "mis. Sinta")
                Spacer(modifier = Modifier.height(9.dp))
                Text("Peran", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.inkSoft, letterSpacing = 0.5.sp)
                Spacer(modifier = Modifier.height(5.dp))
                NfdField(value = role, onValueChange = { if (it.length <= 32) role = it }, placeholder = "mis. Penulis rilis")
                Spacer(modifier = Modifier.height(9.dp))
                Text("Petakan ke akun", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.inkSoft, letterSpacing = 0.5.sp)
                Spacer(modifier = Modifier.height(5.dp))
                AccountDropdown(
                    accounts = accounts,
                    // v0.4.44: akun terpilih jangan kosong/basi
                    // (accounts bisa baru termuat sesudah form
                    // tampil) — jatuh ke akun pertama.
                    selectedLabel = pickedAccount.takeIf { sel ->
                        accounts.any { it.label == sel }
                    } ?: accounts.firstOrNull()?.label ?: "",
                    onSelected = { pickedAccount = it },
                )
                Spacer(modifier = Modifier.height(9.dp))
                Text("Warna avatar", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.inkSoft, letterSpacing = 0.5.sp)
                Spacer(modifier = Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AGENT_COLORS.forEach { hex ->
                        val on = hex == pickedColor
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(hexColor(hex).copy(alpha = 0.35f))
                                .border(
                                    width = if (on) 2.dp else 1.dp,
                                    color = if (on) p.ink else p.edgeSoft,
                                    shape = CircleShape,
                                )
                                .clickable { pickedColor = hex },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // v0.4.58 (Bos: "Bgnya juga kacau"): tombol form
                    // glass komponen yang sudah ada, bukan bg abu
                    // solid polos beda sendiri.
                    NfdButton(
                        text = if (editTarget != null) "Simpan perubahan" else "Tambah agen",
                        glass = true,
                        onClick = {
                            // v0.4.44 (Bos: "agen juga ngga bisa
                            // di tambah kah?"): dulu peran kosong
                            // = tombol diam tanpa kabar, agen
                            // tidak jadi. Sekarang nama saja
                            // wajib, peran kosong jadi "Anggota",
                            // akun jatuh ke akun pertama bila
                            // pilihan kosong/basi, dan ada kabar
                            // jelas berhasil/gagalnya.
                            val agentName = name.trim()
                            if (agentName.isBlank()) {
                                Toast.makeText(context, "Isi nama agen dulu", Toast.LENGTH_SHORT).show()
                                return@NfdButton
                            }
                            val accountLabel = pickedAccount.takeIf { sel ->
                                accounts.any { it.label == sel }
                            } ?: accounts.firstOrNull()?.label ?: ""
                            if (accountLabel.isBlank()) {
                                Toast.makeText(context, "Belum ada akun untuk dipetakan", Toast.LENGTH_SHORT).show()
                                return@NfdButton
                            }
                            val agentRole = role.trim().ifBlank { "Anggota" }
                            val target = editTarget
                            val updated = if (target != null) {
                                agents.map {
                                    if (it.id == target.id) it.copy(
                                        name = agentName, role = agentRole,
                                        accountLabel = accountLabel, colorHex = pickedColor,
                                    ) else it
                                }
                            } else {
                                agents + NfdAgent(
                                    id = AgentStore.newId(),
                                    name = agentName, role = agentRole,
                                    accountLabel = accountLabel,
                                    colorHex = pickedColor, on = true,
                                )
                            }
                            onAgentsChanged(updated)
                            Toast.makeText(
                                context,
                                if (target != null) "Agen $agentName disimpan" else "Agen $agentName ditambah",
                                Toast.LENGTH_SHORT,
                            ).show()
                            name = ""; role = ""; editTarget = null
                            showAgentForm = false
                        },
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Agen baru langsung menyala dan muncul di Obrolan.",
                        fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                    )
                }
            }
        }
        // Ruang di bawah dock kaca melayang (v0.1.3: 150dp — dock ~76dp + gesture bar + jarak aman, supaya item terakhir bisa di-scroll sampai terlihat utuh DI ATAS dock; dock sendiri tidak diubah).
        Spacer(modifier = Modifier.height(28.dp))
    }

    deleteTarget?.let { agent ->
        GlassDialog(
            onDismiss = { deleteTarget = null },
            title = "Hapus agen ${agent.name}?",
            confirmButton = {
                NfdButton(text = "Hapus", glass = true, onClick = {
                    onAgentsChanged(agents.filterNot { it.id == agent.id })
                    deleteTarget = null
                })
            },
            dismissButton = {
                NfdButton(text = "Batal", onClick = { deleteTarget = null })
            },
        ) {
        }
    }

    menuAgent?.let { agent ->
        AgentMenuDialog(
            agent = agent,
            onDismiss = { menuAgent = null },
            onEdit = {
                name = agent.name; role = agent.role
                pickedColor = agent.colorHex; pickedAccount = agent.accountLabel
                editTarget = agent; menuAgent = null; showAgentForm = true
            },
            onDelete = { deleteTarget = agent; menuAgent = null },
            onAdd = {
                name = ""; role = ""; editTarget = null; menuAgent = null; showAgentForm = true
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgentCard(
    agent: NfdAgent,
    mappedAccount: MuseAccount?,
    onToggle: () -> Unit,
    onLongPress: () -> Unit,
    onAvatarClick: () -> Unit = {},
    gridCols: Int = 2,
    modifier: Modifier = Modifier,
) {
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    val p = NfdColors
    val color = hexColor(agent.colorHex)
    GlassCard(
        modifier = modifier
            .combinedClickable(onClick = {}, onLongClick = { buzzLongPress(buzzCtx); onLongPress() }),
        shape = RoundedCornerShape(16.dp),
    ) {
        if (gridCols == 1) {
            // v0.3.11 (Bos): 1x1 ringkas ala kontak telepon.
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (mappedAccount != null) {
                    AccountAvatar(account = mappedAccount, label = agent.name, size = 44.dp,
                        ringColor = color, onClick = onAvatarClick, showRing = false)
                } else {
                    Box(modifier = Modifier.size(44.dp).clip(CircleShape).background(color)
                        .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text(text = agent.name.take(2).uppercase(), fontFamily = NeueEinstellung,
                            fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color.White)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = agent.name, fontFamily = NeueEinstellung,
                        fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = p.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(text = agent.role + " • " + agent.accountLabel.ifBlank { "—" } +
                        " • " + if (agent.on) "Menyala" else "Mati",
                        fontFamily = NeueEinstellung, fontSize = 12.5.sp,
                        color = if (agent.on) p.inkSoft else p.warn,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PillSwitch(checked = agent.on, onCheckedChange = { onToggle() })
            }
        } else {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Foto akun peta agen (ketuk = ganti foto akun itu);
                // tanpa foto: inisial di atas warna agen.
                if (mappedAccount != null) {
                    AccountAvatar(
                        account = mappedAccount,
                        label = agent.name,
                        size = 44.dp,
                        ringColor = color,
                        onClick = onAvatarClick,
                        showRing = false,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = agent.name.take(2).uppercase(),
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp, color = Color.White,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = agent.name,
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp, color = p.ink, lineHeight = 19.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = agent.role,
                        fontFamily = NeueEinstellung, fontStyle = FontStyle.Italic,
                        fontSize = 13.sp, color = p.inkSoft,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.height(9.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Akun ", fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        // v0.1.12: chip akun ikut Glass Lab.
                        .nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
                        .padding(horizontal = 9.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = agent.accountLabel.ifBlank { "—" },
                        fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.height(9.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (agent.on) "Menyala" else "Mati",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp, color = if (agent.on) p.ok else p.warn,
                )
                PillSwitch(
                    checked = agent.on,
                    onCheckedChange = { onToggle() },
                )
            }
        }
        }
    }
}

@Composable
fun AccountDropdown(
    accounts: List<MuseAccount>,
    selectedLabel: String,
    onSelected: (String) -> Unit,
) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // v0.1.12: kolom dropdown ikut Glass Lab.
                .nfdGlass(RoundedCornerShape(999.dp), p.field)
                .clickable { expanded = true }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = selectedLabel.ifBlank { "Pilih akun" },
                fontFamily = NeueEinstellung, fontSize = 14.sp,
                color = if (selectedLabel.isBlank()) p.inkSoft else p.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(painter = painterResource(R.drawable.ic_dz_chevron_down), contentDescription = null, tint = p.inkSoft, modifier = Modifier.size(14.dp))
        }
        // v0.4.57 (Bos screenshot form Agen baru): DropdownMenu
        // Material terbuka ke atas menimpa kartu/form, teks
        // tumpang tindih. Ganti dialog glass yang sudah ada di
        // app (GlassDialog, tengah layar, tidak menimpa form),
        // item nama akun saja tanpa "(Paket gratis)".
        if (expanded) {
            GlassDialog(
                onDismiss = { expanded = false },
                title = "Petakan ke akun",
                dismissButton = {
                    NfdButton(text = "Batal", solid = false, onClick = { expanded = false })
                },
            ) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    accounts.forEach { account ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (account.label == selectedLabel) {
                                        Modifier.nfdGlass(RoundedCornerShape(12.dp), p.glassSoft)
                                    } else Modifier
                                )
                                .clickable {
                                    onSelected(account.label)
                                    expanded = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = account.label,
                                fontFamily = NeueEinstellung, fontSize = 14.sp,
                                color = p.ink, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ======================================================================
// HALAMAN AKUN
// ======================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AkunPage(
    accounts: List<MuseAccount>,
    onOpenAccount: (MuseAccount) -> Unit,
    onSyncQuotas: () -> Unit,
    syncing: Boolean,
    onAddAccount: (String, String) -> Unit,
    onRenameAccount: (MuseAccount, String) -> Unit,
    onDeleteAccount: (MuseAccount) -> Unit,
    onResetAccount: (MuseAccount) -> Unit,
    onSleepAccount: (MuseAccount) -> Unit = {},
    onWakeAccount: (MuseAccount) -> Unit = {},
    onLogoutAccount: (MuseAccount) -> Unit = {},
    onChangeAccountPhoto: (MuseAccount) -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onOpenGlassLab: () -> Unit = {},
    searchQuery: String = "",
) {
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    val p = NfdColors
    val context = LocalContext.current
    var filter by remember { mutableStateOf(NfdAccountFilter.SEMUA) }
    var showAdd by remember { mutableStateOf(false) }
    var showProxy by remember { mutableStateOf(false) }
    var menuAccount by remember { mutableStateOf<MuseAccount?>(null) }
    var renameTarget by remember { mutableStateOf<MuseAccount?>(null) }
    var tzTarget by remember { mutableStateOf<MuseAccount?>(null) }
    var profileTick by remember { mutableStateOf(0) }
    // v0.3.1 (Bos: daftar akun Chat "dibikin tampilan kek agen"):
    // kontrol tampilan grid sama persis Agen, ikon saja 1-4.
    var gridCols by remember { mutableStateOf(2) }

    val shown = accounts.filter { a ->
        (filter == NfdAccountFilter.SEMUA || accountStatusOf(a) == filter.name.lowercase()) &&
            // Pencarian hanya dari ikon top bar (spek drawer):
            // klik ikon, kolom mengembang, filter akun by label.
            (searchQuery.isBlank() || a.label.contains(searchQuery, ignoreCase = true))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(if (gridCols == 1) 8.dp else 10.dp),
    ) {
        // Toolbar filter. v0.2.1: kolom "Cari akun…" yang langsung
        // terbuka DIBUANG (spek: ikon pencarian top bar dulu, klik
        // baru kolom mengembang) — pencarian lewat ikon itu saja.
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(12.dp)) {
                // v0.4.47 (Bos acc simulasi: "Gitu maksud gw"):
                // panel pil AKUN pas 2 baris — baris 1 All,
                // Aktif, Dekat batas, Istirahat, Proxy; baris 2
                // +Tambah akun kiri, dock grid kanan. Pil
                // Sinkron/Backup/Pulihkan dihapus dari panel ini
                // (backup/restore tetap di Pengaturan).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NfdAccountFilter.entries.forEach { f ->
                        GroupFilterPill(
                            label = f.label, count = null,
                            on = f == filter, onClick = { filter = f },
                        )
                    }
                    GroupFilterPill(
                        label = "Proxy", count = null,
                        on = ProxyManager.isEnabled(context),
                        onClick = { showProxy = true },
                    )
                }
                Spacer(modifier = Modifier.height(7.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NfdChip(text = "+ Tambah akun", on = false, onClick = { showAdd = true })
                    GridDock(gridCols = gridCols, onPick = { gridCols = it })
                }
            }
        }
        if (shown.isEmpty()) {
            Text(
                text = "Tidak ada akun yang cocok dengan filter ini.",
                fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.inkSoft,
                modifier = Modifier.padding(4.dp),
            )
        }
        shown.chunked(gridCols).forEach { rowAccounts ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(
                    when (gridCols) { 1 -> 12.dp; 2 -> 10.dp; 3 -> 9.dp; else -> 8.dp }
                )
            ) {
                rowAccounts.forEach { account ->
                    val status = accountStatusOf(account)
                    GlassCard(
                        modifier = Modifier.weight(1f).combinedClickable(
                            onClick = { onOpenAccount(account) },
                            onLongClick = { buzzLongPress(buzzCtx); menuAccount = account },
                        ),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (gridCols == 1) {
                            // v0.3.11 (Bos): 1x1 ringkas ala kontak;
                            // status + kuota tetap sebaris teks kecil.
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box {
                                    AccountAvatar(account = account, label = account.label,
                                        size = 44.dp, ringColor = account.accentColor,
                                        onClick = { onChangeAccountPhoto(account) }, showRing = false)
                                    Box(modifier = Modifier.align(Alignment.BottomEnd)
                                        .offset(x = 1.dp, y = 1.dp).size(12.dp).clip(CircleShape)
                                        .background(when (status) {
                                            "aktif" -> p.ok; "batas" -> p.warn
                                            else -> p.inkSoft.copy(alpha = 0.5f) })
                                        .border(2.5.dp, Color(0xFF141414), CircleShape))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = account.label, fontFamily = NeueEinstellung,
                                        fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                                        color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(text = "$status • Weekly " +
                                        (account.usageQuota?.weeklyUsedPercent?.let { "$it%" } ?: "—") +
                                        " • Additional " +
                                        (account.usageQuota?.additionalUsedPercent?.let { "$it%" } ?: "—"),
                                        fontFamily = NeueEinstellung, fontSize = 12.5.sp,
                                        color = p.inkSoft, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                }
                                StatusPill(status)
                            }
                            ProfileBadges(account, profileTick)
                        } else {
                        Column(modifier = Modifier.padding(
                            horizontal = if (gridCols >= 4) 8.dp else 12.dp,
                            vertical = if (gridCols >= 4) 10.dp else 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Spek simulasi: avatar + titik online
                                // 12dp menempel kanan-bawah avatar.
                                Box {
                                    AccountAvatar(
                                        account = account,
                                        label = account.label,
                                        size = when (gridCols) { 1 -> 46.dp; 2 -> 42.dp; 3 -> 38.dp; else -> 32.dp },
                                        ringColor = account.accentColor,
                                        onClick = { onChangeAccountPhoto(account) },
                                        showRing = false,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .offset(x = 1.dp, y = 1.dp)
                                            .size(if (gridCols >= 4) 9.dp else 12.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when (status) {
                                                    "aktif" -> p.ok
                                                    "batas" -> p.warn
                                                    else -> p.inkSoft.copy(alpha = 0.5f)
                                                }
                                            )
                                            .border(2.5.dp, Color(0xFF141414), CircleShape),
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = account.label,
                                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                    fontSize = if (gridCols >= 3) 13.sp else 15.sp, color = p.ink,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.height(7.dp))
                            // v0.4.49 (Bos: "Kata muse paket gratis
                            // hapus"): teks paket di kartu akun
                            // dihapus, pil status tetap di kanan.
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(status)
                            }
                            ProfileBadges(account, profileTick)
                            Spacer(modifier = Modifier.height(9.dp))
                            QuotaRow(label = if (gridCols >= 3) "W" else "Weekly",
                                percent = account.usageQuota?.weeklyUsedPercent,
                                compact = gridCols >= 3)
                            Spacer(modifier = Modifier.height(8.dp))
                            QuotaRow(label = if (gridCols >= 3) "A" else "Additional",
                                percent = account.usageQuota?.additionalUsedPercent,
                                compact = gridCols >= 3)
                            if (!account.lastOpenedText.isNullOrBlank() && account.lastOpenedText != "Belum dibuka") {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = account.lastOpenedText,
                                    fontFamily = NeueEinstellung,
                                    fontSize = if (gridCols >= 3) 10.5.sp else 12.sp,
                                    color = p.inkSoft,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            // Spek simulasi kartu akun: tombol Buka
                            // pil teal terang, teks gelap.
                            Spacer(modifier = Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (gridCols >= 3) 30.dp else 34.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .nfdGlass(RoundedCornerShape(999.dp), p.glassStrong)
                                    .clickable { onOpenAccount(account) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Buka",
                                    fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                    fontSize = if (gridCols >= 3) 11.84.sp else 12.8.sp,
                                    color = p.ink,
                                )
                            }
                        }
                        }
                    }
                }
                repeat(gridCols - rowAccounts.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
        // Ruang di bawah dock kaca melayang (v0.1.3: 150dp — dock ~76dp + gesture bar + jarak aman, supaya item terakhir bisa di-scroll sampai terlihat utuh DI ATAS dock; dock sendiri tidak diubah).
        Spacer(modifier = Modifier.height(28.dp))
    }

    if (showAdd) {
        AddAccountDialog(
            suggestedLabel = "Muse ${accounts.size + 1}",
            onDismiss = { showAdd = false },
            onCreate = { label, accentId ->
                showAdd = false
                onAddAccount(label, accentId)
            },
        )
    }
    menuAccount?.let { account ->
        AccountMenuDialog(
            account = account,
            onDismiss = { menuAccount = null },
            onOpen = { onOpenAccount(account); menuAccount = null },
            onRename = { renameTarget = account; menuAccount = null },
            onReset = { onResetAccount(account); menuAccount = null },
            onDelete = { onDeleteAccount(account); menuAccount = null },
            onAdd = { showAdd = true; menuAccount = null },
            sleeping = ProfileExtras.isSleeping(context, account.id),
            onSleepWake = {
                if (ProfileExtras.isSleeping(context, account.id)) {
                    onWakeAccount(account)
                } else {
                    onSleepAccount(account)
                }
                profileTick++
                menuAccount = null
            },
            onLogout = {
                onLogoutAccount(account)
                profileTick++
                menuAccount = null
            },
            onTimezone = { tzTarget = account; menuAccount = null },
        )
    }
    renameTarget?.let { account ->
        RenameAccountDialog(
            account = account,
            onDismiss = { renameTarget = null },
            onSave = { newLabel -> onRenameAccount(account, newLabel); renameTarget = null },
        )
    }
    if (showProxy) {
        ProxyDialog(onDismiss = { showProxy = false })
    }
    tzTarget?.let { account ->
        GlassDialog(
            onDismiss = { tzTarget = null },
            title = "Zona waktu ${account.label}",
            confirmButton = {
                NfdButton(text = "Tutup", onClick = { tzTarget = null })
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ProfileExtras.TIMEZONES.forEach { tz ->
                    val on = ProfileExtras.timezone(context, account.id) == tz
                    Text(
                        text = (if (on) "\u25cf " else "\u25cb ") + tz,
                        fontFamily = NeueEinstellung, fontSize = 14.sp,
                        color = if (on) p.gold else p.ink,
                        modifier = Modifier.fillMaxWidth()
                            .clickable {
                                ProfileExtras.setTimezone(context, account.id, tz)
                                profileTick++
                                tzTarget = null
                            }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/** v0.3.94 (Bos): badge per kartu akun — isolasi profil,
 *  tidur, zona waktu + jam profil, unread. */
@Composable
private fun ProfileBadges(account: MuseAccount, tick: Int) {
    val p = NfdColors
    val context = LocalContext.current
    val isolated = remember {
        androidx.webkit.WebViewFeature.isFeatureSupported(
            androidx.webkit.WebViewFeature.MULTI_PROFILE,
        )
    }
    val sleeping = remember(tick, account.id) {
        ProfileExtras.isSleeping(context, account.id)
    }
    val tz = remember(tick, account.id) {
        ProfileExtras.timezone(context, account.id)
    }
    val clock = remember(tick, account.id) {
        ProfileExtras.clockText(context, account.id)
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        listOfNotNull(
            if (isolated) "Isolasi" else "Bersama",
            if (sleeping) "Tidur" else null,
            "$tz $clock",
            if (account.unreadCount > 0) "${account.unreadCount} unread" else null,
        ).forEach { label ->
            Box(
                modifier = Modifier.clip(RoundedCornerShape(999.dp))
                    .background(p.glassSoft, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = label,
                    fontFamily = NeueEinstellung, fontSize = 10.5.sp,
                    color = p.inkSoft, maxLines = 1,
                )
            }
        }
    }
}


/** v0.1.32 (Bos): proxy per akun di Pengaturan — pilih akun,
 *  on/off, host, port, username, password (opsional). Tersimpan
 *  per akun di prefs muse_multi_settings (ikut backup).
 *  ProxyController global: diterapkan saat akun dibuka/dipilih,
 *  bukan bersamaan untuk semua akun. */
@Composable
private fun ProxyPerAccountDialog(accounts: List<MuseAccount>, onDismiss: () -> Unit) {
    val p = NfdColors
    val context = LocalContext.current
    var selectedId by remember {
        mutableStateOf(
            (accounts.firstOrNull { it.status == AccountStatus.ACTIVE } ?: accounts.firstOrNull())?.id ?: ""
        )
    }
    var enabled by remember(selectedId) {
        mutableStateOf(selectedId.isNotBlank() && ProxyManager.accountEnabled(context, selectedId))
    }
    var host by remember(selectedId) { mutableStateOf(ProxyManager.accountHost(context, selectedId)) }
    var port by remember(selectedId) { mutableStateOf(ProxyManager.accountPort(context, selectedId)) }
    var user by remember(selectedId) { mutableStateOf(ProxyManager.accountUser(context, selectedId)) }
    var pass by remember(selectedId) { mutableStateOf(ProxyManager.accountPass(context, selectedId)) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Proxy per Akun",
        widthFraction = 0.92f,
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            if (accounts.isEmpty()) {
                Text(
                    text = "Belum ada akun.",
                    fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.inkSoft,
                )
            } else {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    accounts.forEach { acc ->
                        val on = acc.id == selectedId
                        Box(
                            modifier = Modifier
                                .sizeIn(minHeight = 40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .nfdGlass(
                                    RoundedCornerShape(999.dp),
                                    if (on) p.glassStrong else p.glassSoft,
                                )
                                .clickable { selectedId = acc.id }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = acc.label,
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                fontSize = 12.48.sp, color = p.ink, maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Aktifkan proxy akun ini",
                        fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.ink,
                        modifier = Modifier.weight(1f),
                    )
                    PillSwitch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Spacer(modifier = Modifier.height(10.dp))
                ServerField(label = "Host", value = host, onChange = { host = it })
                Spacer(modifier = Modifier.height(8.dp))
                ServerField(
                    label = "Port", value = port,
                    onChange = { port = it.filter { c -> c.isDigit() } },
                )
                Spacer(modifier = Modifier.height(8.dp))
                ServerField(label = "Username (opsional)", value = user, onChange = { user = it })
                Spacer(modifier = Modifier.height(8.dp))
                ServerField(
                    label = "Password (opsional)", value = pass,
                    onChange = { pass = it }, password = true,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Proxy diterapkan saat akun ini dibuka. Akun tanpa proxy ikut proxy global, kalau global mati langsung tanpa proxy.",
                    fontFamily = NeueEinstellung, fontSize = 12.16.sp, color = p.inkSoft,
                )
                Spacer(modifier = Modifier.height(12.dp))
                WideButton(
                    text = "Simpan",
                    primary = true,
                    onClick = {
                        if (enabled && (host.isBlank() || port.toIntOrNull() == null)) {
                            Toast.makeText(
                                context, "Isi host & port dulu Bos",
                                Toast.LENGTH_LONG,
                            ).show()
                            return@WideButton
                        }
                        ProxyManager.saveForAccount(
                            context, selectedId, enabled, host, port, user, pass,
                        )
                        val acc = accounts.firstOrNull { it.id == selectedId }
                        if (acc?.status == AccountStatus.ACTIVE) {
                            ProxyManager.applyForAccount(context, selectedId)
                        }
                        Toast.makeText(
                            context,
                            if (enabled) "Proxy ${acc?.label ?: ""} disimpan"
                            else "Proxy ${acc?.label ?: ""} dimatikan",
                            Toast.LENGTH_SHORT,
                        ).show()
                        onDismiss()
                    },
                )
            }
        }
    }
}

/** Dialog proxy global (seperti Muse Multi): host + port, aktif/mati.
 *  Proxy per akun diatur di Pengaturan (v0.1.32), diterapkan
 *  saat akun dibuka (ProxyManager). */
@Composable
private fun ProxyDialog(onDismiss: () -> Unit) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    val context = LocalContext.current
    var host by remember { mutableStateOf(ProxyManager.savedHost(context)) }
    var port by remember { mutableStateOf(ProxyManager.savedPort(context)) }
    var enabled by remember { mutableStateOf(ProxyManager.isEnabled(context)) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Proxy",
        confirmButton = {
            NfdButton(text = "Terapkan", solid = true, onClick = {
                if (enabled) {
                    val ok = ProxyManager.apply(context, host.trim(), port.trim())
                    Toast.makeText(
                        context,
                        if (ok) "Proxy diterapkan" else "Proxy gagal — cek host & port",
                        Toast.LENGTH_LONG,
                    ).show()
                    if (ok) onDismiss()
                } else {
                    ProxyManager.clear(context)
                    Toast.makeText(context, "Proxy dimatikan", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Proxy global untuk semua WebView akun.",
                    fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.inkSoft,
                )
                NfdField(value = host, onValueChange = { host = it }, placeholder = "Host (mis. 127.0.0.1)")
                NfdField(value = port, onValueChange = { port = it.filter { c -> c.isDigit() } }, placeholder = "Port (mis. 8080)")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Aktifkan proxy", fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.ink, modifier = Modifier.weight(1f))
                    PillSwitch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                    )
                }
            }
        
    }
}

@Composable
private fun QuotaRow(label: String, percent: Int?, compact: Boolean = false) {
    val p = NfdColors
    // Grid 3-4 kolom kartu sempit: label "W"/"A" jangan makan 70dp,
    // persen jangan pecah digit per baris (Bos: rapihin kartu AKUN).
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontFamily = NeueEinstellung,
            fontSize = if (compact) 11.sp else 13.sp, color = p.inkSoft,
            modifier = Modifier.width(if (compact) 14.dp else 70.dp),
            maxLines = 1, softWrap = false,
        )
        QuotaBar(percent = percent ?: 0, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(if (compact) 4.dp else 10.dp))
        Text(
            text = if (percent == null) "—" else "$percent%",
            fontFamily = NeueEinstellung,
            fontSize = if (compact) 11.sp else 13.sp, color = p.ink,
            modifier = Modifier.width(if (compact) 34.dp else 38.dp),
            textAlign = TextAlign.End,
            maxLines = 1, softWrap = false,
        )
    }
}

// ======================================================================
// HALAMAN GRUP
// ======================================================================

@Composable
private fun GrupPage(
    groups: List<LocalGroup>,
    groupMessages: List<LocalGroupMessage>,
    agents: List<NfdAgent>,
    accounts: List<MuseAccount>,
    relayRunningGroupId: String?,
    relayStatusText: String,
    onSendGroupMessage: (LocalGroup, String) -> Unit,
    onRunQa: (LocalGroup, String) -> Unit,
    onSetQaMode: (LocalGroup, Boolean) -> Unit,
    onCreateGroup: (String, List<String>) -> Unit,
    onUpdateGroup: (LocalGroup, String, List<String>) -> Unit,
    onDeleteGroup: (LocalGroup) -> Unit,
    onToggleGroupPin: (LocalGroup) -> Unit = {},
    onSetRelayRounds: (LocalGroup, Int) -> Unit = { _, _ -> },
    onSetTransportMode: (LocalGroup, String) -> Unit = { _, _ -> },
    onStartAutoMode: (LocalGroup) -> Unit = {},
    onStopAutoMode: () -> Unit = {},
    autoRunningGroupId: String? = null,
    onOpenGroupChat: (LocalGroup, String?) -> Unit,
    onChangeGroupPhoto: (LocalGroup) -> Unit = {},
    onStopRelay: () -> Unit,
    onOpenGlassLab: () -> Unit = {},
    searchQuery: String = "",
    pageTitle: String = "Grup",
    initialFilter: String = "grup",
    onBroadcastPrivate: (List<String>, String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val p = NfdColors
    val lab = LocalGlassLab.current
    var showCreate by remember { mutableStateOf(false) }
    var showBroadcast by remember { mutableStateOf(false) }
    // Menu long-press kartu grup: Edit, Hapus, Tambah.
    var menuGroup by remember { mutableStateOf<LocalGroup?>(null) }
    var renameTarget by remember { mutableStateOf<LocalGroup?>(null) }
    var editMembersTarget by remember { mutableStateOf<LocalGroup?>(null) }
    var deleteTarget by remember { mutableStateOf<LocalGroup?>(null) }
    // v0.1.6: TAB GRUP DIRAPIHKAN ala Muse Multi (screenshot
    // 19472_87_jkda.jpg) — pil filter Chat pribadi/Grup/Semua +
    // jumlah di atas daftar. Default "Grup" = perilaku lama.
    // v0.4.7 (Bos): tombol "+ Buat grup" di halaman Grup
    // (sebelumnya cuma lewat long-press kartu -> Tambah).
    var filter by remember(pageTitle) { mutableStateOf(initialFilter) } // pribadi | grup | semua
    // v0.3.8/v0.3.11 (Bos): dock Tampilan grid 1/2/3 di Chat DAN
    // Grup, pilihan persisten prefs sendiri-sendiri.
    val tampilanPrefs = remember {
        context.getSharedPreferences("elixir_tampilan", android.content.Context.MODE_PRIVATE)
    }
    val gridKey = if (pageTitle == "Chat") "chat_grid_cols" else "grup_grid_cols"
    var gridCols by remember(pageTitle) {
        mutableStateOf(tampilanPrefs.getInt(gridKey, 1).coerceIn(1, 4))
    }
    val pribadiCount = groups.count { it.privateAccountId != null }
    val grupCount = groups.count { it.privateAccountId == null }
    // v0.4.19 (Bos: "pesan baru langsung naik ke atas"): urut pin
    // dulu, lalu pesan terakhir terbaru di atas. groupMessages
    // state hidup, jadi kartu naik sendiri begitu pesan baru
    // masuk/terkirim. Timestamp masa depan/aneh dijepit ke
    // sekarang supaya tidak mengunci urutan selamanya; seri
    // dipecah urutan masuk pesan (indeks terakhir).
    val lastMsgKey = remember(groupMessages) {
        val now = System.currentTimeMillis()
        val map = HashMap<String, Pair<Long, Int>>()
        groupMessages.forEachIndexed { idx, msg ->
            val eff = minOf(msg.epochMs, now)
            val cur = map[msg.groupId]
            if (cur == null || eff > cur.first ||
                (eff == cur.first && idx > cur.second)
            ) map[msg.groupId] = eff to idx
        }
        map
    }
    val visibleGroups = groups.filter {
        val byFilter = when (filter) {
            "pribadi" -> it.privateAccountId != null
            "semua" -> true
            else -> it.privateAccountId == null
        }
        // v0.1.8: pencarian top bar — filter grup by nama.
        byFilter && (searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true))
    }.sortedWith(
        compareByDescending<LocalGroup> { it.pinned }
            .thenByDescending { lastMsgKey[it.id]?.first ?: 0L }
            .thenByDescending { lastMsgKey[it.id]?.second ?: -1 }
            .thenBy { it.name }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(if (gridCols == 1) 8.dp else 14.dp),
    ) {
        // v0.3.1 (Bos): tab Chat isinya Chat pribadi + Semua chat;
        // tab Grup daftar grup saja tanpa pil filter.
        run {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (pageTitle == "Chat") {
                    GroupFilterPill(label = "Chat pribadi", count = pribadiCount, on = filter == "pribadi", onClick = { filter = "pribadi" })
                    GroupFilterPill(label = "Semua chat", count = groups.size, on = filter == "semua", onClick = { filter = "semua" })
                    // v0.4.13 (Bos): Broadcast sebaris dan sama rata
                    // dengan pil filter, tanpa count. Klik → dialog
                    // pilih akun + tulis pesan.
                    GroupFilterPill(label = "Broadcast", count = null, on = false, onClick = { showBroadcast = true })
                } else {
                    // v0.4.59 (Bos: "Pil blm glas?"): + Buat grup =
                    // NfdChip persis, sama Tambah agen/akun.
                    NfdChip(text = "+ Buat grup", on = false, onClick = { showCreate = true })
                }
                Spacer(modifier = Modifier.weight(1f))
                // v0.4.59: dock GRUP/CHAT pakai GridDock yang
                // sudah ada (glass), bukan dock inline polos.
                // Di Chat sel sedikit ramping biar muat sebaris.
                GridDock(
                    gridCols = gridCols,
                    onPick = { gridCols = it; tampilanPrefs.edit().putInt(gridKey, it).apply() },
                    cellWidth = if (pageTitle == "Chat") 30.dp else 36.dp,
                )
            }
        }
        if (visibleGroups.isEmpty()) {
            Text(
                text = when (filter) {
                    "pribadi" -> "Belum ada chat pribadi."
                    "semua" -> "Belum ada grup atau chat pribadi."
                    else -> "Belum ada grup."
                },
                fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.inkSoft,
                modifier = Modifier.padding(4.dp),
            )
        }
        visibleGroups.chunked(gridCols).forEach { rowGroups ->
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            rowGroups.forEach { group ->
            GroupCard(
                modifier = Modifier.weight(1f),
                group = group,
                // v0.1.1: urut kronologis dulu (epochMs) baru ambil
                // pesan terakhir — pratinjau harus pesan terbaru.
                lastMessage = groupMessages.filter { it.groupId == group.id }
                    .maxByOrNull { it.epochMs },
                unreadCount = com.you.ai.GroupReadStore.unreadCount(
                    context, group.id,
                    groupMessages.filter { it.groupId == group.id },
                ),
                accounts = accounts,
                relayRunning = relayRunningGroupId == group.id,
                autoRunning = autoRunningGroupId == group.id,
                onOpenGroupChat = onOpenGroupChat,
                onLongPress = { menuGroup = group },
                onOpenMenu = { menuGroup = group },
                gridCols = gridCols,
            )
            }
            repeat(gridCols - rowGroups.size) { Spacer(modifier = Modifier.weight(1f)) }
          }
        }
        // Ruang di bawah dock kaca melayang (v0.1.3: 150dp — dock ~76dp + gesture bar + jarak aman, supaya item terakhir bisa di-scroll sampai terlihat utuh DI ATAS dock; dock sendiri tidak diubah).
        Spacer(modifier = Modifier.height(28.dp))
    }

    if (showBroadcast) {
        BroadcastDialog(
            accounts = accounts,
            onDismiss = { showBroadcast = false },
            onSend = { keys, text ->
                showBroadcast = false
                onBroadcastPrivate(keys, text)
            },
        )
    }
    if (showCreate) {
        CreateGroupDialog(
            accounts = accounts,
            onDismiss = { showCreate = false },
            onCreate = { name, memberIds ->
                showCreate = false
                onCreateGroup(name, memberIds)
            },
        )
    }
    menuGroup?.let { group ->
        GroupMenuDialog(
            group = group,
            onDismiss = { menuGroup = null },
            onOpen = {
                val lastId = groupMessages.filter { it.groupId == group.id }
                    .maxByOrNull { it.epochMs }?.id
                onOpenGroupChat(group, lastId); menuGroup = null
            },
            onEdit = { renameTarget = group; menuGroup = null },
            onEditMembers = { editMembersTarget = group; menuGroup = null },
            onChangePhoto = { onChangeGroupPhoto(group); menuGroup = null },
            onDelete = { deleteTarget = group; menuGroup = null },
            onAdd = { showCreate = true; menuGroup = null },
            onTogglePin = { onToggleGroupPin(group); menuGroup = null },
        )
    }
    renameTarget?.let { group ->
        RenameGroupDialog(
            group = group,
            onDismiss = { renameTarget = null },
            onSave = { newName ->
                onUpdateGroup(group, newName, group.memberIds)
                renameTarget = null
            },
        )
    }
    editMembersTarget?.let { group ->
        EditMembersDialog(
            group = group,
            accounts = accounts,
            onDismiss = { editMembersTarget = null },
            onSave = { memberIds ->
                onUpdateGroup(group, group.name, memberIds)
                editMembersTarget = null
            },
        )
    }
    deleteTarget?.let { group ->
        GlassDialog(
            onDismiss = { deleteTarget = null },
            title = "Hapus grup ${group.name}?",
            confirmButton = {
                NfdButton(text = "Hapus", glass = true, onClick = {
                    onDeleteGroup(group)
                    deleteTarget = null
                })
            },
            dismissButton = {
                NfdButton(text = "Batal", onClick = { deleteTarget = null })
            },
        ) {
 Text("Grup dan riwayat pesannya dihapus dari daftar.", fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.inkSoft) 
        }
    }
}

/** v0.3.17 (Bos): badge angka belum-dibaca BULAT — lingkaran
 *  diameter tetap 24dp untuk 1, 10, sampai 99+, tidak memanjang
 *  jadi pil mengikuti digit; font mengecil supaya angka muat.
 *  Warna Dynamic tetap: latar p.btn, teks p.ink. */
@Composable
private fun UnreadBadge(count: Int) {
    val p = NfdColors
    val label = if (count > 99) "99+" else "$count"
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
            fontSize = when (label.length) {
                1 -> 12.sp
                2 -> 11.sp
                else -> 9.sp
            },
            color = p.ink, maxLines = 1, softWrap = false,
        )
    }
}

// v0.1.53 (Bos): kartu daftar dipakai juga di panel bubble,
// daftar chat bubble sama persis daftar chat di app.
@Composable
fun GroupCard(
    modifier: Modifier = Modifier,
    group: LocalGroup,
    lastMessage: LocalGroupMessage?,
    unreadCount: Int = 0,
    accounts: List<MuseAccount>,
    relayRunning: Boolean,
    autoRunning: Boolean = false,
    onOpenGroupChat: (LocalGroup, String?) -> Unit,
    onLongPress: () -> Unit = {},
    onOpenMenu: () -> Unit = {},
    gridCols: Int = 1,
) {
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    // v0.1.6: KARTU GRUP DIRAPIHKAN ala Muse Multi (screenshot
    // 19472_87_jkda.jpg + GroupsPage.kt GroupCard) — kartu ringkas:
    // avatar (foto grup / tumpukan avatar anggota) | nama + pin,
    // "N anggota • HH:mm", pratinjau 1 baris, chip status | pin.
    // Kontrol (Tanya Jawab, Jalur kirim, Putaran relay, Mode
    // Otomatis, broadcast, topik QA) PINDAH ke layar chat grup
    // (NfdGroupChat), seperti GroupChatView Muse Multi — kartu
    // daftar tidak lagi mengembang. Tampilan tetap Kaca Elegan
    // (GlassCard, warna NFD); yang disamakan kerapian + susunan.
    val p = NfdColors
    val context = LocalContext.current
    val members = remember(group.memberIds, accounts) {
        accounts.filter { it.id in group.memberIds }
    }
    // v0.4.20: jumlah kartu = daftar anggota hasil edit (dedup
    // kanonis), sama dengan header+chip di chat.
    val memberCount = dedupMemberLabels(members.map { it.label }).size
        .coerceAtLeast(if (group.privateAccountId != null) 1 else 0)
    val groupPhotoRevision = ProfilePhotoStore.revision
    val groupPhotoUri = remember(groupPhotoRevision, group.id) {
        ProfilePhotoStore.get(context, "grup-${group.id}")
    }
    // v0.1.29 (Bos: PP grup DM masih robot): grup DM satu
    // anggota (nama presiden) avatarnya PP anggota itu yang
    // lagi dipakai (marker PP room DM / registri presiden),
    // bukan logo robot. Belum ada foto = robot seperti dulu.
    // Grup ramai (ELIXIR) tidak berubah.
    val dmAccount = remember(group.memberIds, accounts, group.name) {
        members.singleOrNull()
            ?: members.firstOrNull {
                com.you.ai.MemberIdentity.samePerson(it.label, group.name)
            }
    }
    val dmPhotoUri = remember(groupPhotoRevision, group.name, dmAccount?.label) {
        if (dmAccount == null) null
        else ProfilePhotoStore.get(context, group.name)
            ?: ProfilePhotoStore.get(context, dmAccount.label)
            ?: dmAccount.avatarUri
    }
    // v0.1.1: pesan terakhir + jamnya (pratinjau ala daftar grup
    // Muse Multi: "N anggota • HH:mm" + "Nama: isi").
    // v0.4.19 (Bos): pesan terakhir masih antre relay -> preview
    // berawalan "antre ·", live dari state antrean.
    val pendingRuns by com.you.ai.RelayRunStore.pendingRuns
        .collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.you.ai.RelayRunStore.refreshPending(context)
    }
    val lastQueued = lastMessage != null && lastMessage.senderId == "user" &&
        pendingRuns.any { run ->
            run.groupId == group.id &&
                isQueuedTrigger(run.triggerText, lastMessage.text)
        }
    val antrePrefix = if (lastQueued) "antre · " else ""
    val lastTime = remember(lastMessage?.epochMs) {
        if (lastMessage == null || lastMessage.epochMs <= 0L) "" else
            SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date(lastMessage.epochMs))
    }

    GlassCard(
        // Ketuk kartu = buka chat di posisi pesan terakhir.
        modifier = modifier.combinedClickable(
            onClick = { onOpenGroupChat(group, lastMessage?.id) },
            onLongClick = { buzzLongPress(buzzCtx); onLongPress() },
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
      if (gridCols >= 2) {
        // v0.3.9 (Bos): grid sempit 2/3 kolom — kartu ringkas
        // vertikal: avatar atas, nama maks 2 baris, tanpa teks
        // vertikal per huruf; chip mode disembunyikan di 3 kolom.
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            // v0.3.72 (Bos): tab GRUP dock 4x4, kartu cuma
            // PP anggota, nama grup, jumlah anggota.
            MemberAvatarStack(members = members, compact = gridCols >= 3)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (group.pinned) Icon(painterResource(R.drawable.ic_dz_thumbtack), contentDescription = "Disematkan", tint = p.gold,
                    modifier = Modifier.size(12.dp).padding(end = 2.dp))
                Text(text = group.name, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = if (gridCols >= 3) 13.sp else 14.5.sp, color = p.ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
            Text(text = "$memberCount anggota", fontFamily = NeueEinstellung,
                fontSize = 11.sp, color = p.inkSoft, maxLines = 1, softWrap = false,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
      } else {
        // v0.3.11 (Bos): 1x1 ringkas ala kontak telepon.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Foto grup; belum ada foto = tumpukan avatar anggota.
            // v0.3.20 (Bos): ganti profil lewat menu tekan lama,
            // ketuk ikon = buka chat seperti ketuk kartu.
            if (groupPhotoUri != null) {
                AccountAvatar(
                    account = null,
                    label = group.name,
                    size = 44.dp,
                    ringColor = p.gold2,
                    photoKey = "grup-${group.id}",
                    showRing = false,
                )
            } else if (dmPhotoUri != null) {
                // v0.1.29 (Bos): PP grup DM = PP anggota.
                AccountAvatar(
                    account = dmAccount,
                    label = group.name,
                    size = 44.dp,
                    ringColor = p.gold2,
                    showRing = false,
                )
            } else if (group.privateAccountId != null) {
                MemberAvatarStack(members = members, compact = true)
            } else {
                DefaultGroupLogo(size = 44.dp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (group.pinned) {
                        Icon(
                            painter = painterResource(R.drawable.ic_dz_thumbtack),
                            contentDescription = "Disematkan",
                            tint = p.gold,
                            modifier = Modifier
                                .size(14.dp)
                                .padding(end = 2.dp),
                        )
                    }
                    Text(
                        text = group.name,
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp, color = p.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = "$memberCount anggota • " + (lastMessage?.let {
                        "$antrePrefix${it.senderLabel}: ${BridgeQuote.displayText(it.text)}"
                    } ?: "Belum ada pesan"),
                    fontFamily = NeueEinstellung, fontSize = 12.5.sp, color = p.inkSoft,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            // Spek simulasi daftar Chat/Grup: kolom kanan jam +
            // badge belum-dibaca. Tanpa tombol opsi — menu kartu
            // hanya tekan lama (Buka/Edit/Hapus/Tambah).
            // v0.3.6 (Bos): hitungan beneran per grup — pesan
            // grup ini sesudah terakhir dibuka, bukan perkiraan
            // unread akun anggota.
            val unread = unreadCount
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (lastTime.isNotEmpty()) {
                    Text(
                        text = lastTime,
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 11.2.sp, color = p.inkSoft.copy(alpha = 0.75f),
                        maxLines = 1,
                    )
                }
                if (unread > 0) UnreadBadge(unread)
            }
        }
      }
    }
}

/** v0.4.70 (Bos: "Terapkan jadi logo default grup tapi native"):
 *  grup belum ada foto = logo robot native vector, tint warna
 *  aksen dinamis (p.ok ikut Tema Warna Dinamis), di lingkaran
 *  kaca yang sama dengan avatar lain. */
/** v0.4.74 (Bos Lab Kaca): Tema Warna Dinamis MATI = warna logo
 *  sekarang (teal asli gambar Bos #11DFBF); HIDUP = ngikut warna
 *  dynamic teks/ikon (aksen p.ok). */
@Composable
private fun logoRobotTint(): Color {
    val lab = LocalGlassLab.current
    return if (lab.dynamicTheme) NfdColors.ok else Color(0xFF11DFBF)
}

@Composable
private fun DefaultGroupLogo(size: androidx.compose.ui.unit.Dp) {
    val p = NfdColors
    Box(
        modifier = Modifier
            .size(size),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_logo_robot),
            contentDescription = "Logo grup",
            tint = logoRobotTint(),
            modifier = Modifier.size(size * 0.78f),
        )
    }
}

/** Tumpukan avatar anggota ala Muse Multi: maks 5 avatar tumpang
 *  tindih + "+N" bila lebih. */
@Composable
private fun MemberAvatarStack(members: List<MuseAccount>, compact: Boolean = false) {
    val p = NfdColors
    val size = if (compact) 26.dp else 32.dp
    val step = if (compact) 18.dp else 22.dp // jarak antar pusat avatar
    val shown = members.take(5)
    val extra = members.size - shown.size
    Box(
        modifier = Modifier
            .width(size + step * (shown.size - 1).coerceAtLeast(0) + if (extra > 0) step else 0.dp)
            .height(size),
    ) {
        shown.forEachIndexed { i, member ->
            AccountAvatar(
                account = member,
                label = member.label,
                size = size,
                ringColor = p.gold2,
                showRing = false,
                modifier = Modifier.offset(x = step * i),
            )
        }
        if (extra > 0) {
            Box(
                modifier = Modifier
                    .offset(x = step * shown.size)
                    .size(size)
                    // v0.1.12: "+N" ikut Glass Lab.,
                    .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+$extra",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp, color = p.ink,
                )
            }
        }
    }
}

/** Pil filter daftar grup ala Muse Multi (label + jumlah).
 *  count null = pil tanpa lencana jumlah (Broadcast v0.4.13),
 *  gaya/ukuran sama persis dengan pil filter. */
@Composable
fun GroupFilterPill(
    label: String,
    count: Int?,
    on: Boolean,
    onClick: () -> Unit,
) {
    val p = NfdColors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .then(
                // v0.1.33 (Bos): bg pil solid sedikit lebih terang
                // dari panel, terpilih lebih terang + border tipis
                // (kayak pil Chat pribadi/Semua chat/Broadcast).
                if (on) Modifier.background(p.glassStrong).nfdGlass(RoundedCornerShape(999.dp), p.glassStrong).border(1.dp, p.edge, RoundedCornerShape(999.dp))
                else Modifier.background(p.glassSoft).nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
            )
            .clickable(onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = if (on) p.ink else p.ink,
                maxLines = 1, softWrap = false,
            )
            if (count != null) {
                // v0.4.48 (Bos: "Bikin bundar bg nomor"): bg angka
                // lingkaran sempurna diameter tetap, bukan oval.
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .then(
                            if (on) Modifier
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$count",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp, color = if (on) p.ink else p.inkSoft,
                    )
                }
            }
        }
    }
}
