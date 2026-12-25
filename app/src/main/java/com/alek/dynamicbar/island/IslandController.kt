package com.alek.dynamicbar.island

import android.app.PendingIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alek.dynamicbar.settings.IslandSettings
import com.alek.dynamicbar.settings.SettingsStore
import android.os.SystemClock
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
 * The island's brain. Event sources (battery, media, notifications, Bluetooth) push into it,
 * and it decides what the island shows. Everything runs on the main thread.
 *
 * Priority, highest first:
 *  1. A ringing alarm, finished timer or incoming call (opens by itself, with its buttons).
 *     Swiping up on a call shrinks it to the pill.
 *  2. A reply being typed. Notifications arriving meanwhile wait until it's done.
 *  3. Expanded (the user tapped the island). With several activities running, swiping
 *     sideways switches between them.
 *  4. A short-lived event: notification banner, charging, or a Bluetooth device connecting
 *  5. Settings preview (while adjusting size and position)
 *  6. Ongoing activities: calls, navigation, deliveries, timers and stopwatches, then music. The first one fills
 *     the pill; the rest are reached by expanding it.
 *  7. Hidden
 *
 * To add a new kind of event later: add an [IslandContent] type, a [Transient] for it,
 * a show function here, and its layout in IslandUi.kt.
 */
object IslandController {

    private sealed interface Transient {
        data object Charging : Transient
        /** Newest first. */
        data class Notifications(val stack: List<NotificationInfo>) : Transient
        data class Device(val device: ConnectedDevice) : Transient
    }

    private data class Inputs(
        val battery: BatteryInfo = BatteryInfo(),
        val media: MediaInfo? = null,
        val musicVisible: Boolean = false,
        /** Live activities by notification key, in the order they started. */
        val live: Map<String, LiveActivity> = emptyMap(),
        val transient: Transient? = null,
        /** The message being replied to, while the reply box is open. */
        val replyingTo: NotificationInfo? = null,
        val expanded: Boolean = false,
        /** Which ongoing activity to expand ([Ongoing.id]); null means the main one. */
        val expandedId: String? = null,
        /**
         * The activity the user last switched to ([Ongoing.id]). It stays on the pill and opens
         * first until it ends; null means the usual order.
         */
        val selectedId: String? = null,
        val previewPinned: Boolean = false,
        /** An incoming call the user swiped away, so it rings on the pill instead of open. */
        val shrunkCall: String? = null,
    )

    private val scope = MainScope()
    private val inputs = MutableStateFlow(Inputs())

    private var transientJob: Job? = null
    private var musicHideJob: Job? = null

    var mediaActions: MediaActions? = null
    var systemActions: SystemActions? = null

    val content: StateFlow<IslandContent> =
        combine(inputs, SettingsStore.settings, ::derive)
            .stateIn(scope, SharingStarted.Eagerly, IslandContent.Hidden)

    private val KIND_ORDER = listOf(
        LiveActivity.Kind.Alarm, LiveActivity.Kind.Call, LiveActivity.Kind.Navigation, LiveActivity.Kind.Delivery,
        LiveActivity.Kind.Timer, LiveActivity.Kind.Stopwatch,
    )

