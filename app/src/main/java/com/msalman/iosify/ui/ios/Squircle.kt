package com.msalman.iosify.ui.ios

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

private const val EXPONENT = 5.0
private const val STEPS = 160

/**
 * Walks the outline of a superellipse that fills a [w] x [h] box. A superellipse has the smooth
 * "continuous" corners of iOS app icons, unlike a plain rounded rectangle.
 */
private inline fun forEachSquirclePoint(w: Float, h: Float, block: (index: Int, x: Float, y: Float) -> Unit) {
    val e = 2.0 / EXPONENT
    for (i in 0 until STEPS) {
        val t = 2.0 * Math.PI * i / STEPS
        val c = cos(t)
        val s = sin(t)
        val x = w / 2f + (w / 2f) * (sign(c) * abs(c).pow(e)).toFloat()
        val y = h / 2f + (h / 2f) * (sign(s) * abs(s).pow(e)).toFloat()
        block(i, x, y)
    }
}

/** Compose shape for app icons. */
object SquircleShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        forEachSquirclePoint(size.width, size.height) { i, x, y ->
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

/** The same outline as an Android path, used to mask icon bitmaps once when they are loaded. */
fun squircleAndroidPath(size: Float): android.graphics.Path = android.graphics.Path().apply {
    forEachSquirclePoint(size, size) { i, x, y ->
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
