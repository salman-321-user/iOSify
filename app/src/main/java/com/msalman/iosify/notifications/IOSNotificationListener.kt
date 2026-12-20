package com.msalman.iosify.notifications

import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.app.NotificationManager
import com.msalman.iosify.data.AppRepository
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.overlay.IOSAccessibilityService

/** Receives the phone's notifications once the user grants Notification access. */
class IOSNotificationListener : NotificationListenerService() {

    companion object {
        @Volatile
        var instance: IOSNotificationListener? = null
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private val refreshRunnable = Runnable { refresh() }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        Prefs.init(this)
        com.msalman.iosify.mode.PhoneMode.onSwitchedOn(this, com.msalman.iosify.mode.PhoneMode.Step.NOTIFICATIONS)
        AppRepository.start(this)
        NotificationStore.connected.value = true
        refresh()
    }

    override fun onListenerDisconnected() {
        instance = null
        NotificationStore.connected.value = false
        NotificationStore.items.value = emptyList()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        scheduleRefresh()
        if (sbn == null || !Prefs.iphoneMode.value) return
        val ranking = Ranking()
        val importance = if (runCatching { currentRanking?.getRanking(sbn.key, ranking) }.getOrNull() == true) {
            ranking.importance
        } else {
            NotificationManager.IMPORTANCE_DEFAULT
        }
        val dndOff = currentInterruptionFilter == INTERRUPTION_FILTER_ALL
        val banner = NotificationStore.bannerFor(this, sbn, importance, dndOff) ?: return
        IOSAccessibilityService.instance?.showBanner(banner)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.let { NotificationStore.forget(it.key) }
        scheduleRefresh()
    }

    /** Notifications often arrive in bursts (a group and its summary), so rebuild once per burst. */
    private fun scheduleRefresh() {
        main.removeCallbacks(refreshRunnable)
        main.postDelayed(refreshRunnable, 120)
    }

    private fun refresh() {
        val all = runCatching { activeNotifications }.getOrNull() ?: return
        NotificationStore.items.value = NotificationStore.build(this, all)
    }
}
