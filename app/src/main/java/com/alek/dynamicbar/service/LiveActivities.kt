package com.alek.dynamicbar.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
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
 * ringing alarms, calls, deliveries, turn-by-turn navigation) so the island can show them live instead of as banners.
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

    /** Their ongoing notifications are always an order or a ride, even without a progress bar. */
    private val DELIVERY_APPS = setOf(
        "com.ubercab",
        "com.ubercab.eats",
        "me.lyft.android",
        "com.dd.doordash",
        "com.grubhub.android",
        "com.instacart.client",
        "com.postmates.android",
    )

    // Android's own names for these. Some are newer than the SDK the app builds with.
    private const val TEMPLATE_CALL = "android.app.Notification\$CallStyle"
    private const val TEMPLATE_PROGRESS = "android.app.Notification\$ProgressStyle"
    private const val EXTRA_CALL_TYPE = "android.callType"
    private const val CALL_TYPE_ONGOING = 2
    private const val EXTRA_CALL_PERSON = "android.callPerson"
    private const val EXTRA_ANSWER = "android.answerIntent"
    private const val EXTRA_DECLINE = "android.declineIntent"
    private const val EXTRA_HANG_UP = "android.hangUpIntent"
    private const val EXTRA_SEGMENTS = "android.progressSegments"
    private const val EXTRA_SHORT_TEXT = "android.shortCriticalText"

    fun parse(context: Context, sbn: StatusBarNotification): LiveActivity? {
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val extras = n.extras
        val pkg = sbn.packageName
        val category = n.category
        val metric = metricOf(extras)
        val chronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || metric?.chronoBase != null
        val countDown = metric?.countDown ?: extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)

        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        val isCall = template == TEMPLATE_CALL ||
            category == Notification.CATEGORY_CALL && (sbn.isOngoing || n.fullScreenIntent != null)

        val kind = when {
            isCall -> LiveActivity.Kind.Call
            // Ringing alarms and finished timers open a full-screen alarm page.
            category == Notification.CATEGORY_ALARM && n.fullScreenIntent != null -> LiveActivity.Kind.Alarm
            !sbn.isOngoing -> return null
            pkg in DELIVERY_APPS -> LiveActivity.Kind.Delivery
            category == Notification.CATEGORY_NAVIGATION || pkg in NAVIGATION_APPS -> LiveActivity.Kind.Navigation
            template == TEMPLATE_PROGRESS -> LiveActivity.Kind.Delivery
            // Running timers and stopwatches are left alone: Android already shows them in its own
            // status bar chip, so they stay ordinary notifications here.
            else -> return null
        }

        val caller = if (isCall) parcelable(extras, EXTRA_CALL_PERSON, Person::class.java) else null
        val title = caller?.name?.toString() ?: text(extras, Notification.EXTRA_TITLE) ?: text(extras, Notification.EXTRA_TITLE_BIG)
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
            icon = when (kind) {
                LiveActivity.Kind.Navigation -> largeIcon(context, n)
                LiveActivity.Kind.Call -> largeIcon(context, n) ?: personIcon(context, caller)
                LiveActivity.Kind.Delivery -> largeIcon(context, n) ?: appIcon(context, pkg)
                else -> null
            },
            chronoBase = metric?.chronoBase ?: if (chronometer) n.`when` else null,
            countDown = countDown,
            actions = if (isCall) callActions(n) else plainActions(n).take(3),
            contentIntent = n.contentIntent,
            ringing = isCall && if (extras.containsKey(EXTRA_CALL_TYPE)) {
                extras.getInt(EXTRA_CALL_TYPE) != CALL_TYPE_ONGOING
            } else n.fullScreenIntent != null && !chronometer,
            progress = if (kind == LiveActivity.Kind.Delivery) progressOf(extras) else null,
            shortText = text(extras, EXTRA_SHORT_TEXT),
        )
    }

    private fun plainActions(n: Notification): List<LiveAction> = n.actions.orEmpty()
        .mapNotNull { a -> a.actionIntent?.let { LiveAction(a.title?.toString().orEmpty(), it) } }
        .filter { it.title.isNotBlank() }

    private val ACCEPT_TITLE = Regex("""answer|accept""", RegexOption.IGNORE_CASE)
    private val END_TITLE = Regex("""hang ?up|decline|reject|end( call)?""", RegexOption.IGNORE_CASE)

    /** Decline and Answer while ringing; the app's own extras (Mute, Speaker) and Hang up during the call. */
    private fun callActions(n: Notification): List<LiveAction> {
        fun intent(key: String) = parcelable(n.extras, key, PendingIntent::class.java)
        val answer = intent(EXTRA_ANSWER)?.let { LiveAction("Answer", it, LiveAction.Tone.Accept) }
        val decline = intent(EXTRA_DECLINE)?.let { LiveAction("Decline", it, LiveAction.Tone.End) }
        val hangUp = intent(EXTRA_HANG_UP)?.let { LiveAction("Hang up", it, LiveAction.Tone.End) }
        val known = listOfNotNull(decline, answer, hangUp)
        val others = plainActions(n)
            // Android may list its own buttons here as well.
            .filter { a -> known.none { it.intent == a.intent } }
            .map { a ->
                when {
                    ACCEPT_TITLE.matches(a.title) -> a.copy(tone = LiveAction.Tone.Accept)
                    END_TITLE.matches(a.title) -> a.copy(tone = LiveAction.Tone.End)
                    else -> a
                }
            }
        return when {
            known.isEmpty() -> others.take(3)
            answer != null -> known.take(3)
            else -> others.take(3 - known.size) + known
        }
    }

    private fun progressOf(extras: Bundle): Float? {
        if (extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)) return null
        if (!extras.containsKey(Notification.EXTRA_PROGRESS)) return null
        // The new progress notifications are split into segments (pickup, then drop-off).
        val segments = runCatching {
            @Suppress("DEPRECATION")
            extras.getParcelableArrayList<Bundle>(EXTRA_SEGMENTS)?.sumOf { it.getInt("length") }
        }.getOrNull() ?: 0
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX).takeIf { it > 0 } ?: segments
        if (max <= 0) return null
        return (extras.getInt(Notification.EXTRA_PROGRESS).toFloat() / max).coerceIn(0f, 1f)
    }

    private fun <T : android.os.Parcelable> parcelable(extras: Bundle, key: String, type: Class<T>): T? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) extras.getParcelable(key, type)
        else {
            @Suppress("DEPRECATION")
            extras.getParcelable<T>(key)
        }
    }.getOrNull()

    private fun personIcon(context: Context, person: Person?): Bitmap? {
        val px = (64 * context.resources.displayMetrics.density).toInt()
        return runCatching { person?.icon?.loadDrawable(context)?.toBitmap(px, px) }.getOrNull()
    }

    private fun appIcon(context: Context, pkg: String): Bitmap? {
        val px = (64 * context.resources.displayMetrics.density).toInt()
        return runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(px, px) }.getOrNull()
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

    /** "12 min", "6:45 PM": when it arrives, if the text says. */
    private val ARRIVAL = Regex("""\b\d+(?:\s?[-\u2013]\s?\d+)?\s?min\b|\b\d{1,2}:\d{2}(?:\s?[AP]M)?""", RegexOption.IGNORE_CASE)

    fun arrivalIn(a: LiveActivity): String? =
        a.shortText ?: listOf(a.title, a.text, a.subText).firstNotNullOfOrNull { ARRIVAL.find(it)?.value }

    fun distanceIn(activity: LiveActivity): String? =
        DISTANCE.find(activity.title)?.value ?: DISTANCE.find(activity.text)?.value
}
