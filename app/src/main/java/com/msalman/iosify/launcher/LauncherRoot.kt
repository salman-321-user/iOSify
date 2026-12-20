package com.msalman.iosify.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Telephony
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.data.AppEntry
import com.msalman.iosify.data.AppRepository
import com.msalman.iosify.data.Folder
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.ui.ios.LocalIOSLook
import com.msalman.iosify.notifications.NotificationStore
import com.msalman.iosify.ui.ios.AlertButton
import com.msalman.iosify.ui.ios.IOSAlert
import com.msalman.iosify.ui.ios.IOSStatusBar
import com.msalman.iosify.ui.ios.rememberStatusBarHeight
import kotlinx.coroutines.flow.SharedFlow
import kotlin.math.min
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val COLS = 4
private val TopRowHeight = 40.dp
private val GridPadding = 14.dp
private val EdgeZone = 30.dp

/** An icon being dragged. [pending] drags started by a long press in normal mode and waiting for the finger to move. */
private class DragInfo(val item: HomeItem, start: Offset, val grab: Offset, pending: Boolean) {
    var pending by mutableStateOf(pending)
    var pointer by mutableStateOf(start)
    val startPointer = start
}

/** Where a dragged icon would land: a home screen position across all pages, or a dock position. */
private data class Slot(val dock: Boolean, val index: Int)

