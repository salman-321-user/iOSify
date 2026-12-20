package com.msalman.iosify.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.data.AppEntry
import com.msalman.iosify.data.Folder
import com.msalman.iosify.ui.ios.IOSColors
import com.msalman.iosify.ui.ios.IOSFont
import com.msalman.iosify.ui.ios.LocalIOSLook
import com.msalman.iosify.ui.ios.SquircleShape
import com.msalman.iosify.ui.ios.pointerSwallow

/** Something on a home screen page: an app, or a folder of apps. */
sealed interface HomeItem {
    val key: String
}

data class AppItem(val app: AppEntry) : HomeItem {
    override val key: String get() = app.key
}

data class FolderItem(val folder: Folder, val apps: List<AppEntry>) : HomeItem {
    override val key: String get() = folder.key
}

/** iOS folder icon: a glass tile showing the first nine apps as tiny icons. */
@Composable
fun FolderIcon(
    item: FolderItem,
    iconSize: Dp,
    editMode: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: ((Offset, Offset) -> Unit)?,
    badge: Int,
    highlight: Boolean = false,
    showLabel: Boolean = true,
) {
    IconTile(
        item.key, item.folder.name, iconSize,
        showLabel = showLabel,
        editMode = editMode,
        onClick = { onOpen() },
        onLongPress = { onLongPress() },
        onDragStart = onDragStart,
        badge = badge,
        highlight = highlight,
    ) {
        FolderArt(item.apps, iconSize)
    }
}

@Composable
fun FolderArt(apps: List<AppEntry>, size: Dp) {
    val look = LocalIOSLook.current
    val pad = size * 0.12f
    val gap = size * 0.05f
    val mini = (size - pad * 2 - gap * 2) / 3
    Column(
        Modifier
            .size(size)
            .clip(SquircleShape)
            .background(if (look.dark) Color(0x995A5A60) else Color.White.copy(alpha = 0.4f))
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (r in 0..2) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (c in 0..2) {
                    val app = apps.getOrNull(r * 3 + c)
                    if (app != null) Image(app.icon, null, Modifier.size(mini)) else Spacer(Modifier.size(mini))
                }
            }
        }
    }
}

/**
 * An open home screen folder: its name (tap to rename) above a glass panel of its apps.
 * Long-pressing an app offers to take it out of the folder.
 */
@Composable
fun HomeFolderOverlay(
    item: FolderItem,
    iconSize: Dp,
    badges: Map<String, Int>,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onLaunch: (AppEntry, Rect) -> Unit,
    onLongPressApp: (AppEntry) -> Unit,
) {
    val look = LocalIOSLook.current
    val focus = LocalFocusManager.current
    var name by remember(item.folder.id) { mutableStateOf(item.folder.name) }
    val rename by rememberUpdatedState(onRename)
    val latestName by rememberUpdatedState(name)
    // Save the name when the folder closes, like iOS.
    DisposableEffect(item.folder.id) { onDispose { rename(latestName) } }
    val appear = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 500f)) }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures {
                focus.clearFocus()
                onDismiss()
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 30.dp)
                .graphicsLayer {
                    scaleX = appear.value
                    scaleY = appear.value
                    alpha = ((appear.value - 0.85f) / 0.15f).coerceIn(0f, 1f)
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicTextField(
                value = name,
                onValueChange = { name = it.take(30) },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, fontFamily = IOSFont),
                cursorBrush = SolidColor(IOSColors.Blue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .clip(RoundedCornerShape(38.dp))
                    .background(look.glass)
                    .border(0.8.dp, look.glassBorder, RoundedCornerShape(38.dp))
                    .pointerSwallow()
                    .padding(vertical = 22.dp, horizontal = 10.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(item.apps, key = { it.key }) { app ->
                        Box(contentAlignment = Alignment.Center) {
                            AppIcon(
                                app, iconSize,
                                onClick = { onLaunch(app, it) },
                                onLongPress = { onLongPressApp(app) },
                                badge = badges[app.component.packageName] ?: 0,
                            )
                        }
                    }
                }
            }
        }
    }
}
