package com.msalman.iosify

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import com.msalman.iosify.data.AppRepository
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.setup.MainScreen
import com.msalman.iosify.ui.ios.ProvideIOSLook
import com.msalman.iosify.ui.theme.IOSifyTheme

/** The iOSify app: choose a wallpaper, convert to iPhone, and back to Android. */
class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        AppRepository.start(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            IOSifyTheme {
                ProvideIOSLook { MainScreen(resumeTick.intValue, onRefresh = { resumeTick.intValue++ }) }
            }
        }
    }

    /** Re-checks the setup steps whenever the user comes back from a system settings page. */
    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }
}
