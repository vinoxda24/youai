package com.you.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.ImageView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.you.ai.ui.NfdTheme
import kotlin.math.abs

/**
 * v0.1.59 (Bos coba pakai Orbis): panel bubble overlay sendiri
 * pola Orbis — ikon nempel atas/tepi, klik buka panel GRUP/chat
 * YouAi yang sama, resize 1 panah pojok bawah kanan
 * (lebar+tinggi + geter), klik luar nutup balik ikon.
 * Satu jendela WindowManager = panel persis, satu grip saja,
 * updateViewLayout sekali per gerakan yang berubah — tanpa
 * panel dobel/bayangan seperti grip kiri+kanan di APK test.
 */
class OrbisOverlayService : Service(), LifecycleOwner,
    ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    private lateinit var wm: WindowManager
    private var icon: ImageView? = null
    private var iconParams: WindowManager.LayoutParams? = null
    private var panel: ComposeView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var groupId: String? = null
    private var groupName: String = "Grup"
    // v0.1.62 (Bos: ikon muncul, pesan bubble ilang): grup
    // pesan masuk terakhir + perintah buka chat langsung,
    // sebagai Compose state biar panel yang sudah kebuka
    // ikut pindah menampilkan pesan grup masuk.
    private var panelGroupId by mutableStateOf<String?>(null)
    private var panelGroupName by mutableStateOf("Grup")
    private var panelOpenChat by mutableStateOf(false)
    private var panelResetKey by mutableIntStateOf(0)

    companion object {
        private const val EXTRA_GROUP_ID = "orbis_group_id"
        private const val EXTRA_GROUP_NAME = "orbis_group_name"
        private const val EXTRA_OPEN_CHAT = "orbis_open_chat"
        private const val PREFS = "youai_orbis"
        // v0.1.65: service sudah jalan atau belum, biar
        // ensureRunning tidak start berulang.
        @Volatile var running = false
            private set

        /** Tes Bubble: izin overlay belum ada -> buka pengaturan
         *  izin tampil di atas app lain, belum jalan. */
        fun start(context: Context, groupId: String? = null, groupName: String = "Grup") {
            if (!Settings.canDrawOverlays(context)) {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                return
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("enabled", true).apply()
            val intent = Intent(context, OrbisOverlayService::class.java).apply {
                putExtra(EXTRA_GROUP_ID, groupId)
                putExtra(EXTRA_GROUP_NAME, groupName)
                putExtra(EXTRA_OPEN_CHAT, false)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        /** v0.1.65 (Bos: bubble ngga muncul pesan grup masuk):
         *  hidupkan service sejak app dibuka (izin overlay
         *  sudah ada) — start FGS dari background pas pesan
         *  masuk bisa ditolak HiOS, service yang sudah jalan
         *  tinggal terima onStartCommand. Tekan lama ikon =
         *  matikan, dihormati sampai Tes Bubble / pesan masuk. */
        fun ensureRunning(context: Context) {
            if (running) return
            if (!Settings.canDrawOverlays(context)) return
            val enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("enabled", true)
            if (!enabled) return
            runCatching {
                ContextCompat.startForegroundService(
                    context, Intent(context, OrbisOverlayService::class.java)
                )
            }.onFailure { error ->
                RelayLog.add(
                    "ORBIS",
                    "ensureRunning gagal: " +
                        (error.message ?: error.javaClass.simpleName)
                )
            }
        }

        /** v0.1.60 (Bos): pesan grup masuk memunculkan ikon
         *  Orbis saja. Izin overlay belum ada -> diam, jangan
         *  buka pengaturan tiap pesan masuk.
         *  v0.1.61 (Bos: bubble ngga muncul): start FGS dari
         *  background bisa ditolak sistem (HiOS) dan dulu
         *  gagal senyap. Sekarang dicatat ke RelayLog dan
         *  dicoba lagi lewat startService biasa — proses
         *  sudah hidup oleh BridgePollingService FGS, jadi
         *  service overlay tetap bisa naik. */
        fun startIfAllowed(
            context: Context, groupId: String? = null,
            groupName: String = "Grup"
        ) {
            if (!Settings.canDrawOverlays(context)) {
                RelayLog.add("ORBIS", "izin overlay belum ada, ikon tidak dimunculkan")
                return
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("enabled", true).apply()
            val intent = Intent(context, OrbisOverlayService::class.java).apply {
                putExtra(EXTRA_GROUP_ID, groupId)
                putExtra(EXTRA_GROUP_NAME, groupName)
                // Pesan grup masuk: klik ikon langsung tampilkan
                // chat + pesan grup itu, bukan daftar GRUP.
                putExtra(EXTRA_OPEN_CHAT, groupId != null)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { error ->
                RelayLog.add(
                    "ORBIS",
                    "start FGS dari background gagal: " +
                        (error.message ?: error.javaClass.simpleName) +
                        ", coba startService biasa"
                )
                runCatching { context.startService(intent) }
                    .onFailure { fallback ->
                        RelayLog.add(
                            "ORBIS",
                            "startService biasa juga gagal: " +
                                (fallback.message ?: fallback.javaClass.simpleName)
                        )
                    }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        // v0.1.61: tipe FGS eksplisit specialUse (pola
        // BridgePollingService) — Android 14+/HiOS bisa
        // menolak startForeground tanpa tipe.
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    9911, buildNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(9911, buildNotification())
            }
        }.onFailure { error ->
            RelayLog.add(
                "ORBIS",
                "startForeground gagal: " +
                    (error.message ?: error.javaClass.simpleName)
            )
        }
        showIcon()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_GROUP_ID)?.let { groupId = it }
        intent?.getStringExtra(EXTRA_GROUP_NAME)?.let { groupName = it }
        if (intent?.hasExtra(EXTRA_OPEN_CHAT) == true) {
            panelGroupId = groupId
            panelGroupName = groupName
            panelOpenChat = intent.getBooleanExtra(EXTRA_OPEN_CHAT, false)
            panelResetKey++
        }
        // v0.1.66 (Bos: bubble chat gw ngga masuk / bubble
        // masih belum keluar): window ikon+panel PERSISTEN.
        // Dulu tiap pesan masuk ikon di-removeView lalu
        // addView lagi (log Bos: surface ikon 122x122 dan
        // panel 961x712 dibuat-dihancurkan berulang) —
        // sentuhan klik hilang di tengah recreate dan panel
        // tidak pernah kebuka menampilkan pesan. Sekarang:
        // ikon/panel yang sudah nempel tidak disentuh sama
        // sekali, cuma visibility. Recreate hanya kalau
        // benar-benar lepas dari window.
        val stalePanel = panel
        if (stalePanel != null && !stalePanel.isAttachedToWindow) {
            removeView(stalePanel); panel = null; panelParams = null
        }
        val staleIcon = icon
        if (staleIcon != null && !staleIcon.isAttachedToWindow) {
            removeView(staleIcon); icon = null; iconParams = null
        }
        if (panel?.visibility != View.VISIBLE) {
            if (icon == null) showIcon()
            icon?.visibility = View.VISIBLE
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        removeView(panel); panel = null; panelParams = null
        removeView(icon); icon = null; iconParams = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val channelId = "youai_orbis_bubble"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(
                    NotificationChannel(
                        channelId, "Bubble YouAi",
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Bubble YouAi jalan")
            .setContentText("Klik ikon bubble buat buka panel")
            .setSmallIcon(R.drawable.ic_stat_elixir)
            .setOngoing(true)
            .build()
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun showIcon() {
        val existingIcon = icon
        if (existingIcon != null && existingIcon.isAttachedToWindow) {
            existingIcon.visibility = View.VISIBLE
            return
        }
        if (existingIcon != null) {
            removeView(existingIcon); icon = null; iconParams = null
        }
        val size = dp(56)
        val screenW = resources.displayMetrics.widthPixels
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val view = ImageView(this).apply {
            setImageResource(R.drawable.ic_bubble_robot)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF171423.toInt())
            }
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    outline.setOval(0, 0, v.width, v.height)
                }
            }
            clipToOutline = true
        }
        val params = WindowManager.LayoutParams(
            size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // Default nempel tepi kanan atas.
            x = prefs.getInt("icon_x", screenW - size - dp(8))
                .coerceIn(0, maxOf(0, screenW - size))
            // v0.1.65: y juga di-clamp — posisi tersimpan lama
            // bisa di luar layar bawah, ikon tidak kelihatan.
            y = prefs.getInt("icon_y", dp(96))
                .coerceIn(0, maxOf(0, resources.displayMetrics.heightPixels - size))
        }
        var downX = 0f; var downY = 0f
        var startX = 0; var startY = 0
        var downAt = 0L; var moved = false
        view.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = params.x; startY = params.y
                    downAt = System.currentTimeMillis(); moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - downX).toInt()
                    val dy = (e.rawY - downY).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (moved) {
                        val screenH = resources.displayMetrics.heightPixels
                        params.x = (startX + dx)
                            .coerceIn(0, maxOf(0, screenW - size))
                        params.y = (startY + dy)
                            .coerceIn(0, maxOf(0, screenH - size))
                        wm.updateViewLayout(view, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    when {
                        // Tekan lama ikon = matikan bubble overlay.
                        !moved && System.currentTimeMillis() - downAt > 600 -> {
                            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                .putBoolean("enabled", false).apply()
                            stopSelf()
                        }
                        !moved -> togglePanel()
                        else -> snapIcon(view, params, size)
                    }
                    true
                }
                else -> false
            }
        }
        // v0.1.61: ikon cuma dicatat kalau addView berhasil;
        // gagal -> referensi dibersihkan biar pesan berikutnya
        // mencoba lagi, bukan macet tanpa ikon.
        runCatching { wm.addView(view, params) }
            .onSuccess { icon = view; iconParams = params }
            .onFailure { error ->
                icon = null; iconParams = null
                RelayLog.add(
                    "ORBIS",
                    "addView ikon gagal: " +
                        (error.message ?: error.javaClass.simpleName)
                )
            }
    }

    /** Lepas seret: ikon nempel tepi terdekat (kiri/kanan/atas). */
    private fun snapIcon(
        view: View, params: WindowManager.LayoutParams, size: Int
    ) {
        val screenW = resources.displayMetrics.widthPixels
        val toLeft = params.x
        val toRight = screenW - size - params.x
        val toTop = params.y
        when (minOf(toLeft, toRight, toTop)) {
            toTop -> params.y = dp(24)
            toLeft -> params.x = 0
            else -> params.x = maxOf(0, screenW - size)
        }
        runCatching { wm.updateViewLayout(view, params) }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putInt("icon_x", params.x)
            .putInt("icon_y", params.y)
            .apply()
    }

    private fun togglePanel() {
        if (panel?.visibility == View.VISIBLE) closePanel()
        else showPanel()
    }

    private fun closePanel() {
        // v0.1.66: panel disembunyikan saja, window +
        // composition tetap hidup — buka lagi tinggal
        // VISIBLE, pesan/state tidak hilang, tidak ada
        // surface dibuat-dihancurkan berulang.
        panel?.visibility = View.GONE
        icon?.visibility = View.VISIBLE
    }

    private fun showPanel() {
        val existing = panel
        if (existing != null && existing.isAttachedToWindow) {
            existing.visibility = View.VISIBLE
            icon?.visibility = View.GONE
            return
        }
        if (existing != null) {
            removeView(existing); panel = null; panelParams = null
        }
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val width = prefs.getInt("panel_w", (screenW * 0.92f).toInt())
            .coerceIn(dp(240), screenW)
        val height = prefs.getInt("panel_h", (screenH * 0.70f).toInt())
            .coerceIn(dp(240), screenH - dp(48))
        val params = WindowManager.LayoutParams(
            width, height, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((screenW - width) / 2).coerceAtLeast(0)
            y = (screenH * 0.12f).toInt()
            softInputMode =
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        val view = ComposeView(this).apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindow
            )
            setViewTreeLifecycleOwner(this@OrbisOverlayService)
            setViewTreeViewModelStoreOwner(this@OrbisOverlayService)
            setViewTreeSavedStateRegistryOwner(this@OrbisOverlayService)
            setContent {
                NfdTheme {
                    BubbleChatScreen(
                        groupId = panelGroupId ?: groupId,
                        groupName = panelGroupName,
                        openChatDirectly = panelOpenChat,
                        resetKey = panelResetKey,
                        onOpenApp = {
                            closePanel()
                            startActivity(
                                Intent(
                                    this@OrbisOverlayService,
                                    MainActivity::class.java
                                ).addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                                )
                            )
                        },
                        onBack = { closePanel() },
                        overlayPanel = true,
                        onOverlayResize = { dxDp, dyDp, end ->
                            resizePanel(dxDp, dyDp, end)
                        }
                    )
                }
            }
        }
        // Klik di luar panel nutup balik ke ikon bubble.
        view.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                closePanel()
                true
            } else false
        }
        panel = view; panelParams = params
        icon?.visibility = View.GONE
        runCatching { wm.addView(view, params) }
            .onFailure { panel = null; panelParams = null; icon?.visibility = View.VISIBLE }
    }

    /** Seret 1 panah pojok bawah kanan: lebar+tinggi ikut jari.
     *  Satu grip + satu updateViewLayout per perubahan ukuran,
     *  tanpa dobel. */
    private fun resizePanel(dxDp: Float, dyDp: Float, end: Boolean) {
        val params = panelParams ?: return
        val view = panel ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val newW = (params.width + dpF(dxDp))
            .coerceIn(dp(240), maxOf(dp(240), screenW - params.x))
        val newH = (params.height + dpF(dyDp))
            .coerceIn(dp(240), maxOf(dp(240), screenH - params.y - dp(24)))
        if (newW != params.width || newH != params.height) {
            params.width = newW
            params.height = newH
            runCatching { wm.updateViewLayout(view, params) }
        }
        if (end) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt("panel_w", params.width)
                .putInt("panel_h", params.height)
                .apply()
        }
    }

    private fun removeView(view: View?) {
        if (view == null) return
        runCatching { wm.removeView(view) }
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun dpF(v: Float): Int =
        (v * resources.displayMetrics.density).toInt()
}