    private fun derive(i: Inputs, s: IslandSettings): IslandContent {
        if (!s.islandEnabled) return IslandContent.Hidden

        val media = i.media?.takeIf { s.showMusic }
        val live = i.live.values
            .filter {
                when (it.kind) {
                    LiveActivity.Kind.Navigation -> s.showNavigation
                    LiveActivity.Kind.Call -> s.showCalls
                    LiveActivity.Kind.Delivery -> s.showDeliveries
                    else -> s.showTimers
                }
            }
            .sortedBy { KIND_ORDER.indexOf(it.kind) }

        // A ringing alarm or call needs its buttons right away.
        live.firstOrNull { it.kind == LiveActivity.Kind.Alarm || it.ringing && it.key != i.shrunkCall }
            ?.let { return IslandContent.LiveExpanded(it) }

        i.replyingTo?.let { return IslandContent.NotificationReply(it) }

        val ongoing = buildList<Ongoing> {
            live.forEach { add(Ongoing.Live(it)) }
            if (media != null && i.musicVisible) add(Ongoing.Music(media))
        }
        // The one the user switched to, if it's still going; otherwise the first in priority order.
        val main = ongoing.firstOrNull { it.id == i.selectedId } ?: ongoing.firstOrNull()

        if (i.expanded) {
            val target = ongoing.firstOrNull { it.id == i.expandedId }
                ?: main
                ?: media?.let { Ongoing.Music(it) }
            val switcher = if (ongoing.size > 1 && ongoing.any { it.id == target?.id }) ongoing else emptyList()
            return when (target) {
                is Ongoing.Music -> IslandContent.MusicExpanded(target.media, switcher)
                is Ongoing.Live -> IslandContent.LiveExpanded(target.activity, switcher)
                null -> IslandContent.StatusExpanded(i.battery)
            }
        }
        when (val t = i.transient) {
            is Transient.Notifications ->
                return IslandContent.NotificationBanner(t.stack.first(), t.stack.drop(1))
            is Transient.Device -> return IslandContent.DeviceBanner(t.device)
            Transient.Charging -> return IslandContent.ChargingCompact(i.battery)
            null -> Unit
        }
        if (i.previewPinned) {
            return if (media != null) IslandContent.MusicCompact(media)
            else IslandContent.ChargingCompact(i.battery)
        }
        return when (main) {
            is Ongoing.Music -> IslandContent.MusicCompact(main.media)
            is Ongoing.Live -> IslandContent.LiveCompact(main.activity)
            null -> IslandContent.Hidden
        }
    }

    // ---- Battery ----

    fun updateBattery(info: BatteryInfo) = inputs.update { it.copy(battery = info) }

    fun showCharging(force: Boolean = false) {
        val s = SettingsStore.current
        if (!s.showCharging && !force) return
        showTransient(Transient.Charging, s.chargingSeconds * 1000L)
    }

    // ---- Notifications ----

    /** Shows a notification. Ones arriving while a banner is up stack behind it instead of replacing it. */
    fun showNotification(info: NotificationInfo) {
        inputs.update { it.copy(expanded = false) }
        val waiting = (inputs.value.transient as? Transient.Notifications)?.stack.orEmpty()
        val stack = (listOf(info) + waiting.filter { it.key != info.key }).take(MAX_STACK)
        showStack(stack)
    }

    private fun showStack(stack: List<NotificationInfo>) {
        if (inputs.value.replyingTo != null) {
            // Out of sight behind the reply box, so its time only starts once that closes.
            transientJob?.cancel()
            inputs.update { it.copy(transient = Transient.Notifications(stack)) }
        } else {
            showTransient(Transient.Notifications(stack), SettingsStore.current.notificationSeconds * 1000L)
        }
    }

    fun onNotificationRemoved(key: String) {
        removeLive(key)
        val t = inputs.value.transient as? Transient.Notifications ?: return
        val rest = t.stack.filter { it.key != key }
        if (rest.size == t.stack.size) return
        if (rest.isEmpty()) dismissTransient() else inputs.update { it.copy(transient = Transient.Notifications(rest)) }
    }

    private const val MAX_STACK = 10

    // ---- Message buttons ----

    /** What's typed in the reply box. Kept here so a ringing alarm taking over doesn't lose it. */
    var replyDraft by mutableStateOf("")
    var replyFailed by mutableStateOf(false)
        private set

    fun like(info: NotificationInfo) = pressMessageButton(info, info.actions.like)

    fun markRead(info: NotificationInfo) = pressMessageButton(info, info.actions.markRead)

