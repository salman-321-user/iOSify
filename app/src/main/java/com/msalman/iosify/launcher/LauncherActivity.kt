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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.msalman.iosify.data.AppRepository
import com.msalman.iosify.data.Prefs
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

    /** The home screen draws its own iOS status bar, so the system one is hidden here. */
    private fun hideSystemStatusBar() {
        WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    /** Blurs the wallpaper behind the window (Android 12+) while search or a menu is open. */
    private fun setWindowBlur(radius: Int) {
        if (Build.VERSION.SDK_INT >= 31) runCatching { window.setBackgroundBlurRadius(radius) }
    }
}
