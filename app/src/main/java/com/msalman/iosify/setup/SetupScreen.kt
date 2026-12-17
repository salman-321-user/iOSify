package com.msalman.iosify.setup

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.msalman.iosify.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import com.msalman.iosify.notifications.NotificationStore
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.msalman.iosify.data.BarStyle
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.overlay.IOSAccessibilityService
import com.msalman.iosify.ui.ios.IOSColors
import com.msalman.iosify.ui.ios.IOSRow
import com.msalman.iosify.ui.ios.IOSSection
import com.msalman.iosify.ui.ios.IOSSwitch
import com.msalman.iosify.ui.ios.LocalIOSPalette
import com.msalman.iosify.wallpaper.WallpaperMaker
import kotlinx.coroutines.launch

private fun isDefaultHome(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
    return info?.activityInfo?.packageName == context.packageName
}

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(this, "This setting isn't available on your phone", Toast.LENGTH_SHORT).show()
    }
}

/** The iOSify app itself: an iOS Settings-style page that walks through setup and options. */
@Composable
fun SetupScreen(refreshTick: Int, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val activity = context as Activity
    val palette = LocalIOSPalette.current
    val scope = rememberCoroutineScope()

    // Re-checked every time the screen comes back from a system settings page.
    val home = remember(refreshTick) { isDefaultHome(context) }
    val accessibility = remember(refreshTick) { IOSAccessibilityService.isEnabled(context) }
    val canWrite = remember(refreshTick) { Settings.System.canWrite(context) }
    val notificationAccess = remember(refreshTick) { NotificationStore.isAccessGranted(context) }
    val notificationCenter by Prefs.notificationCenterEnabled.collectAsState()
    val dndAccess = remember(refreshTick) {
        context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
    }
    val btGranted = remember(refreshTick) {
        Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }
    val serviceRunning by IOSAccessibilityService.running.collectAsState()
    val statusBar by Prefs.statusBarEnabled.collectAsState()
    val barStyle by Prefs.barStyle.collectAsState()
    val controlCenter by Prefs.controlCenterEnabled.collectAsState()
    var applying by remember { mutableStateOf<String?>(null) }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onRefresh() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onRefresh() }

    fun requestHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        context.open(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    fun status(on: Boolean, offText: String = "Set Up") = if (on) "On" else offText
    fun statusColor(on: Boolean) = if (on) IOSColors.Green else IOSColors.Blue

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.groupedBackground)
            .verticalScroll(rememberScrollState())
    ) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        Image(
            painterResource(R.drawable.iosify_logo),
            contentDescription = "iOSify",
            modifier = Modifier
                .padding(top = 20.dp)
                .size(180.dp)
                .align(Alignment.CenterHorizontally),
        )
        Text(
            "Give your Android the look and feel of an iPhone.",
            color = palette.secondaryLabel, fontSize = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp),
        )

        IOSSection(
            header = "SETUP",
            footer = "Turn on each part once. Android doesn't let any app replace the lock screen, so it keeps your phone's own style.",
        ) {
            IOSRow(
                "Home Screen", Icons.Filled.Home, IOSColors.Blue,
                value = status(home), valueColor = statusColor(home), chevron = true, onClick = ::requestHome,
            )
            IOSRow(
                "Status Bar & Control Center", Icons.Filled.Accessibility, IOSColors.Gray,
                value = status(accessibility), valueColor = statusColor(accessibility), chevron = true,
                onClick = { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            )
            IOSRow(
                "Notifications", Icons.Filled.Notifications, IOSColors.Red,
                value = status(notificationAccess), valueColor = statusColor(notificationAccess), chevron = true,
                onClick = { context.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            )
            IOSRow(
                "Brightness & Rotation", Icons.Filled.BrightnessMedium, IOSColors.Orange,
                value = if (canWrite) "Allowed" else "Allow", valueColor = statusColor(canWrite), chevron = true,
                onClick = {
                    context.open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
                },
            )
            IOSRow(
                "Focus (Do Not Disturb)", Icons.Filled.Bedtime, IOSColors.Indigo,
                value = if (dndAccess) "Allowed" else "Allow", valueColor = statusColor(dndAccess), chevron = true,
                onClick = { context.open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) },
            )
            IOSRow(
                "Bluetooth Status", Icons.Filled.Bluetooth, IOSColors.Blue,
                value = if (btGranted) "Allowed" else "Allow", valueColor = statusColor(btGranted),
                chevron = !btGranted, divider = false,
                onClick = if (btGranted || Build.VERSION.SDK_INT < 31) null else {
                    { permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
                },
            )
        }

        IOSSection(
            footer = "Is the iOSify switch greyed out in Accessibility or Notification access? Android does that for apps installed from an APK file. Open App Info, tap the ⋮ menu, choose “Allow restricted settings”, then turn the switch on.",
        ) {
            IOSRow(
                "Open App Info", Icons.Filled.Info, IOSColors.Gray, chevron = true, divider = false,
                onClick = {
                    context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                },
            )
        }

        IOSSection(
            header = "STATUS BAR",
            footer = "Draws an iOS status bar over the real one in every app.",
        ) {
            IOSRow("iOS Status Bar", Icons.Filled.SignalCellularAlt, IOSColors.Green, trailing = {
                IOSSwitch(statusBar) { Prefs.setStatusBarEnabled(it) }
            })
            IOSRow("Bar Colour", divider = false, trailing = {
                SegmentedControl(
                    options = listOf("Dark", "Light"),
                    selected = if (barStyle == BarStyle.DARK) 0 else 1,
                    onSelect = { Prefs.setBarStyle(if (it == 0) BarStyle.DARK else BarStyle.LIGHT) },
                )
            })
        }

        IOSSection(
            header = "CONTROL CENTER",
            footer = "Swipe down from the top-right corner of the screen to open Control Center.",
        ) {
            IOSRow("Control Center", Icons.Filled.Tune, IOSColors.Gray, trailing = {
                IOSSwitch(controlCenter) { Prefs.setControlCenterEnabled(it) }
            })
            IOSRow(
                "Try Control Center", titleColor = IOSColors.Blue, divider = false,
                onClick = {
                    val service = IOSAccessibilityService.instance
                    if (service != null && serviceRunning) service.showControlCenter()
                    else Toast.makeText(context, "Turn on Status Bar & Control Center first", Toast.LENGTH_SHORT).show()
                },
            )
        }

        IOSSection(
            header = "NOTIFICATION CENTER",
            footer = "Swipe down from the top-left corner to see your notifications iPhone-style. Turn this off to get your phone's own notification shade there instead.",
        ) {
            IOSRow("Notification Center", Icons.Filled.Notifications, IOSColors.Red, trailing = {
                IOSSwitch(notificationCenter) { Prefs.setNotificationCenterEnabled(it) }
            })
            IOSRow(
                "Try Notification Center", titleColor = IOSColors.Blue, divider = false,
                onClick = {
                    val service = IOSAccessibilityService.instance
                    if (service != null && serviceRunning) service.showNotificationCenter()
                    else Toast.makeText(context, "Turn on Status Bar & Control Center first", Toast.LENGTH_SHORT).show()
                },
            )
        }

        IOSSection(header = "WALLPAPER", footer = "Tap a wallpaper to set it on your home and lock screens.") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                WallpaperMaker.presets.forEach { preset ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        WallpaperPreview(
                            preset,
                            Modifier
                                .clickable(enabled = applying == null) {
                                    applying = preset.name
                                    scope.launch {
                                        val ok = WallpaperMaker.apply(activity, preset)
                                        applying = null
                                        Toast.makeText(
                                            context, if (ok) "Wallpaper set" else "Couldn't set the wallpaper", Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                        )
                        Text(
                            if (applying == preset.name) "Setting…" else preset.name,
                            color = palette.label, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }

        IOSSection {
            IOSRow(
                "Go to Home Screen", Icons.Filled.Wallpaper, IOSColors.Teal, chevron = true, divider = false,
                onClick = {
                    context.open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
            )
        }

        val version = remember {
            runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
        }
        Text(
            "iOSify $version", color = palette.secondaryLabel, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        )
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun SegmentedControl(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val palette = LocalIOSPalette.current
    Row(
        Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0x1F767680))
            .padding(2.dp)
    ) {
        options.forEachIndexed { i, label ->
            val isSelected = i == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (isSelected) palette.cell else Color.Transparent)
                    .then(if (isSelected) Modifier.border(0.5.dp, Color(0x0A000000), RoundedCornerShape(7.dp)) else Modifier)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, color = palette.label, fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun WallpaperPreview(preset: WallpaperMaker.Preset, modifier: Modifier = Modifier) {
    val colors = WallpaperMaker.blobColors(preset)
    Canvas(modifier.size(width = 66.dp, height = 132.dp).clip(RoundedCornerShape(12.dp))) {
        drawRect(Brush.verticalGradient(listOf(Color(preset.top), Color(preset.bottom))))
        WallpaperMaker.blobs.zip(colors).forEach { (blob, color) ->
            val center = Offset(size.width * blob.first, size.height * blob.second)
            val r = size.width * blob.third
            drawCircle(Brush.radialGradient(listOf(Color(color), Color.Transparent), center, r), r, center)
        }
    }
}