    private fun pressMessageButton(info: NotificationInfo, intent: PendingIntent?) {
        systemActions?.runAction(intent ?: return)
        systemActions?.hapticTick()
        markHandled(info.key)
        val rest = waitingWithout(info.key)
        if (rest.isEmpty()) dismissTransient() else showStack(rest)
    }

    fun startReply(info: NotificationInfo) {
        if (info.actions.reply == null) return
        val rest = waitingWithout(info.key)
        transientJob?.cancel()
        replyDraft = ""
        replyFailed = false
        inputs.update {
            it.copy(
                replyingTo = info,
                expanded = false,
                transient = if (rest.isEmpty()) null else Transient.Notifications(rest),
            )
        }
        systemActions?.hapticTick()
    }

    fun sendReply() {
        val info = inputs.value.replyingTo ?: return
        val reply = info.actions.reply ?: return
        val text = replyDraft.trim()
        if (text.isEmpty()) return
        if (systemActions?.sendReply(reply, text) != true) {
            replyFailed = true // keep the box open, so what was typed isn't lost
            return
        }
        systemActions?.hapticTick()
        markHandled(info.key)
        closeReply()
    }

    fun closeReply() {
        if (inputs.value.replyingTo == null) return
        inputs.update { it.copy(replyingTo = null) }
        replyDraft = ""
        replyFailed = false
        // Whatever came in while typing gets its turn now.
        (inputs.value.transient as? Transient.Notifications)?.let { showStack(it.stack) }
    }

    /** Nobody should be able to answer messages from a banner left over on the lock screen. */
    fun onScreenOff() {
        closeReply()
        if (inputs.value.transient is Transient.Notifications) dismissTransient()
    }

    private fun waitingWithout(key: String): List<NotificationInfo> =
        (inputs.value.transient as? Transient.Notifications)?.stack.orEmpty().filter { it.key != key }

    private var handledKey: String? = null
    private var handledAt = 0L

    private fun markHandled(key: String) {
        handledKey = key
        handledAt = SystemClock.elapsedRealtime()
    }

    /** Apps repost a message's notification right after a button on it is used; that isn't a new message. */
    fun wasJustHandled(key: String): Boolean =
        key == handledKey && SystemClock.elapsedRealtime() - handledAt < 2_000

    // ---- Live activities ----

    fun updateLive(activity: LiveActivity) = inputs.update { it.copy(live = it.live + (activity.key to activity)) }

    fun removeLive(key: String) {
        if (key !in inputs.value.live) return
        inputs.update {
            it.copy(
                live = it.live - key,
                expanded = it.expanded && it.expandedId != key,
                expandedId = it.expandedId.takeIf { id -> id != key },
                selectedId = it.selectedId.takeIf { id -> id != key },
                shrunkCall = it.shrunkCall.takeIf { id -> id != key },
            )
        }
    }

    fun runAction(action: LiveAction) {
        systemActions?.runAction(action.intent)
        systemActions?.hapticTick()
    }

    fun openLive(activity: LiveActivity) {
        systemActions?.openApp(activity.packageName, activity.contentIntent)
        collapse()
    }

    // ---- Bluetooth ----

    fun showDevice(device: ConnectedDevice) {
        if (!SettingsStore.current.showDevices) return
        showTransient(Transient.Device(device), 4_000)
    }

