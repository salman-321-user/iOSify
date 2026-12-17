package com.msalman.iosify.overlay

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.KeyEvent
import android.widget.Toast
import com.msalman.iosify.data.AppRepository
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class CCState(
    val airplane: Boolean = false,
    val cellular: Boolean = false,
    val wifi: Boolean = false,
    val bluetooth: Boolean = false,
    val rotationLocked: Boolean = false,
    val dnd: Boolean = false,
    val musicActive: Boolean = false,
    val carrier: String = "",
)

/**
 * Everything Control Center can read and change. Where Android no longer lets apps flip a setting
 * themselves (Wi-Fi from Android 10, Bluetooth from 13, airplane mode always), the toggle returns
 * false and Control Center opens the matching system panel instead.
 */
class ControlActions(private val context: Context) {
    private val cr = context.contentResolver
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val camera = context.getSystemService(CameraManager::class.java)

    private val torchCameraId: String? = runCatching {
        camera?.cameraIdList?.firstOrNull {
            camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    @SuppressLint("DiscouragedApi")
    private val maxBrightness: Int = run {
        val res = Resources.getSystem()
        val id = res.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        if (id != 0) runCatching { res.getInteger(id) }.getOrDefault(255).coerceAtLeast(1) else 255
    }

    val canWriteSettings: Boolean get() = Settings.System.canWrite(context)

    fun snapshot() = CCState(
        airplane = Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
        cellular = mobileDataOn(),
        wifi = runCatching { wifi?.isWifiEnabled == true }.getOrDefault(false),
        bluetooth = bluetoothOn(),
        rotationLocked = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1) == 0,
        dnd = notifications?.currentInterruptionFilter.let {
            it != null && it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        },
        musicActive = audio?.isMusicActive == true,
        carrier = runCatching { telephony?.networkOperatorName.orEmpty() }.getOrDefault(""),
    )

    @SuppressLint("MissingPermission")
    private fun mobileDataOn(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 26) telephony?.isDataEnabled == true else false
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun bluetoothOn(): Boolean = runCatching {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
    }.getOrDefault(false)

    /** Brightness as a 0-1 slider position. Squared so the slider feels even, like iOS. */
    fun brightness(): Float {
        val b = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, maxBrightness / 2)
        return sqrt(b.toFloat() / maxBrightness).coerceIn(0f, 1f)
    }

    fun setBrightness(value: Float): Boolean {
        if (!canWriteSettings) return false
        return runCatching {
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (value * value * maxBrightness).roundToInt().coerceAtLeast(1))
        }.isSuccess
    }

    fun volume(): Float {
        val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: return 0f
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    fun setVolume(value: Float) {
        val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: return
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * max).roundToInt(), 0) }
    }

    fun toggleRotationLock(): Boolean {
        if (!canWriteSettings) return false
        val locked = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
        return runCatching { Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (locked) 1 else 0) }.isSuccess
    }

    fun toggleDnd(): Boolean {
        val nm = notifications ?: return false
        if (!nm.isNotificationPolicyAccessGranted) return false
        val on = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        return runCatching {
            nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        }.isSuccess
    }

    /** Only works before Android 10; later versions return false and the Wi-Fi panel opens instead. */
    @Suppress("DEPRECATION")
    fun toggleWifiDirect(): Boolean {
        if (Build.VERSION.SDK_INT >= 29) return false
        val wm = wifi ?: return false
        return runCatching { wm.setWifiEnabled(!wm.isWifiEnabled) }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun toggleBluetoothDirect(): Boolean {
        if (Build.VERSION.SDK_INT >= 33) return false
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        return runCatching { if (adapter.isEnabled) adapter.disable() else adapter.enable() }.getOrDefault(false)
    }

    val hasTorch: Boolean get() = torchCameraId != null

    fun setTorch(on: Boolean) {
        val id = torchCameraId ?: return
        runCatching { camera?.setTorchMode(id, on) }
    }

    fun registerTorch(onChange: (Boolean) -> Unit): CameraManager.TorchCallback {
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == torchCameraId) onChange(enabled)
            }
        }
        runCatching { camera?.registerTorchCallback(callback, Handler(Looper.getMainLooper())) }
        return callback
    }

    fun unregisterTorch(callback: CameraManager.TorchCallback) {
        runCatching { camera?.unregisterTorchCallback(callback) }
    }

    /** Play/pause, next and previous go to whichever app is playing, like headphone buttons. */
    fun mediaKey(code: Int) {
        val am = audio ?: return
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun intentWifi() = Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)
    fun intentBluetooth() = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    fun intentAirplane() = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
    fun intentMobileData() = Intent(
        if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_DATA_ROAMING_SETTINGS
    )
    fun intentWriteSettings() = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
    fun intentDndAccess() = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
    fun intentCast() = Intent(Settings.ACTION_CAST_SETTINGS)
    fun intentTimer() = Intent(if (Build.VERSION.SDK_INT >= 26) AlarmClock.ACTION_SHOW_TIMERS else AlarmClock.ACTION_SHOW_ALARMS)
    fun intentCamera() = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)

    fun start(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Not available on this phone", Toast.LENGTH_SHORT).show()
        }
    }

    /** Many phones don't register their calculator under the standard category, so fall back to the name. */
    fun openCalculator() {
        val selector = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(selector) }.isSuccess) return
        val app = AppRepository.apps.value.firstOrNull {
            it.component.packageName.contains("calculator", ignoreCase = true) ||
                it.label.contains("calculator", ignoreCase = true)
        }
        if (app != null) AppRepository.launch(context, app, null, null)
        else Toast.makeText(context, "No calculator app found", Toast.LENGTH_SHORT).show()
    }
}
