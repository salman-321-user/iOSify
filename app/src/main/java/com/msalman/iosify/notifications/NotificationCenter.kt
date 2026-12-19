package com.msalman.iosify.notifications

import android.content.Intent
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.ui.ios.IOSColors
import com.msalman.iosify.ui.ios.LocalIOSLook
import com.msalman.iosify.ui.ios.SquircleShape
import com.msalman.iosify.ui.ios.pointerSwallow
import com.msalman.iosify.ui.ios.rememberClockText
import com.msalman.iosify.ui.ios.rememberStatusBarHeight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sign

internal val CardColor: Color @Composable get() = LocalIOSLook.current.card
internal val CardText: Color @Composable get() = LocalIOSLook.current.onCard
private val CardShape = RoundedCornerShape(22.dp)
internal val SecondaryText: Color @Composable get() = LocalIOSLook.current.onCardSecondary

private fun relativeTime(time: Long, now: Long): String {
    val diff = now - time
    return when {
        diff < DateUtils.MINUTE_IN_MILLIS -> "now"
        diff < DateUtils.HOUR_IN_MILLIS -> "${diff / DateUtils.MINUTE_IN_MILLIS}m ago"
        diff < DateUtils.DAY_IN_MILLIS -> "${diff / DateUtils.HOUR_IN_MILLIS}h ago"
        diff < 2 * DateUtils.DAY_IN_MILLIS -> "Yesterday"
        else -> SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(time))
    }
}

/**
 * iOS Notification Center: slides down over the current app with the time and date, and lists
 * notifications grouped by app. Swipe a card sideways to clear it; swipe up to close.
 */
