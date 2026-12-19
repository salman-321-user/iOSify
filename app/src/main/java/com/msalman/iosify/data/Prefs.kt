package com.msalman.iosify.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow

enum class Appearance { LIGHT, DARK, AUTO }

/** A home screen folder. It sits in the home list under [key]; [apps] are app keys, in order. */
data class Folder(val id: String, val name: String, val apps: List<String>) {
    val key: String get() = FOLDER_PREFIX + id

    companion object {
        const val FOLDER_PREFIX = "folder:"
        fun isFolderKey(key: String) = key.startsWith(FOLDER_PREFIX)
        fun idOf(key: String) = key.removePrefix(FOLDER_PREFIX)
    }
}

/**
 * App settings and the home screen layout. The launcher and the accessibility service run in the
 * same process, so both read these flows directly and see every change at once.
 */
object Prefs {
    private const val K_MODE = "iphone_mode"
    private const val K_WALLPAPER = "wallpaper"
    private const val K_WIDGETS = "widgets"
    private const val K_APPEARANCE = "appearance"
    private const val K_HOME = "home"
    private const val K_DOCK = "dock"
    private const val K_FOLDERS = "folders"
    private const val K_RECENT = "recent"
    private const val K_KNOWN = "known"
    private const val K_READY = "layout_ready"

    private var sp: SharedPreferences? = null

    /** The one switch: true while the phone is converted to the iPhone look. */
    val iphoneMode = MutableStateFlow(false)
    val wallpaperIndex = MutableStateFlow(0)
    val appearance = MutableStateFlow(Appearance.LIGHT)

    /** Widgets at the top of the first home screen page (at most two), by WidgetKind name. */
    val widgets = MutableStateFlow(listOf("CALENDAR", "CLOCK"))

    /**
     * Apps and folders on the home screen pages, in order (folders as [Folder.key]). Apps not
     * listed here or inside a folder live only in the App Library.
     */
    val homeKeys = MutableStateFlow<List<String>>(emptyList())
    val dockKeys = MutableStateFlow<List<String>>(emptyList())
    val folders = MutableStateFlow<Map<String, Folder>>(emptyMap())
    val recentKeys = MutableStateFlow<List<String>>(emptyList())

    private var knownKeys: Set<String> = emptySet()
    private var layoutReady = false

    @Synchronized
    fun init(context: Context) {
        if (sp != null) return
        val p = context.applicationContext.getSharedPreferences("iosify", Context.MODE_PRIVATE)
        sp = p
        iphoneMode.value = p.getBoolean(K_MODE, false)
        wallpaperIndex.value = p.getInt(K_WALLPAPER, 0)
        appearance.value = runCatching { Appearance.valueOf(p.getString(K_APPEARANCE, null) ?: "LIGHT") }
            .getOrDefault(Appearance.LIGHT)
        p.getString(K_WIDGETS, null)?.let { widgets.value = it.splitKeys() }
        homeKeys.value = p.getString(K_HOME, null).splitKeys()
        dockKeys.value = p.getString(K_DOCK, null).splitKeys()
        folders.value = p.getString(K_FOLDERS, null).splitKeys().mapNotNull(::parseFolder).associateBy { it.id }
        recentKeys.value = p.getString(K_RECENT, null).splitKeys()
        knownKeys = p.getString(K_KNOWN, null).splitKeys().toSet()
        layoutReady = p.getBoolean(K_READY, false)
    }

    private fun String?.splitKeys(): List<String> = this?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()

    private fun putList(key: String, list: Collection<String>) = sp?.edit { putString(key, list.joinToString("\n")) }

    // One folder per line: id <tab> name <tab> app1|app2|...
    private fun parseFolder(line: String): Folder? {
        val parts = line.split('\t')
        if (parts.size < 3) return null
        return Folder(parts[0], parts[1], parts[2].split('|').filter { it.isNotEmpty() })
    }

    private fun setFolders(map: Map<String, Folder>) {
        folders.value = map
        putList(K_FOLDERS, map.values.map { "${it.id}\t${it.name}\t${it.apps.joinToString("|")}" })
    }

    fun setIphoneMode(value: Boolean) {
        iphoneMode.value = value
        sp?.edit { putBoolean(K_MODE, value) }
    }

    fun setAppearance(value: Appearance) {
        appearance.value = value
        sp?.edit { putString(K_APPEARANCE, value.name) }
    }

