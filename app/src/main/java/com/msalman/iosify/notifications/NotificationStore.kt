package com.msalman.iosify.notifications

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.msalman.iosify.data.AppRepository
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap

data class NotifItem(
    val key: String,
    val pkg: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val time: Long,
    val contentIntent: PendingIntent?,
    val clearable: Boolean,
    val autoCancel: Boolean,
    val appIcon: ImageBitmap?,
    /** The sender's photo on chat notifications, shown with a small app badge like iOS. */
    val largeIcon: ImageBitmap?,
)

/** The notifications Notification Center shows, kept up to date by [IOSNotificationListener]. */
object NotificationStore {
    val items = MutableStateFlow<List<NotifItem>>(emptyList())
    val connected = MutableStateFlow(false)

    private val largeIconCache = ConcurrentHashMap<String, Pair<Long, ImageBitmap?>>()
    private val labelCache = ConcurrentHashMap<String, String>()

    /** Asks Android directly; the androidx helper gave stale answers on Xiaomi phones. */
    fun isAccessGranted(context: Context): Boolean {
        if (connected.value) return true
        val component = android.content.ComponentName(context, IOSNotificationListener::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            val nm = context.getSystemService(android.app.NotificationManager::class.java)
            if (nm != null && runCatching { nm.isNotificationListenerAccessGranted(component) }.getOrDefault(false)) return true
        }
        val enabled = android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        return enabled.split(':').any { android.content.ComponentName.unflattenFromString(it) == component }
    }

    private fun Int.has(flag: Int) = this and flag != 0

    /**
     * Turns the system's notifications into cards. Like iOS, it leaves out ongoing ones (music
     * players, downloads, running services) and group summaries whose messages are shown anyway.
     */
    fun build(context: Context, all: Array<StatusBarNotification>): List<NotifItem> {
        val visible = all.filter { s ->
            !s.isOngoing &&
                s.packageName != context.packageName &&
                !s.notification.flags.has(Notification.FLAG_FOREGROUND_SERVICE)
        }
        val groupsWithChildren = visible
            .filter { !it.notification.flags.has(Notification.FLAG_GROUP_SUMMARY) }
            .map { it.groupKey }
            .toSet()
        val items = visible
            .filter { !(it.notification.flags.has(Notification.FLAG_GROUP_SUMMARY) && it.groupKey in groupsWithChildren) }
            .mapNotNull { toItem(context, it) }
            .sortedByDescending { it.time }
        val liveKeys = items.map { it.key }.toSet()
        largeIconCache.keys.retainAll(liveKeys)
        return items
    }

    private fun toItem(context: Context, s: StatusBarNotification): NotifItem? {
        val n = s.notification
        val extras = n.extras
        val title = (extras.getCharSequence(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))?.toString().orEmpty().trim()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
        if (title.isEmpty() && text.isEmpty()) return null
        return NotifItem(
            key = s.key,
            pkg = s.packageName,
            appLabel = appLabel(context, s.packageName),
            title = title,
            text = text,
            time = s.postTime,
            contentIntent = n.contentIntent,
            clearable = s.isClearable,
            autoCancel = n.flags.has(Notification.FLAG_AUTO_CANCEL),
            appIcon = AppRepository.iconForPackage(context, s.packageName),
            largeIcon = largeIcon(context, s),
        )
    }

    private fun appLabel(context: Context, pkg: String): String = labelCache.getOrPut(pkg) {
        runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() })
    }

    private fun largeIcon(context: Context, s: StatusBarNotification): ImageBitmap? {
        largeIconCache[s.key]?.let { (time, icon) -> if (time == s.postTime) return icon }
        val icon = runCatching {
            val drawable = s.notification.getLargeIcon()?.loadDrawable(context) ?: return@runCatching null
            val size = (40 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(Canvas(bmp))
            bmp.asImageBitmap()
        }.getOrNull()
        largeIconCache[s.key] = s.postTime to icon
        return icon
    }

    /** What each notification last alerted with, so edits and "alert once" updates don't pop up again. */
    private val alerted = ConcurrentHashMap<String, String>()

    /**
     * Returns the banner to show for a newly posted notification, or null when iOS wouldn't show one:
     * silent or ongoing notifications, group summaries, repeats of what was already shown, or while
     * Do Not Disturb is on.
     */
    fun bannerFor(context: Context, s: StatusBarNotification, importance: Int, dndOff: Boolean): NotifItem? {
        val n = s.notification
        if (s.isOngoing || s.packageName == context.packageName) return null
        if (n.flags.has(Notification.FLAG_FOREGROUND_SERVICE) || n.flags.has(Notification.FLAG_GROUP_SUMMARY)) return null
        if (importance in 0 until NotificationManager.IMPORTANCE_DEFAULT) return null
        val item = toItem(context, s) ?: return null
        val content = item.title + "\n" + item.text
        val previous = alerted.put(s.key, content)
        if (previous != null && (previous == content || n.flags.has(Notification.FLAG_ONLY_ALERT_ONCE))) return null
        return if (dndOff) item else null
    }

    fun forget(key: String) {
        alerted.remove(key)
    }

    /** Opens what the notification points to, the way tapping it in the system shade would. */
    fun open(context: Context, item: NotifItem) {
        val pi = item.contentIntent
        val sent = pi != null && runCatching {
            val options = if (Build.VERSION.SDK_INT >= 34) {
                // From Android 14 the sender has to allow the app to start from the background.
                @Suppress("DEPRECATION")
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
            } else null
            pi.send(context, 0, null, null, null, null, options)
        }.isSuccess
        if (!sent) {
            context.packageManager.getLaunchIntentForPackage(item.pkg)?.let {
                runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
        if (item.autoCancel) dismiss(item)
    }

    fun dismiss(item: NotifItem) {
        if (!item.clearable) return
        items.value = items.value.filter { it.key != item.key }
        IOSNotificationListener.instance?.let { runCatching { it.cancelNotification(item.key) } }
    }

    fun dismissAll(list: List<NotifItem>) = list.forEach(::dismiss)
}
