package com.msalman.iosify.mode

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.launcher.LauncherActivity
import com.msalman.iosify.notifications.IOSNotificationListener
import com.msalman.iosify.notifications.NotificationStore
import com.msalman.iosify.overlay.IOSAccessibilityService
import com.msalman.iosify.wallpaper.WallpaperMaker

/**
 * Switching the whole phone between the iPhone look and plain Android.
 *
 * Android only lets the user turn on three things, so converting walks through them in order:
 * Notification access, Accessibility (status bar and Control Center) and the default home app.
 * Everything else happens automatically.
 */
object PhoneMode {
    enum class Step(val title: String, val detail: String) {
        NOTIFICATIONS("Notifications", "Turn on iOSify in Notification access"),
        ACCESSIBILITY("Status Bar & Control Center", "Tap iOSify, then turn it on"),
        GESTURES("Swipe Gestures", "Choose \u201CGestures\u201D instead of buttons"),
        HOME("Home Screen", "Choose iOSify Home as your home app"),
    }

    fun isDone(context: Context, step: Step): Boolean = when (step) {
        Step.NOTIFICATIONS -> NotificationStore.isAccessGranted(context)
        Step.ACCESSIBILITY -> IOSAccessibilityService.isEnabled(context)
        Step.GESTURES -> isGestureNavigation(context)
        Step.HOME -> isDefaultHome(context)
    }

    /** The first step still to do. [skipped] holds optional steps the user chose to skip. */
    fun nextStep(context: Context, skipped: Set<Step> = emptySet()): Step? =
        Step.entries.firstOrNull { it !in skipped && !isDone(context, it) }

    /**
     * True when the phone uses swipe gestures instead of the 3 buttons. With buttons, the bottom edge
     * has a "tappable" area; with gestures it only has the thin swipe bar. This works on every brand.
     * Settings keys are only a fallback, as phone makers store the choice differently.
     */
    fun isGestureNavigation(context: Context): Boolean {
        val activity = context as? Activity
        val insets = activity?.window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }
        if (insets != null) {
            val tappable = insets.getInsets(WindowInsetsCompat.Type.tappableElement())
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            // No nav bar at all (hidden) also counts as gestures.
            return (tappable.bottom == 0 && tappable.left == 0 && tappable.right == 0) ||
                (nav.bottom == 0 && nav.left == 0 && nav.right == 0)
        }
        val cr = context.contentResolver
        val miui = runCatching { Settings.Global.getInt(cr, "force_fsg_nav_bar", 0) == 1 }.getOrDefault(false)
        val aosp = runCatching { Settings.Secure.getInt(cr, "navigation_mode", 0) == 2 }.getOrDefault(false)
        return miui || aosp
    }

    /** Where the gesture switch lives on this brand of phone, shown under the step. */
    fun gestureSettingsPath(): String = when (Build.MANUFACTURER.lowercase()) {
        "xiaomi", "redmi", "poco" -> "System navigation \u2192 Gestures"
        "samsung" -> "Settings \u2192 Display \u2192 Navigation bar \u2192 Swipe gestures"
        "oppo", "realme", "oneplus" -> "Settings \u2192 System settings \u2192 System navigation \u2192 Gestures"
        "vivo", "iqoo" -> "Settings \u2192 System navigation \u2192 Gestures"
        "huawei", "honor" -> "Settings \u2192 System & updates \u2192 System navigation \u2192 Gestures"
        else -> "Settings \u2192 System \u2192 Gestures \u2192 System navigation \u2192 Gesture navigation"
    }

    /**
     * Navigation settings screens to try, most specific first; the last one always exists.
     * Xiaomi's page comes first: on Xiaomi phones the standard Android "gesture navigation" screen
     * only holds sensitivity options, and the Gestures/Buttons choice lives in the Xiaomi launcher.
     */
    fun gestureSettingsIntents(): List<Intent> = listOf(
        Intent("com.miui.home.action.navigation_bar_type_settings"),
        Intent().setComponent(ComponentName("com.miui.home", "com.miui.home.recents.settings.NavigationBarTypeActivity")),
        Intent("com.android.settings.GESTURE_NAVIGATION_SETTINGS"),
        Intent("android.settings.GESTURE_NAVIGATION_SETTINGS"),
        Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$NavigationBarSettingsActivity")),
        Intent(Settings.ACTION_SETTINGS),
    )

    fun isDefaultHome(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return info?.activityInfo?.packageName == context.packageName
    }

    /** The iOS home screen is only offered to Android as a home app while iPhone mode is on. */
    private fun setLauncherEnabled(context: Context, enabled: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, LauncherActivity::class.java),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    /** Opens the settings page for [step], going straight to iOSify's own switch where Android allows. */
    fun settingsIntent(context: Context, step: Step): Intent = when (step) {
        Step.NOTIFICATIONS -> {
            val component = ComponentName(context, IOSNotificationListener::class.java)
            if (Build.VERSION.SDK_INT >= 30) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
            } else {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
        }
        Step.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        Step.GESTURES -> gestureSettingsIntents().first()
        Step.HOME -> Intent(Settings.ACTION_HOME_SETTINGS)
    }

    fun appInfoIntent(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    /** Applies the wallpaper and switches iPhone mode on; the steps the user must do come after. */
    suspend fun convert(activity: Activity, presetIndex: Int) {
        Prefs.setWallpaperIndex(presetIndex)
        WallpaperMaker.backup(activity)
        WallpaperMaker.apply(activity, WallpaperMaker.presets[presetIndex])
        setLauncherEnabled(activity, true)
        Prefs.setIphoneMode(true)
        // Notification access stays granted after going back to Android, so reconnect without asking.
        if (NotificationStore.isAccessGranted(activity)) {
            runCatching {
                NotificationListenerService.requestRebind(ComponentName(activity, IOSNotificationListener::class.java))
            }
        }
    }

    /** Back to Android: removes the overlays, hands the home screen back and restores the wallpaper. */
    suspend fun revert(activity: Activity) {
        Prefs.setIphoneMode(false)
        IOSAccessibilityService.instance?.turnOff()
        IOSNotificationListener.instance?.let { runCatching { it.requestUnbind() } }
        setLauncherEnabled(activity, false)
        WallpaperMaker.restore(activity)
    }

    fun goHome(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