/** Picks Phone, Messages, Browser and Camera for the dock on first run. */
private fun defaultDockKeys(context: Context, apps: List<AppEntry>): List<String> {
    val pm = context.packageManager
    fun resolve(intent: Intent): String? = runCatching {
        pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()?.takeIf { it != "android" }

    val packages = listOf(
        resolve(Intent(Intent.ACTION_DIAL)),
        runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
            ?: resolve(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)),
        resolve(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))),
        resolve(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
    )
    return packages.mapNotNull { pkg -> apps.firstOrNull { it.component.packageName == pkg }?.key }.distinct()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LauncherRoot(homeEvents: SharedFlow<Unit>, setWindowBlur: (Int) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val apps by AppRepository.apps.collectAsState()
    val homeKeys by Prefs.homeKeys.collectAsState()
    val dockKeys by Prefs.dockKeys.collectAsState()
    val recentKeys by Prefs.recentKeys.collectAsState()
    val folders by Prefs.folders.collectAsState()

    LaunchedEffect(apps) {
        if (apps.isNotEmpty()) Prefs.syncWithApps(apps.map { it.key }, defaultDockKeys(context, apps))
    }

    val config = LocalConfiguration.current
    val statusH = rememberStatusBarHeight()
    val iconSize = remember(config.screenWidthDp) { min(62f, (config.screenWidthDp - 28) / 4f * 0.68f).dp }
    var gridHeightPx by remember { mutableIntStateOf(0) }
    val rows = remember(gridHeightPx, iconSize) {
        if (gridHeightPx == 0) 6
        else (with(density) { gridHeightPx.toDp() } / (iconSize + 34.dp)).toInt().coerceIn(3, 6)
    }

    val byKey = remember(apps) { apps.associateBy { it.key } }
    // Turns stored keys into what's drawn: apps, and folders with their (still installed) apps.
    val toItems: (List<String>) -> List<HomeItem> = { keys ->
        keys.mapNotNull { k ->
            if (Folder.isFolderKey(k)) {
                folders[Folder.idOf(k)]?.let { f -> FolderItem(f, f.apps.mapNotNull { byKey[it] }).takeIf { it.apps.isNotEmpty() } }
            } else {
                byKey[k]?.let(::AppItem)
            }
        }
    }
    val savedDock = remember(byKey, dockKeys) { dockKeys.mapNotNull { byKey[it] } }
    val savedHome = remember(byKey, homeKeys, dockKeys, folders) { toItems(homeKeys.filter { it !in dockKeys }) }

    // While an icon is dragged the screen shows a working copy of the layout, saved on drop.
    var drag by remember { mutableStateOf<DragInfo?>(null) }
    var workingHome by remember { mutableStateOf<List<String>>(emptyList()) }
    var workingDock by remember { mutableStateOf<List<String>>(emptyList()) }
    val dragging = drag != null
    val homeApps = remember(dragging, workingHome, savedHome, byKey, folders) {
        if (dragging) toItems(workingHome) else savedHome
    }
    val dockApps = remember(dragging, workingDock, savedDock, byKey) {
        if (dragging) workingDock.mapNotNull { byKey[it] } else savedDock
    }
    val draggingKey = drag?.takeIf { !it.pending }?.item?.key

    val perPage = COLS * rows
    // Widgets take the top two rows of the first page.
    val widgetNames by Prefs.widgets.collectAsState()
    val widgetKinds = remember(widgetNames) { widgetNames.mapNotNull { n -> WidgetKind.entries.firstOrNull { it.name == n } } }
    val widgetRows = if (widgetKinds.isNotEmpty()) 2 else 0
    val firstPageCap = perPage - widgetRows * COLS
    val pages = remember(homeApps, rows, dragging, firstPageCap) {
        val chunks = listOf(homeApps.take(firstPageCap)) + homeApps.drop(firstPageCap).chunked(perPage)
        val lastCap = if (chunks.size == 1) firstPageCap else perPage
        // Dragging onto a full last page offers a fresh page after it, as on iOS.
        if (drag != null && chunks.last().size >= lastCap) chunks + listOf(emptyList()) else chunks
    }
    val notifications by NotificationStore.items.collectAsState()
    val badges = remember(notifications) { notifications.groupingBy { it.pkg }.eachCount() }
    var gallery by remember { mutableStateOf(false) }
    val pageCount by rememberUpdatedState(pages.size + 1) // last page is the App Library
    val pagerState = rememberPagerState { pageCount }

    var editMode by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<MenuTarget?>(null) }
    var spotlight by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf<LibCategory?>(null) }
    var openFolder by remember { mutableStateOf<String?>(null) }
    var folderRemove by remember { mutableStateOf<Pair<String, AppEntry>?>(null) }
    var removeTarget by remember { mutableStateOf<AppEntry?>(null) }

    var gridBounds by remember { mutableStateOf(Rect.Zero) }
    var dockBounds by remember { mutableStateOf(Rect.Zero) }
    var rootWidth by remember { mutableIntStateOf(0) }
    var edge by remember { mutableIntStateOf(0) }
    var lastSlot by remember { mutableStateOf<Slot?>(null) }
    // Hovering: an icon waits a moment before moving to a new cell, so there's time to hold it over
    // another icon's centre to make a folder (mergeTarget), as on iOS.
    var pendingSlot by remember { mutableStateOf<Slot?>(null) }
    var mergeTarget by remember { mutableStateOf<String?>(null) }
    val haptics = LocalHapticFeedback.current

    val startDrag: (HomeItem, Offset, Offset) -> Unit = { item, pointer, topLeft ->
        if (drag == null) {
            workingHome = savedHome.map { it.key }
            workingDock = savedDock.map { it.key }
            lastSlot = null
            pendingSlot = null
            mergeTarget = null
            drag = DragInfo(item, pointer, pointer - topLeft, pending = !editMode)
        }
    }

    fun moveTo(key: String, slot: Slot) {
        val home = workingHome - key
        val dock = workingDock - key
        if (slot.dock) {
            if (dock.size >= 4) return
            workingDock = dock.toMutableList().apply { add(slot.index.coerceIn(0, size), key) }
            workingHome = home
        } else {
            workingHome = home.toMutableList().apply { add(slot.index.coerceIn(0, size), key) }
            workingDock = dock
        }
    }

    // Works out which slot is under the dragged icon and moves it there.
    val evaluate by rememberUpdatedState {
        val d = drag
        if (d != null && !d.pending) {
            val iconPx = with(density) { iconSize.toPx() }
            val center = d.pointer - d.grab + Offset(iconPx / 2, iconPx / 2)
            val edgePx = with(density) { EdgeZone.toPx() }
            edge = when {
                dockBounds != Rect.Zero && center.y >= dockBounds.top -> 0
                d.pointer.x < edgePx -> -1
                rootWidth > 0 && d.pointer.x > rootWidth - edgePx -> 1
                else -> 0
            }
            val key = d.item.key
            val isFolder = Folder.isFolderKey(key)
            var merge: String? = null
            val slot = when {
                dockBounds.contains(center) -> {
                    // Folders stay on the home screen pages.
                    val n = workingDock.size + if (key in workingDock) 0 else 1
                    if (n > 4 || isFolder) null
                    else Slot(true, ((center.x - dockBounds.left) / (dockBounds.width / n)).toInt().coerceIn(0, n - 1))
                }
                gridBounds.contains(center) && pagerState.currentPage < pages.size -> {
                    val cellW = gridBounds.width / COLS
                    val cellH = gridBounds.height / rows
                    val col = ((center.x - gridBounds.left) / cellW).toInt().coerceIn(0, COLS - 1)
                    val row = ((center.y - gridBounds.top) / cellH).toInt().coerceIn(0, rows - 1)
                    val page = pagerState.currentPage
                    val topRows = if (page == 0) widgetRows else 0
                    if (row < topRows) null
                    else {
                        val index = (if (page == 0) 0 else firstPageCap + (page - 1) * perPage) + (row - topRows) * COLS + col
                        // The icon sits a little above the cell centre, with its label below.
                        val iconCentre = Offset(
                            gridBounds.left + (col + 0.5f) * cellW,
                            gridBounds.top + (row + 0.5f) * cellH - with(density) { 9.dp.toPx() },
                        )
                        val occupant = workingHome.getOrNull(index)
                        if (!isFolder && occupant != null && occupant != key && (center - iconCentre).getDistance() < iconPx * 0.36f) {
                            merge = occupant
                        }
                        Slot(false, index)
                    }
                }
                else -> null
            }
            mergeTarget = merge
            when {
                merge != null -> pendingSlot = null
                slot == null || slot == lastSlot -> pendingSlot = null
                slot.dock -> {
                    lastSlot = slot
                    pendingSlot = null
                    moveTo(key, slot)
                }
                else -> if (pendingSlot != slot) pendingSlot = slot
            }
        }
    }

    fun endDrag() {
        val d = drag ?: return
        val target = mergeTarget
        if (!d.pending) {
            if (target != null) {
                // Dropped on another icon: add to that folder, or make a new one named after the app's kind.
                val targetApp = byKey[target]
                val name = targetApp?.let(::categoryName)?.takeIf { it != "Other" } ?: "Folder"
                Prefs.mergeIntoFolder(workingHome, workingDock, target, d.item.key, name)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            } else {
                Prefs.setLayout(workingHome, workingDock)
            }
        }
        drag = null
        edge = 0
        lastSlot = null
        pendingSlot = null
        mergeTarget = null
    }

    // Moves the icon once it has rested over a new cell for a moment.
    LaunchedEffect(pendingSlot) {
        val slot = pendingSlot ?: return@LaunchedEffect
        delay(220)
        val d = drag
        if (d != null && !d.pending && pendingSlot == slot) {
            lastSlot = slot
            pendingSlot = null
            moveTo(d.item.key, slot)
        }
    }

    // Holding the icon at a screen edge turns the page.
    val homePageCount by rememberUpdatedState(pages.size)
    LaunchedEffect(edge) {
        if (edge == 0) return@LaunchedEffect
        while (true) {
            delay(650)
            val target = (pagerState.currentPage + edge).coerceIn(0, homePageCount - 1)
            if (target == pagerState.currentPage) break
            pagerState.animateScrollToPage(target)
            lastSlot = null
            evaluate()
        }
    }

    val launch: (AppEntry, Rect) -> Unit = { app, b ->
        val rect = if (b.width > 0f) android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()) else null
        AppRepository.launch(context, app, view, rect)
        spotlight = false
        folder = null
        openFolder = null
    }

    // Pressing Home on the home screen closes whatever is open, then goes back to the first page.
    LaunchedEffect(Unit) {
        homeEvents.collect {
            when {
                removeTarget != null -> removeTarget = null
                folderRemove != null -> folderRemove = null
                gallery -> gallery = false
                menu != null -> menu = null
                spotlight -> spotlight = false
                openFolder != null -> openFolder = null
                folder != null -> folder = null
                editMode -> editMode = false
                else -> pagerState.animateScrollToPage(0)
            }
        }
    }
    BackHandler(
        enabled = removeTarget != null || folderRemove != null || gallery || menu != null || spotlight ||
            openFolder != null || folder != null || editMode,
    ) {
        when {
            removeTarget != null -> removeTarget = null
            folderRemove != null -> folderRemove = null
            gallery -> gallery = false
            menu != null -> menu = null
            spotlight -> spotlight = false
            openFolder != null -> openFolder = null
            folder != null -> folder = null
            else -> editMode = false
        }
    }

    val overlayOpen = menu != null || spotlight || folder != null || openFolder != null
    val look = LocalIOSLook.current
    // Dark mode icons are redrawn on a dark background.
    LaunchedEffect(look.dark) { AppRepository.setDarkIcons(look.dark) }
    val dim by animateFloatAsState(if (overlayOpen) 1f else 0f, tween(260), label = "dim")
    LaunchedEffect(overlayOpen) { setWindowBlur(if (overlayOpen) 50 else 0) }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { rootWidth = it.width }
            // Follows the finger once an icon drag has started. The Initial pass sees the events
            // before the pager and icons do, so consuming them here stops the pager from scrolling.
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val d = drag ?: continue
                        val change = event.changes.firstOrNull() ?: continue
                        if (!change.pressed) {
                            endDrag()
                            continue
                        }
                        if (d.pending) {
                            // Long-pressed in normal mode: moving the finger turns the menu into a drag.
                            if ((change.position - d.startPointer).getDistance() < slop) continue
                            menu = null
                            editMode = true
                            d.pending = false
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        change.consume()
                        d.pointer = change.position
                        evaluate()
                    }
                }
            }
    ) {
        if (look.wallpaperDim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = look.wallpaperDim)))
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f - 0.05f * dim
                    scaleX = s
                    scaleY = s
                    // iOS blurs the home screen behind folders, menus and search. Many phones
                    // (Xiaomi among them) don't support window blur, so fade it out instead.
                    alpha = 1f - 0.85f * dim
                }
        ) {
            IOSStatusBar(Color.White, Modifier.height(statusH))
            Box(Modifier.fillMaxWidth().height(TopRowHeight).padding(horizontal = 16.dp)) {
                if (editMode && widgetKinds.size < 2) {
                    Text(
                        "+", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.3f))
                            .clickable { gallery = true }
                            .padding(horizontal = 14.dp),
                    )
                }
                if (editMode) {
                    Text(
                        "Done", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.3f))
                            .clickable { editMode = false }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { gridHeightPx = it.height }
                    .onGloballyPositioned {
                        val b = it.boundsInWindow()
                        val pad = with(density) { GridPadding.toPx() }
                        gridBounds = Rect(b.left + pad, b.top, b.right - pad, b.bottom)
                    },
                beyondViewportPageCount = 1,
            ) { page ->
                if (page < pages.size) {
                    HomePage(
                        items = pages[page],
                        mergeTarget = mergeTarget,
                        onOpenFolder = { openFolder = it.folder.id },
                        rows = rows,
                        widgets = if (page == 0) widgetKinds else emptyList(),
                        widgetRows = if (page == 0) widgetRows else 0,
                        onRemoveWidget = { kind -> Prefs.setWidgets(widgetNames - kind.name) },
                        badges = badges,
                        iconSize = iconSize,
                        editMode = editMode,
                        draggingKey = draggingKey,
                        onDragStart = startDrag,
                        onLaunch = launch,
                        onLongPress = { app, b -> menu = MenuTarget(app, b, fromLibrary = false) },
                        onRemove = { removeTarget = it },
                        onEnterEdit = { editMode = true },
                        onExitEdit = { editMode = false },
                        onPullDown = { if (!editMode) spotlight = true },
                    )
                } else {
                    AppLibraryPage(
                        apps = apps,
                        recentKeys = recentKeys,
                        onLaunch = launch,
                        onLongPress = { app, b -> menu = MenuTarget(app, b, fromLibrary = true) },
                        onOpenFolder = { folder = it },
                    )
                }
            }
            PageIndicator(
                pagerState = pagerState,
                count = pages.size + 1,
                showDots = editMode || pagerState.isScrollInProgress || pagerState.currentPage >= pages.size,
                onSearch = { spotlight = true },
            )
            Dock(
                apps = dockApps,
                iconSize = iconSize,
                editMode = editMode,
                draggingKey = draggingKey,
                onLaunch = launch,
                onLongPress = { app, b -> menu = MenuTarget(app, b, false) },
                onRemove = { removeTarget = it },
                onDragStart = startDrag,
                onBounds = { dockBounds = it },
                badges = badges,
            )
            // Room for the bottom bar even when the buttons are hidden, so the dock never sits under it.
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBarsIgnoringVisibility))
        }

        if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f * dim)))

        if (gallery) {
            WidgetGallery(
                available = WidgetKind.entries.filter { it !in widgetKinds },
                onAdd = { kind ->
                    Prefs.setWidgets(widgetNames + kind.name)
                    gallery = false
                },
                onDismiss = { gallery = false },
            )
        }

        openFolder?.let { id ->
            (savedHome.firstOrNull { it is FolderItem && it.folder.id == id } as? FolderItem)?.let { item ->
                HomeFolderOverlay(
                    item, iconSize, badges,
                    onDismiss = { openFolder = null },
                    onRename = { Prefs.renameFolder(id, it) },
                    onLaunch = launch,
                    onLongPressApp = { app -> folderRemove = id to app },
                )
            }
        }

        folderRemove?.let { (id, app) ->
            IOSAlert(
                title = "Remove \u201C${app.label}\u201D from this folder?",
                message = "It will go back on your Home Screen next to the folder.",
                buttons = listOf(
                    AlertButton("Remove from Folder") { Prefs.removeFromFolder(id, app.key) },
                    AlertButton("Cancel", bold = true),
                ),
                onDismiss = { folderRemove = null },
            )
        }

        folder?.let { cat ->
            FolderOverlay(
                cat, iconSize,
                onDismiss = { folder = null },
                onLaunch = launch,
                onLongPress = { app, b -> menu = MenuTarget(app, b, fromLibrary = true) },
            )
        }

        AnimatedVisibility(
            visible = spotlight,
            enter = fadeIn(tween(200)) + slideInVertically(tween(250)) { -it / 10 },
            exit = fadeOut(tween(150)),
        ) {
            Spotlight(apps, recentKeys, iconSize, statusH, onDismiss = { spotlight = false }, onLaunch = launch)
        }

        menu?.let { target ->
            val key = target.app.key
            val onHome = Prefs.isOnHome(key)
            val inDock = key in dockKeys
            val items = buildList {
                if (!target.fromLibrary) add(MenuItem("Edit Home Screen", Icons.Filled.Apps) { editMode = true })
                if (target.fromLibrary && !onHome && !inDock) {
                    add(MenuItem("Add to Home Screen", Icons.Filled.AddBox) { Prefs.addToHome(key) })
                }
                if (!target.fromLibrary) {
                    if (inDock) add(MenuItem("Remove from Dock", Icons.Filled.Dock) { Prefs.removeFromDock(key) })
                    else if (dockKeys.size < 4) add(MenuItem("Add to Dock", Icons.Filled.Dock) { Prefs.addToDock(key) })
                }
                add(MenuItem("App Info", Icons.Outlined.Info) { AppRepository.openAppInfo(target.app) })
                if (target.fromLibrary) {
                    add(MenuItem("Delete App", Icons.Outlined.Delete, destructive = true) { AppRepository.uninstall(context, target.app) })
                } else {
                    add(MenuItem("Remove App", Icons.Outlined.RemoveCircleOutline, destructive = true) { removeTarget = target.app })
                }
            }
            AppContextMenu(target, items, onDismiss = { menu = null })
        }

        removeTarget?.let { app ->
            IOSAlert(
                title = "Remove \u201C${app.label}\u201D?",
                message = "Removing from Home Screen will keep the app in your App Library.",
                buttons = listOf(
                    AlertButton("Delete App", destructive = true) { AppRepository.uninstall(context, app) },
                    AlertButton("Remove from Home Screen") { Prefs.removeFromHome(app.key) },
                    AlertButton("Cancel", bold = true),
                ),
                onDismiss = { removeTarget = null },
            )
        }

        // The dragged icon floats above everything, slightly enlarged, under the finger.
        drag?.takeIf { !it.pending }?.let { d ->
            val topLeft = d.pointer - d.grab
            Box(
                Modifier
                    .offset { IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = 1.12f
                        scaleY = 1.12f
                        alpha = 0.95f
                    }
            ) {
                when (val item = d.item) {
                    is AppItem -> Image(item.app.icon, contentDescription = null, modifier = Modifier.fillMaxSize())
                    is FolderItem -> FolderArt(item.apps, iconSize)
                }
            }
        }
    }
}

