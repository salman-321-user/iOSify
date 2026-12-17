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
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.draw.blur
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
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.ui.ios.AlertButton
import com.msalman.iosify.ui.ios.IOSAlert
import com.msalman.iosify.ui.ios.IOSStatusBar
import com.msalman.iosify.ui.ios.rememberStatusBarHeight
import kotlinx.coroutines.flow.SharedFlow
import kotlin.math.min

private const val COLS = 4
private val TopRowHeight = 40.dp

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

@Composable
fun LauncherRoot(homeEvents: SharedFlow<Unit>, setWindowBlur: (Int) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val apps by AppRepository.apps.collectAsState()
    val homeKeys by Prefs.homeKeys.collectAsState()
    val dockKeys by Prefs.dockKeys.collectAsState()
    val recentKeys by Prefs.recentKeys.collectAsState()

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
    val dockApps = remember(byKey, dockKeys) { dockKeys.mapNotNull { byKey[it] } }
    val homeApps = remember(byKey, homeKeys, dockKeys) { homeKeys.filter { it !in dockKeys }.mapNotNull { byKey[it] } }
    val pages = remember(homeApps, rows) { homeApps.chunked(COLS * rows).ifEmpty { listOf(emptyList()) } }
    val pageCount by rememberUpdatedState(pages.size + 1) // last page is the App Library
    val pagerState = rememberPagerState { pageCount }

    var editMode by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<MenuTarget?>(null) }
    var spotlight by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf<LibCategory?>(null) }
    var removeTarget by remember { mutableStateOf<AppEntry?>(null) }

    val launch: (AppEntry, Rect) -> Unit = { app, b ->
        val rect = if (b.width > 0f) android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()) else null
        AppRepository.launch(context, app, view, rect)
        spotlight = false
        folder = null
    }

    // Pressing Home on the home screen closes whatever is open, then goes back to the first page.
    LaunchedEffect(Unit) {
        homeEvents.collect {
            when {
                removeTarget != null -> removeTarget = null
                menu != null -> menu = null
                spotlight -> spotlight = false
                folder != null -> folder = null
                editMode -> editMode = false
                else -> pagerState.animateScrollToPage(0)
            }
        }
    }
    BackHandler(enabled = removeTarget != null || menu != null || spotlight || folder != null || editMode) {
        when {
            removeTarget != null -> removeTarget = null
            menu != null -> menu = null
            spotlight -> spotlight = false
            folder != null -> folder = null
            else -> editMode = false
        }
    }

    val overlayOpen = menu != null || spotlight || folder != null
    val dim by animateFloatAsState(if (overlayOpen) 1f else 0f, tween(260), label = "dim")
    LaunchedEffect(overlayOpen) { setWindowBlur(if (overlayOpen) 80 else 0) }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f - 0.05f * dim
                    scaleX = s
                    scaleY = s
                }
                .then(if (Build.VERSION.SDK_INT >= 31 && dim > 0f) Modifier.blur((28 * dim).dp) else Modifier)
        ) {
            IOSStatusBar(Color.White, Modifier.height(statusH))
            Box(Modifier.fillMaxWidth().height(TopRowHeight).padding(horizontal = 16.dp)) {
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
                modifier = Modifier.weight(1f).fillMaxWidth().onSizeChanged { gridHeightPx = it.height },
                beyondViewportPageCount = 1,
            ) { page ->
                if (page < pages.size) {
                    HomePage(
                        apps = pages[page],
                        rows = rows,
                        iconSize = iconSize,
                        editMode = editMode,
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
            Dock(dockApps, iconSize, editMode, launch, { app, b -> menu = MenuTarget(app, b, false) }, { removeTarget = it })
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }

        if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f * dim)))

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
            val onHome = key in homeKeys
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
                title = "Remove “${app.label}”?",
                message = "Removing from Home Screen will keep the app in your App Library.",
                buttons = listOf(
                    AlertButton("Delete App", destructive = true) { AppRepository.uninstall(context, app) },
                    AlertButton("Remove from Home Screen") { Prefs.removeFromHome(app.key) },
                    AlertButton("Cancel", bold = true),
                ),
                onDismiss = { removeTarget = null },
            )
        }
    }
}

@Composable
private fun HomePage(
    apps: List<AppEntry>,
    rows: Int,
    iconSize: Dp,
    editMode: Boolean,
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
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (editing) exit() },
                    onLongPress = { if (!editing) enter() },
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
        Column {
            for (r in 0 until rows) {
                Row(Modifier.height(cellH)) {
                    for (c in 0 until COLS) {
                        Box(Modifier.width(cellW).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            apps.getOrNull(r * COLS + c)?.let { app ->
                                AppIcon(
                                    app, iconSize,
                                    editMode = editMode,
                                    onClick = { onLaunch(app, it) },
                                    onLongPress = { onLongPress(app, it) },
                                    onRemove = { onRemove(app) },
                                )
                            }
                        }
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
    onLaunch: (AppEntry, Rect) -> Unit,
    onLongPress: (AppEntry, Rect) -> Unit,
    onRemove: (AppEntry) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .height(iconSize + 30.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(Color.White.copy(alpha = 0.24f)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            apps.forEach { app ->
                AppIcon(
                    app, iconSize,
                    showLabel = false,
                    editMode = editMode,
                    onClick = { onLaunch(app, it) },
                    onLongPress = { onLongPress(app, it) },
                    onRemove = { onRemove(app) },
                )
            }
        }
    }
}
