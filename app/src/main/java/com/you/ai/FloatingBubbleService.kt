package com.you.ai

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/**
 * v0.1.79 (Bos + NFD: overlay): bubble chat floating bikinan
 * sendiri, pengganti Bubble API sistem. Lingkaran melayang
 * bisa digeser, ketuk -> panel chat melayang (BubbleChatScreen
 * yang sama), tanpa chip Kelola bawaan Android dan tanpa
 * kotak bg di belakang panel. Chat masuk memanggil
 * [showMessage] dari MuseNotificationHelper: lingkaran muncul
 * + badge, sama seperti bubble sistem dulu.
 *
 * Syarat: izin "tampil di atas aplikasi lain"
 * (SYSTEM_ALERT_WINDOW). Tanpa izin, jalur bubble sistem lama
 * tetap jalan seperti biasa.
 */
class FloatingBubbleService : Service(), LifecycleOwner,
    ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore = ViewModelStore()
    private val savedStateController =
        SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private var circleView: ComposeView? = null
    private var panelView: ComposeView? = null
    private var circleParams: WindowManager.LayoutParams? = null

    private var badge by mutableIntStateOf(0)
    private var groupId by mutableStateOf<String?>(null)
    private var groupName by mutableStateOf("Grup")
    private var resetKey by mutableIntStateOf(0)
    private var preview by mutableStateOf("")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        windowManager =
            getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        intent?.getStringExtra(EXTRA_GROUP_ID)?.let { groupId = it }
        intent?.getStringExtra(EXTRA_GROUP_NAME)?.let { groupName = it }
        intent?.getStringExtra(EXTRA_PREVIEW)?.let { preview = it }
        when (intent?.action) {
            ACTION_MESSAGE -> {
                badge++
                resetKey++
                if (panelView == null) showCircle()
            }
            ACTION_EXPAND -> {
                badge = 0
                showPanel()
            }
            ACTION_HIDE -> stopSelf()
            else -> if (panelView == null) showCircle()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        removeView(circleView); circleView = null
        removeView(panelView); panelView = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
        super.onDestroy()
    }

    private fun removeView(view: ComposeView?) {
        view?.let { runCatching { windowManager.removeView(it) } }
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun newComposeView(): ComposeView = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@FloatingBubbleService)
        setViewTreeViewModelStoreOwner(this@FloatingBubbleService)
        setViewTreeSavedStateRegistryOwner(this@FloatingBubbleService)
    }

    private fun showCircle() {
        if (circleView != null) return
        val density = resources.displayMetrics.density
        val sizePx = (300 * density).toInt()
        val prefs = getSharedPreferences("youai_bubble", MODE_PRIVATE)
        val params = WindowManager.LayoutParams(
            sizePx, (64 * density).toInt(), overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("float_x", 24)
                .coerceIn(0, (resources.displayMetrics.widthPixels - sizePx).coerceAtLeast(0))
            y = prefs.getInt("float_y", 320)
        }
        circleParams = params
        val view = newComposeView().apply {
            setContent {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            var dragged = false
                            detectDragGestures(
                                onDragStart = { dragged = false },
                                onDragEnd = {
                                    if (dragged) saveCirclePos()
                                    else {
                                        badge = 0
                                        preview = ""
                                        openFullApp()
                                        stopSelf()
                                    }
                                },
                                onDragCancel = { saveCirclePos() }
                            ) { change, drag ->
                                if (kotlin.math.abs(drag.x) +
                                    kotlin.math.abs(drag.y) > 2f
                                ) dragged = true
                                change.consume()
                                moveCircle(drag.x, drag.y)
                            }
                        }
                ) {
                    LaunchedEffect(preview) {
                        if (preview.isNotEmpty()) {
                            kotlinx.coroutines.delay(5000)
                            preview = ""
                        }
                    }
                    if (badge > 0 && preview.isNotEmpty()) {
                        val bubbleLeft = (circleParams?.x ?: 0) <
                            resources.displayMetrics.widthPixels / 2
                        Box(
                            modifier = Modifier
                                .align(
                                    if (bubbleLeft) Alignment.CenterStart
                                    else Alignment.CenterEnd
                                )
                                .padding(
                                    start = if (bubbleLeft) 70.dp else 0.dp,
                                    end = if (bubbleLeft) 0.dp else 70.dp
                                )
                                .widthIn(max = 220.dp)
                                .background(Color(0xFF211C33), androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
                                .pointerInput(Unit) {
                                    detectTapGestures(onTap = {
                                        badge = 0
                                        preview = ""
                                        openFullApp()
                                        stopSelf()
                                    })
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = preview,
                                color = Color(0xFFECE9F7),
                                fontSize = 13.sp,
                                maxLines = 2,
                                textAlign = if (bubbleLeft)
                                    androidx.compose.ui.text.style.TextAlign.Start
                                else
                                    androidx.compose.ui.text.style.TextAlign.End,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                    val bubbleLeftSide = (circleParams?.x ?: 0) <
                        resources.displayMetrics.widthPixels / 2
                    Image(
                        painter = painterResource(
                            R.drawable.ic_bubble_robot
                        ),
                        contentDescription = "Bubble chat",
                        modifier = Modifier
                            .align(
                                if (bubbleLeftSide) Alignment.CenterStart
                                else Alignment.CenterEnd
                            )
                            .size(64.dp)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF211C33), CircleShape)
                    )
                    if (badge > 0) {
                        Box(
                            modifier = Modifier
                                .align(
                                    if (bubbleLeftSide) Alignment.TopStart
                                    else Alignment.TopEnd
                                )
                                .padding(
                                    start = if (bubbleLeftSide) 44.dp else 0.dp,
                                    end = if (bubbleLeftSide) 0.dp else 2.dp
                                )
                                .size(22.dp)
                                .background(Color(0xFFB7A6FF), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (badge > 9) "9+" else "$badge",
                                color = Color(0xFF211C33),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
        circleView = view
        runCatching { windowManager.addView(view, params) }
            .onFailure {
                RelayLog.add(
                    "BUBBLE",
                    "floating circle gagal: " +
                        (it.message ?: it.javaClass.simpleName)
                )
                circleView = null
            }
    }

    private fun moveCircle(dx: Float, dy: Float) {
        val params = circleParams ?: return
        val view = circleView ?: return
        params.x += dx.toInt()
        params.y += dy.toInt()
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun saveCirclePos() {
        val params = circleParams ?: return
        // v0.1.82 (Bos: bisa kek sistem): lingkaran nempel
        // tepi kiri/kanan terdekat pas drag dilepas.
        val metrics = resources.displayMetrics
        val sizePx = (64 * metrics.density).toInt()
        params.x = if (params.x + sizePx / 2 < metrics.widthPixels / 2) {
            0
        } else {
            metrics.widthPixels - sizePx
        }
        params.y = params.y.coerceIn(
            0, (metrics.heightPixels - sizePx).coerceAtLeast(0)
        )
        circleView?.let {
            runCatching { windowManager.updateViewLayout(it, params) }
        }
        getSharedPreferences("youai_bubble", MODE_PRIVATE).edit()
            .putInt("float_x", params.x)
            .putInt("float_y", params.y)
            .apply()
    }

    private fun showPanel() {
        badge = 0
        preview = ""
        removeView(circleView); circleView = null
        runCatching {
            val nm = getSystemService(NOTIFICATION_SERVICE)
                as android.app.NotificationManager
            nm.activeNotifications.forEach { nm.cancel(it.id) }
        }
        if (panelView != null) return
        val metrics = resources.displayMetrics
        val width = (metrics.widthPixels * 0.94f).toInt()
        val height = (metrics.heightPixels * 0.94f).toInt()
        val params = WindowManager.LayoutParams(
            width, height, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (metrics.heightPixels * 0.03f).toInt()
            softInputMode =
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        val view = newComposeView().apply {
            setContent {
                NfdTheme {
                    BubbleChatScreen(
                        groupId = groupId,
                        groupName = groupName,
                        onOpenApp = {
                            openFullApp()
                            collapse()
                        },
                        onBack = { collapse() },
                        openChatDirectly = groupId != null,
                        resetKey = resetKey,
                        onClose = { stopSelf() },
                        onPanelSize = { wFrac, hFrac ->
                            val m = resources.displayMetrics
                            val newW = (m.widthPixels * 0.94f * wFrac).toInt()
                            val newH = (m.heightPixels * 0.94f * hFrac).toInt()
                            if (kotlin.math.abs(newW - params.width) < 8 &&
                                kotlin.math.abs(newH - params.height) < 8
                            ) return@BubbleChatScreen
                            params.width = newW
                            params.height = newH
                            panelView?.let {
                                runCatching {
                                    windowManager.updateViewLayout(it, params)
                                }
                            }
                        }
                    )
                }
            }
        }
        panelView = view
        runCatching { windowManager.addView(view, params) }
            .onFailure {
                RelayLog.add(
                    "BUBBLE",
                    "floating panel gagal: " +
                        (it.message ?: it.javaClass.simpleName)
                )
                panelView = null
                showCircle()
            }
    }

    private fun collapse() {
        removeView(panelView); panelView = null
        showCircle()
    }

    private fun openFullApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            groupId?.let {
                data = android.net.Uri.parse("musemulti://group/$it")
                putExtra(MuseNotificationHelper.EXTRA_GROUP_ID, it)
            }
        }
        runCatching { startActivity(intent) }
    }

    companion object {
        const val ACTION_MESSAGE = "com.you.ai.FLOAT_MESSAGE"
        const val ACTION_EXPAND = "com.you.ai.FLOAT_EXPAND"
        const val ACTION_HIDE = "com.you.ai.FLOAT_HIDE"
        const val EXTRA_GROUP_ID = "float_group_id"
        const val EXTRA_GROUP_NAME = "float_group_name"
        const val EXTRA_PREVIEW = "float_preview"

        fun canShow(context: Context): Boolean =
            Settings.canDrawOverlays(context)

        /** Chat masuk: lingkaran floating + badge. */
        fun showMessage(
            context: Context,
            groupId: String,
            groupName: String,
            preview: String = ""
        ) {
            if (!canShow(context)) return
            runCatching {
                context.startService(
                    Intent(context, FloatingBubbleService::class.java)
                        .setAction(ACTION_MESSAGE)
                        .putExtra(EXTRA_GROUP_ID, groupId)
                        .putExtra(EXTRA_GROUP_NAME, groupName)
                        .putExtra(EXTRA_PREVIEW, preview)
                )
            }
        }

        /** Tes Bubble / buka panel floating langsung. */
        fun expand(
            context: Context,
            groupId: String?,
            groupName: String
        ) {
            if (!canShow(context)) return
            runCatching {
                context.startService(
                    Intent(context, FloatingBubbleService::class.java)
                        .setAction(ACTION_EXPAND)
                        .putExtra(EXTRA_GROUP_ID, groupId)
                        .putExtra(EXTRA_GROUP_NAME, groupName)
                )
            }
        }
    }
}