@Composable
private fun HomePage(
    items: List<HomeItem>,
    mergeTarget: String?,
    onOpenFolder: (FolderItem) -> Unit,
    rows: Int,
    widgets: List<WidgetKind>,
    widgetRows: Int,
    onRemoveWidget: (WidgetKind) -> Unit,
    badges: Map<String, Int>,
    iconSize: Dp,
    editMode: Boolean,
    draggingKey: String?,
    onDragStart: (HomeItem, Offset, Offset) -> Unit,
    onLaunch: (AppEntry, Rect) -> Unit,
    onLongPress: (AppEntry, Rect) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onEnterEdit: () -> Unit,
    onExitEdit: () -> Unit,
    onPullDown: () -> Unit,
) {
    val pull by rememberUpdatedState(onPullDown)
    val enter by rememberUpdatedState(onEnterEdit)
    val exit by rememberUpdatedState(onExitEdit)
    val editing by rememberUpdatedState(editMode)
    val appCount by rememberUpdatedState(items.size)
    val rowCount by rememberUpdatedState(rows)
    val topRows by rememberUpdatedState(widgetRows)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = GridPadding)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (editing) exit() },
                    onLongPress = { pos ->
                        // Long-pressing an icon opens its menu instead; only empty space enters edit mode.
                        val col = (pos.x / (size.width / COLS)).toInt().coerceIn(0, COLS - 1)
                        val row = (pos.y / (size.height / rowCount)).toInt().coerceIn(0, rowCount - 1)
                        if (!editing && (row < topRows || (row - topRows) * COLS + col >= appCount)) enter()
                    },
                )
            }
            .pointerInput(Unit) {
                val threshold = 60.dp.toPx()
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total > threshold) pull() },
                ) { change, dy ->
                    change.consume()
                    total += dy
                }
            }
    ) {
        val cellW = maxWidth / COLS
        val cellH = maxHeight / rows
        if (widgetRows > 0) {
            // Small widgets are 2x2 cells; each sits centred in its half of the top band.
            val widgetSize = minOf(cellW * 2 - 20.dp, cellH * 2 - 24.dp)
            Row(Modifier.fillMaxWidth().height(cellH * widgetRows)) {
                widgets.forEach { kind ->
                    Box(Modifier.width(cellW * 2).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        HomeWidget(kind, widgetSize, editMode, onRemove = { onRemoveWidget(kind) })
                    }
                }
            }
        }
        // Icons are placed by position rather than in rows, and keyed by app, so when the order
        // changes during a drag each icon keeps its identity and slides to its new cell.
        items.forEachIndexed { i, item ->
            key(item.key) {
                val target = with(LocalDensity.current) {
                    IntOffset((cellW * (i % COLS)).roundToPx(), (cellH * (i / COLS + widgetRows)).roundToPx())
                }
                val position by animateIntOffsetAsState(
                    target, spring(dampingRatio = 0.8f, stiffness = 450f), label = "slot",
                )
                Box(Modifier.offset { position }.size(cellW, cellH), contentAlignment = Alignment.Center) {
                    if (item.key != draggingKey) when (item) {
                        is AppItem -> {
                            val app = item.app
                            AppIcon(
                                app, iconSize,
                                editMode = editMode,
                                onClick = { onLaunch(app, it) },
                                onLongPress = { onLongPress(app, it) },
                                onRemove = { onRemove(app) },
                                onDragStart = { pointer, topLeft -> onDragStart(item, pointer, topLeft) },
                                badge = badges[app.component.packageName] ?: 0,
                                highlight = item.key == mergeTarget,
                            )
                        }
                        is FolderItem -> FolderIcon(
                            item, iconSize,
                            editMode = editMode,
                            onOpen = { onOpenFolder(item) },
                            onLongPress = { enter() },
                            onDragStart = { pointer, topLeft -> onDragStart(item, pointer, topLeft) },
                            badge = item.apps.sumOf { badges[it.component.packageName] ?: 0 },
                            highlight = item.key == mergeTarget,
                        )
                    }
                }
            }
        }
    }
}

