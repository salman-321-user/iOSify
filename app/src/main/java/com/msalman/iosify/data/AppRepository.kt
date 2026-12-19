package com.msalman.iosify.data

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.view.View
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.msalman.iosify.ui.ios.squircleAndroidPath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class AppEntry(
    val key: String,
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val icon: ImageBitmap,
    val category: Int,
    val isSystem: Boolean,
    val installTime: Long,
)

/** Installed launchable apps, with icons already cut to the iOS shape. */
object AppRepository {
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val iconCache = ConcurrentHashMap<String, Pair<Long, ImageBitmap>>()
    private var reloadJob: Job? = null

    /** Dark mode icons: the app's symbol on a dark background, like iOS 18. */
    @Volatile
    private var darkIcons = false

    fun setDarkIcons(dark: Boolean) {
        if (dark == darkIcons) return
        darkIcons = dark
        iconCache.clear()
        packageIcons.clear()
        reload()
    }
    private lateinit var appContext: Context
    private var started = false

    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        appContext = context.applicationContext
        launcherApps().registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String?, user: UserHandle?) = reload()
            override fun onPackageAdded(packageName: String?, user: UserHandle?) = reload()
            override fun onPackageChanged(packageName: String?, user: UserHandle?) = reload()
            override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
            override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
        }, Handler(Looper.getMainLooper()))
        reload()
    }

    private fun launcherApps() = appContext.getSystemService(LauncherApps::class.java)

    @Synchronized
    fun reload() {
        reloadJob?.cancel()
        reloadJob = scope.launch {
            delay(150) // package events come in bursts
            _apps.value = loadApps()
        }
    }

    private suspend fun loadApps(): List<AppEntry> {
        val pm = appContext.packageManager
        val metrics = appContext.resources.displayMetrics
        val sizePx = (64 * metrics.density).toInt().coerceIn(96, 192)
        val mask = squircleAndroidPath(sizePx.toFloat())
        return launcherApps().getActivityList(null, Process.myUserHandle()).mapNotNull { info ->
            currentCoroutineContext().ensureActive()
            try {
                val ai = info.applicationInfo
                val key = info.componentName.flattenToString()
                val pkgInfo = runCatching { pm.getPackageInfo(ai.packageName, 0) }.getOrNull()
                val updated = pkgInfo?.lastUpdateTime ?: 0L
                val cached = iconCache[key]
                val icon = if (cached != null && cached.first == updated) {
                    cached.second
                } else {
                    renderIcon(info.getIcon(metrics.densityDpi), sizePx, mask).asImageBitmap()
                        .also { iconCache[key] = updated to it }
                }
                AppEntry(
                    key = key,
                    label = info.label.toString(),
                    component = info.componentName,
                    user = info.user,
                    icon = icon,
                    category = if (Build.VERSION.SDK_INT >= 26) ai.category else -1,
                    isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    installTime = pkgInfo?.firstInstallTime ?: 0L,
                )
            } catch (_: Exception) {
                null
            }
        }.sortedBy { it.label.lowercase() }
    }

    private val packageIcons = ConcurrentHashMap<String, ImageBitmap>()

    /** iOS-shaped icon for any package, including ones without a home screen icon. */
    fun iconForPackage(context: Context, pkg: String): ImageBitmap? {
        _apps.value.firstOrNull { it.component.packageName == pkg }?.let { return it.icon }
        packageIcons[pkg]?.let { return it }
        return runCatching {
            val size = (64 * context.resources.displayMetrics.density).toInt().coerceIn(96, 192)
            renderIcon(context.packageManager.getApplicationIcon(pkg), size, squircleAndroidPath(size.toFloat()))
                .asImageBitmap()
        }.getOrNull()?.also { packageIcons[pkg] = it }
    }

    /** Draws an icon full-bleed (adaptive icons unmasked, legacy ones on white) and cuts it to a squircle. */
    private fun renderIcon(d: Drawable, size: Int, mask: Path): Bitmap {
        val content = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(content)
        val dark = darkIcons
        if (dark) {
            c.drawPaint(Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, size.toFloat(), 0xFF3A3A3C.toInt(), 0xFF111113.toInt(), Shader.TileMode.CLAMP)
            })
        } else {
            c.drawColor(android.graphics.Color.WHITE)
        }
        if (Build.VERSION.SDK_INT >= 26 && d is AdaptiveIconDrawable) {
            // Adaptive layers are 108dp with the middle 72dp visible, so draw them 1.5x larger.
            // In dark mode only the symbol layer is drawn, on the dark background.
            val inset = size / 4
            if (!dark) d.background?.run { setBounds(-inset, -inset, size + inset, size + inset); draw(c) }
            d.foreground?.run { setBounds(-inset, -inset, size + inset, size + inset); draw(c) }
        } else {
            if (dark) c.drawColor(android.graphics.Color.WHITE)
            val pad = (size * 0.14f).toInt()
            d.setBounds(pad, pad, size - pad, size - pad)
            d.draw(c)
            // Older icons can't be split into layers, so they're just dimmed.
            if (dark) c.drawColor(0x59000000)
        }
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        Canvas(out).drawPath(mask, paint)
        content.recycle()
        return out
    }

    /** Opens [app], growing it out of [bounds] (window coordinates of [sourceView]) when given. */
    fun launch(context: Context, app: AppEntry, sourceView: View?, bounds: Rect?) {
        val opts = if (sourceView != null && bounds != null && !bounds.isEmpty) {
            ActivityOptions.makeScaleUpAnimation(sourceView, bounds.left, bounds.top, bounds.width(), bounds.height()).toBundle()
        } else {
            null
        }
        try {
            launcherApps().startMainActivity(app.component, app.user, bounds, opts)
            Prefs.recordLaunch(app.key)
        } catch (_: Exception) {
            Toast.makeText(context, "Can't open ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    fun openAppInfo(app: AppEntry) {
        runCatching { launcherApps().startAppDetailsActivity(app.component, app.user, null, null) }
    }

    fun uninstall(context: Context, app: AppEntry) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.component.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
