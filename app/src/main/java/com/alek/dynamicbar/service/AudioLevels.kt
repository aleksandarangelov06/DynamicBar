package com.alek.dynamicbar.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Listens to what the phone is playing so the equalizer can move with the music.
 *
 * With the audio permission it reads the output mix through [Visualizer] and splits it into
 * [BANDS] frequency bands ([synced] is true). Without it, it can only tell whether music is
 * playing at all, via [AudioManager.isMusicActive], so the bars still stop when it goes quiet.
 *
 * Only runs while someone holds it: the equalizer calls [acquire] when it appears and
 * [release] when it leaves the screen. Everything runs on the main thread.
 */
object AudioLevels {
    const val BANDS = 4

    /** Band edges in Hz, low to high. */
    private val EDGES_HZ = floatArrayOf(40f, 250f, 1000f, 4000f, 12000f)
    private const val POLL_MS = 400L
    /** How long the output must stay silent before the bars settle. */
    private const val QUIET_MS = 800L
    /** Below this summed magnitude the output counts as silent. */
    private const val SILENCE = 1.5f
    /** Each band's loudest recent value fades by this much per capture (about 20 a second). */
    private const val PEAK_DECAY = 0.985f
    /** Keeps quiet hiss from being stretched to full height. */
    private const val MIN_PEAK = 6f

    private val _levels = MutableStateFlow(FloatArray(BANDS))
    /** Loudness per band, 0 to 1, low to high. Only moves while [synced]. */
    val levels: StateFlow<FloatArray> = _levels

    private val _synced = MutableStateFlow(false)
    /** True when [levels] follows the actual audio. */
    val synced: StateFlow<Boolean> = _synced

    private val _soundOn = MutableStateFlow(false)
    /** Whether anything is audibly playing right now. */
    val soundOn: StateFlow<Boolean> = _soundOn

    private val handler = Handler(Looper.getMainLooper())
    private var users = 0
    private var visualizer: Visualizer? = null
    private var audio: AudioManager? = null
    private val peaks = FloatArray(BANDS) { MIN_PEAK }
    private var lastLoud = 0L

    private val poll = object : Runnable {
        override fun run() {
            _soundOn.value = if (visualizer != null) {
                SystemClock.elapsedRealtime() - lastLoud < QUIET_MS
            } else {
                audio?.isMusicActive == true
            }
            handler.postDelayed(this, POLL_MS)
        }
    }

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun acquire(context: Context) {
        if (users++ > 0) return
        val app = context.applicationContext
        audio = app.getSystemService(AudioManager::class.java)
        if (hasPermission(app)) visualizer = runCatching { createVisualizer() }.getOrNull()
        _synced.value = visualizer != null
        peaks.fill(MIN_PEAK)
        poll.run()
    }

    fun release() {
        if (users == 0 || --users > 0) return
        handler.removeCallbacks(poll)
        visualizer?.let { v -> runCatching { v.setEnabled(false); v.release() } }
        visualizer = null
        _synced.value = false
        _soundOn.value = false
        _levels.value = FloatArray(BANDS)
    }

    private fun createVisualizer(): Visualizer {
        val v = Visualizer(0) // 0 = everything the phone is playing
        try {
            v.setCaptureSize(Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024))
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit
                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft != null) onFft(fft, samplingRate)
                    }
                },
                Visualizer.getMaxCaptureRate(), false, true,
            )
            check(v.setEnabled(true) == Visualizer.SUCCESS)
            return v
        } catch (e: Throwable) {
            v.release()
            throw e
        }
    }

    /** [samplingRate] is in milliHertz. [fft] holds DC and Nyquist, then real/imaginary pairs. */
    private fun onFft(fft: ByteArray, samplingRate: Int) {
        val bins = fft.size / 2
        val binHz = samplingRate / 1000f / fft.size
        if (bins < 2 || binHz <= 0f) return

        val raw = FloatArray(BANDS)
        for (b in 0 until BANDS) {
            val lo = max(1, (EDGES_HZ[b] / binHz).toInt())
            val hi = min(bins - 1, max(lo, (EDGES_HZ[b + 1] / binHz).toInt()))
            var sum = 0f
            for (k in lo..hi) sum += hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
            raw[b] = sum / (hi - lo + 1)
        }

        if (raw.sum() < SILENCE) {
            _levels.value = FloatArray(BANDS)
            return
        }
        lastLoud = SystemClock.elapsedRealtime()
        // Scale each band against its own recent peak, so quiet songs and loud ones both fill the bars.
        _levels.value = FloatArray(BANDS) { b ->
            peaks[b] = max(raw[b], max(MIN_PEAK, peaks[b] * PEAK_DECAY))
            (raw[b] / peaks[b]).coerceIn(0f, 1f)
        }
    }
}
