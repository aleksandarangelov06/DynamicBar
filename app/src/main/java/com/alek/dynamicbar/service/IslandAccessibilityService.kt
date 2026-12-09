package com.alek.dynamicbar.service

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.alek.dynamicbar.island.BatteryInfo
import com.alek.dynamicbar.island.IslandController
import com.alek.dynamicbar.island.IslandOverlay
import com.alek.dynamicbar.island.NotificationInfo
import com.alek.dynamicbar.island.SystemActions
import com.alek.dynamicbar.settings.SettingsStore
import com.alek.dynamicbar.ui.MainActivity
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hosts the island. Accessibility is used only to draw over the status bar and receive taps;
 * the service does not read screen content (canRetrieveWindowContent is false).
 */
class IslandAccessibilityService : AccessibilityService(), SystemActions {

    private var overlay: IslandOverlay? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    val charging = plugged && status != BatteryManager.BATTERY_STATUS_DISCHARGING
                    if (level >= 0) {
                        IslandController.updateBattery(BatteryInfo(level * 100 / scale.coerceAtLeast(1), charging))
                    }
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    val current = latestBattery()
                    IslandController.updateBattery(current.copy(charging = true))
                    IslandController.showCharging()
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    IslandController.updateBattery(latestBattery().copy(charging = false))
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        SettingsStore.init(this)
        overlay = IslandOverlay(this).also { it.attach() }
        IslandController.systemActions = this

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(this, batteryReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        IslandController.updateBattery(latestBattery())
        _running.value = true

        // Only hide Android's pop-ups while the island is actually able to show notifications.
        scope.launch {
            combine(
                SettingsStore.settings, IslandNotificationListener.connected, SystemPopups.recheck,
            ) { s, connected, _ ->
                s.showNotifications && s.hideSystemPopups && connected
            }.collect { SystemPopups.setSuppressed(this@IslandAccessibilityService, it) }
        }
    }

    private val scope = MainScope()

    private fun latestBattery(): BatteryInfo {
        val bm = getSystemService(BatteryManager::class.java)
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        return BatteryInfo(level, bm.isCharging)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onConfigurationChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _running.value = false
        scope.cancel()
        SystemPopups.setSuppressed(this, false) // give Android its pop-ups back
        runCatching { unregisterReceiver(batteryReceiver) }
        if (IslandController.systemActions === this) IslandController.systemActions = null
        overlay?.detach()
        overlay = null
        super.onDestroy()
    }

    // ---- SystemActions ----

    override fun openNotificationShade() {
        performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    }

    override fun openSettingsApp() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    override fun openNotification(info: NotificationInfo) {
        val pi = info.contentIntent
        var launched = false
        if (pi != null) {
            launched = runCatching {
                val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                        .toBundle()
                } else null
                pi.send(this, 0, null, null, null, null, options)
            }.isSuccess
        }
        if (!launched) {
            packageManager.getLaunchIntentForPackage(info.packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ?.let { runCatching { startActivity(it) } }
        }
        if (info.autoCancel) IslandNotificationListener.cancel(info.key)
    }

    override fun hapticTick() {
        overlay?.hapticTick()
    }

    companion object {
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
