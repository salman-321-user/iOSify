package com.msalman.iosify.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.wallpaper.WallpaperMaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The last wallpaper drawn, so returning to the home screen never draws it again. */
private var cached: Triple<Int, Long, ImageBitmap>? = null

/**
 * The chosen iPhone wallpaper, drawn by the home screen itself instead of being set as the phone's
 * wallpaper, so "Back to Android" leaves the user's own wallpaper exactly as it was.
 * [blurred] (0 to 1) blurs it while a folder, menu or search is open.
 */
@Composable
fun HomeWallpaper(blurred: Float) {
    val index by Prefs.wallpaperIndex.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val w = constraints.maxWidth.coerceAtLeast(1)
        val h = constraints.maxHeight.coerceAtLeast(1)
        val size = w.toLong() shl 32 or h.toLong()
        val bitmap by produceState(cached?.takeIf { it.first == index && it.second == size }?.third, index, size) {
            if (value != null) return@produceState
            val preset = WallpaperMaker.presets.getOrElse(index) { WallpaperMaker.presets[0] }
            val image = withContext(Dispatchers.Default) { WallpaperMaker.render(w, h, preset).asImageBitmap() }
            cached = Triple(index, size, image)
            value = image
        }
        bitmap?.let {
            Image(
                it, null,
                Modifier.fillMaxSize().then(if (blurred > 0f) Modifier.blur((28 * blurred).dp) else Modifier),
                contentScale = ContentScale.Crop,
            )
        } ?: Box(Modifier.fillMaxSize())
    }
}