    /** Battery often arrives a moment after connecting: update the banner if it's still up. */
    fun updateDeviceBattery(address: String, battery: Int) {
        val t = inputs.value.transient as? Transient.Device ?: return
        if (t.device.address != address) return
        inputs.update { it.copy(transient = Transient.Device(t.device.copy(battery = battery))) }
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
            hideMusic()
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
            hideMusic()
        }
    }

    /** Music leaves the island; if the user had switched to it, the usual order comes back. */
    private fun hideMusic() = inputs.update {
        it.copy(musicVisible = false, selectedId = it.selectedId.takeIf { id -> id != "music" })
    }

    // ---- Expand / collapse ----

    /** Opens the island. It stays open until the user taps it, swipes it up or touches outside it. */
    fun expand(id: String? = null) {
        val wasExpanded = inputs.value.expanded
        inputs.update { it.copy(expanded = true, expandedId = id) }
        if (!wasExpanded) systemActions?.hapticTick()
    }

    fun collapse() {
        inputs.update { it.copy(expanded = false, expandedId = null) }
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
            is IslandContent.LiveExpanded -> when {
                c.activity.ringing -> openLive(c.activity)
                c.activity.kind != LiveActivity.Kind.Alarm -> collapse()
            }
            is IslandContent.MusicExpanded, is IslandContent.StatusExpanded -> collapse()
            is IslandContent.NotificationReply -> Unit
            else -> expand()
        }
    }

    /** One of the activity icons at the top of the expanded island: shows that activity. */
    fun showActivity(o: Ongoing) = select(o.id)

    /** Shows [id] now, and keeps it on the pill after the island closes. */
    private fun select(id: String) {
        inputs.update { it.copy(selectedId = id) }
        expand(id)
    }

    /**
     * A sideways swipe on the island: [step] 1 for the next one, -1 for the previous. Switches
     * activities when several are open to switch between; otherwise it skips songs.
     */
    fun onSwipeSideways(step: Int) {
        val c = content.value
        if (c is IslandContent.MusicCompact || c is IslandContent.MusicExpanded && c.switcher.size < 2) skipSong(step)
        else switchActivity(step)
    }

    /** [step] 1 for the next song, -1 for the previous. */
    fun skipSong(step: Int) {
        if (step > 0) next() else previous()
        systemActions?.hapticTick()
    }

    private fun switchActivity(step: Int) {
        val (currentId, list) = when (val c = content.value) {
            is IslandContent.MusicExpanded -> "music" to c.switcher
            is IslandContent.LiveExpanded -> c.activity.key to c.switcher
            else -> return
        }
        if (list.size < 2) return
        val index = list.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        select(list[(index + step).mod(list.size)].id)
        systemActions?.hapticTick()
    }

    fun onLongPress() {
        if (content.value is IslandContent.NotificationReply) return
        collapse()
        systemActions?.hapticTick()
        systemActions?.openSettingsApp()
    }

    fun onSwipeDown() {
        when (content.value) {
            IslandContent.Hidden, is IslandContent.ChargingCompact, is IslandContent.MusicCompact,
            is IslandContent.LiveCompact, is IslandContent.DeviceBanner -> systemActions?.openNotificationShade()
            else -> Unit
        }
    }

    fun onSwipeUp() {
        when (val c = content.value) {
            is IslandContent.NotificationBanner, is IslandContent.DeviceBanner -> dismissTransient()
            is IslandContent.NotificationReply -> closeReply()
            is IslandContent.LiveExpanded -> if (c.activity.kind != LiveActivity.Kind.Alarm) {
                if (c.activity.ringing) inputs.update { it.copy(shrunkCall = c.activity.key) }
                collapse()
            }
            is IslandContent.MusicExpanded, is IslandContent.StatusExpanded -> collapse()
            else -> Unit
        }
    }

    fun onOutsideTouch() {
        if (inputs.value.expanded) collapse()
    }

    // ---- Media controls from the expanded island ----

    fun playPause() { mediaActions?.playPause() }
    fun next() { mediaActions?.next() }
    fun previous() { mediaActions?.previous() }
    fun seekTo(ms: Long) { mediaActions?.seekTo(ms) }
    fun showVolume() { mediaActions?.showVolume() }

    /** Opens the app that's playing (Spotify, YouTube...) and closes the island. */
    fun openPlayer(media: MediaInfo) {
        systemActions?.openApp(media.packageName, media.sessionActivity)
        collapse()
    }

    /** Opens Android's output picker for the playing app. */
    fun switchOutput(media: MediaInfo) {
        collapse()
        systemActions?.openOutputSwitcher(media.packageName)
    }
}
