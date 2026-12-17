package com.you.ai

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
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
import kotlin.math.roundToInt

/**
 * v0.1.45 (Bos): satu layout, nyatu sama bubble pertama —
 * ikon bubble + panel floating satu service overlay ini,
 * floating cuma resize panel. Tanpa BubbleMetadata sistem
 * saat izin nyala, jadi tidak ada jendela kedua kosong
 * abu-abu bergantian (video Bos v0.1.44). Klik ikon toggle
 * panel, seret ikon pindah, resize pojok atas-kanan/
 * atas-kiri panah doang (Bos: yang bawah dikeatasin), ukuran+posisi tersimpan. Izin
 * overlay mati -> bubble sistem penuh seperti v0.1.42.
 */
object FloatingBubble {
    const val EXTRA_TOGGLE = "extra_floating_toggle"

    // v0.1.44 (Bos): panel floating lagi kebuka atau tidak —
    // pesan masuk saat panel kebuka jangan heads-up dobel.
    @Volatile
    var panelOpen: Boolean = false

    fun canDraw(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            Settings.canDrawOverlays(context)

    fun show(context: Context, groupId: String, groupName: String) =
        start(context, groupId, groupName, toggle = false)

    /** Klik ikon bubble sistem: panel floating buka/tutup. */
    fun toggle(context: Context, groupId: String, groupName: String) =
        start(context, groupId, groupName, toggle = true)

    private fun start(
        context: Context,
        groupId: String,
        groupName: String,
        toggle: Boolean
    ) {
        if (!canDraw(context)) return
        runCatching {
            context.startService(
                Intent(context, FloatingBubbleService::class.java).apply {
                    putExtra(MuseNotificationHelper.EXTRA_GROUP_ID, groupId)
                    putExtra(BubbleChat.EXTRA_GROUP_NAME, groupName)
                    putExtra(EXTRA_TOGGLE, toggle)
                }
            )
        }
    }
}

class FloatingBubbleService : Service(), LifecycleOwner,
    SavedStateRegistryOwner, ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    // v0.1.45 (Bos): ikon bubble overlay milik service ini —
    // satu layout sama panel, klik ikon toggle panel.
    private var iconView: android.widget.ImageView? = null
    private var iconParams: WindowManager.LayoutParams? = null
    private var windowOpen = true
    private val groupIdState = mutableStateOf<String?>(null)
    private val groupNameState = mutableStateOf("Grup")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val groupId = intent?.getStringExtra(MuseNotificationHelper.EXTRA_GROUP_ID)
        val groupName = intent?.getStringExtra(BubbleChat.EXTRA_GROUP_NAME) ?: "Grup"
        groupIdState.value = groupId
        groupNameState.value = groupName
        groupId?.let { GroupChatNavigation.saveLastOpenedGroup(this, it) }
        // v0.1.41 (Bos): pesan masuk saat floating kebuka tidak
        // boleh mencuri fokus keyboard — jendela yang sudah ada
        // jangan disentuh (tidak setWindowOpen/update layout).
        // v0.1.43 (Bos): ada pesan -> ikon bubble saja, panel
        // floating keluar sesudah ikon diklik, diklik lagi baru
        // nutup. Pesan masuk tidak membuka panel sendiri dan
        // tidak mengganggu yang sedang ngetik.
        val toggle = intent?.getBooleanExtra(FloatingBubble.EXTRA_TOGGLE, false) == true
        if (composeView == null) {
            attachWindow()
            setWindowOpen(toggle)
        } else if (toggle) {
            setWindowOpen(!windowOpen)
        }
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        return START_STICKY
    }

    private fun prefs() = getSharedPreferences("youai_bubble", MODE_PRIVATE)

    private fun attachWindow() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val metrics = resources.displayMetrics
        val density = metrics.density
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val p = prefs()
        val defW = (screenW * 0.92f).roundToInt()
        val defH = (BubbleChat.bubbleHeightDp(this) * density).roundToInt()
            .coerceAtMost((screenH * 0.85f).roundToInt())
        val w = p.getInt("float_w", defW).coerceIn(240, screenW)
        val h = p.getInt("float_h", defH).coerceIn(240, screenH)
        val x = p.getInt("float_x", (screenW - w) / 2).coerceIn(0, maxOf(0, screenW - w))
        val y = p.getInt("float_y", (screenH - h) / 3).coerceIn(0, maxOf(0, screenH - h))
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            w, h, type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        params = lp
        val view = ComposeView(this).apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindow
            )
            setViewTreeLifecycleOwner(this@FloatingBubbleService)
            setViewTreeSavedStateRegistryOwner(this@FloatingBubbleService)
            setViewTreeViewModelStoreOwner(this@FloatingBubbleService)
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    BubbleChatScreen(
                        groupId = groupIdState.value,
                        groupName = groupNameState.value,
                        floating = true,
                        onMove = { dx, dy -> moveWindow(dx, dy) },
                        onResizeWindow = { dw, dh, fromTopRight ->
                            resizeWindow(dw, dh, fromTopRight)
                        },
                        onOpenApp = { openFullApp() },
                        onBack = { stopSelf() }
                    )
                }
            }
        }
        composeView = view
        runCatching { wm.addView(view, lp) }
            .onFailure { stopSelf() }
        attachIcon(wm)
    }

    /**
     * Ikon bubble melayang (gambar robot Bos, lingkaran):
     * tap toggle panel, seret pindah posisi (tersimpan).
     */
    private fun attachIcon(wm: WindowManager) {
        if (iconView != null) return
        val metrics = resources.displayMetrics
        val size = (56 * metrics.density).roundToInt()
        val p = prefs()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = p.getInt("icon_x", metrics.widthPixels - size)
                .coerceIn(0, maxOf(0, metrics.widthPixels - size))
            y = p.getInt("icon_y", metrics.heightPixels / 3)
                .coerceIn(0, maxOf(0, metrics.heightPixels - size))
        }
        iconParams = lp
        val icon = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_bubble_robot)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            // Potong lingkaran, jangan kotak.
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(
                    view: View,
                    outline: android.graphics.Outline
                ) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
            var downRawX = 0f
            var downRawY = 0f
            var startX = 0
            var startY = 0
            var moved = false
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        startX = lp.x
                        startY = lp.y
                        moved = false
                        true
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (kotlin.math.abs(dx) > 12 ||
                            kotlin.math.abs(dy) > 12
                        ) moved = true
                        if (moved) {
                            lp.x = (startX + dx.roundToInt()).coerceIn(
                                0, maxOf(0, metrics.widthPixels - size)
                            )
                            lp.y = (startY + dy.roundToInt()).coerceIn(
                                0, maxOf(0, metrics.heightPixels - size)
                            )
                            runCatching { wm.updateViewLayout(this, lp) }
                        }
                        true
                    }
                    android.view.MotionEvent.ACTION_UP -> {
                        if (moved) {
                            prefs().edit()
                                .putInt("icon_x", lp.x)
                                .putInt("icon_y", lp.y)
                                .apply()
                        } else {
                            setWindowOpen(!windowOpen)
                        }
                        true
                    }
                    else -> false
                }
            }
        }
        iconView = icon
        runCatching { wm.addView(icon, lp) }
    }

    private fun setWindowOpen(open: Boolean) {
        windowOpen = open
        FloatingBubble.panelOpen = open
        composeView?.visibility = if (open) View.VISIBLE else View.GONE
    }

    private fun saveBounds() {
        val lp = params ?: return
        prefs().edit()
            .putInt("float_x", lp.x).putInt("float_y", lp.y)
            .putInt("float_w", lp.width).putInt("float_h", lp.height)
            .apply()
    }

    private fun update() {
        val view = composeView ?: return
        val lp = params ?: return
        runCatching { windowManager?.updateViewLayout(view, lp) }
        saveBounds()
    }

    /** Seret header: posisi bebas, tetap di dalam layar. */
    private fun moveWindow(dxPx: Float, dyPx: Float) {
        val lp = params ?: return
        val metrics = resources.displayMetrics
        lp.x = (lp.x + dxPx.roundToInt())
            .coerceIn(0, maxOf(0, metrics.widthPixels - lp.width))
        lp.y = (lp.y + dyPx.roundToInt())
            .coerceIn(0, maxOf(0, metrics.heightPixels - lp.height))
        update()
    }

    /**
     * Resize pojok atas: atas-kanan (lebar+, tinggi dari atas)
     * dan atas-kiri (lebar+tinggi dari kiri-atas, Bos: resize
     * yang bawah dikeatasin). Mulus mengikuti
     * jari, maks ukuran sistem (layar).
     */
    private fun resizeWindow(dwPx: Float, dhPx: Float, fromTopRight: Boolean) {
        val lp = params ?: return
        val metrics = resources.displayMetrics
        val minW = (240 * metrics.density).roundToInt()
        val minH = (240 * metrics.density).roundToInt()
        if (fromTopRight) {
            val newW = (lp.width + dwPx.roundToInt())
                .coerceIn(minW, metrics.widthPixels - lp.x)
            val newH = (lp.height + dhPx.roundToInt())
                .coerceIn(minH, lp.y + lp.height)
            lp.y += lp.height - newH
            lp.width = newW
            lp.height = newH
        } else {
            // Atas-kiri: tepi kiri + tepi atas yang bergerak.
            val newW = (lp.width + dwPx.roundToInt())
                .coerceIn(minW, lp.x + lp.width)
            val newH = (lp.height + dhPx.roundToInt())
                .coerceIn(minH, lp.y + lp.height)
            lp.x += lp.width - newW
            lp.y += lp.height - newH
            lp.width = newW
            lp.height = newH
        }
        update()
    }

    private fun openFullApp() {
        val groupId = groupIdState.value
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (groupId != null) {
                data = Uri.parse("musemulti://group/$groupId")
                putExtra(MuseNotificationHelper.EXTRA_GROUP_ID, groupId)
            }
        })
        stopSelf()
    }

    override fun onDestroy() {
        FloatingBubble.panelOpen = false
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        composeView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        composeView = null
        iconView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        iconView = null
        viewModelStore.clear()
        super.onDestroy()
    }
}
