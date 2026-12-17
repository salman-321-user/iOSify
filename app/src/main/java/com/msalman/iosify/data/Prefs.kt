package com.msalman.iosify.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow

enum class BarStyle { DARK, LIGHT }

/**
 * App settings and the home screen layout. The launcher and the accessibility service run in the
 * same process, so both read these flows directly and see every change at once.
 */
object Prefs {
    private const val K_STATUS = "status_bar"
    private const val K_STYLE = "bar_style"
    private const val K_CC = "control_center"
    private const val K_NC = "notification_center"
    private const val K_HOME = "home"
    private const val K_DOCK = "dock"
    private const val K_RECENT = "recent"
    private const val K_KNOWN = "known"
    private const val K_READY = "layout_ready"

    private var sp: SharedPreferences? = null

    val statusBarEnabled = MutableStateFlow(true)
    val barStyle = MutableStateFlow(BarStyle.DARK)
    val controlCenterEnabled = MutableStateFlow(true)
    val notificationCenterEnabled = MutableStateFlow(true)

    /** Apps on the home screen pages, in order. Apps not listed here live only in the App Library. */
    val homeKeys = MutableStateFlow<List<String>>(emptyList())
    val dockKeys = MutableStateFlow<List<String>>(emptyList())
    val recentKeys = MutableStateFlow<List<String>>(emptyList())

    private var knownKeys: Set<String> = emptySet()
    private var layoutReady = false

    @Synchronized
    fun init(context: Context) {
        if (sp != null) return
        val p = context.applicationContext.getSharedPreferences("iosify", Context.MODE_PRIVATE)
        sp = p
        statusBarEnabled.value = p.getBoolean(K_STATUS, true)
        barStyle.value = runCatching { BarStyle.valueOf(p.getString(K_STYLE, null) ?: "DARK") }
            .getOrDefault(BarStyle.DARK)
        controlCenterEnabled.value = p.getBoolean(K_CC, true)
        notificationCenterEnabled.value = p.getBoolean(K_NC, true)
        homeKeys.value = p.getString(K_HOME, null).splitKeys()
        dockKeys.value = p.getString(K_DOCK, null).splitKeys()
        recentKeys.value = p.getString(K_RECENT, null).splitKeys()
        knownKeys = p.getString(K_KNOWN, null).splitKeys().toSet()
        layoutReady = p.getBoolean(K_READY, false)
    }

    private fun String?.splitKeys(): List<String> = this?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()

    private fun putList(key: String, list: Collection<String>) = sp?.edit { putString(key, list.joinToString("\n")) }

    fun setStatusBarEnabled(value: Boolean) {
        statusBarEnabled.value = value
        sp?.edit { putBoolean(K_STATUS, value) }
    }

    fun setBarStyle(value: BarStyle) {
        barStyle.value = value
        sp?.edit { putString(K_STYLE, value.name) }
    }

    fun setControlCenterEnabled(value: Boolean) {
        controlCenterEnabled.value = value
        sp?.edit { putBoolean(K_CC, value) }
    }

    fun setNotificationCenterEnabled(value: Boolean) {
        notificationCenterEnabled.value = value
        sp?.edit { putBoolean(K_NC, value) }
    }

    private fun setHome(list: List<String>) {
        homeKeys.value = list
        putList(K_HOME, list)
    }

    private fun setDock(list: List<String>) {
        dockKeys.value = list
        putList(K_DOCK, list)
    }

    fun recordLaunch(key: String) {
        val list = (listOf(key) + recentKeys.value.filter { it != key }).take(12)
        recentKeys.value = list
        putList(K_RECENT, list)
    }

    fun addToDock(key: String) {
        if (key in dockKeys.value || dockKeys.value.size >= 4) return
        setDock(dockKeys.value + key)
        setHome(homeKeys.value - key)
    }

    fun removeFromDock(key: String) {
        setDock(dockKeys.value - key)
        if (key !in homeKeys.value) setHome(homeKeys.value + key)
    }

    fun removeFromHome(key: String) {
        setHome(homeKeys.value - key)
        setDock(dockKeys.value - key)
    }

    /** Saves the order after the user drags icons around the home screen and dock. */
    fun setLayout(home: List<String>, dock: List<String>) {
        val newDock = dock.distinct().take(4)
        setDock(newDock)
        setHome(home.distinct().filter { it !in newDock })
    }

    fun addToHome(key: String) {
        if (key !in homeKeys.value && key !in dockKeys.value) setHome(homeKeys.value + key)
    }

    /**
     * Keeps the layout in step with the installed apps. On first run every app goes on the home
     * screen with [defaultDock] in the dock; after that, newly installed apps are added to the end
     * of the home screen and uninstalled ones are dropped, as on iOS.
     */
    @Synchronized
    fun syncWithApps(all: List<String>, defaultDock: List<String>) {
        if (all.isEmpty()) return
        val allSet = all.toSet()
        if (!layoutReady) {
            val dock = defaultDock.filter { it in allSet }.distinct().take(4)
            setDock(dock)
            setHome(all.filter { it !in dock })
            knownKeys = allSet
            layoutReady = true
            putList(K_KNOWN, allSet)
            sp?.edit { putBoolean(K_READY, true) }
            return
        }
        val newKeys = all.filter { it !in knownKeys && it !in homeKeys.value && it !in dockKeys.value }
        val home = homeKeys.value.filter { it in allSet } + newKeys
        val dock = dockKeys.value.filter { it in allSet }
        if (home != homeKeys.value) setHome(home)
        if (dock != dockKeys.value) setDock(dock)
        if (knownKeys != allSet) {
            knownKeys = allSet
            putList(K_KNOWN, allSet)
        }
    }
}
