package com.msalman.iosify.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.data.AppEntry
import com.msalman.iosify.ui.ios.IOSColors
import com.msalman.iosify.ui.ios.LocalIOSLook
import com.msalman.iosify.ui.ios.pointerSwallow
import kotlin.math.roundToInt

data class MenuTarget(val app: AppEntry, val bounds: Rect, val fromLibrary: Boolean)

data class MenuItem(
    val text: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

private val RowHeight = 46.dp
private val MenuWidth = 250.dp

/** Long-press menu: the icon lifts up and a menu opens next to it, as on iOS. */
@Composable
fun AppContextMenu(target: MenuTarget, items: List<MenuItem>, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    val look = LocalIOSLook.current
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 420f)) }

    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } }) {
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()
        val b = target.bounds
        // Bounds are in window coordinates and this box fills the window, so they line up.
        Image(
            target.app.icon, contentDescription = null,
            modifier = Modifier
                .offset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                .size(with(density) { b.width.toDp() }, with(density) { b.height.toDp() })
                .graphicsLayer {
                    val s = 1f + 0.08f * appear.value
                    scaleX = s
                    scaleY = s
                }
        )

        val menuW = with(density) { MenuWidth.toPx() }
        val menuH = with(density) { RowHeight.toPx() } * items.size
        val gap = with(density) { 12.dp.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val alignLeft = b.center.x < screenW / 2f
        val x = (if (alignLeft) b.left else b.right - menuW).coerceIn(margin, (screenW - menuW - margin).coerceAtLeast(margin))
        val below = b.bottom + gap + menuH < screenH - margin * 6
        val y = if (below) b.bottom + gap else b.top - gap - menuH

        Column(
            Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .width(MenuWidth)
                .graphicsLayer {
                    val v = appear.value
                    val s = 0.6f + 0.4f * v
                    scaleX = s
                    scaleY = s
                    alpha = v.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(if (alignLeft) 0f else 1f, if (below) 0f else 1f)
                }
                .shadow(18.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(look.menu)
                .pointerSwallow()
        ) {
            items.forEachIndexed { i, item ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(look.menuDivider))
                val tint = if (item.destructive) IOSColors.Red else look.onMenu
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(RowHeight)
                        .clickable { onDismiss(); item.onClick() }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(item.text, color = tint, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
