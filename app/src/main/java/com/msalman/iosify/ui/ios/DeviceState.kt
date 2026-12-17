package com.msalman.iosify.ui.ios

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BatteryState(val level: Int = 100, val charging: Boolean = false)

data class NetState(
    val wifi: Boolean = false,
    val wifiLevel: Int = 3,
    val hasSim: Boolean = false,
    val cellLevel: Int = 0,
    val carrier: String = "",
)

@SuppressLint("DiscouragedApi", "InternalInsetResource")
fun statusBarHeightPx(context: Context): Int {
    val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
    return if (id > 0) context.resources.getDimensionPixelSize(id)
    else (24 * context.resources.displayMetrics.density).toInt()
}

/** Height of the real status bar, also where status bars are hidden or in overlay windows without insets. */
@Composable
fun rememberStatusBarHeight(): Dp {
    val context = LocalContext.current
    val density = LocalDensity.current
    return remember(context, density) { with(density) { statusBarHeightPx(context).toDp() } }
}

private fun formatTime(context: Context): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
}

/** Current time as iOS shows it in the status bar ("9:41", no AM/PM), updated on the minute. */
@Composable
fun rememberClockText(): State<String> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(formatTime(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            state.value = formatTime(context)
            val now = System.currentTimeMillis()
            delay(60_000 - now % 60_000 + 20)
        }
    }
    return state
}

@Composable
fun rememberBatteryState(): State<BatteryState> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(BatteryState()) }
    DisposableEffect(context) {
        fun read(intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0) state.value = BatteryState(level * 100 / scale, charging)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = read(intent)
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )?.let(::read)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return state
}

private fun wifiLevel(rssi: Int): Int = when {
    rssi == Int.MIN_VALUE || rssi == 0 -> 3
    rssi >= -60 -> 3
    rssi >= -72 -> 2
    else -> 1
}

@SuppressLint("MissingPermission")
@Composable
fun rememberNetState(): State<NetState> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(NetState()) }
    DisposableEffect(context) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val level = if (Build.VERSION.SDK_INT >= 29) wifiLevel(caps.signalStrength) else 3
                state.value = state.value.copy(wifi = wifi, wifiLevel = level)
            }

            override fun onLost(network: Network) {
                state.value = state.value.copy(wifi = false)
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(callback) } }
    }
    LaunchedEffect(context) {
        val tm = context.getSystemService(TelephonyManager::class.java)
        while (true) {
            if (tm != null) {
                val hasSim = runCatching { tm.simState == TelephonyManager.SIM_STATE_READY }.getOrDefault(false)
                val level = if (Build.VERSION.SDK_INT >= 28) {
                    runCatching { tm.signalStrength?.level ?: 0 }.getOrDefault(0)
                } else 4
                val carrier = runCatching { tm.networkOperatorName.orEmpty() }.getOrDefault("")
                state.value = state.value.copy(hasSim = hasSim, cellLevel = level, carrier = carrier)
            }
            delay(10_000)
        }
    }
    return state
}
