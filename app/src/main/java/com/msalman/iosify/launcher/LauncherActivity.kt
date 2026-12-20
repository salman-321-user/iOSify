package com.msalman.iosify.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.msalman.iosify.data.AppRepository
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.overlay.IOSAccessibilityService
import com.msalman.iosify.ui.ios.ProvideIOSLook
import kotlinx.coroutines.flow.MutableSharedFlow

/** The iOS-style home screen. Registered as a HOME activity so it can be the default launcher. */
class LauncherActivity : ComponentActivity() {
    private val homeEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        AppRepository.start(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        hideSystemStatusBar()
        // A launcher must never close on Back.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        setContent { ProvideIOSLook { LauncherRoot(homeEvents, ::setWindowBlur) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeEvents.tryEmit(Unit)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemStatusBar()
    }

    /**
     * The home screen draws its own iOS status bar, so the system one is hidden here. When the phone
     * uses navigation buttons and iOSify's own gesture bar is running, the buttons are hidden too,
     * leaving just the iPhone home bar over the wallpaper.
     */
    private fun hideSystemStatusBar() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
        val insets = ViewCompat.getRootWindowInsets(window.decorView) ?: return
        val buttons = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.tappableElement()).bottom > 0
        if (buttons && IOSAccessibilityService.instance != null) {
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        }
    }

    /** Blurs the wallpaper behind the window (Android 12+) while search or a menu is open. */
    private fun setWindowBlur(radius: Int) {
        if (Build.VERSION.SDK_INT >= 31) runCatching { window.setBackgroundBlurRadius(radius) }
    }
}
