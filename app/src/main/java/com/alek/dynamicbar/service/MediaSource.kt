package com.alek.dynamicbar.service

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.scale
import androidx.palette.graphics.Palette
import com.alek.dynamicbar.island.IslandController
import com.alek.dynamicbar.island.MediaActions
import com.alek.dynamicbar.island.MediaInfo

/**
 * Follows the active media session (Spotify, YouTube Music, etc.) and pushes its state into the island.
 * Needs notification access, which is why the notification listener owns it.
 */
class MediaSource(private val context: Context, private val listener: ComponentName) : MediaActions {

    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null

    private var cachedArtSource: Bitmap? = null
    private var cachedArt: Bitmap? = null
    private var cachedColor: Int? = null

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // If ours paused, another app may have started playing.
            if (state?.state != PlaybackState.STATE_PLAYING) refreshSessions() else publish()
        }
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() = refreshSessions()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        pick(list.orEmpty())
    }

    fun start() {
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsListener, listener, handler)
            refreshSessions()
        }
        IslandController.mediaActions = this
    }

    fun stop() {
        runCatching { manager.removeOnActiveSessionsChangedListener(sessionsListener) }
        controller?.unregisterCallback(callback)
        controller = null
        if (IslandController.mediaActions === this) IslandController.mediaActions = null
        IslandController.updateMedia(null)
    }

    private fun refreshSessions() {
        val sessions = runCatching { manager.getActiveSessions(listener) }.getOrDefault(emptyList())
        pick(sessions)
    }

    private fun pick(sessions: List<MediaController>) {
        val best = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.sessionToken == controller?.sessionToken }
            ?: sessions.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = best
            best?.registerCallback(callback, handler)
        }
        publish()
    }

    private fun publish() {
        val c = controller
        val meta = c?.metadata
        if (c == null || meta == null) {
            IslandController.updateMedia(null)
            return
        }
        val state = c.playbackState
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val rawArt = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (rawArt !== cachedArtSource) {
            cachedArtSource = rawArt
            cachedArt = rawArt?.let(::shrink)
            cachedColor = cachedArt?.let(::accentFrom)
        }

        IslandController.updateMedia(
            MediaInfo(
                title = title,
                artist = artist,
                art = cachedArt,
                artColor = cachedColor,
                isPlaying = state?.state == PlaybackState.STATE_PLAYING,
                durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION),
                positionMs = state?.position ?: 0L,
                positionUpdateTime = state?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(),
                speed = state?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
                packageName = c.packageName,
                sessionActivity = c.sessionActivity,
                isRemote = c.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE,
            )
        )
    }

    private fun shrink(src: Bitmap): Bitmap {
        val max = 256
        if (src.width <= max && src.height <= max) return src
        val ratio = max.toFloat() / maxOf(src.width, src.height)
        return src.scale((src.width * ratio).toInt().coerceAtLeast(1), (src.height * ratio).toInt().coerceAtLeast(1))
    }

    /** A bright, saturated color from the art so the equalizer matches the song. */
    private fun accentFrom(bitmap: Bitmap): Int? {
        val palette = runCatching { Palette.from(bitmap).generate() }.getOrNull() ?: return null
        val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch
            ?: palette.dominantSwatch ?: return null
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(swatch.rgb, hsl)
        hsl[2] = hsl[2].coerceIn(0.55f, 0.75f) // readable on black
        return ColorUtils.HSLToColor(hsl).takeIf { Color.alpha(it) > 0 }
    }

    // ---- MediaActions ----

    override fun playPause() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    override fun next() { controller?.transportControls?.skipToNext() }

    override fun previous() { controller?.transportControls?.skipToPrevious() }

    override fun seekTo(positionMs: Long) { controller?.transportControls?.seekTo(positionMs) }

    override fun showVolume() {
        val c = controller
        if (c?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) {
            // Casting: the TV or speaker has its own volume.
            c.adjustVolume(AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        } else {
            context.getSystemService(AudioManager::class.java)
                .adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        }
    }
}
