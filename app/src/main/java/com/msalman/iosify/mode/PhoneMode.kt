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
 * Everything else happens automatically, including iPhone swipe gestures on phones that keep the
 * navigation buttons.
 */
object PhoneMode {
    enum class Step(val title: String, val detail: String) {
        ACCESSIBILITY("Status Bar & Control Center", "Tap iOSify, then turn it on (or off and on again)"),
        NOTIFICATIONS("Notifications", "Turn on iOSify in Notification access"),
        HOME("Home Screen", "Choose iOSify Home as your home app"),
    }

    fun isDone(context: Context, step: Step): Boolean = when (step) {
        Step.NOTIFICATIONS -> NotificationStore.isAccessGranted(context)
        // Switched on is not enough: Android stops it if the app is killed (e.g. swiped away on Xiaomi).
        Step.ACCESSIBILITY -> IOSAccessibilityService.isEnabled(context) && IOSAccessibilityService.instance != null
        Step.HOME -> isDefaultHome(context)
    }

    /**
     * The step whose settings page is open right now. When its switch turns on, the service it
     * starts brings iOSify straight back, so the user never has to find the way back themselves.
     */
    @Volatile var awaiting: Step? = null

    /** Called by a service as soon as Android starts it: returns to iOSify if the user was turning it on. */
    fun onSwitchedOn(context: Context, step: Step) {
        if (awaiting != step) return
        awaiting = null
        runCatching {
            context.startActivity(
                Intent(context, com.msalman.iosify.MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }

    /** The first step still to do. [skipped] holds optional steps the user chose to skip. */
    fun nextStep(context: Context, skipped: Set<Step> = emptySet()): Step? =
        Step.entries.firstOrNull { it !in skipped && !isDone(context, it) }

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
        Step.ACCESSIBILITY -> {
            // Many phones scroll to and highlight iOSify in the list when given its name.
            val key = ComponentName(context, IOSAccessibilityService::class.java).flattenToString()
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", key)
                .putExtra(":settings:show_fragment_args", android.os.Bundle().apply { putString(":settings:fragment_args_key", key) })
        }
        Step.HOME -> Intent(Settings.ACTION_HOME_SETTINGS)
    }

    /**
     * Android's one-tap "Allow" dialog for running in the background, or null when iOSify already
     * may. Without it, battery savers (especially on Xiaomi) stop the status bar and home bar.
     */
    @android.annotation.SuppressLint("BatteryLife")
    fun keepRunningIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < 23) return null
        val pm = context.getSystemService(android.os.PowerManager::class.java) ?: return null
        if (pm.isIgnoringBatteryOptimizations(context.packageName)) return null
        return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    }

    fun appInfoIntent(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    /**
     * Switches iPhone mode on; the steps the user must do come after. The chosen wallpaper is drawn
     * by iOSify's own home and lock screens, so the phone's real wallpaper is never changed.
     */
    suspend fun convert(activity: Activity, presetIndex: Int) {
        Prefs.setWallpaperIndex(presetIndex)
        setLauncherEnabled(activity, true)
        Prefs.setIphoneMode(true)
        // Notification access stays granted after going back to Android, so reconnect without asking.
        if (NotificationStore.isAccessGranted(activity)) {
            runCatching {
                NotificationListenerService.requestRebind(ComponentName(activity, IOSNotificationListener::class.java))
            }
        }
    }

    /**
     * Back to Android: removes the overlays and hands the home screen back. Older versions of iOSify
     * replaced the phone's wallpaper; if one of them saved a copy, it is put back.
     */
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
