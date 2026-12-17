package com.msalman.iosify.wallpaper

import android.app.Activity
import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.util.DisplayMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Soft gradient wallpapers in the spirit of iOS, drawn on the phone at its exact screen size. */
object WallpaperMaker {
    data class Preset(val name: String, val top: Int, val bottom: Int, val blobA: Int, val blobB: Int)

    val presets = listOf(
        Preset("Dusk", 0xFF1A1446.toInt(), 0xFF7A2E8E.toInt(), 0xFFFF6A88.toInt(), 0xFF3A7BFF.toInt()),
        Preset("Ocean", 0xFF02245A.toInt(), 0xFF0A7BBF.toInt(), 0xFF5EE7DF.toInt(), 0xFF1E3CFF.toInt()),
        Preset("Sunrise", 0xFFFF8A5B.toInt(), 0xFFFFC371.toInt(), 0xFFFF4E6A.toInt(), 0xFFFFE29A.toInt()),
        Preset("Graphite", 0xFF0D0D10.toInt(), 0xFF2C2C34.toInt(), 0xFF5E5CE6.toInt(), 0xFF3A3A44.toInt()),
    )

    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    /** Blob placement as (x, y, radius) fractions of the width/height; the preview uses the same numbers. */
    val blobs = listOf(
        Triple(0.15f, 0.30f, 0.95f),
        Triple(0.95f, 0.72f, 1.0f),
        Triple(0.60f, 0.05f, 0.6f),
    )

    fun blobColors(p: Preset) = listOf(withAlpha(p.blobA, 0xB0), withAlpha(p.blobB, 0xB0), withAlpha(p.blobB, 0x60))

    fun render(w: Int, h: Int, p: Preset): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), p.top, p.bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        blobs.zip(blobColors(p)).forEach { (blob, color) ->
            val cx = w * blob.first
            val cy = h * blob.second
            val r = w * blob.third
            paint.shader = RadialGradient(cx, cy, r, intArrayOf(color, color and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r, paint)
        }
        return bmp
    }

    private fun screenSize(activity: Activity): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = activity.windowManager.maximumWindowMetrics.bounds
            return b.width() to b.height()
        }
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        activity.windowManager.defaultDisplay.getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    /** Sets [preset] as both home and lock screen wallpaper. */
    suspend fun apply(activity: Activity, preset: Preset): Boolean = withContext(Dispatchers.Default) {
        val (w, h) = screenSize(activity)
        val bmp = render(w, h, preset)
        try {
            WallpaperManager.getInstance(activity)
                .setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
            true
        } catch (_: Exception) {
            false
        } finally {
            bmp.recycle()
        }
    }
}
