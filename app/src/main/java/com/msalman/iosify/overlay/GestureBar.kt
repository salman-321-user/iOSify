package com.msalman.iosify.overlay

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * iPhone home bar, drawn over the 3 navigation buttons on phones that won't keep swipe gestures
 * with another home app (many Xiaomi phones). Swipe up to go home; swipe up and hold, then let go,
 * for recent apps. [clear] is true where the buttons are already hidden (our home screen, full-screen
 * apps), so only the bar itself shows.
 */
@Composable
fun HomeIndicatorBar(clear: StateFlow<Boolean>, onHome: () -> Unit, onRecents: () -> Unit) {
    val transparent by clear.collectAsState()
    val home by rememberUpdatedState(onHome)
    val recents by rememberUpdatedState(onRecents)
    val view = LocalView.current
    var lift by remember { mutableStateOf(0f) }
    val pillLift by animateFloatAsState(lift, label = "pillLift")

    Box(
        Modifier
            .fillMaxSize()
            .background(if (transparent) Color.Transparent else Color.Black)
            .pointerInput(Unit) {
                val threshold = 20.dp.toPx()
                val holdDistance = 50.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dy = 0f
                    var lastMove = down.uptimeMillis
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            // Resting the finger before letting go means "show my apps", like iOS.
                            val held = change.uptimeMillis - lastMove > 220
                            when {
                                dy < -holdDistance && held -> recents()
                                dy < -threshold -> home()
                            }
                            if (dy < -threshold) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            break
                        }
                        val move = change.positionChange().y
                        dy += move
                        if (abs(move) > 1.5f) lastMove = change.uptimeMillis
                        lift = (-dy / 4f).coerceIn(0f, 14f)
                        change.consume()
                    }
                    lift = 0f
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .graphicsLayer { translationY = -pillLift * density }
                .width(134.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
        )
    }
}

/** Invisible strip along a screen edge: swiping inward from it goes back, like iOS. */
@Composable
fun BackEdge(fromLeft: Boolean, onBack: () -> Unit) {
    val back by rememberUpdatedState(onBack)
    val view = LocalView.current
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(fromLeft) {
                val threshold = 36.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dx = 0f
                    var dy = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            val inward = if (fromLeft) dx else -dx
                            if (inward > threshold && inward > abs(dy)) {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                back()
                            }
                            break
                        }
                        val d = change.positionChange()
                        dx += d.x
                        dy += d.y
                        change.consume()
                    }
                }
            }
    )
}
