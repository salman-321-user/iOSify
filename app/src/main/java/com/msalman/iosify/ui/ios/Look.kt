package com.msalman.iosify.ui.ios

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.msalman.iosify.R
import com.msalman.iosify.data.Appearance
import com.msalman.iosify.data.Prefs

/** The colours that change between iOS light and dark mode. */
data class IOSLook(
    val dark: Boolean,
    /** Frosted glass: dock, folders, App Library tiles. */
    val glass: Color,
    val glassBorder: Color,
    /** Notification cards and banners. */
    val card: Color,
    val onCard: Color,
    val onCardSecondary: Color,
    /** Widget backgrounds. */
    val widget: Color,
    val onWidget: Color,
    /** Menus and alerts. */
    val menu: Color,
    val onMenu: Color,
    val menuDivider: Color,
    /** How much the wallpaper is dimmed behind the home and lock screens. */
    val wallpaperDim: Float,
)

val LightLook = IOSLook(
    dark = false,
    glass = Color.White.copy(alpha = 0.24f),
    glassBorder = Color.White.copy(alpha = 0.32f),
    card = Color(0xE6F4F4F7),
    onCard = Color.Black,
    onCardSecondary = Color(0xFF6C6C70),
    widget = Color.White,
    onWidget = Color.Black,
    menu = Color(0xF7EFEFF0),
    onMenu = Color.Black,
    menuDivider = Color(0x333C3C43),
    wallpaperDim = 0f,
)

val DarkLook = IOSLook(
    dark = true,
    glass = Color.Black.copy(alpha = 0.32f),
    glassBorder = Color.White.copy(alpha = 0.12f),
    card = Color(0xE62C2C2E),
    onCard = Color.White,
    onCardSecondary = Color(0xFF98989F),
    widget = Color(0xFF1C1C1E),
    onWidget = Color.White,
    menu = Color(0xF22C2C2E),
    onMenu = Color.White,
    menuDivider = Color(0x33FFFFFF),
    wallpaperDim = 0.3f,
)

val LocalIOSLook = staticCompositionLocalOf { LightLook }

/**
 * Inter, an open-source font (SIL Open Font License, licence in assets/licenses) drawn in the same
 * style as Apple's San Francisco, which may only be used on Apple devices.
 */
val IOSFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** Whether dark mode is on, for code outside Compose (e.g. drawing app icons). */
fun isDarkMode(context: Context): Boolean = when (Prefs.appearance.value) {
    Appearance.LIGHT -> false
    Appearance.DARK -> true
    Appearance.AUTO -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
}

/** Wraps a screen so everything inside follows the Light / Dark / Automatic setting. */
@Composable
fun ProvideIOSLook(content: @Composable () -> Unit) {
    val appearance by Prefs.appearance.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = when (appearance) {
        Appearance.LIGHT -> false
        Appearance.DARK -> true
        Appearance.AUTO -> systemDark
    }
    CompositionLocalProvider(
        LocalIOSLook provides if (dark) DarkLook else LightLook,
        // Every Text inside uses the iOS-style font unless it sets its own family.
        // Slightly tight tracking like iOS; no inherited Material line height or spacing.
        LocalTextStyle provides LocalTextStyle.current.copy(
            fontFamily = IOSFont,
            letterSpacing = (-0.2).sp,
            lineHeight = TextUnit.Unspecified,
        ),
        content = content,
    )
}
