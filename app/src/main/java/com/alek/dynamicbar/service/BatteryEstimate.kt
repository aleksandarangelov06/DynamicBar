package com.alek.dynamicbar.service

import android.os.BatteryManager
import android.os.SystemClock

/**
 * How long the battery has left, in minutes, or null when there's no good answer yet.
 *
 * Charging uses Android's own "time until full" estimate. On battery, Android doesn't share its
 * estimate with other apps (Pixel's comes from Settings Intelligence), so this works it out from
 * how fast the level has been dropping over the last few hours.
 */
object BatteryEstimate {
    /** Only the last few hours of drain count, so it follows how the phone is being used now. */
    private const val WINDOW_MS = 3 * 60 * 60 * 1000L
    /** Needs at least this much drain before guessing, so one quick drop doesn't swing it. */
    private const val MIN_DROP = 2
    private const val MIN_ELAPSED_MS = 15 * 60 * 1000L

    /** (elapsedRealtime, level) each time the level dropped while on battery. */
    private val drops = ArrayDeque<Pair<Long, Int>>()
    private var lastLevel = -1

    fun minutesLeft(bm: BatteryManager, level: Int, charging: Boolean): Int? {
        val now = SystemClock.elapsedRealtime()
        if (charging) {
            drops.clear()
            lastLevel = -1
            val ms = bm.computeChargeTimeRemaining()
            return if (ms > 0) ((ms + 59_999) / 60_000).toInt() else null
        }

        // Timing starts at the first change seen: before that we don't know how long the
        // phone has been sitting at this level.
        if (level != lastLevel) {
            if (lastLevel != -1 && level > lastLevel) drops.clear() // charged in between
            if (lastLevel != -1) drops.addLast(now to level)
            lastLevel = level
        }
        while (drops.size > 2 && now - drops.first().first > WINDOW_MS) drops.removeFirst()

        val (startTime, startLevel) = drops.firstOrNull() ?: return null
        val drop = startLevel - level
        val elapsed = now - startTime
        if (drop < MIN_DROP || elapsed < MIN_ELAPSED_MS) return null
        val msPerPercent = elapsed.toDouble() / drop
        return (level * msPerPercent / 60_000).toInt()
    }
}
