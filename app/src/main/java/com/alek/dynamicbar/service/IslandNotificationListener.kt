package com.alek.dynamicbar.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import com.alek.dynamicbar.island.IslandController
import com.alek.dynamicbar.island.MessageActions
import com.alek.dynamicbar.island.NotificationInfo
import com.alek.dynamicbar.settings.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Receives notifications for the island and owns [MediaSource], which needs this same permission. */
class IslandNotificationListener : NotificationListenerService() {

    private var media: MediaSource? = null

    /** Keys of notifications already shown, so silent updates to them don't pop up again. */
    private val seenKeys = LinkedHashSet<String>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        SettingsStore.init(this)
        instance = this
        _connected.value = true
        media = MediaSource(this, ComponentName(this, IslandNotificationListener::class.java)).also { it.start() }
        // Timers or navigation that were already running before the listener connected.
        runCatching { activeNotifications }.getOrNull().orEmpty().forEach { sbn ->
            LiveActivities.parse(this, sbn)?.let(IslandController::updateLive)
        }
    }

    override fun onListenerDisconnected() {
        media?.stop()
        media = null
        if (instance === this) instance = null
        _connected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        // Timers, alarms and navigation stay in the island while they run, instead of as banners.
        val live = if (sbn.packageName != packageName) LiveActivities.parse(this, sbn) else null
        if (live != null) {
            IslandController.updateLive(live)
            return
        }
        IslandController.removeLive(sbn.key)

        val settings = SettingsStore.current
        if (!settings.showNotifications) return
        // Without pop-up control, notifications would show twice, so stay out of the way unless asked.
        if (!SystemPopups.canControl(this) && !settings.showWithoutPopupSetup) return
        if (!shouldShow(sbn, rankingMap)) return

        val n = sbn.notification
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        IslandController.showNotification(
            NotificationInfo(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName(sbn.packageName),
                title = title.ifBlank { appName(sbn.packageName) },
                text = text,
                icon = iconFor(sbn),
                contentIntent = n.contentIntent,
                autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0,
                // The island shows over the lock screen, where anyone could press the buttons.
                actions = if (getSystemService(KeyguardManager::class.java).isDeviceLocked) MessageActions()
                else MessageButtons.of(n),
            )
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        seenKeys.remove(sbn.key)
        IslandController.onNotificationRemoved(sbn.key)
    }

    private fun shouldShow(sbn: StatusBarNotification, rankingMap: RankingMap): Boolean {
        val n = sbn.notification
        if (sbn.packageName == packageName) return false
        if (sbn.isOngoing) return false
        if (IslandController.wasJustHandled(sbn.key) || MessageButtons.lastIsMine(n)) return false
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return false
        if (n.category in IGNORED_CATEGORIES) return false

        val ranking = Ranking()
        if (rankingMap.getRanking(sbn.key, ranking)) {
            if (!ranking.matchesInterruptionFilter()) return false // Do Not Disturb
            if (ranking.isAmbient) return false // silent notifications
            if (ranking.importance < NotificationManager.IMPORTANCE_DEFAULT) return false
        }

        // Updates to a notification we've already shown (progress, edits) shouldn't pop up again.
        val alreadySeen = !seenKeys.add(sbn.key)
        if (alreadySeen && n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0) return false
        while (seenKeys.size > 200) seenKeys.remove(seenKeys.first())
        return true
    }

    private fun appName(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun iconFor(sbn: StatusBarNotification): Bitmap? {
        val px = (40 * resources.displayMetrics.density).toInt()
        // A large icon is usually a contact photo, which reads better than the app icon.
        sbn.notification.getLargeIcon()?.loadDrawable(this)?.let { d ->
            return runCatching { d.toBitmap(px, px) }.getOrNull()
        }
        return runCatching {
            packageManager.getApplicationIcon(sbn.packageName).toBitmap(px, px)
        }.getOrNull()
    }

    companion object {
        private val IGNORED_CATEGORIES = setOf(
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_SYSTEM,
        )

        @Volatile
        private var instance: IslandNotificationListener? = null

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        fun cancel(key: String) {
            runCatching { instance?.cancelNotification(key) }
        }
    }
}
