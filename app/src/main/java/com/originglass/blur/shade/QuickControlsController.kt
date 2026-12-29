package com.originglass.blur.shade

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.provider.Settings
import com.originglass.blur.shizuku.ShizukuBridge

class QuickControlsController(private val context: Context) {

    private val wifiManager = context.applicationContext.getSystemService(WifiManager::class.java)
    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val notificationManager = context.getSystemService(NotificationManager::class.java)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val cameraManager = context.getSystemService(CameraManager::class.java)

    @Volatile
    private var torchEnabled = false

    private val backCameraId: String? by lazy {
        try {
            cameraManager?.cameraIdList?.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                facing == CameraCharacteristics.LENS_FACING_BACK && hasFlash
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun isWifiOn(): Boolean = try {
        wifiManager?.isWifiEnabled == true
    } catch (_: Throwable) {
        false
    }

    fun isDataOn(): Boolean = try {
        Settings.Global.getInt(context.contentResolver, "mobile_data", 1) == 1
    } catch (_: Throwable) {
        false
    }

    fun isBluetoothOn(): Boolean = try {
        bluetoothManager?.adapter?.isEnabled == true
    } catch (_: Throwable) {
        false
    }

    fun isTorchOn(): Boolean = torchEnabled

    fun isAutoRotateOn(): Boolean = try {
        Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
    } catch (_: Throwable) {
        false
    }

    fun isDndOn(): Boolean = try {
        notificationManager?.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    } catch (_: Throwable) {
        false
    }

    fun toggleWifi(onDone: (Boolean) -> Unit) {
        val target = !isWifiOn()
        if (ShizukuBridge.isReady()) {
            ShizukuBridge.exec("svc wifi ${if (target) "enable" else "disable"}") {
                onDone(target)
            }
        } else {
            openSettingsFallback(Settings.Panel.ACTION_WIFI)
            onDone(isWifiOn())
        }
    }

    fun toggleData(onDone: (Boolean) -> Unit) {
        val target = !isDataOn()
        if (ShizukuBridge.isReady()) {
            ShizukuBridge.exec("svc data ${if (target) "enable" else "disable"}") {
                onDone(target)
            }
        } else {
            openSettingsFallback(Settings.ACTION_DATA_ROAMING_SETTINGS)
            onDone(isDataOn())
        }
    }

    fun toggleBluetooth(onDone: (Boolean) -> Unit) {
        val target = !isBluetoothOn()
        if (ShizukuBridge.isReady()) {
            ShizukuBridge.exec("cmd bluetooth_manager ${if (target) "enable" else "disable"}") {
                onDone(target)
            }
        } else {
            openSettingsFallback(Settings.ACTION_BLUETOOTH_SETTINGS)
            onDone(isBluetoothOn())
        }
    }

    fun toggleTorch(onDone: (Boolean) -> Unit) {
        val id = backCameraId
        if (id == null) {
            onDone(false)
            return
        }
        val target = !torchEnabled
        try {
            cameraManager?.setTorchMode(id, target)
            torchEnabled = target
        } catch (_: Throwable) {
        }
        onDone(torchEnabled)
    }

    fun toggleAutoRotate(onDone: (Boolean) -> Unit) {
        val target = !isAutoRotateOn()
        val valStr = if (target) "1" else "0"
        when {
            Settings.System.canWrite(context) -> {
                try {
                    Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (target) 1 else 0)
                } catch (_: Throwable) {}
                onDone(target)
            }
            ShizukuBridge.isReady() -> {
                ShizukuBridge.putSetting("system", "accelerometer_rotation", valStr) { _, _ ->
                    onDone(target)
                }
            }
            else -> {
                openSettingsFallback(Settings.ACTION_DISPLAY_SETTINGS)
                onDone(isAutoRotateOn())
            }
        }
    }

    fun toggleDnd(onDone: (Boolean) -> Unit) {
        val target = !isDndOn()
        when {
            notificationManager?.isNotificationPolicyAccessGranted == true -> {
                try {
                    notificationManager.setInterruptionFilter(
                        if (target) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                        else NotificationManager.INTERRUPTION_FILTER_ALL
                    )
                } catch (_: Throwable) {}
                onDone(target)
            }
            ShizukuBridge.isReady() -> {
                ShizukuBridge.exec("cmd notification set_dnd ${if (target) "priority" else "off"}") {
                    onDone(target)
                }
            }
            else -> {
                openSettingsFallback(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                onDone(isDndOn())
            }
        }
    }

    fun getBrightness(): Int = try {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
    } catch (_: Throwable) {
        128
    }

    fun setBrightness(value: Int) {
        val clamped = value.coerceIn(10, 255)
        if (Settings.System.canWrite(context)) {
            try {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, clamped)
            } catch (_: Throwable) {}
        } else if (ShizukuBridge.isReady()) {
            ShizukuBridge.exec("settings put system screen_brightness_mode 0 && settings put system screen_brightness $clamped")
        }
    }

    fun getMediaVolumePercent(): Int {
        val am = audioManager ?: return 50
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((cur * 100f) / max).toInt()
    }

    fun setMediaVolumePercent(percent: Int) {
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt()
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: Throwable) {
        }
    }

    private fun openSettingsFallback(action: String) {
        try {
            val intent = Intent(action).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }
}
