package com.msalman.iosify.launcher

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.ui.ios.IOSColors
import com.msalman.iosify.ui.ios.IOSFont
import com.msalman.iosify.ui.ios.LocalIOSLook
import com.msalman.iosify.ui.ios.bouncyClick
import com.msalman.iosify.ui.ios.pointerSwallow
import com.msalman.iosify.ui.ios.rememberBatteryState
import com.msalman.iosify.ui.ios.rememberClockText
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

enum class WidgetKind(val title: String, val description: String) {
    CALENDAR("Calendar", "See today's date at a glance."),
    CLOCK("Clock", "Keep track of the time."),
    BATTERY("Batteries", "Check how much charge is left."),
}

private val WidgetShape = RoundedCornerShape(22.dp)

/** A small (2x2) iOS widget with its name underneath. Wiggles in edit mode, with a remove button. */
@Composable
fun HomeWidget(kind: WidgetKind, size: Dp, editMode: Boolean, onRemove: (() -> Unit)? = null) {
    val rotation = if (editMode) {
        val transition = rememberInfiniteTransition(label = "widgetJiggle")
        val angle by transition.animateFloat(
            -1.1f, 1.1f, infiniteRepeatable(tween(150, easing = LinearEasing), RepeatMode.Reverse), label = "angle",
        )
        angle
    } else 0f
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size).graphicsLayer { rotationZ = rotation }) {
            WidgetBody(kind, Modifier.fillMaxSize())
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
        Text(kind.title, color = Color.White, fontSize = 11.5.sp, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun WidgetBody(kind: WidgetKind, modifier: Modifier) = when (kind) {
    WidgetKind.CALENDAR -> CalendarWidget(modifier)
    WidgetKind.CLOCK -> ClockWidget(modifier)
    WidgetKind.BATTERY -> BatteryWidget(modifier)
}

@Composable
private fun CalendarWidget(modifier: Modifier) {
    val minute by rememberClockText() // changes every minute, so the date rolls over at midnight
    val now = remember(minute) { Date() }
    val look = LocalIOSLook.current
    Column(modifier.clip(WidgetShape).background(look.widget).padding(14.dp)) {
        Text(
            SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase(),
            color = IOSColors.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        )
        Text(
            SimpleDateFormat("d", Locale.getDefault()).format(now),
            color = look.onWidget, fontSize = 46.sp, fontWeight = FontWeight.Light, lineHeight = 50.sp,
        )
        Spacer(Modifier.weight(1f))
        Text(
            SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(now),
            color = Color(0xFF8A8A8E), fontSize = 13.sp, fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ClockWidget(modifier: Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000 - now % 1000)
        }
    }
    val measurer = rememberTextMeasurer()
    val dark = LocalIOSLook.current.dark
    val face = if (dark) Color(0xFF2C2C2E) else Color.White
    val ink = if (dark) Color.White else Color.Black
    Box(modifier.clip(WidgetShape).background(Color(0xFF1C1C1E)).padding(9.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val c = center
            drawCircle(face, r, c)
            for (i in 0 until 60) {
                val a = Math.toRadians(i * 6.0 - 90)
                val outer = r * 0.94f
                val inner = if (i % 5 == 0) r * 0.86f else r * 0.9f
                drawLine(
                    Color(0xFF8E8E93),
                    Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()),
                    Offset(c.x + outer * cos(a).toFloat(), c.y + outer * sin(a).toFloat()),
                    strokeWidth = if (i % 5 == 0) r * 0.025f else r * 0.012f,
                )
            }
            val style = TextStyle(color = ink, fontSize = (r * 0.2f).toSp(), fontWeight = FontWeight.Medium, fontFamily = IOSFont)
            for (n in 1..12) {
                val a = Math.toRadians(n * 30.0 - 90)
                val layout = measurer.measure(n.toString(), style)
                val p = Offset(c.x + r * 0.7f * cos(a).toFloat(), c.y + r * 0.7f * sin(a).toFloat())
                drawText(layout, topLeft = Offset(p.x - layout.size.width / 2f, p.y - layout.size.height / 2f))
            }
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val s = cal.get(Calendar.SECOND)
            val m = cal.get(Calendar.MINUTE) + s / 60f
            val h = cal.get(Calendar.HOUR) + m / 60f
            hand(h * 30f, r * 0.5f, r * 0.07f, ink)
            hand(m * 6f, r * 0.78f, r * 0.05f, ink)
            hand(s * 6f, r * 0.84f, r * 0.02f, IOSColors.Orange, tail = r * 0.18f)
            drawCircle(IOSColors.Orange, r * 0.05f, c)
            drawCircle(face, r * 0.022f, c)
        }
    }
}

private fun DrawScope.hand(degrees: Float, length: Float, width: Float, color: Color, tail: Float = 0f) {
    val a = Math.toRadians(degrees - 90.0)
    val dx = cos(a).toFloat()
    val dy = sin(a).toFloat()
    drawLine(
        color,
        Offset(center.x - dx * tail, center.y - dy * tail),
        Offset(center.x + dx * length, center.y + dy * length),
        strokeWidth = width,
        cap = StrokeCap.Round,
    )
}

@Composable
private fun BatteryWidget(modifier: Modifier) {
    val battery by rememberBatteryState()
    val ring = when {
        battery.charging -> IOSColors.Green
        battery.level <= 20 -> IOSColors.Red
        else -> IOSColors.Green
    }
    Column(
        modifier.clip(WidgetShape).background(Color(0xFF1C1C1E)).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.1f
                val d = size.minDimension - stroke
                val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
                drawArc(Color.White.copy(alpha = 0.18f), 0f, 360f, false, topLeft, Size(d, d), style = Stroke(stroke))
                drawArc(
                    ring, -90f, battery.level.coerceIn(0, 100) * 3.6f, false, topLeft, Size(d, d),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            Icon(Icons.Filled.Smartphone, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (battery.charging) Icon(Icons.Filled.Bolt, null, tint = IOSColors.Green, modifier = Modifier.size(18.dp))
            Text("${battery.level}%", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The "+" sheet in edit mode: every widget not on the home screen yet, ready to add. */
@Composable
fun WidgetGallery(available: List<WidgetKind>, onAdd: (WidgetKind) -> Unit, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.4f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Color(0xFF1C1C1E))
                .pointerSwallow()
                .padding(20.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(5.dp).clip(RoundedCornerShape(50)).background(Color(0xFF48484A)))
            Text(
                "Add Widget", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 14.dp, bottom = 16.dp),
            )
            if (available.isEmpty()) {
                Text("All widgets are already on your Home Screen.", color = Color(0xFF8E8E93), fontSize = 15.sp)
            }
            available.forEach { kind ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    WidgetBody(kind, Modifier.size(84.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(kind.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(kind.description, color = Color(0xFF8E8E93), fontSize = 14.sp)
                    }
                    Text(
                        "Add", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .bouncyClick { onAdd(kind) }
                            .clip(RoundedCornerShape(50))
                            .background(IOSColors.Blue)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    )
                }
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}