/** iOS 16+ shows a Search pill here and swaps it for page dots while you swipe. */
@Composable
private fun PageIndicator(pagerState: PagerState, count: Int, showDots: Boolean, onSearch: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
        Crossfade(showDots, label = "indicator") { dots ->
            if (dots) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(count) { i ->
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (i == pagerState.currentPage) 1f else 0.4f))
                        )
                    }
                }
            } else {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.22f))
                        .clickable(onClick = onSearch)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Search", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun Dock(
    apps: List<AppEntry>,
    iconSize: Dp,
    editMode: Boolean,
    draggingKey: String?,
    onLaunch: (AppEntry, Rect) -> Unit,
    onLongPress: (AppEntry, Rect) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onDragStart: (HomeItem, Offset, Offset) -> Unit,
    onBounds: (Rect) -> Unit,
    badges: Map<String, Int>,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .height(iconSize + 30.dp)
            .onGloballyPositioned { onBounds(it.boundsInWindow()) }
            .clip(RoundedCornerShape(34.dp))
            .background(LocalIOSLook.current.glass)
            .border(0.8.dp, LocalIOSLook.current.glassBorder, RoundedCornerShape(34.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            apps.forEach { app ->
                key(app.key) {
                    if (app.key == draggingKey) {
                        // Keep the gap open where the icon will land.
                        Spacer(Modifier.size(iconSize))
                    } else {
                        AppIcon(
                            app, iconSize,
                            showLabel = false,
                            editMode = editMode,
                            onClick = { onLaunch(app, it) },
                            onLongPress = { onLongPress(app, it) },
                            onRemove = { onRemove(app) },
                            onDragStart = { pointer, topLeft -> onDragStart(AppItem(app), pointer, topLeft) },
                            badge = badges[app.component.packageName] ?: 0,
                        )
                    }
                }
            }
        }
    }
}
