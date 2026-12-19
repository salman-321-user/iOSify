package com.msalman.iosify.notifications

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.ui.ios.rememberStatusBarHeight
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private val BannerShape = RoundedCornerShape(24.dp)
private const val SHOW_MILLIS = 5000L

/**
 * iOS notification banner. Slides down from the top, then away again after a few seconds.
 * Tap opens it, swiping up dismisses it, swiping down opens Notification Center. A newer
 * notification replaces the one on screen.
 */
@Composable
fun NotificationBanner(
    itemFlow: StateFlow<NotifItem?>,
    onOpen: (NotifItem) -> Unit,
    onExpand: () -> Unit,
    onGone: (NotifItem) -> Unit,
) {
    val item by itemFlow.collectAsState()
    val current = item ?: return
    val scope = rememberCoroutineScope()
    val statusH = rememberStatusBarHeight()
    // 0 = on screen, -1 = fully above the top edge.
    val offset = remember { Animatable(-1f) }
    var heightPx by remember { mutableIntStateOf(1) }
    val gone by rememberUpdatedState(onGone)

    fun hide(target: NotifItem) {
        scope.launch {
            offset.animateTo(-1.1f, tween(220))
            gone(target)
        }
    }

    // Restarts for every new notification: slide in (or swap content if already shown), wait, slide out.
    LaunchedEffect(current.key, current.time) {
        offset.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 380f))
        delay(SHOW_MILLIS)
        offset.animateTo(-1.1f, tween(220))
        gone(current)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = statusH + 4.dp, bottom = 16.dp)
            .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
            .graphicsLayer { translationY = offset.value * (heightPx + statusH.toPx() + 8.dp.toPx()) }
            .pointerInput(current.key) {
                var dy = 0f
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onDragEnd = {
                        when {
                            dy < -24.dp.toPx() -> hide(current)
                            dy > 40.dp.toPx() -> {
                                scope.launch { offset.snapTo(-1.1f) }
                                gone(current)
                                onExpand()
                            }
                            else -> scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.7f)) }
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    dy += amount
                    // Follows the finger upward; pulling down only stretches a little.
                    val next = (offset.value + amount / heightPx).coerceIn(-1.1f, 0.08f)
                    scope.launch { offset.snapTo(next) }
                }
            }
            .shadow(14.dp, BannerShape, ambientColor = Color.Black.copy(alpha = 0.3f))
            .clip(BannerShape)
            .background(CardColor)
            .clickable(remember { MutableInteractionSource() }, indication = null) {
                onOpen(current)
                hide(current)
            }
            .padding(horizontal = 13.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NotificationAvatar(current)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        current.title.ifEmpty { current.appLabel }, color = Color.Black, fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text("now", color = SecondaryText, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
                }
                if (current.text.isNotEmpty()) {
                    Text(
                        current.text, color = Color.Black.copy(alpha = 0.86f), fontSize = 15.sp, lineHeight = 19.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
