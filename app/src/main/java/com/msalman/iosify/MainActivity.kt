package com.msalman.iosify

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import com.msalman.iosify.data.AppRepository
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.setup.SetupScreen
import com.msalman.iosify.ui.ios.DarkPalette
import com.msalman.iosify.ui.ios.LightPalette
import com.msalman.iosify.ui.ios.LocalIOSPalette
import com.msalman.iosify.ui.theme.IOSifyTheme

/** The iOSify app icon opens this: setup and settings. */
class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        AppRepository.start(this)
        enableEdgeToEdge()
        setContent {
            IOSifyTheme {
                CompositionLocalProvider(LocalIOSPalette provides if (isSystemInDarkTheme()) DarkPalette else LightPalette) {
                    SetupScreen(resumeTick.intValue, onRefresh = { resumeTick.intValue++ })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }
}
