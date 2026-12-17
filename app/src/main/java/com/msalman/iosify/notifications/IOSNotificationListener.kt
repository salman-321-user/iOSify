package com.msalman.iosify.notifications

import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.msalman.iosify.data.AppRepository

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

    override fun onNotificationPosted(sbn: StatusBarNotification?) = scheduleRefresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = scheduleRefresh()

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
