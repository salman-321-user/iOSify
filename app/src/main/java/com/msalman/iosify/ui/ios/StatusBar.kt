package com.msalman.iosify.ui.ios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** iOS status bar: time on the left, signal, Wi-Fi and battery on the right. */
@Composable
fun IOSStatusBar(color: Color, modifier: Modifier = Modifier) {
    val time by rememberClockText()
    Row(modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(time, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
        }
        // Room for the front camera, like the space around the Dynamic Island.
        Spacer(Modifier.width(72.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            StatusIcons(color)
        }
    }
}

@Composable
fun StatusIcons(color: Color, showPercent: Boolean = false) {
    val battery by rememberBatteryState()
    val net by rememberNetState()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (net.hasSim) SignalGlyph(net.cellLevel, color)
        if (net.wifi) WifiGlyph(net.wifiLevel, color)
        if (showPercent) Text("${battery.level}%", color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        BatteryGlyph(battery, color)
    }
}

@Composable
fun SignalGlyph(level: Int, color: Color) {
    Canvas(Modifier.size(width = 17.dp, height = 11.dp)) {
        val barW = size.width / 5.2f
        val gap = (size.width - barW * 4) / 3
        for (i in 0 until 4) {
            val h = size.height * (0.4f + 0.2f * i)
            drawRoundRect(
                color = color.copy(alpha = if (i < level) 1f else 0.3f),
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW * 0.35f),
            )
        }
    }
}

/** Wi-Fi fan: two arcs and a wedge. [level] is 1 to 3. */
@Composable
fun WifiGlyph(level: Int, color: Color) {
    Canvas(Modifier.size(width = 15.dp, height = 11.dp)) {
        val cx = size.width / 2f
        val bottom = size.height
        val stroke = size.height * 0.2f
        listOf(1f, 0.66f).forEachIndexed { i, scale ->
            val r = size.height * scale - stroke / 2
            drawArc(
                color = color.copy(alpha = if (level >= 3 - i) 1f else 0.3f),
                startAngle = -135f, sweepAngle = 90f, useCenter = false,
                topLeft = Offset(cx - r, bottom - r), size = Size(r * 2, r * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        val r = size.height * 0.36f
        drawArc(
            color = color, startAngle = -135f, sweepAngle = 90f, useCenter = true,
            topLeft = Offset(cx - r, bottom - r), size = Size(r * 2, r * 2),
        )
    }
}

@Composable
fun BatteryGlyph(battery: BatteryState, color: Color) {
    Canvas(Modifier.size(width = 26.dp, height = 12.dp)) {
        val stroke = 1.dp.toPx()
        val nubW = 1.6.dp.toPx()
        val bodyW = size.width - nubW - 1.dp.toPx()
        val radius = 3.5.dp.toPx()
        drawRoundRect(
            color = color.copy(alpha = 0.4f),
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(bodyW - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radius),
            style = Stroke(stroke),
        )
        val inset = 2.dp.toPx()
        val fraction = battery.level.coerceIn(0, 100) / 100f
        val fill = when {
            battery.charging -> Color(0xFF34C759)
            battery.level <= 20 -> Color(0xFFFF3B30)
            else -> color
        }
        drawRoundRect(
            color = fill,
            topLeft = Offset(inset, inset),
            size = Size(((bodyW - inset * 2) * fraction).coerceAtLeast(1.5.dp.toPx()), size.height - inset * 2),
            cornerRadius = CornerRadius(radius - 1.5.dp.toPx()),
        )
        drawRoundRect(
            color = color.copy(alpha = 0.4f),
            topLeft = Offset(bodyW + 0.6.dp.toPx(), size.height * 0.32f),
            size = Size(nubW, size.height * 0.36f),
            cornerRadius = CornerRadius(nubW / 2),
        )
    }
}
