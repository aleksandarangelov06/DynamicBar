package com.alek.dynamicbar.service

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.alek.dynamicbar.island.AudioOutput
import com.alek.dynamicbar.island.ConnectedDevice
import com.alek.dynamicbar.island.IslandController
import com.alek.dynamicbar.island.OutputKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Follows the phone's audio outputs: which one music plays through (for the expanded music
 * island) and when Bluetooth headphones or speakers connect (for the connect banner).
 *
 * Needs no permission. With "Nearby devices" (BLUETOOTH_CONNECT) it also reads the device's
 * battery level, which Android only shares with apps that have it.
 */
object AudioRoutes {

    private const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

    private val _output = MutableStateFlow(AudioOutput("This phone", OutputKind.Phone))
    /** Where music plays right now, if it plays on this phone. */
    val output: StateFlow<AudioOutput> = _output.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var audio: AudioManager? = null
    /** Bluetooth devices already connected, by address, so each connection only pops up once. */
    private val known = mutableSetOf<String>()
    private var primed = false
    private var batteryRegistered = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            // The first call lists what was already connected; only later ones are new.
            val announce = primed
            primed = true
            for (d in added) {
                val kind = kindOf(d) ?: continue
                if (kind != OutputKind.Bluetooth && kind != OutputKind.Speaker) continue
                val key = d.address.ifBlank { d.productName.toString() }
                if (!known.add(key)) continue
                if (announce) {
                    IslandController.showDevice(
                        ConnectedDevice(key, d.productName.toString().ifBlank { "Bluetooth device" }, kind, batteryOf(d.address))
                    )
                }
            }
            refresh()
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            for (d in removed) known.remove(d.address.ifBlank { d.productName.toString() })
            refresh()
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = deviceExtra(intent) ?: return
            val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
            if (level in 0..100) IslandController.updateDeviceBattery(device.address, level)
        }
    }

    fun start(context: Context) {
        if (app != null) return
        val ctx = context.applicationContext
        app = ctx
        audio = ctx.getSystemService(AudioManager::class.java)
        primed = false
        known.clear()
        audio?.registerAudioDeviceCallback(callback, handler)
        enableBattery()
    }

    /** Starts listening for battery levels, once "Nearby devices" is allowed. Safe to call again. */
    fun enableBattery() {
        val ctx = app ?: return
        if (batteryRegistered || !hasBluetoothPermission(ctx)) return
        // Sent by the Bluetooth system service, so it must be allowed in from outside the app.
        ContextCompat.registerReceiver(
            ctx, batteryReceiver, IntentFilter(ACTION_BATTERY_LEVEL_CHANGED), ContextCompat.RECEIVER_EXPORTED,
        )
        batteryRegistered = true
    }

    fun stop() {
        val ctx = app ?: return
        audio?.unregisterAudioDeviceCallback(callback)
        if (batteryRegistered) runCatching { ctx.unregisterReceiver(batteryReceiver) }
        batteryRegistered = false
        app = null
        audio = null
    }

    fun hasBluetoothPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Media goes to the most recently preferred route Android would pick: Bluetooth, then wired, then the phone. */
    private fun refresh() {
        val devices = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val ranked = devices.mapNotNull { d -> kindOf(d)?.let { d to it } }
        val best = ranked.firstOrNull { it.second == OutputKind.Bluetooth || it.second == OutputKind.Speaker }
            ?: ranked.firstOrNull { it.second == OutputKind.Headphones }
        _output.value = best?.let { (d, kind) ->
            AudioOutput(d.productName.toString().ifBlank { if (kind == OutputKind.Headphones) "Headphones" else "Bluetooth" }, kind)
        } ?: AudioOutput("This phone", OutputKind.Phone)
    }

    private fun kindOf(d: AudioDeviceInfo): OutputKind? = when (d.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID -> OutputKind.Bluetooth
        AudioDeviceInfo.TYPE_BLE_HEADSET -> OutputKind.Bluetooth
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> OutputKind.Speaker
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET -> OutputKind.Headphones
        else -> null
    }

    /** Android keeps the battery level on the device object but only exposes it to system apps. */
    @SuppressLint("MissingPermission")
    private fun batteryOf(address: String): Int? {
        val ctx = app ?: return null
        if (!hasBluetoothPermission(ctx) || !BluetoothAdapter.checkBluetoothAddress(address)) return null
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return null
        return runCatching {
            val device = adapter.getRemoteDevice(address)
            (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as Int).takeIf { it in 0..100 }
        }.getOrNull()
    }

    private fun deviceExtra(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
}
