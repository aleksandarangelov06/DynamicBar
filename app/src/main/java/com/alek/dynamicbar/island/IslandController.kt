package com.alek.dynamicbar.island

import com.alek.dynamicbar.settings.IslandSettings
import com.alek.dynamicbar.settings.SettingsStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The island's brain. Event sources (battery, media, notifications) push into it,
 * and it decides what the island shows. Everything runs on the main thread.
 *
 * Priority, highest first:
 *  1. Expanded (the user tapped the island)
 *  2. A short-lived event: notification banner or charging
 *  3. Settings preview (while adjusting size and position)
 *  4. Music while it plays
 *  5. Hidden
 *
 * To add a new kind of event later: add an [IslandContent] type, a [Transient] for it,
 * a show function here, and its layout in IslandUi.kt.
 */
object IslandController {

    private sealed interface Transient {
        data object Charging : Transient
        data class Notification(val info: NotificationInfo) : Transient
    }

    private data class Inputs(
        val battery: BatteryInfo = BatteryInfo(),
        val media: MediaInfo? = null,
        val musicVisible: Boolean = false,
        val transient: Transient? = null,
        val expanded: Boolean = false,
        val previewPinned: Boolean = false,
    )

    private val scope = MainScope()
    private val inputs = MutableStateFlow(Inputs())

    private var transientJob: Job? = null
    private var musicHideJob: Job? = null
    private var autoCollapseJob: Job? = null

    var mediaActions: MediaActions? = null
    var systemActions: SystemActions? = null

    val content: StateFlow<IslandContent> =
        combine(inputs, SettingsStore.settings, ::derive)
            .stateIn(scope, SharingStarted.Eagerly, IslandContent.Hidden)

    private fun derive(i: Inputs, s: IslandSettings): IslandContent {
        val media = i.media?.takeIf { s.showMusic }
        if (i.expanded) {
            return if (media != null) IslandContent.MusicExpanded(media)
            else IslandContent.StatusExpanded(i.battery)
        }
        when (val t = i.transient) {
            is Transient.Notification -> return IslandContent.NotificationBanner(t.info)
            Transient.Charging -> return IslandContent.ChargingCompact(i.battery)
            null -> Unit
        }
        if (i.previewPinned) {
            return if (media != null) IslandContent.MusicCompact(media)
            else IslandContent.ChargingCompact(i.battery)
        }
        if (media != null && i.musicVisible) return IslandContent.MusicCompact(media)
        return IslandContent.Hidden
    }

    // ---- Battery ----

    fun updateBattery(info: BatteryInfo) = inputs.update { it.copy(battery = info) }

    fun showCharging(force: Boolean = false) {
        val s = SettingsStore.current
        if (!s.showCharging && !force) return
        showTransient(Transient.Charging, s.chargingSeconds * 1000L)
    }

    // ---- Notifications ----

    fun showNotification(info: NotificationInfo) {
        inputs.update { it.copy(expanded = false) }
        autoCollapseJob?.cancel()
        showTransient(Transient.Notification(info), SettingsStore.current.notificationSeconds * 1000L)
    }

    fun onNotificationRemoved(key: String) {
        val t = inputs.value.transient
        if (t is Transient.Notification && t.info.key == key) dismissTransient()
    }

    private fun showTransient(t: Transient, durationMs: Long) {
        transientJob?.cancel()
        inputs.update { it.copy(transient = t) }
        transientJob = scope.launch {
            delay(durationMs)
            inputs.update { it.copy(transient = null) }
        }
    }

    fun dismissTransient() {
        transientJob?.cancel()
        inputs.update { it.copy(transient = null) }
    }

    // ---- Media ----

    fun updateMedia(media: MediaInfo?) {
        val prev = inputs.value.media
        inputs.update { it.copy(media = media) }

        if (media == null) {
            musicHideJob?.cancel()
            inputs.update { it.copy(musicVisible = false) }
            return
        }
        val started = media.isPlaying && (prev == null || !prev.isPlaying)
        val trackChanged = prev != null && (prev.title != media.title || prev.artist != media.artist)
        val paused = !media.isPlaying && prev?.isPlaying == true

        if (SettingsStore.current.keepMusicWhilePlaying) {
            if (media.isPlaying) {
                musicHideJob?.cancel()
                inputs.update { it.copy(musicVisible = true) }
            } else if (paused) {
                hideMusicAfter(8_000)
            }
        } else if (media.isPlaying && (started || trackChanged)) {
            inputs.update { it.copy(musicVisible = true) }
            hideMusicAfter(4_000)
        }
    }

    private fun hideMusicAfter(ms: Long) {
        musicHideJob?.cancel()
        musicHideJob = scope.launch {
            delay(ms)
            inputs.update { it.copy(musicVisible = false) }
        }
    }

    // ---- Expand / collapse ----

    fun expand() {
        val wasExpanded = inputs.value.expanded
        inputs.update { it.copy(expanded = true) }
        if (!wasExpanded) systemActions?.hapticTick()
        keepAlive()
    }

    fun collapse() {
        autoCollapseJob?.cancel()
        inputs.update { it.copy(expanded = false) }
    }

    /** Call on any interaction inside the expanded island to push back the auto-collapse. */
    fun keepAlive() {
        autoCollapseJob?.cancel()
        autoCollapseJob = scope.launch {
            delay(8_000)
            collapse()
        }
    }

    private var previewSwitchOn = false
    private var previewJob: Job? = null

    /** The "Show preview" switch: keeps the island visible until turned off. */
    fun setPreviewPinned(pinned: Boolean) {
        previewSwitchOn = pinned
        previewJob?.cancel()
        inputs.update { it.copy(previewPinned = pinned) }
    }

    /** Called while a size or position slider moves: show the island, then hide it 3s after the last change. */
    fun previewWhileAdjusting() {
        previewJob?.cancel()
        inputs.update { it.copy(previewPinned = true) }
        previewJob = scope.launch {
            delay(3_000)
            if (!previewSwitchOn) inputs.update { it.copy(previewPinned = false) }
        }
    }

    // ---- Gestures from the island ----

    fun onTap() {
        when (val c = content.value) {
            is IslandContent.NotificationBanner -> {
                dismissTransient()
                systemActions?.openNotification(c.info)
            }
            is IslandContent.MusicExpanded, is IslandContent.StatusExpanded -> collapse()
            else -> expand()
        }
    }

    fun onLongPress() {
        collapse()
        systemActions?.hapticTick()
        systemActions?.openSettingsApp()
    }

    fun onSwipeDown() {
        val c = content.value
        if (c is IslandContent.Hidden || c is IslandContent.ChargingCompact || c is IslandContent.MusicCompact) {
            systemActions?.openNotificationShade()
        }
    }

    fun onSwipeUp() {
        when (content.value) {
            is IslandContent.NotificationBanner -> dismissTransient()
            is IslandContent.MusicExpanded, is IslandContent.StatusExpanded -> collapse()
            else -> Unit
        }
    }

    fun onOutsideTouch() {
        if (content.value.isExpanded) collapse()
    }

    // ---- Media controls from the expanded island ----

    fun playPause() { mediaActions?.playPause(); keepAlive() }
    fun next() { mediaActions?.next(); keepAlive() }
    fun previous() { mediaActions?.previous(); keepAlive() }
    fun seekTo(ms: Long) { mediaActions?.seekTo(ms); keepAlive() }
}
