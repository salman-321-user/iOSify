package com.msalman.iosify.launcher

import android.content.pm.ApplicationInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.data.AppEntry
import com.msalman.iosify.ui.ios.IOSSearchField
import com.msalman.iosify.ui.ios.LocalIOSLook
import com.msalman.iosify.ui.ios.pointerSwallow

data class LibCategory(val name: String, val apps: List<AppEntry>)

private val CategoryOrder = listOf(
    "Social", "Entertainment", "Games", "Creativity", "Productivity & Finance",
    "Information & Reading", "Travel", "Utilities", "Other",
)

internal fun categoryName(app: AppEntry): String = when (app.category) {
    ApplicationInfo.CATEGORY_GAME -> "Games"
    ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> "Entertainment"
    ApplicationInfo.CATEGORY_IMAGE -> "Creativity"
    ApplicationInfo.CATEGORY_SOCIAL -> "Social"
    ApplicationInfo.CATEGORY_NEWS -> "Information & Reading"
    ApplicationInfo.CATEGORY_MAPS -> "Travel"
    ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity & Finance"
    ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Utilities"
    else -> if (app.isSystem) "Utilities" else "Other"
}

/** App Library folders: Suggestions, Recently Added, then one per app category. */
fun buildCategories(apps: List<AppEntry>, recentKeys: List<String>): List<LibCategory> {
    if (apps.isEmpty()) return emptyList()
    val byKey = apps.associateBy { it.key }
    val result = mutableListOf<LibCategory>()
    val suggestions = recentKeys.mapNotNull { byKey[it] }.take(8)
    if (suggestions.isNotEmpty()) result += LibCategory("Suggestions", suggestions)
    result += LibCategory("Recently Added", apps.sortedByDescending { it.installTime }.take(8))
    val grouped = apps.groupBy(::categoryName)
    CategoryOrder.forEach { name -> grouped[name]?.let { result += LibCategory(name, it) } }
    return result
}

@Composable
fun AppLibraryPage(
    apps: List<AppEntry>,
    recentKeys: List<String>,
    onLaunch: (AppEntry, Rect) -> Unit,
    onLongPress: (AppEntry, Rect) -> Unit,
    onOpenFolder: (LibCategory) -> Unit,
) {
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val categories = remember(apps, recentKeys) { buildCategories(apps, recentKeys) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        if (searching) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            BackHandler { searching = false; query = "" }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IOSSearchField(query, { query = it }, "App Library", focus, Modifier.weight(1f))
                Text(
                    "Cancel", color = Color.White, fontSize = 17.sp,
                    modifier = Modifier.padding(start = 12.dp).clickable { searching = false; query = "" },
                )
            }
            val q = query.trim()
            val list = remember(q, apps) { if (q.isEmpty()) apps else apps.filter { it.label.contains(q, ignoreCase = true) } }
            LazyColumn(Modifier.padding(top = 8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(list, key = { it.key }) { app ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onLaunch(app, Rect.Zero) }.padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(app.icon, contentDescription = null, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(app.label, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(50))
                    .background(LocalIOSLook.current.glass)
                    .border(0.8.dp, LocalIOSLook.current.glassBorder, RoundedCornerShape(50))
                    .clickable { searching = true },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("App Library", color = Color.White.copy(alpha = 0.75f), fontSize = 17.sp)
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(categories, key = { it.name }) { cat ->
                    CategoryTile(cat, onLaunch, onLongPress, onOpen = { onOpenFolder(cat) })
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    cat: LibCategory,
    onLaunch: (AppEntry, Rect) -> Unit,
    onLongPress: (AppEntry, Rect) -> Unit,
    onOpen: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(26.dp))
                .background(LocalIOSLook.current.glass)
                .border(0.8.dp, LocalIOSLook.current.glassBorder, RoundedCornerShape(26.dp))
                .padding(12.dp)
        ) {
            val gap = 10.dp
            val cell = (maxWidth - gap) / 2
            val overflow = cat.apps.size > 4
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (r in 0..1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (c in 0..1) {
                            val idx = r * 2 + c
                            Box(Modifier.size(cell)) {
                                if (idx == 3 && overflow) {
                                    MiniCluster(cat.apps.drop(3).take(4), cell, onOpen)
                                } else {
                                    cat.apps.getOrNull(idx)?.let { app ->
                                        AppIcon(
                                            app, cell, showLabel = false,
                                            onClick = { onLaunch(app, it) },
                                            onLongPress = { onLongPress(app, it) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Text(
            cat.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

/** The small 2x2 of icons in a library folder's corner; tapping it opens the whole folder. */
@Composable
private fun MiniCluster(apps: List<AppEntry>, size: Dp, onOpen: () -> Unit) {
    val gap = 4.dp
    val small = (size - gap) / 2
    Column(
        Modifier.size(size).clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpen),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (r in 0..1) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (c in 0..1) {
                    val app = apps.getOrNull(r * 2 + c)
                    if (app != null) Image(app.icon, null, Modifier.size(small)) else Spacer(Modifier.size(small))
                }
            }
        }
    }
}

/** A library folder opened full screen. */
@Composable
fun FolderOverlay(
    cat: LibCategory,
    iconSize: Dp,
    onDismiss: () -> Unit,
    onLaunch: (AppEntry, Rect) -> Unit,
    onLongPress: (AppEntry, Rect) -> Unit,
) {
    val appear = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 500f)) }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    scaleX = appear.value
                    scaleY = appear.value
                    alpha = ((appear.value - 0.85f) / 0.15f).coerceIn(0f, 1f)
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                cat.name, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 18.dp),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .clip(RoundedCornerShape(36.dp))
                    .background(LocalIOSLook.current.glass)
                    .pointerSwallow()
                    .padding(vertical = 20.dp, horizontal = 8.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(cat.apps, key = { it.key }) { app ->
                        Box(contentAlignment = Alignment.Center) {
                            AppIcon(
                                app, iconSize * 0.92f,
                                onClick = { onLaunch(app, it) },
                                onLongPress = { onLongPress(app, it) },
                            )
                        }
                    }
                }
            }
        }
    }
}