@Composable
fun NotificationCenter(blurred: Boolean, onClosed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items by NotificationStore.items.collectAsState()
    val granted = remember { NotificationStore.isAccessGranted(context) }
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) { progress.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 320f)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, tween(240))
            onClosed()
        }
    }

    // groupBy keeps the order of first appearance, so the app with the newest notification comes first.
    val groups = remember(items) { items.groupBy { it.pkg }.values.toList() }
    val p = progress.value
    val closeOnSwipeUp = Modifier.pointerInput(Unit) {
        var dy = 0f
        detectVerticalDragGestures(
            onDragStart = { dy = 0f },
            onDragEnd = { if (dy < -60.dp.toPx()) close() },
        ) { _, amount -> dy += amount }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = constraints.maxHeight.toFloat()
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = (if (blurred) 0.35f else 0.82f) * p.coerceIn(0f, 1f)))
        )
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = -(1f - p) * height }
        ) {
            Column(
                Modifier.fillMaxWidth().then(closeOnSwipeUp).pointerInput(Unit) { detectTapGestures { close() } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(rememberStatusBarHeight() + 28.dp))
                LockClock()
                Spacer(Modifier.height(28.dp))
            }

            when {
                !granted -> AccessCard(onAllow = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    close()
                })

                items.isEmpty() -> Box(
                    Modifier.weight(1f).fillMaxWidth().then(closeOnSwipeUp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("No Older Notifications", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
                }

                else -> {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 22.dp, end = 16.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Notification Center", color = Color.White, fontSize = 20.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                        )
                        Pill("Clear") { NotificationStore.dismissAll(items) }
                    }
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        groups.forEach { group ->
                            val pkg = group.first().pkg
                            if (group.size > 1 && pkg !in expanded) {
                                item(key = "stack:$pkg") {
                                    StackedGroup(
                                        group, now,
                                        onExpand = { expanded = expanded + pkg },
                                        onDismiss = { NotificationStore.dismissAll(group) },
                                    )
                                }
                            } else {
                                if (group.size > 1) {
                                    item(key = "header:$pkg") {
                                        GroupHeader(
                                            group.first().appLabel,
                                            onShowLess = { expanded = expanded - pkg },
                                            onClear = { NotificationStore.dismissAll(group) },
                                        )
                                    }
                                }
                                items(group, key = { it.key }) { item ->
                                    NotificationCard(
                                        item, now,
                                        onClick = {
                                            NotificationStore.open(context, item)
                                            close()
                                        },
                                        onDismiss = { NotificationStore.dismiss(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Home-indicator style handle: swipe up on it (or the clock) to close.
            Box(Modifier.fillMaxWidth().height(36.dp).then(closeOnSwipeUp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(134.dp).height(5.dp).clip(RoundedCornerShape(50)).background(Color.White))
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun LockClock() {
    val time by rememberClockText()
    val date = remember(time) { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date()) }
    Text(date, color = Color.White.copy(alpha = 0.85f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    Text(
        time, color = Color.White.copy(alpha = 0.92f), fontSize = 88.sp, fontWeight = FontWeight.Bold,
        letterSpacing = (-2).sp, lineHeight = 92.sp,
    )
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Text(
        text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.22f))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 5.dp),
    )
}

@Composable
private fun GroupHeader(appLabel: String, onShowLess: () -> Unit, onClear: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            appLabel, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Pill("Show Less", onShowLess)
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)).clickable(onClick = onClear),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Clear", tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

/** Several notifications from one app: the newest card with the others peeking out beneath it. */
@Composable
private fun StackedGroup(group: List<NotifItem>, now: Long, onExpand: () -> Unit, onDismiss: () -> Unit) {
    Column {
        NotificationCard(group.first(), now, onClick = onExpand, onDismiss = onDismiss, extraCount = group.size - 1)
        Sliver(horizontalInset = 10, alpha = 0.75f)
        if (group.size > 2) Sliver(horizontalInset = 22, alpha = 0.5f)
    }
}

@Composable
private fun Sliver(horizontalInset: Int, alpha: Float) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalInset.dp)
            .height(9.dp)
            .clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
            .background(CardColor.copy(alpha = alpha))
    )
}

@Composable
private fun NotificationCard(
    item: NotifItem,
    now: Long,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    extraCount: Int = 0,
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }

    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .graphicsLayer {
                translationX = offset.value
                alpha = 1f - (abs(offset.value) / width * 0.9f).coerceIn(0f, 0.9f)
            }
            .pointerInput(item.key) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (item.clearable && abs(offset.value) > width * 0.35f) {
                                offset.animateTo(sign(offset.value) * width * 1.1f, tween(180))
                                onDismiss()
                            } else {
                                offset.animateTo(0f, spring(dampingRatio = 0.7f))
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } },
                ) { change, amount ->
                    change.consume()
                    scope.launch { offset.snapTo(offset.value + amount) }
                }
            }
            .clip(CardShape)
            .background(CardColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            NotificationAvatar(item)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title.ifEmpty { item.appLabel }, color = CardText, fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(relativeTime(item.time, now), color = SecondaryText, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
                }
                if (item.text.isNotEmpty()) {
                    Text(
                        item.text, color = CardText.copy(alpha = 0.86f), fontSize = 15.sp, lineHeight = 19.sp,
                        maxLines = 4, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (extraCount > 0) {
                    Text(
                        "$extraCount more notification${if (extraCount > 1) "s" else ""}",
                        color = SecondaryText, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun NotificationAvatar(item: NotifItem) {
    Box(Modifier.size(40.dp)) {
        when {
            item.largeIcon != null -> {
                Image(item.largeIcon, contentDescription = null, modifier = Modifier.size(40.dp).clip(CircleShape))
                item.appIcon?.let {
                    Image(
                        it, contentDescription = null,
                        modifier = Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp).size(18.dp),
                    )
                }
            }
            item.appIcon != null -> Image(item.appIcon, contentDescription = item.appLabel, modifier = Modifier.size(40.dp))
            else -> Box(
                Modifier.size(40.dp).clip(SquircleShape).background(IOSColors.Gray),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Notifications, null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun AccessCard(onAllow: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(CardShape)
            .background(CardColor)
            .pointerSwallow()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("See Your Notifications Here", color = CardText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Allow iOSify to read notifications so they can appear in Notification Center.",
            color = SecondaryText, fontSize = 14.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        Text(
            "Allow Notification Access", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(IOSColors.Blue)
                .clickable(onClick = onAllow)
                .padding(horizontal = 18.dp, vertical = 9.dp),
        )
    }
}
