package com.msalman.iosify.launcher

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.data.AppEntry
import com.msalman.iosify.ui.ios.IOSFont
import com.msalman.iosify.ui.ios.SquircleShape

private val LabelStyle = TextStyle(
    fontFamily = IOSFont,
    color = Color.White,
    fontSize = 11.5.sp,
    textAlign = TextAlign.Center,
    shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 3f),
)

/** An app icon with its label. See [IconTile]. */
@Composable
fun AppIcon(
    app: AppEntry,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    editMode: Boolean = false,
    onClick: (Rect) -> Unit,
    onLongPress: (Rect) -> Unit = {},
    onRemove: (() -> Unit)? = null,
    onDragStart: ((pointer: Offset, iconTopLeft: Offset) -> Unit)? = null,
    badge: Int = 0,
    highlight: Boolean = false,
) = IconTile(
    app.key, app.label, iconSize, modifier, showLabel, editMode, onClick, onLongPress, onRemove, onDragStart,
    badge, highlight,
) {
    Image(app.icon, contentDescription = app.label, modifier = Modifier.fillMaxSize())
}

/**
 * A home screen icon (an app or a folder) with its label. Darkens while pressed, wiggles in edit
 * mode and shows the remove badge there, and grows while another icon hovers over it to make a
 * folder ([highlight]). Click handlers get the icon's window bounds for the launch animation.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IconTile(
    key: String,
    label: String,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    editMode: Boolean = false,
    onClick: (Rect) -> Unit,
    onLongPress: (Rect) -> Unit = {},
    onRemove: (() -> Unit)? = null,
    onDragStart: ((pointer: Offset, iconTopLeft: Offset) -> Unit)? = null,
    badge: Int = 0,
    highlight: Boolean = false,
    image: @Composable () -> Unit,
) {
    // A plain holder, not Compose state: it changes every frame while pages scroll and nothing redraws from it.
    val boundsRef = remember { arrayOf(Rect.Zero) }
    val dragStart by rememberUpdatedState(onDragStart)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        when {
            highlight -> 1.18f
            pressed && !editMode -> 0.94f
            else -> 1f
        },
        label = "iconPress",
    )

    val rotation = if (editMode) {
        // Each icon gets its own speed so the wiggle doesn't look synchronised.
        val period = 120 + (key.hashCode() and 0x3F)
        val transition = rememberInfiniteTransition(label = "jiggle")
        val angle by transition.animateFloat(
            initialValue = -1.6f, targetValue = 1.6f,
            animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Reverse),
            label = "jiggleAngle",
        )
        angle
    } else 0f

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(iconSize)
                .onGloballyPositioned { boundsRef[0] = it.boundsInWindow() }
                .then(
                    if (onDragStart == null) Modifier
                    else Modifier.pointerInput(editMode) {
                        // Only the start is detected here; the home screen follows the finger from then
                        // on, so the drag survives this icon moving to another page.
                        val start: (Offset) -> Unit = { local ->
                            dragStart?.invoke(boundsRef[0].topLeft + local, boundsRef[0].topLeft)
                        }
                        if (editMode) {
                            detectDragGestures(onDragStart = start) { _, _ -> }
                        } else {
                            detectDragGesturesAfterLongPress(onDragStart = start) { _, _ -> }
                        }
                    }
                )
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    rotationZ = rotation
                }
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { if (!editMode) onClick(boundsRef[0]) },
                    onLongClick = {
                        if (!editMode) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPress(boundsRef[0])
                        }
                    },
                )
        ) {
            image()
            if (pressed && !editMode) {
                Box(Modifier.fillMaxSize().clip(SquircleShape).background(Color.Black.copy(alpha = 0.28f)))
            }
            if (badge > 0) {
                // iOS red notification count.
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 7.dp, y = (-7).dp)
                        .heightIn(min = 22.dp)
                        .widthIn(min = 22.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFFF3B30))
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (badge > 99) "99+" else badge.toString(),
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (editMode && onRemove != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-7).dp, y = (-7).dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xE6545458))
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.width(10.dp).height(2.dp).background(Color.White))
                }
            }
        }
        if (showLabel) {
            Text(
                label,
                style = LabelStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp).widthIn(max = iconSize + 20.dp),
            )
        }
    }
}
