package com.alek.dynamicbar.island

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.alek.dynamicbar.settings.IslandSettings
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

    /** The biggest the island ever gets. The drawing window is this size and never changes. */
    fun maxSize(g: IslandGeometry, s: IslandSettings): DpSize =
        DpSize(expandedWidth(g, s), compactHeight(g, s) + 170.dp)

    fun centerXPx(g: IslandGeometry, s: IslandSettings): Int =
        (g.cutoutCenterXPx + s.offsetX * g.density).roundToInt()

    fun topPx(g: IslandGeometry, s: IslandSettings): Int {
        val compactPx = compactHeight(g, s).value * g.density
        return (g.cutoutCenterYPx - compactPx / 2f + s.offsetY * g.density).roundToInt().coerceAtLeast(0)
    }

    fun expandedWidth(g: IslandGeometry, s: IslandSettings): Dp {
        val screenDp = g.screenWidthPx / g.density
        val cx = centerXPx(g, s) / g.density
        // Keep the island centered on the camera without running off either edge.
        val roomEachSide = min(cx, screenDp - cx) - EDGE_MARGIN_DP
        return min(min(screenDp - EDGE_MARGIN_DP * 2, roomEachSide * 2), MAX_EXPANDED_WIDTH_DP)
            .coerceAtLeast(160f).dp
    }

    fun size(c: IslandContent, g: IslandGeometry, s: IslandSettings): DpSize {
        val h = compactHeight(g, s)
        return when (c) {
            IslandContent.Hidden -> DpSize(h, h)
            is IslandContent.ChargingCompact -> DpSize(compactWidth(g, s, MIN_SIDE_CHARGING), h)
            is IslandContent.MusicCompact -> DpSize(compactWidth(g, s, MIN_SIDE_MUSIC), h)
            is IslandContent.NotificationBanner -> DpSize(expandedWidth(g, s), h + 66.dp)
            is IslandContent.StatusExpanded -> DpSize(expandedWidth(g, s), h + 74.dp)
            is IslandContent.MusicExpanded -> DpSize(expandedWidth(g, s), h + 170.dp)
        }
    }

    fun corner(c: IslandContent, g: IslandGeometry, s: IslandSettings): Dp = when (c) {
        // Hidden stays fully round so the island always grows out of the round camera hole.
        IslandContent.Hidden -> compactHeight(g, s) / 2
        is IslandContent.ChargingCompact,
        is IslandContent.MusicCompact -> compactHeight(g, s) / 2 * (s.compactRoundness.coerceIn(0, 100) / 100f)
        is IslandContent.NotificationBanner,
        is IslandContent.StatusExpanded,
        is IslandContent.MusicExpanded -> s.expandedCorner.coerceIn(0, 60).dp
    }
}
