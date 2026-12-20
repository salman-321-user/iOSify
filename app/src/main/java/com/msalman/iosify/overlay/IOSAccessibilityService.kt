package com.msalman.iosify.overlay

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.IntentFilter
import android.provider.MediaStore
import android.telecom.TelecomManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.msalman.iosify.wallpaper.WallpaperMaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.msalman.iosify.data.AppRepository
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.launcher.LauncherActivity
import com.msalman.iosify.notifications.NotifItem
import com.msalman.iosify.notifications.NotificationBanner
import com.msalman.iosify.notifications.NotificationCenter
import com.msalman.iosify.notifications.NotificationStore
import com.msalman.iosify.ui.ios.IOSStatusBar
import com.msalman.iosify.ui.ios.statusBarHeightPx
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.launch

/**
 * Draws the iOS status bar over every app and opens Control Center. An accessibility service is
 * the only way an app can put a window above the real status bar without root.
 */
class IOSAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: IOSAccessibilityService? = null
            private set

        val running = MutableStateFlow(false)

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val me = ComponentName(context, IOSAccessibilityService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }

    private lateinit var wm: WindowManager
    private val scope = MainScope()
    private val main = Handler(Looper.getMainLooper())
    private val onLauncher = MutableStateFlow(false)
    private var ignoredPackages: Set<String> = emptySet()

    private var statusView: View? = null
    private var statusOwner: OverlayOwner? = null
    private var panelView: View? = null
    private var panelOwner: OverlayOwner? = null
    private var panelOpenedAt = 0L
    private var bannerView: View? = null
    private var bannerOwner: OverlayOwner? = null
    private val bannerItem = MutableStateFlow<NotifItem?>(null)

    private var lockView: View? = null
    private var lockOwner: OverlayOwner? = null
    private val lockLocked = MutableStateFlow(true)
    private val lockWallpaper = MutableStateFlow<ImageBitmap?>(null)
    private var screenReceiver: BroadcastReceiver? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        running.value = true
        Prefs.init(this)
        com.msalman.iosify.mode.PhoneMode.onSwitchedOn(this, com.msalman.iosify.mode.PhoneMode.Step.ACCESSIBILITY)
        AppRepository.start(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        ignoredPackages = buildSet {
            add("com.android.systemui")
            runCatching {
                getSystemService(InputMethodManager::class.java).enabledInputMethodList.forEach { add(it.packageName) }
            }
        }
        // Keep a half-size copy of the chosen wallpaper ready for the lock screen.
        scope.launch {
            Prefs.wallpaperIndex.collect { index ->
                lockWallpaper.value = withContext(Dispatchers.Default) {
                    val m = resources.displayMetrics
                    val preset = WallpaperMaker.presets.getOrElse(index) { WallpaperMaker.presets[0] }
                    runCatching { WallpaperMaker.render(m.widthPixels / 2, m.heightPixels / 2, preset).asImageBitmap() }.getOrNull()
                }
            }
        }
        registerScreenReceiver()
        scope.launch {
            Prefs.iphoneMode.collect { on -> if (on) updateStatusWindow() else { hidePanel(); removeBannerNow(); removeLockNow(); removeGestureWindows(); removeStatusWindow() } }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in ignoredPackages) return
        val cls = event.className?.toString().orEmpty()
        // A call or alarm appearing over the lock screen must never be hidden behind ours.
        if (lockView != null && showsOverLockScreen(pkg, cls)) removeLockNow()
        if (pkg == packageName) {
            // Our own screens: only the home screen draws its own status bar.
            if (cls.startsWith(packageName) || cls.startsWith("com.msalman")) {
                onLauncher.value = cls == LauncherActivity::class.java.name
            }
        } else {
            onLauncher.value = false
        }
        // Switching apps (e.g. pressing Home) closes Control Center and Notification Center.
        if (panelView != null && SystemClock.uptimeMillis() - panelOpenedAt > 600) hidePanel()
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::wm.isInitialized) {
            updateStatusWindow()
            updateGestureWindows()
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        tearDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        tearDown()
        scope.cancel()
        super.onDestroy()
    }

    private fun tearDown() {
        removePanelNow()
        removeBannerNow()
        removeLockNow()
        removeGestureWindows()
        navModeObserver?.let { runCatching { contentResolver.unregisterContentObserver(it) } }
        navModeObserver = null
        screenReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenReceiver = null
        removeStatusWindow()
        instance = null
        running.value = false
    }

    /** "Back to Android": removes every overlay and switches this service off. */
    fun turnOff() {
        tearDown()
        runCatching { disableSelf() }
    }

    /** A full-width window over the real status bar: draws the iOS bar and catches the pull-down swipes. */
    private fun updateStatusWindow() {
        if (!Prefs.iphoneMode.value) return
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (landscape) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            statusBarHeightPx(this),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            coverSystemBars()
        }
        val existing = statusView
        if (existing != null) {
            runCatching { wm.updateViewLayout(existing, params) }
            return
        }
        val owner = OverlayOwner()
        val view = createOverlayView(this, owner) {
            StatusOverlay(onLauncher, onPullRight = ::showControlCenter, onPullLeft = ::onPullLeft)
        }
        try {
            wm.addView(view, params)
            statusView = view
            statusOwner = owner
            watchNavigationMode()
            updateGestureWindows()
        } catch (_: Exception) {
            owner.destroy()
        }
    }

    private val navVisible = MutableStateFlow(true)
    private var navModeObserver: android.database.ContentObserver? = null

    /** True while the phone shows the 3 navigation buttons instead of its own swipe gestures. */
    private fun buttonsNav(): Boolean {
        // Xiaomi keeps its own switch; elsewhere Android's navigation mode (0 = 3 buttons).
        val miui = runCatching { Settings.Global.getString(contentResolver, "force_fsg_nav_bar") }.getOrNull()
        if (miui != null) return miui == "0"
        val mode = runCatching { Settings.Secure.getInt(contentResolver, "navigation_mode") }.getOrNull()
        return mode == null || mode == 0
    }

    /** Height of the system navigation bar, from the system's own size. */
    private val navHeightPx: Int
        get() {
            val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
            return if (id != 0) resources.getDimensionPixelSize(id) else 0
        }

    private fun watchNavigationMode() {
        if (navModeObserver != null) return
        val observer = object : android.database.ContentObserver(main) {
            override fun onChange(selfChange: Boolean) = updateGestureWindows()
        }
        runCatching {
            contentResolver.registerContentObserver(Settings.Global.getUriFor("force_fsg_nav_bar"), false, observer)
            contentResolver.registerContentObserver(Settings.Secure.getUriFor("navigation_mode"), false, observer)
            navModeObserver = observer
        }
    }
    private val gestureWindows = mutableListOf<Pair<View, OverlayOwner>>()
    private var gestureBarHeight = 0

    /** Our home bar is see-through on our own home screen and where an app has hidden the buttons. */
    private val clearBar by lazy {
        combine(onLauncher, navVisible) { launcher, visible -> launcher || !visible }
            .stateIn(scope, SharingStarted.Eagerly, false)
    }

    /**
     * Adds the iPhone home bar and the two back edges while the phone shows navigation buttons,
     * because many Xiaomi phones switch gestures off whenever another home app is chosen.
     */
    private fun updateGestureWindows() {
        if (!::wm.isInitialized) return
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val height = navHeightPx
        val wanted = Prefs.iphoneMode.value && buttonsNav() && !landscape && height > 0
        if (!wanted) {
            removeGestureWindows()
            return
        }
        if (gestureWindows.isNotEmpty() && gestureBarHeight == height) return
        removeGestureWindows()
        gestureBarHeight = height
        val edgeWidth = (18 * resources.displayMetrics.density).toInt()
        val edgeHeight = (resources.displayMetrics.heightPixels * 0.55f).toInt()
        val bar = addGestureWindow(WindowManager.LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM) {
            HomeIndicatorBar(
                clearBar,
                onHome = { performGlobalAction(GLOBAL_ACTION_HOME) },
                onRecents = { performGlobalAction(GLOBAL_ACTION_RECENTS) },
            )
        }
        addGestureWindow(edgeWidth, edgeHeight, Gravity.START or Gravity.CENTER_VERTICAL) {
            BackEdge(fromLeft = true) { performGlobalAction(GLOBAL_ACTION_BACK) }
        }
        addGestureWindow(edgeWidth, edgeHeight, Gravity.END or Gravity.CENTER_VERTICAL) {
            BackEdge(fromLeft = false) { performGlobalAction(GLOBAL_ACTION_BACK) }
        }
        // The home bar sits over the buttons, so it can see when an app hides them (e.g. full-screen video).
        bar?.let { view ->
            ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
                navVisible.value = insets.isVisible(WindowInsetsCompat.Type.navigationBars())
                insets
            }
            ViewCompat.requestApplyInsets(view)
        }
    }

    private fun addGestureWindow(width: Int, height: Int, gravity: Int, content: @Composable () -> Unit): View? {
        val owner = OverlayOwner()
        val view = createOverlayView(this, owner, content)
        val params = WindowManager.LayoutParams(
            width, height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.gravity = gravity
            coverSystemBars()
        }
        return try {
            wm.addView(view, params)
            gestureWindows += view to owner
            view
        } catch (_: Exception) {
            owner.destroy()
            null
        }
    }

    private fun removeGestureWindows() {
        gestureWindows.forEach { (view, owner) ->
            runCatching { wm.removeViewImmediate(view) }
            owner.destroy()
        }
        gestureWindows.clear()
    }

    private fun removeStatusWindow() {
        statusView?.let { runCatching { wm.removeViewImmediate(it) } }
        statusView = null
        statusOwner?.destroy()
        statusOwner = null
    }

    private fun onPullLeft() = showNotificationCenter()

    fun showControlCenter() = showPanel { blurred, close ->
        val actions = remember { ControlActions(this) }
        ControlCenter(actions, blurred, close)
    }

    fun showNotificationCenter() = showPanel { blurred, close -> NotificationCenter(blurred, close) }

    /**
     * Control Center and Notification Center are full-screen panels in their own overlay window,
     * one at a time, with the screen behind blurred where the phone supports it (Android 12+).
     */
    private fun showPanel(content: @Composable (blurred: Boolean, close: () -> Unit) -> Unit) {
        if (panelView != null || !::wm.isInitialized || !Prefs.iphoneMode.value) return
        removeBannerNow()
        val blur = Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled
        val owner = OverlayOwner()
        val view = createOverlayView(this, owner) { content(blur, ::hidePanel) }
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (blur) flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            coverSystemBars()
            if (blur && Build.VERSION.SDK_INT >= 31) blurBehindRadius = 60
        }
        try {
            wm.addView(view, params)
            panelView = view
            panelOwner = owner
            panelOpenedAt = SystemClock.uptimeMillis()
        } catch (_: Exception) {
            owner.destroy()
        }
    }

    /**
     * Shows an iOS banner for a new notification, in a small window across the top of the screen.
     * A banner already on screen just switches to the newer notification.
     */
    fun showBanner(item: NotifItem) {
        if (!::wm.isInitialized || !Prefs.iphoneMode.value || panelView != null || lockView != null) return
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) return
        bannerItem.value = item
        if (bannerView != null) return
        val owner = OverlayOwner()
        val view = createOverlayView(this, owner) {
            NotificationBanner(
                bannerItem,
                onOpen = { NotificationStore.open(this, it) },
                onExpand = ::showNotificationCenter,
                onGone = { shown -> if (bannerItem.value?.key == shown.key) main.post { removeBannerNow() } },
            )
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            coverSystemBars()
        }
        try {
            wm.addView(view, params)
            bannerView = view
            bannerOwner = owner
        } catch (_: Exception) {
            owner.destroy()
        }
    }

    private fun registerScreenReceiver() {
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    // Put the lock screen up while the screen is off, so it's already there on wake.
                    Intent.ACTION_SCREEN_OFF -> showLock()
                    Intent.ACTION_SCREEN_ON -> lockLocked.value = keyguard?.isKeyguardLocked ?: true
                    Intent.ACTION_USER_PRESENT -> lockLocked.value = false
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        screenReceiver = receiver
    }

    /** Incoming calls and ringing alarms are shown on top of the lock screen by Android. */
    private fun showsOverLockScreen(pkg: String, cls: String): Boolean {
        val dialer = runCatching { getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        return pkg == dialer || pkg.contains("incallui", true) || pkg.contains("deskclock", true) ||
            cls.contains("InCall", true) || cls.contains("Alarm", true)
    }

    private fun showLock() {
        if (!::wm.isInitialized || !Prefs.iphoneMode.value || lockView != null) return
        removePanelNow()
        removeBannerNow()
        lockLocked.value = true
        val owner = OverlayOwner()
        val actions = ControlActions(this)
        val view = createOverlayView(this, owner) {
            LockScreen(lockWallpaper, lockLocked, actions, onUnlock = ::unlock, onCamera = ::openCameraFromLock)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            coverSystemBars()
        }
        try {
            wm.addView(view, params)
            lockView = view
            lockOwner = owner
        } catch (_: Exception) {
            owner.destroy()
        }
    }

    /** Swiped up: if Android's lock is still on, ask it for the PIN/fingerprint, then remove ours. */
    private fun unlock() {
        if (keyguard?.isKeyguardLocked == true) {
            runCatching {
                startActivity(
                    Intent(this, UnlockActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                )
            }
        }
        main.postDelayed({ removeLockNow() }, 120)
    }

    private fun openCameraFromLock() {
        val secure = keyguard?.isKeyguardLocked == true
        val intent = Intent(
            if (secure) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
        main.postDelayed({ removeLockNow() }, 150)
    }

    private fun removeLockNow() {
        lockView?.let { runCatching { wm.removeViewImmediate(it) } }
        lockView = null
        lockOwner?.destroy()
        lockOwner = null
    }

    private fun removeBannerNow() {
        bannerView?.let { runCatching { wm.removeViewImmediate(it) } }
        bannerView = null
        bannerOwner?.destroy()
        bannerOwner = null
        bannerItem.value = null
    }

    /** Removal is posted so it never happens in the middle of the window's own frame. */
    fun hidePanel() {
        main.post { removePanelNow() }
    }

    private fun removePanelNow() {
        panelView?.let { runCatching { wm.removeViewImmediate(it) } }
        panelView = null
        panelOwner?.destroy()
        panelOwner = null
    }
}
/**
 * The overlay over the real status bar. Swiping down on its right part opens Control Center, on the
 * left part the notification shade, as on iOS. Nothing is drawn on our own home screen, which has
 * its own transparent status bar.
 */
@Composable
private fun StatusOverlay(onLauncher: StateFlow<Boolean>, onPullRight: () -> Unit, onPullLeft: () -> Unit) {

    val launcher by onLauncher.collectAsState()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val right by rememberUpdatedState(onPullRight)
    val left by rememberUpdatedState(onPullLeft)

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val threshold = 28.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val isRight = down.position.x > size.width * 0.55f
                    var dy = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        dy += change.positionChange().y
                        if (dy > threshold) {
                            change.consume()
                            if (isRight) right() else left()
                            break
                        }
                    }
                }
            }
    ) {
        if (!launcher && !landscape) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                IOSStatusBar(Color.White, Modifier.fillMaxSize())
            }
        }
    }
}