    fun setWidgets(value: List<String>) {
        val list = value.distinct().take(2)
        widgets.value = list
        putList(K_WIDGETS, list)
    }

    fun setWallpaperIndex(value: Int) {
        wallpaperIndex.value = value
        sp?.edit { putInt(K_WALLPAPER, value) }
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

    private fun inAnyFolder(key: String) = folders.value.values.any { key in it.apps }

    /** True if the app is on the home screen, in the dock or inside a home screen folder. */
    fun isOnHome(key: String) = key in homeKeys.value || key in dockKeys.value || inAnyFolder(key)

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
        setDock(dockKeys.value - key)
        setHome(homeKeys.value - key)
        if (inAnyFolder(key)) {
            normalizeFolders(folders.value.mapValues { (_, f) -> f.copy(apps = f.apps - key) })
        }
    }

    /** Saves the order after the user drags icons around the home screen and dock. */
    fun setLayout(home: List<String>, dock: List<String>) {
        val newDock = dock.distinct().filter { !Folder.isFolderKey(it) }.take(4)
        setDock(newDock)
        setHome(home.distinct().filter { it !in newDock })
    }

    fun addToHome(key: String) {
        if (!isOnHome(key)) setHome(homeKeys.value + key)
    }

    /**
     * Dropping [dragged] onto [target]: adds it to the folder [target] is, or makes a new folder of
     * both where [target] was. [home] and [dock] are the layout at the moment of the drop.
     */
    fun mergeIntoFolder(home: List<String>, dock: List<String>, target: String, dragged: String, suggestedName: String) {
        if (Folder.isFolderKey(dragged) || target == dragged) return setLayout(home, dock)
        val newHome = (home - dragged).toMutableList()
        val newDock = dock - dragged
        val map = folders.value.toMutableMap()
        if (Folder.isFolderKey(target)) {
            val folder = map[Folder.idOf(target)] ?: return setLayout(home, dock)
            map[folder.id] = folder.copy(apps = folder.apps + dragged)
        } else {
            val index = newHome.indexOf(target)
            if (index < 0) return setLayout(home, dock)
            val folder = Folder(System.currentTimeMillis().toString(36), suggestedName, listOf(target, dragged))
            map[folder.id] = folder
            newHome[index] = folder.key
        }
        setFolders(map)
        setLayout(newHome, newDock)
    }

    fun renameFolder(id: String, name: String) {
        val folder = folders.value[id] ?: return
        val clean = name.replace('\t', ' ').replace('\n', ' ').trim().ifEmpty { "Folder" }
        if (clean != folder.name) setFolders(folders.value + (id to folder.copy(name = clean)))
    }

    /** Takes an app out of a folder and puts it on the home screen right after the folder. */
    fun removeFromFolder(id: String, appKey: String) {
        val folder = folders.value[id] ?: return
        val home = homeKeys.value.toMutableList()
        val at = home.indexOf(folder.key)
        home.add(if (at >= 0) at + 1 else home.size, appKey)
        setHome(home)
        normalizeFolders(folders.value + (id to folder.copy(apps = folder.apps - appKey)))
    }

    /** As on iOS, a folder down to one app turns back into that app, and an empty one disappears. */
    private fun normalizeFolders(map: Map<String, Folder>) {
        val home = homeKeys.value.toMutableList()
        val kept = mutableMapOf<String, Folder>()
        map.values.forEach { f ->
            val index = home.indexOf(f.key)
            when {
                f.apps.size >= 2 -> kept[f.id] = f
                f.apps.size == 1 && index >= 0 -> home[index] = f.apps.first()
                index >= 0 -> home.removeAt(index)
            }
        }
        setFolders(kept)
        setHome(home.filter { !Folder.isFolderKey(it) || kept.containsKey(Folder.idOf(it)) })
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
        val newKeys = all.filter { it !in knownKeys && !isOnHome(it) }
        val home = homeKeys.value.filter { Folder.isFolderKey(it) || it in allSet } + newKeys
        val dock = dockKeys.value.filter { it in allSet }
        if (home != homeKeys.value) setHome(home)
        if (dock != dockKeys.value) setDock(dock)
        val pruned = folders.value.mapValues { (_, f) -> f.copy(apps = f.apps.filter { it in allSet }) }
        if (pruned != folders.value) normalizeFolders(pruned)
        if (knownKeys != allSet) {
            knownKeys = allSet
            putList(K_KNOWN, allSet)
        }
    }
}
