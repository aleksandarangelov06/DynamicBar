package com.alek.dynamicbar.service

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import com.alek.dynamicbar.island.LiveAction
import com.alek.dynamicbar.island.LiveActivity

/**
 * Recognises notifications that are really ongoing activities (timers, stopwatches,
 * ringing alarms, turn-by-turn navigation) so the island can show them live instead of as banners.
 */
object LiveActivities {

    private val NAVIGATION_APPS = setOf(
        "com.google.android.apps.maps",
        "com.waze",
        "com.here.app.maps",
        "com.sygic.aura",
        "net.osmand",
        "net.osmand.plus",
    )


    fun parse(context: Context, sbn: StatusBarNotification): LiveActivity? {
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val extras = n.extras
        val pkg = sbn.packageName
        val category = n.category
        val metric = metricOf(extras)
        val chronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || metric?.chronoBase != null
        val countDown = metric?.countDown ?: extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)

        val kind = when {
            // Ringing alarms and finished timers open a full-screen alarm page.
            category == Notification.CATEGORY_ALARM && n.fullScreenIntent != null -> LiveActivity.Kind.Alarm
            !sbn.isOngoing -> return null
            category == Notification.CATEGORY_NAVIGATION || pkg in NAVIGATION_APPS -> LiveActivity.Kind.Navigation
            // Running timers and stopwatches are left alone: Android already shows them in its own
            // status bar chip, so they stay ordinary notifications here.
            else -> return null
        }

        val title = text(extras, Notification.EXTRA_TITLE) ?: text(extras, Notification.EXTRA_TITLE_BIG)
            ?: metric?.label ?: ""
        val body = text(extras, Notification.EXTRA_TEXT) ?: text(extras, Notification.EXTRA_BIG_TEXT)
            ?: metric?.staticText ?: ""
        val sub = text(extras, Notification.EXTRA_SUB_TEXT) ?: ""
        if (title.isBlank() && body.isBlank() && !chronometer) return null

        return LiveActivity(
            key = sbn.key,
            kind = kind,
            packageName = pkg,
            title = title,
            text = body,
            subText = sub,
            icon = if (kind == LiveActivity.Kind.Navigation) largeIcon(context, n) else null,
            chronoBase = metric?.chronoBase ?: if (chronometer) n.`when` else null,
            countDown = countDown,
            actions = n.actions.orEmpty()
                .mapNotNull { a -> a.actionIntent?.let { LiveAction(a.title?.toString().orEmpty(), it) } }
                .filter { it.title.isNotBlank() }
                .take(3),
            contentIntent = n.contentIntent,
        )
    }

    /**
     * Android 16's "metric" notifications (Notification.MetricStyle), which the Pixel Clock uses for
     * timers and stopwatches. They leave the title and text empty and put each value in a list:
     * a label ("5m Timer") and a value that counts toward or away from a moment on the phone's
     * uptime clock (zeroElapsedRealtime).
     */
    private class Metric(val label: String?, val chronoBase: Long?, val countDown: Boolean?, val staticText: String?)

    private const val EXTRA_METRICS = "android.metrics"
    private const val EXTRA_METRICS_CRITICAL = "android.metrics.criticalIndex"

    private fun metricOf(extras: Bundle): Metric? {
        val list = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelableArrayList(EXTRA_METRICS, Bundle::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelableArrayList<Bundle>(EXTRA_METRICS)
            }
        }.getOrNull()
        if (list.isNullOrEmpty()) return null
        val item = list.getOrNull(extras.getInt(EXTRA_METRICS_CRITICAL, 0)) ?: list.first()
        val label = item.getCharSequence("label")?.toString()?.takeIf { it.isNotBlank() }
        val value = item.getBundle("value")

        @Suppress("DEPRECATION")
        val zero = (value?.get("zeroElapsedRealtime") as? Number)?.toLong()
        if (zero != null) {
            // Convert from the uptime clock to wall-clock time, which the chronometer code uses.
            val base = System.currentTimeMillis() + (zero - SystemClock.elapsedRealtime())
            return Metric(label, base, value.getBoolean("countDown", false), null)
        }
        // Paused, or a fixed number: show any duration it carries as text.
        @Suppress("DEPRECATION")
        val ms = value?.keySet()
            ?.firstOrNull { k -> k.contains("duration", true) || k.contains("millis", true) || k.contains("elapsed", true) }
            ?.let { k -> (value.get(k) as? Number)?.toLong() }
        return Metric(label, null, null, ms?.let(::formatDuration))
    }

    private fun formatDuration(ms: Long): String {
        val total = (ms.coerceAtLeast(0) + 999) / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun text(extras: android.os.Bundle, key: String): String? =
        extras.getCharSequence(key)?.toString()?.takeIf { it.isNotBlank() }

    private fun largeIcon(context: Context, n: Notification): Bitmap? {
        val px = (64 * context.resources.displayMetrics.density).toInt()
        return runCatching { n.getLargeIcon()?.loadDrawable(context)?.toBitmap(px, px) }.getOrNull()
    }

    /** "0.3 mi", "500 ft", "1.2 km": the distance to the next turn, if the text has one. */
    private val DISTANCE = Regex("""\b\d+(?:[.,]\d+)?\s?(?:ft|mi|yd|m|km)\b""", RegexOption.IGNORE_CASE)

    fun distanceIn(activity: LiveActivity): String? =
        DISTANCE.find(activity.title)?.value ?: DISTANCE.find(activity.text)?.value
}
