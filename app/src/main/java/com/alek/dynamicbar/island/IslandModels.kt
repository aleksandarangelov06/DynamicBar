package com.alek.dynamicbar.island

import android.app.PendingIntent
import android.graphics.Bitmap
import android.os.SystemClock

data class BatteryInfo(val level: Int = 100, val charging: Boolean = false)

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

/** What the island is showing right now. Each type has its own size and layout. */
sealed interface IslandContent {
    data object Hidden : IslandContent
    data class ChargingCompact(val battery: BatteryInfo) : IslandContent
    data class MusicCompact(val media: MediaInfo) : IslandContent
    data class NotificationBanner(val info: NotificationInfo) : IslandContent
    data class MusicExpanded(val media: MediaInfo) : IslandContent
    data class StatusExpanded(val battery: BatteryInfo) : IslandContent

    val isExpanded: Boolean get() = this is MusicExpanded || this is StatusExpanded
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
    fun hapticTick()
}
