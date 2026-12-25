package com.alek.dynamicbar.island

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.alek.dynamicbar.settings.IslandSettings
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Where the camera cutout is on this phone, in screen pixels. */
data class IslandGeometry(
    val density: Float,
    val screenWidthPx: Int,
    /** Horizontal center of the camera (or of the screen if the camera is in a corner or missing). */
    val cutoutCenterXPx: Int,
    val cutoutCenterYPx: Int,
    val cutoutHeightPx: Int,
    val landscape: Boolean,
)

/**
 * Sizes and positions for every island state. Shared by the overlay window (to size itself)
 * and the Compose UI (to animate), so both always agree.
 */
object IslandLayout {

    private const val EDGE_MARGIN_DP = 10f
    private const val MAX_EXPANDED_WIDTH_DP = 440f

    fun compactHeight(g: IslandGeometry, s: IslandSettings): Dp {
        val cutoutDp = g.cutoutHeightPx / g.density
        val base = (cutoutDp + 8f).coerceIn(28f, 40f)
        return (base + s.heightAdjust).coerceAtLeast(20f).dp
    }

    /** Empty space in the middle of the compact island where the camera sits. */
    fun cameraGap(g: IslandGeometry, s: IslandSettings): Dp = compactHeight(g, s)

    /** Narrow enough to sit between the clock and the status icons on most phones. */
    private fun compactWidth(g: IslandGeometry, s: IslandSettings, minSide: Float): Dp {
        val side = (44f + s.widthAdjust / 2f).coerceAtLeast(minSide)
        return cameraGap(g, s) + (side * 2).dp
    }

    // The narrowest each side can get before its content would be cut off.
    private const val MIN_SIDE_CHARGING = 44f // fits "100%"
    private const val MIN_SIDE_MUSIC = 34f // fits the album art and equalizer
    // Timers and directions keep the usual width and shrink their text to fit instead:
    // a wider pill runs into the clock and icons in the status bar.
    private const val MIN_SIDE_LIVE = 34f

    /**
     * How far the top row of the expanded island and banners sits below the camera's line.
     * Right on the camera line it sits in the island's rounded corners, which looks too high.
     */
    val HEADER_NUDGE = 6.dp

    /** Room under a message for its buttons, or for the reply box. */
    private val MESSAGE_ROW = 50.dp

    /** Range of the "Expanded height" setting, in dp. Shorter would cut off the music controls. */
    val EXPANDED_HEIGHT_RANGE = 0..60

    /** Extra height the user added to the tapped-open island. */
    fun expandedExtra(s: IslandSettings): Dp =
        s.expandedHeight.coerceIn(EXPANDED_HEIGHT_RANGE.first, EXPANDED_HEIGHT_RANGE.last).dp

    /** The biggest the island ever gets. The drawing window is this size and never changes. */
    fun maxSize(g: IslandGeometry, s: IslandSettings): DpSize =
        DpSize(
            // Wide states are centered on the screen rather than the camera, so leave room for that shift.
            expandedWidth(g, s) + abs(screenShiftPx(g, s) / g.density).dp * 2,
            compactHeight(g, s) + 170.dp + HEADER_NUDGE + expandedExtra(s),
        )

    /** Center of the pill: the camera, moved by the Horizontal position setting. */
    fun centerXPx(g: IslandGeometry, s: IslandSettings): Int =
        (g.cutoutCenterXPx + s.offsetX * g.density).roundToInt()

    /** From the pill's center to the screen's center, in pixels. */
    private fun screenShiftPx(g: IslandGeometry, s: IslandSettings): Int = g.screenWidthPx / 2 - centerXPx(g, s)

    /** Compact pills and the hidden dot sit on the camera. Everything wider centers on the screen. */
    private fun isWide(c: IslandContent) = when (c) {
        IslandContent.Hidden,
        is IslandContent.ChargingCompact,
        is IslandContent.MusicCompact,
        is IslandContent.LiveCompact -> false
        else -> true
    }

    /** How far this state sits right of the pill's center, in pixels. */
    fun shiftPx(c: IslandContent, g: IslandGeometry, s: IslandSettings): Int =
        if (isWide(c)) screenShiftPx(g, s) else 0

    fun topPx(g: IslandGeometry, s: IslandSettings): Int {
        val compactPx = compactHeight(g, s).value * g.density
        return (g.cutoutCenterYPx - compactPx / 2f + s.offsetY * g.density).roundToInt().coerceAtLeast(0)
    }

    fun expandedWidth(g: IslandGeometry, s: IslandSettings): Dp {
        val screenDp = g.screenWidthPx / g.density
        // Centered on the screen, with the same margin on both sides.
        return min(screenDp - EDGE_MARGIN_DP * 2, MAX_EXPANDED_WIDTH_DP).coerceAtLeast(160f).dp
    }

    fun size(c: IslandContent, g: IslandGeometry, s: IslandSettings): DpSize {
        val h = compactHeight(g, s)
        return when (c) {
            IslandContent.Hidden -> DpSize(h, h)
            is IslandContent.ChargingCompact -> DpSize(compactWidth(g, s, MIN_SIDE_CHARGING), h)
            is IslandContent.MusicCompact -> DpSize(compactWidth(g, s, MIN_SIDE_MUSIC), h)
            is IslandContent.LiveCompact -> DpSize(compactWidth(g, s, MIN_SIDE_LIVE), h)
            is IslandContent.DeviceBanner -> DpSize(expandedWidth(g, s), h + 40.dp + HEADER_NUDGE)
            is IslandContent.LiveExpanded -> DpSize(
                expandedWidth(g, s),
                h + 124.dp + HEADER_NUDGE + expandedExtra(s) + if (c.activity.progress != null) 18.dp else 0.dp,
            )
            is IslandContent.NotificationBanner -> DpSize(
                expandedWidth(g, s),
                h + 66.dp + HEADER_NUDGE + if (c.info.actions.isEmpty) 0.dp else MESSAGE_ROW,
            )
            is IslandContent.NotificationReply -> DpSize(expandedWidth(g, s), h + 66.dp + HEADER_NUDGE + MESSAGE_ROW)
            is IslandContent.StatusExpanded -> DpSize(expandedWidth(g, s), h + 74.dp + HEADER_NUDGE + expandedExtra(s))
            is IslandContent.MusicExpanded -> DpSize(expandedWidth(g, s), h + 170.dp + HEADER_NUDGE + expandedExtra(s))
        }
    }

    fun corner(c: IslandContent, g: IslandGeometry, s: IslandSettings): Dp = when (c) {
        // Hidden stays fully round so the island always grows out of the round camera hole.
        IslandContent.Hidden -> compactHeight(g, s) / 2
        is IslandContent.ChargingCompact,
        is IslandContent.MusicCompact,
        is IslandContent.LiveCompact -> compactHeight(g, s) / 2 * (s.compactRoundness.coerceIn(0, 100) / 100f)
        is IslandContent.DeviceBanner,
        is IslandContent.LiveExpanded,
        is IslandContent.NotificationBanner,
        is IslandContent.NotificationReply,
        is IslandContent.StatusExpanded,
        is IslandContent.MusicExpanded -> s.expandedCorner.coerceIn(0, 60).dp
    }
}
