package com.msalman.iosify.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.notifications.CardColor
import com.msalman.iosify.notifications.CardText
import com.msalman.iosify.notifications.NotifItem
import com.msalman.iosify.notifications.NotificationAvatar
import com.msalman.iosify.notifications.NotificationStore
import com.msalman.iosify.notifications.SecondaryText
import com.msalman.iosify.ui.ios.IOSStatusBar
import com.msalman.iosify.ui.ios.LocalIOSLook
import com.msalman.iosify.ui.ios.bouncyClick
import com.msalman.iosify.ui.ios.rememberClockText
import com.msalman.iosify.ui.ios.rememberStatusBarHeight
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * iOS lock screen drawn over Android's own. Swipe up anywhere outside the notification list
 * (or on the bar at the bottom) to open the phone.
 *
 * [locked] is true while Android's secure lock is still on: the padlock is closed and
 * notifications show only the app name, like iPhone's "Show Previews: When Unlocked".
 */
@Composable
fun LockScreen(
    wallpaper: StateFlow<ImageBitmap?>,
    locked: StateFlow<Boolean>,
    actions: ControlActions,
    onUnlock: () -> Unit,
    onCamera: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val image by wallpaper.collectAsState()
    val isLocked by locked.collectAsState()
    val items by NotificationStore.items.collectAsState()
    val drag = remember { Animatable(0f) }
    var opening by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val callback = actions.registerTorch { torch = it }
        onDispose { actions.unregisterTorch(callback) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val height = constraints.maxHeight.toFloat()

        fun open() {
            if (opening) return
            opening = true
            scope.launch {
                drag.animateTo(-height, tween(260))
                onUnlock()
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = drag.value
                    alpha = (1f + drag.value / height * 1.3f).coerceIn(0f, 1f)
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (drag.value < -height * 0.18f) open()
                            else scope.launch { drag.animateTo(0f, spring(dampingRatio = 0.75f)) }
                        },
                    ) { change, dy ->
                        change.consume()
                        scope.launch { drag.snapTo((drag.value + dy).coerceAtMost(0f)) }
                    }
                }
        ) {
            if (image != null) {
                Image(image!!, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A1446), Color(0xFF7A2E8E)))))
            }

            val dim = LocalIOSLook.current.wallpaperDim
            if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))

            Column(Modifier.fillMaxSize()) {
                IOSStatusBar(Color.White, Modifier.height(rememberStatusBarHeight()))
                Spacer(Modifier.height(14.dp))
                Icon(
                    if (isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen, contentDescription = null,
                    tint = Color.White, modifier = Modifier.align(Alignment.CenterHorizontally).size(22.dp),
                )
                Spacer(Modifier.height(6.dp))
                LockClock(Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(26.dp))

                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items.take(25), key = { it.key }) { item ->
                        LockNotification(item, showPreview = !isLocked, onClick = ::open)
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(start = 46.dp, end = 46.dp, top = 12.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (actions.hasTorch) {
                        RoundButton(Icons.Filled.FlashlightOn, active = torch) { actions.setTorch(!torch) }
                    }
                    Spacer(Modifier.weight(1f))
                    RoundButton(Icons.Filled.PhotoCamera, active = false, onClick = onCamera)
                }
                Text(
                    "Swipe up to open", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp, bottom = 10.dp)
                        .width(134.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                )
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

@Composable
private fun LockClock(modifier: Modifier) {
    val time by rememberClockText()
    val date = remember(time) { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date()) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(date, color = Color.White.copy(alpha = 0.9f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(
            time, color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-2).sp, lineHeight = 100.sp,
        )
    }
}

@Composable
private fun LockNotification(item: NotifItem, showPreview: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(CardColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NotificationAvatar(item)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (showPreview) item.title.ifEmpty { item.appLabel } else item.appLabel,
                color = CardText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (showPreview) item.text.ifEmpty { item.appLabel } else "Notification",
                color = if (showPreview) Color.Black.copy(alpha = 0.86f) else SecondaryText,
                fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .bouncyClick(onClick = onClick)
            .clip(CircleShape)
            .background(if (active) Color.White else Color.Black.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (active) Color.Black else Color.White, modifier = Modifier.size(24.dp))
    }
}
