package com.msalman.iosify.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Seven iPhone-style wallpapers, drawn on the phone at its exact screen size: soft colour blobs
 * like recent iOS versions, or layered waves like older ones.
 */
object WallpaperMaker {
    enum class Style { BLOBS, WAVES }

    data class Preset(
        val name: String,
        val top: Int,
        val bottom: Int,
        val blobA: Int,
        val blobB: Int,
        val style: Style = Style.BLOBS,
    )

    private fun c(hex: Long) = hex.toInt()

    val presets = listOf(
        Preset("Aurora", c(0xFF0A2A6B), c(0xFF5FD0E8), c(0xFF8EF0FF), c(0xFF1E3CFF)),
        Preset("Bloom", c(0xFF2A0B3D), c(0xFFB44C9C), c(0xFFFF7AC6), c(0xFF6A2CFF), Style.WAVES),
        Preset("Sunrise", c(0xFF1E3A8A), c(0xFFF6A04D), c(0xFFFFB36B), c(0xFF4F6BD8)),
        Preset("Ocean", c(0xFF02245A), c(0xFF0A7BBF), c(0xFF5EE7DF), c(0xFF1E3CFF), Style.WAVES),
        Preset("Dusk", c(0xFF1A1446), c(0xFF7A2E8E), c(0xFFFF6A88), c(0xFF3A7BFF)),
        Preset("Midnight", c(0xFF2B0E12), c(0xFF0B2A33), c(0xFF8A2433), c(0xFF0F5C6E)),
        Preset("Graphite", c(0xFF0D0D10), c(0xFF2C2C34), c(0xFF5E5CE6), c(0xFF3A3A44), Style.WAVES),
    )

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    fun render(w: Int, h: Int, p: Preset): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), p.top, p.bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        fun blob(cx: Float, cy: Float, r: Float, color: Int) {
            paint.shader = RadialGradient(cx, cy, r, intArrayOf(color, color and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r, paint)
        }
        blob(w * 0.15f, h * 0.30f, w * 0.95f, withAlpha(p.blobA, 0xB0))
        blob(w * 0.95f, h * 0.72f, w * 1.0f, withAlpha(p.blobB, 0xB0))
        blob(w * 0.60f, h * 0.05f, w * 0.60f, withAlpha(p.blobB, 0x60))

        if (p.style == Style.WAVES) {
            // Three translucent bands sweeping across the lower half.
            listOf(0.52f to 0x26, 0.64f to 0x1E, 0.78f to 0x18).forEachIndexed { i, (y, alpha) ->
                val path = Path().apply {
                    moveTo(0f, h * y)
                    cubicTo(w * 0.35f, h * (y - 0.12f + i * 0.02f), w * 0.65f, h * (y + 0.10f), w.toFloat(), h * (y - 0.06f))
                    lineTo(w.toFloat(), h.toFloat())
                    lineTo(0f, h.toFloat())
                    close()
                }
                paint.shader = LinearGradient(
                    0f, h * y, w.toFloat(), h.toFloat(),
                    withAlpha(if (i % 2 == 0) p.blobA else 0xFFFFFF, alpha), withAlpha(p.blobB, alpha / 2),
                    Shader.TileMode.CLAMP,
                )
                c.drawPath(path, paint)
            }
        }
        return bmp
    }

    /** Small copies for the picker, drawn in the background. */
    suspend fun previews(widthPx: Int): List<Bitmap> = withContext(Dispatchers.Default) {
        val h = (widthPx * 2.16f).toInt()
        presets.map { render(widthPx, h, it) }
    }

    private fun backupFile(context: Context) = File(context.filesDir, "android_wallpaper.png")

    /**
     * Older versions of iOSify replaced the phone's wallpaper and kept a copy of the old one.
     * If such a copy exists it is put back; otherwise the phone's wallpaper is never touched.
     */
    suspend fun restore(context: Context) = withContext(Dispatchers.IO) {
        val file = backupFile(context)
        if (!file.exists()) return@withContext
        runCatching {
            val saved = BitmapFactory.decodeFile(file.path) ?: return@runCatching
            WallpaperManager.getInstance(context)
                .setBitmap(saved, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
        }
        file.delete()
    }
}
