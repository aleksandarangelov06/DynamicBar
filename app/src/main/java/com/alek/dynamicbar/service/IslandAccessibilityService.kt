package com.alek.dynamicbar.service

import com.alek.dynamicbar.update.AppUpdater
import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.MediaRouter2
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.alek.dynamicbar.island.BatteryInfo
import com.alek.dynamicbar.island.IslandController
import com.alek.dynamicbar.island.IslandOverlay
import com.alek.dynamicbar.island.NotificationInfo
import com.alek.dynamicbar.island.ReplyAction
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
                        val percent = level * 100 / scale.coerceAtLeast(1)
                        val bm = getSystemService(BatteryManager::class.java)
                        IslandController.updateBattery(
                            BatteryInfo(percent, charging, BatteryEstimate.minutesLeft(bm, percent, charging))
                        )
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

    /** A downloaded automatic update installs once the phone is locked, so the island restarts unseen. */
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) return
            IslandController.onScreenOff()
            AppUpdater.installDownloadedSoon(context)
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
        ContextCompat.registerReceiver(
            this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        IslandController.updateBattery(latestBattery())
        AudioRoutes.start(this)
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
        val charging = bm.isCharging
        return BatteryInfo(level, charging, BatteryEstimate.minutesLeft(bm, level, charging))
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
        runCatching { unregisterReceiver(screenOffReceiver) }
        AudioRoutes.stop()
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
        overlay?.hideWhileLaunching()
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            overlay?.launchOptions(),
        )
    }

    override fun openNotification(info: NotificationInfo) {
        openApp(info.packageName, info.contentIntent)
        if (info.autoCancel) IslandNotificationListener.cancel(info.key)
    }

    override fun openApp(packageName: String, intent: PendingIntent?) {
        overlay?.hideWhileLaunching()
        val launched = intent != null && send(intent)
        if (!launched) {
            packageManager.getLaunchIntentForPackage(packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ?.let { runCatching { startActivity(it) } }
        }
    }

    override fun runAction(intent: PendingIntent) {
        send(intent)
    }

    override fun sendReply(reply: ReplyAction, text: String): Boolean {
        val results = Bundle()
        reply.inputs.filter { it.allowFreeFormInput }.forEach { results.putCharSequence(it.resultKey, text) }
        val filled = Intent()
        RemoteInput.addResultsToIntent(reply.inputs.toTypedArray(), filled, results)
        RemoteInput.setResultsSource(filled, RemoteInput.SOURCE_FREE_FORM_INPUT)
        return send(reply.intent, filled)
    }

    /** Sends a PendingIntent, allowed to open its app even though the island is in the background. */
    private fun send(pi: PendingIntent, fillIn: Intent? = null): Boolean = runCatching {
        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else null
        pi.send(this, 0, fillIn, null, null, null, options)
    }.isSuccess

    /**
     * Android's output switcher (the same one as the media player in Quick Settings), opened for
     * the app that's playing. SystemUI listens for this broadcast; Android 14 also has a public
     * way to open it, used if the broadcast can't be sent.
     */
    override fun openOutputSwitcher(packageName: String) {
        val intent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
            .setPackage("com.android.systemui")
            .putExtra("package_name", packageName)
        // A broadcast that nobody may receive fails silently, so check SystemUI accepts it first.
        val receiver = runCatching { packageManager.queryBroadcastReceivers(intent, 0) }.getOrNull()
            ?.firstOrNull()?.activityInfo
        val allowed = receiver != null && receiver.exported &&
            (receiver.permission == null || checkSelfPermission(receiver.permission) == PackageManager.PERMISSION_GRANTED)
        if (allowed && runCatching { sendBroadcast(intent) }.isSuccess) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            runCatching { MediaRouter2.getInstance(this).showSystemOutputSwitcher() }.getOrDefault(false)
        ) return
        runCatching {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun hapticTick() {
        overlay?.hapticTick()
    }

    companion object {
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
