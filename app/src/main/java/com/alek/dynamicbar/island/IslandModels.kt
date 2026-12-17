package com.alek.dynamicbar.island

import android.app.PendingIntent
import android.graphics.Bitmap
import android.os.SystemClock

data class BatteryInfo(
    val level: Int = 100,
    val charging: Boolean = false,
    /** Minutes until full while charging, or until empty on battery; null when unknown. */
    val minutesLeft: Int? = null,
)

data class MediaInfo(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    /** Vibrant color pulled from the album art, used when the accent is set to "Album art". */
    val artColor: Int?,
    val isPlaying: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val positionUpdateTime: Long,
    val speed: Float,
    val packageName: String,
    /** The player's own "open me" link (its now-playing screen), if it offers one. */
    val sessionActivity: PendingIntent? = null,
    /** Playing on another device (a Chromecast, a TV) rather than through this phone. */
    val isRemote: Boolean = false,
) {
    /** Current playback position, extrapolated from the last update while playing. */
    fun currentPosition(): Long {
        val base = if (isPlaying) {
            positionMs + ((SystemClock.elapsedRealtime() - positionUpdateTime) * speed).toLong()
        } else positionMs
        return if (durationMs > 0) base.coerceIn(0, durationMs) else base.coerceAtLeast(0)
    }
}

data class NotificationInfo(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val contentIntent: PendingIntent?,
    val autoCancel: Boolean,
)

/**
 * Something that keeps going in another app and is mirrored in the island, read from that
 * app's ongoing notification: a timer, a stopwatch, a ringing alarm, or turn-by-turn directions.
 */
data class LiveActivity(
    val key: String,
    val kind: Kind,
    val packageName: String,
    val title: String,
    val text: String,
    /** Extra line, such as the arrival time during navigation. */
    val subText: String,
    /** The app's own picture for it, such as Maps' turn arrow. */
    val icon: Bitmap?,
    /** Wall-clock time the chronometer counts to (timers) or from (stopwatches); null when paused. */
    val chronoBase: Long?,
    val countDown: Boolean,
    val actions: List<LiveAction>,
    val contentIntent: PendingIntent?,
) {
    enum class Kind { Timer, Stopwatch, Alarm, Navigation }
}

/** A button from the app's notification, such as Pause, Snooze or Stop. */
data class LiveAction(val title: String, val intent: PendingIntent)

enum class OutputKind { Phone, Headphones, Bluetooth, Speaker, Cast }

/** Where sound is playing right now. */
data class AudioOutput(val name: String, val kind: OutputKind)

/** A Bluetooth audio device that just connected. [battery] is null when it doesn't report one. */
data class ConnectedDevice(val address: String, val name: String, val kind: OutputKind, val battery: Int?)

/** One of the things the island can keep showing while it goes on: music or a live activity. */
sealed interface Ongoing {
    data class Music(val media: MediaInfo) : Ongoing
    data class Live(val activity: LiveActivity) : Ongoing

    /** Identifies it when picking which one to expand. */
    val id: String get() = when (this) {
        is Music -> "music"
        is Live -> activity.key
    }
}

/** What the island is showing right now. Each type has its own size and layout. */
sealed interface IslandContent {
    data object Hidden : IslandContent
    data class ChargingCompact(val battery: BatteryInfo) : IslandContent
    data class MusicCompact(val media: MediaInfo) : IslandContent
    data class LiveCompact(val activity: LiveActivity) : IslandContent
    data class DeviceBanner(val device: ConnectedDevice) : IslandContent
    /** The newest notification, with [stack] older ones still waiting behind it (newest first). */
    data class NotificationBanner(val info: NotificationInfo, val stack: List<NotificationInfo> = emptyList()) : IslandContent
    /**
     * [switcher] lists every ongoing activity, this one included, when there's more than one,
     * so the user can swipe between them. Empty otherwise.
     */
    data class MusicExpanded(val media: MediaInfo, val switcher: List<Ongoing> = emptyList()) : IslandContent
    data class LiveExpanded(val activity: LiveActivity, val switcher: List<Ongoing> = emptyList()) : IslandContent
    data class StatusExpanded(val battery: BatteryInfo) : IslandContent

    val isExpanded: Boolean get() = this is MusicExpanded || this is StatusExpanded || this is LiveExpanded
}

interface MediaActions {
    fun playPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
}

interface SystemActions {
    fun openNotificationShade()
    fun openSettingsApp()
    fun openNotification(info: NotificationInfo)
    /** Opens an app through [intent] if given, otherwise its launcher screen. */
    fun openApp(packageName: String, intent: PendingIntent?)
    /** Presses a notification's button (Pause, Snooze...). */
    fun runAction(intent: PendingIntent)
    /** Opens Android's output switcher for the app playing music, to move it to other speakers. */
    fun openOutputSwitcher(packageName: String)
    fun hapticTick()
}
