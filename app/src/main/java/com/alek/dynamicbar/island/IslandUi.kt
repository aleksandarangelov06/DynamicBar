@file:OptIn(ExperimentalFoundationApi::class)

package com.alek.dynamicbar.island

import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateValueAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alek.dynamicbar.R
import com.alek.dynamicbar.service.AudioLevels
import com.alek.dynamicbar.settings.AccentColor
import com.alek.dynamicbar.settings.IconStyle
import com.alek.dynamicbar.settings.IslandSettings
import com.alek.dynamicbar.settings.islandArgb
import com.alek.dynamicbar.service.AudioRoutes
import com.alek.dynamicbar.service.LiveActivities
import com.alek.dynamicbar.settings.SettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale

private val TextPrimary = Color.White
private val TextSecondary = Color(0xFF98989F)
private val ChargeGreen = Color(0xFF34C759)
private val LowRed = Color(0xFFFF453A)

/** The strip at the top of the island that the camera sits in the middle of. */
/** [extra] is the height the user added to the tapped-open island, split above and below its content. */
private data class BandMetrics(val height: Dp, val gap: Dp, val extra: Dp = 0.dp)

private val LocalBand = staticCompositionLocalOf { BandMetrics(36.dp, 42.dp) }

private val LocalIconStyle = staticCompositionLocalOf { IconStyle.Classic }

/** The drawable for the chosen icon style. */
@Composable
private fun styled(classic: Int, pixel: Int): Int =
    if (LocalIconStyle.current == IconStyle.Pixel) pixel else classic

@Composable
private fun isPixel() = LocalIconStyle.current == IconStyle.Pixel

/**
 * Root of the overlay. Draws the black island, animates its size and shape with a spring,
 * and cross-fades the content inside it.
 */
@Composable
fun IslandHost(geometry: IslandGeometry) {
    val content by IslandController.content.collectAsState()
    val settings by SettingsStore.settings.collectAsState()
    val style = settings.animationStyle

    val size by animateValueAsState(
        targetValue = IslandLayout.size(content, geometry, settings),
        typeConverter = DpSizeConverter,
        animationSpec = spring(style.damping, style.stiffness, DpSize(0.5.dp, 0.5.dp)),
        label = "islandSize",
    )
    val corner by animateDpAsState(
        targetValue = IslandLayout.corner(content, geometry, settings),
        animationSpec = spring(style.damping, style.stiffness),
        label = "islandCorner",
    )
    // Wide states center on the screen; the pill stays on the camera. Slides between the two.
    val shift by animateDpAsState(
        targetValue = (IslandLayout.shiftPx(content, geometry, settings) / geometry.density).dp,
        animationSpec = spring(style.damping, style.stiffness),
        label = "islandShift",
    )
    val hidden = content is IslandContent.Hidden
    val alpha by animateFloatAsState(
        targetValue = if (hidden) 0f else 1f,
        animationSpec = if (hidden) tween(240, delayMillis = 80) else tween(120),
        label = "islandAlpha",
    )
    val band = BandMetrics(
        height = IslandLayout.compactHeight(geometry, settings),
        gap = IslandLayout.cameraGap(geometry, settings),
        extra = IslandLayout.expandedExtra(settings),
    )
    val accent = accentColor(settings, content)
    val context = LocalContext.current
    val islandColor by animateColorAsState(Color(settings.islandArgb(context)), tween(300), label = "islandColor")

    CompositionLocalProvider(
        LocalBand provides band,
        LocalIconStyle provides settings.iconStyle,
        LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = AppFonts.sans),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(
                Modifier
                    .offset(x = shift)
                    .size(size)
                    .graphicsLayer {
                        this.alpha = alpha
                        shape = RoundedCornerShape(corner)
                        clip = true
                    }
                    .background(islandColor)
                    .islandGestures()
            ) {
                AnimatedContent(
                    targetState = content,
                    modifier = Modifier.fillMaxSize(),
                    // Switching between two timers keeps the same layout, but should still animate.
                    contentKey = { if (it is IslandContent.LiveExpanded) it.activity.key else it::class },
                    contentAlignment = Alignment.TopCenter,
                    transitionSpec = {
                        (fadeIn(tween(220, delayMillis = 90)) +
                            scaleIn(tween(320, delayMillis = 60), initialScale = 0.9f))
                            .togetherWith(fadeOut(tween(110)) + scaleOut(tween(160), targetScale = 0.94f))
                            .using(SizeTransform(clip = false))
                    },
                    label = "islandContent",
                ) { c ->
                    // Lay content out at its final size so text doesn't reflow while the island grows.
                    val finalSize = IslandLayout.size(c, geometry, settings)
                    Box(Modifier.fillMaxSize().wrapContentSize(Alignment.TopCenter, unbounded = true)) {
                        Box(Modifier.requiredSize(finalSize)) { IslandBody(c, accent) }
                    }
                }
            }
        }
    }
}

private fun Modifier.islandGestures(): Modifier = this
    .pointerInput(Unit) {
        detectTapGestures(
            onTap = { IslandController.onTap() },
            onLongPress = { IslandController.onLongPress() },
        )
    }
    .pointerInput(Unit) {
        var total = 0f
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onVerticalDrag = { change, dy ->
                change.consume()
                total += dy
            },
            onDragEnd = {
                val threshold = 32.dp.toPx()
                if (total > threshold) IslandController.onSwipeDown()
                else if (total < -threshold) IslandController.onSwipeUp()
            },
        )
    }
    .pointerInput(Unit) {
        // Sideways swipes switch activities or skip songs. The seek bar and song row handle their own drags first.
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onHorizontalDrag = { change, dx ->
                change.consume()
                total += dx
            },
            onDragEnd = {
                val threshold = 40.dp.toPx()
                if (total < -threshold) IslandController.onSwipeSideways(1)
                else if (total > threshold) IslandController.onSwipeSideways(-1)
            },
        )
    }

private fun accentColor(s: IslandSettings, c: IslandContent): Color {
    val media = (c as? IslandContent.MusicCompact)?.media ?: (c as? IslandContent.MusicExpanded)?.media
    if (s.accent == AccentColor.Auto) media?.artColor?.let { return Color(it) }
    return Color(s.accent.argb)
}

@Composable
private fun IslandBody(c: IslandContent, accent: Color) {
    when (c) {
        IslandContent.Hidden -> Unit
        is IslandContent.ChargingCompact -> ChargingCompact(c.battery)
        is IslandContent.MusicCompact -> MusicCompact(c.media, accent)
        is IslandContent.LiveCompact -> LiveCompact(c.activity)
        is IslandContent.LiveExpanded -> LiveExpanded(c.activity, c.switcher)
        is IslandContent.DeviceBanner -> DeviceBanner(c.device)
        is IslandContent.NotificationBanner -> NotificationBanner(c.info, c.stack)
        is IslandContent.NotificationReply -> NotificationReply(c.info)
        is IslandContent.StatusExpanded -> StatusExpanded(c.battery)
        is IslandContent.MusicExpanded -> MusicExpanded(c.media, accent, c.switcher)
    }
}

// ---------------------------------------------------------------- Layout pieces

/** A row the height of the compact island, split left and right of the camera. */
@Composable
private fun Band(
    modifier: Modifier = Modifier,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val band = LocalBand.current
    Row(modifier.fillMaxWidth().height(band.height), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { left() }
        Spacer(Modifier.width(band.gap))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { right() }
    }
}

/**
 * Goes right under the top row of a tapped-open island. Takes half the extra height from the
 * "Expanded height" setting; the other half is left below, so the content sits centered.
 */
@Composable
private fun ExtraHeightSpacer() {
    val extra = LocalBand.current.extra
    if (extra > 0.dp) Spacer(Modifier.height(extra / 2))
}

@Composable
private fun IslandText(
    text: String,
    color: Color = TextPrimary,
    size: TextUnit = 13.sp,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    modifier: Modifier = Modifier,
) = Text(
    text = text,
    color = color,
    fontSize = size,
    fontWeight = weight,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    // A single line gets nudged so it sits centered; longer text keeps comfortable line spacing.
    lineHeight = if (maxLines == 1) TextUnit.Unspecified else size * 1.25f,
    modifier = if (maxLines == 1) modifier.then(AppFonts.centered(size)) else modifier,
)

private fun batteryColor(b: BatteryInfo): Color = when {
    b.charging -> ChargeGreen
    b.level <= 20 -> LowRed
    else -> TextPrimary
}

// ---------------------------------------------------------------- Charging

@Composable
private fun ChargingCompact(b: BatteryInfo) {
    val color = batteryColor(b)
    if (isPixel()) {
        // Android's own layout: the percent sits inside the battery, the bolt beside the camera.
        Band(
            modifier = Modifier.padding(horizontal = 10.dp),
            left = { PixelBattery(b.level, color, Modifier.size(32.dp, 17.dp)) },
            right = {
                if (b.charging) {
                    Icon(
                        painterResource(R.drawable.ic_bolt_pixel), contentDescription = "Charging",
                        tint = ChargeGreen, modifier = Modifier.size(16.dp),
                    )
                }
            },
        )
        return
    }
    Band(
        modifier = Modifier.padding(horizontal = 10.dp),
        left = { BatteryGlyph(b.level, color, Modifier.size(22.dp, 11.dp)) },
        right = {
            BoxWithConstraints(contentAlignment = Alignment.CenterEnd) {
                // The bolt only shows when there's room, so the percent never gets cut off.
                val roomForBolt = maxWidth >= 44.dp
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (b.charging && roomForBolt) {
                        Icon(
                            painterResource(R.drawable.ic_bolt), contentDescription = "Charging",
                            tint = ChargeGreen, modifier = Modifier.size(12.dp),
                        )
                    }
                    Text(
                        "${b.level}%", color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false, modifier = AppFonts.centered(12.sp),
                    )
                }
            }
        },
    )
}

/**
 * Android 16's battery: a rounded pill that fills up, with the percent written inside.
 * The digits flip to black where the fill passes behind them, so they stay readable.
 */
@Composable
private fun PixelBattery(level: Int, color: Color, modifier: Modifier) {
    val fill = remember { Animatable(0f) }
    LaunchedEffect(level) {
        fill.animateTo(level / 100f, tween(700, easing = FastOutSlowInEasing))
    }
    val measurer = rememberTextMeasurer()
    val shiftEm = AppFonts.centerShiftEm(LocalContext.current)
    Canvas(modifier) {
        val radius = CornerRadius(size.height * 0.36f)
        drawRoundRect(color = color.copy(alpha = 0.28f), cornerRadius = radius)
        val fillW = size.width * fill.value
        clipRect(right = fillW) { drawRoundRect(color = color, cornerRadius = radius) }

        // Big, bold digits, nudged so the digits themselves (not their line box) sit dead center.
        val fontPx = size.height * 0.8f
        val style = TextStyle(
            fontFamily = AppFonts.sans,
            fontSize = fontPx.toSp(),
            fontWeight = FontWeight.Bold,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        val text = measurer.measure("$level", style)
        val topLeft = Offset(
            (size.width - text.size.width) / 2f,
            (size.height - text.size.height) / 2f + fontPx * shiftEm,
        )
        // One color for all the digits: dark once the fill reaches past their middle, white before.
        // Splitting the color mid-digit made them hard to read.
        val onFill = fill.value * size.width >= size.width / 2f
        drawText(text, color = if (onFill) Color.Black else Color.White, topLeft = topLeft)
    }
}

/** A battery outline whose fill sweeps up to the current level when it appears. */
@Composable
private fun BatteryGlyph(level: Int, color: Color, modifier: Modifier) {
    val fill = remember { Animatable(0f) }
    LaunchedEffect(level) {
        fill.animateTo(level / 100f, tween(700, easing = FastOutSlowInEasing))
    }
    Canvas(modifier) {
        val stroke = 1.2.dp.toPx()
        val nubW = size.width * 0.08f
        val bodyW = size.width - nubW - 1.dp.toPx()
        val radius = CornerRadius(size.height * 0.3f)
        drawRoundRect(
            color = color.copy(alpha = 0.45f),
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(bodyW - stroke, size.height - stroke),
            cornerRadius = radius,
            style = Stroke(stroke),
        )
        val inset = stroke + 1.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, inset),
            size = Size((bodyW - inset * 2) * fill.value, size.height - inset * 2),
            cornerRadius = CornerRadius(radius.x * 0.6f),
        )
        drawRoundRect(
            color = color.copy(alpha = 0.45f),
            topLeft = Offset(size.width - nubW, size.height * 0.32f),
            size = Size(nubW, size.height * 0.36f),
            cornerRadius = CornerRadius(nubW / 2),
        )
    }
}

// ---------------------------------------------------------------- Music

@Composable
private fun MusicCompact(m: MediaInfo, accent: Color) {
    Band(
        modifier = Modifier.padding(horizontal = 8.dp),
        left = { AlbumArt(m.art, 22.dp, 6.dp) },
        right = { Equalizer(m.isPlaying, accent, Modifier.padding(end = 4.dp).size(20.dp, 15.dp)) },
    )
}

@Composable
private fun MusicExpanded(m: MediaInfo, accent: Color, switcher: List<Ongoing>) {
    val output = musicOutput(m)
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = IslandLayout.HEADER_NUDGE)) {
        Band(
            left = { IslandText(output.name, color = TextSecondary, size = 12.sp) },
            right = { ActivitySwitcher(switcher, currentId = "music") },
        )
        ExtraHeightSpacer()
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp).swipeToSkip()) {
            // Tapping the cover opens the app that's playing.
            AlbumArt(
                m.art, 54.dp, 12.dp,
                Modifier.pointerInput(m.packageName, m.sessionActivity) {
                    detectTapGestures(onTap = { IslandController.openPlayer(m) })
                },
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    m.title.ifBlank { "Unknown title" },
                    color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, modifier = Modifier.basicMarquee(),
                )
                if (m.artist.isNotBlank()) IslandText(m.artist, color = TextSecondary, size = 14.sp)
            }
            Spacer(Modifier.width(12.dp))
            Equalizer(m.isPlaying, accent, Modifier.size(20.dp, 14.dp))
        }
        Spacer(Modifier.height(12.dp))
        SeekBar(m)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pixel = isPixel()
                ControlButton(styled(R.drawable.ic_prev, R.drawable.ic_prev_pixel), "Previous", 30.dp) {
                    IslandController.previous()
                }
                ControlButton(
                    if (m.isPlaying) styled(R.drawable.ic_pause, R.drawable.ic_pause_pixel)
                    else styled(R.drawable.ic_play, R.drawable.ic_play_pixel),
                    if (m.isPlaying) "Pause" else "Play",
                    if (pixel) 26.dp else 38.dp,
                    // Pixel's media player puts play and pause in an accent-colored rounded square.
                    container = if (pixel) accent else null,
                ) { IslandController.playPause() }
                ControlButton(styled(R.drawable.ic_next, R.drawable.ic_next_pixel), "Next", 30.dp) {
                    IslandController.next()
                }
            }
            // Where the sound plays on the left, how loud on the right.
            Box(Modifier.align(Alignment.CenterStart)) {
                ControlButton(DeviceIcons.of(output.name, output.kind), "Output: ${output.name}", 22.dp) { IslandController.switchOutput(m) }
            }
            Box(Modifier.align(Alignment.CenterEnd)) {
                ControlButton(R.drawable.ic_volume, "Volume", 22.dp) { IslandController.showVolume() }
            }
        }
    }
}

/** Swiping the song sideways skips it: left for next, right for previous. It follows the finger, then springs back. */
@Composable
private fun Modifier.swipeToSkip(): Modifier {
    val scope = rememberCoroutineScope()
    val shift = remember { Animatable(0f) }
    return this
        .pointerInput(Unit) {
            var total = 0f
            fun settle() = scope.launch { shift.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onHorizontalDrag = { change, dx ->
                    change.consume()
                    total += dx
                    // Moves less than the finger, so it feels held in place.
                    val target = total * 0.4f
                    scope.launch { shift.snapTo(target) }
                },
                onDragEnd = {
                    val threshold = 40.dp.toPx()
                    if (total < -threshold) IslandController.skipSong(1)
                    else if (total > threshold) IslandController.skipSong(-1)
                    settle()
                },
                onDragCancel = { settle() },
            )
        }
        .graphicsLayer { translationX = shift.value }
}

@Composable
private fun AlbumArt(art: Bitmap?, size: Dp, corner: Dp, modifier: Modifier = Modifier) {
    val image = remember(art) { art?.asImageBitmap() }
    val shape = RoundedCornerShape(corner)
    if (image != null) {
        Image(
            image, contentDescription = "Album art", contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
    } else {
        Box(
            modifier.size(size).clip(shape).background(Color(0xFF2C2C2E)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(styled(R.drawable.ic_music, R.drawable.ic_music_pixel)), contentDescription = null,
                tint = TextSecondary, modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}

/**
 * Four bars that move with the music. With the audio permission each bar follows one
 * frequency band (bass on the left, treble on the right); without it they bounce on a loop.
 * Either way they settle flat when playback pauses or nothing is audible.
 */
@Composable
private fun Equalizer(playing: Boolean, color: Color, modifier: Modifier) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        AudioLevels.acquire(context)
        onDispose { AudioLevels.release() }
    }
    val synced by AudioLevels.synced.collectAsState()
    val soundOn by AudioLevels.soundOn.collectAsState()
    val activity by animateFloatAsState(if (playing && soundOn) 1f else 0f, tween(400), label = "eqActivity")

    val bars: List<State<Float>> = if (synced) {
        val levels by AudioLevels.levels.collectAsState()
        List(AudioLevels.BANDS) { i ->
            animateFloatAsState(
                levels[i],
                spring(dampingRatio = 0.7f, stiffness = 900f),
                label = "band$i",
            )
        }
    } else {
        val transition = rememberInfiniteTransition(label = "eq")
        listOf(430, 560, 370, 500).mapIndexed { i, duration ->
            transition.animateFloat(
                initialValue = 0.2f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(duration, easing = FastOutSlowInEasing),
                    RepeatMode.Reverse,
                    StartOffset(i * 110),
                ),
                label = "bar$i",
            )
        }
    }

    Canvas(modifier) {
        val minFrac = 0.18f
        val gap = size.width * 0.14f
        val barW = (size.width - gap * (bars.size - 1)) / bars.size
        bars.forEachIndexed { i, bar ->
            val target = if (synced) minFrac + bar.value.coerceIn(0f, 1f) * (1f - minFrac) else bar.value
            val frac = minFrac + (target - minFrac) * activity
            val h = size.height * frac
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barW + gap), (size.height - h) / 2),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2),
            )
        }
    }
}

@Composable
private fun SeekBar(m: MediaInfo) {
    val duration = m.durationMs
    var position by remember { mutableLongStateOf(m.currentPosition()) }
    LaunchedEffect(m) {
        while (true) {
            position = m.currentPosition()
            delay(250)
        }
    }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fraction = dragFraction ?: if (duration > 0) position.toFloat() / duration else 0f
    val barHeight by animateDpAsState(if (dragFraction != null) 8.dp else 5.dp, label = "barHeight")
    val shownPos = if (duration > 0) (fraction * duration).toLong() else position

    fun seek(f: Float) {
        if (duration <= 0) return
        val target = (f.coerceIn(0f, 1f) * duration).toLong()
        position = target
        IslandController.seekTo(target)
    }

    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .pointerInput(duration) { detectTapGestures { o -> seek(o.x / size.width) } }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragFraction = (o.x / size.width).coerceIn(0f, 1f) },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            dragFraction = ((dragFraction ?: 0f) + dx / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            dragFraction?.let { seek(it) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(Modifier.fillMaxWidth().height(barHeight)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(TextPrimary.copy(alpha = 0.18f), cornerRadius = r)
                drawRoundRect(TextPrimary, size = Size(size.width * fraction, size.height), cornerRadius = r)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            IslandText(formatTime(shownPos), color = TextSecondary, size = 11.sp)
            Spacer(Modifier.weight(1f))
            if (duration > 0) {
                IslandText("-" + formatTime(duration - shownPos), color = TextSecondary, size = 11.sp)
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

/** Icon button that squishes when pressed. */
@Composable
private fun ControlButton(
    icon: Int,
    label: String,
    size: Dp,
    container: Color? = null,
    onClick: () -> Unit,
) {
    val click by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.82f else 1f, spring(0.5f, 600f), label = "press")
    Box(
        Modifier
            .size(size + 16.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(if (container != null) RoundedCornerShape(16.dp) else CircleShape)
            .background(
                when {
                    container != null -> container
                    pressed -> TextPrimary.copy(alpha = 0.12f)
                    else -> Color.Transparent
                }
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { click() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(icon, animationSpec = tween(150), label = "icon") { res ->
            Icon(
                painterResource(res), contentDescription = label,
                tint = if (container != null) Color.Black else TextPrimary, modifier = Modifier.size(size),
            )
        }
    }
}

// ---------------------------------------------------------------- Output device

/** Where the music is playing. */
@Composable
private fun musicOutput(m: MediaInfo): AudioOutput {
    val local by AudioRoutes.output.collectAsState()
    return if (m.isRemote) AudioOutput("Casting", OutputKind.Cast) else local
}

// ---------------------------------------------------------------- Bluetooth

@Composable
private fun DeviceBanner(d: ConnectedDevice) {
    Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = IslandLayout.HEADER_NUDGE)) {
        Band(
            left = { IslandText("Connected", color = TextSecondary, size = 12.sp) },
            right = {
                val level = d.battery
                if (level != null) {
                    val color = if (level <= 20) LowRed else TextPrimary
                    if (isPixel()) {
                        PixelBattery(level, color, Modifier.size(32.dp, 17.dp))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IslandText("$level%", color = color, weight = FontWeight.SemiBold)
                            Spacer(Modifier.width(5.dp))
                            BatteryGlyph(level, color, Modifier.size(22.dp, 11.dp))
                        }
                    }
                } else {
                    Icon(
                        painterResource(R.drawable.ic_bluetooth), contentDescription = null,
                        tint = BluetoothBlue, modifier = Modifier.size(16.dp),
                    )
                }
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Icon(
                painterResource(DeviceIcons.of(d.name, d.kind)), contentDescription = null,
                tint = TextPrimary, modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            IslandText(d.name, size = 15.sp, weight = FontWeight.SemiBold)
        }
    }
}

// ---------------------------------------------------------------- Live activities

private val TimerOrange = Color(0xFFFF9F0A)
private val NavBlue = Color(0xFF0A84FF)
private val BluetoothBlue = Color(0xFF0A84FF)

private fun liveColor(kind: LiveActivity.Kind): Color = when (kind) {
    LiveActivity.Kind.Navigation, LiveActivity.Kind.Delivery -> NavBlue
    LiveActivity.Kind.Call -> ChargeGreen
    else -> TimerOrange
}

private fun liveIcon(kind: LiveActivity.Kind): Int = when (kind) {
    LiveActivity.Kind.Timer, LiveActivity.Kind.Stopwatch -> R.drawable.ic_timer
    LiveActivity.Kind.Alarm -> R.drawable.ic_alarm
    LiveActivity.Kind.Navigation -> R.drawable.ic_navigation
    LiveActivity.Kind.Call -> R.drawable.ic_call
    LiveActivity.Kind.Delivery -> R.drawable.ic_delivery
}

private fun liveLabel(a: LiveActivity): String = when (a.kind) {
    LiveActivity.Kind.Timer -> "Timer"
    LiveActivity.Kind.Stopwatch -> "Stopwatch"
    LiveActivity.Kind.Alarm -> "Alarm"
    LiveActivity.Kind.Navigation -> "Directions"
    LiveActivity.Kind.Call -> if (a.ringing) "Incoming call" else "Call"
    LiveActivity.Kind.Delivery -> "On the way"
}

/** The app's own picture (Maps' turn arrow), or our icon in the activity's color. */
@Composable
private fun LiveIcon(a: LiveActivity, size: Dp) {
    val image = remember(a.icon) { a.icon?.asImageBitmap() }
    if (image != null) {
        // Caller photos are square; round them like the phone app does.
        val shape = if (a.kind == LiveActivity.Kind.Call) Modifier.clip(CircleShape) else Modifier
        Image(image, contentDescription = null, modifier = Modifier.size(size).then(shape))
    } else {
        Icon(painterResource(liveIcon(a.kind)), contentDescription = null, tint = liveColor(a.kind), modifier = Modifier.size(size))
    }
}

private val CLOCK_TEXT = Regex("""\b\d{1,2}(?::\d{2}){1,2}\b""")

/**
 * The time to show: counted live from the chronometer, or, when paused (no chronometer),
 * whatever the app wrote that looks like a time.
 */
@Composable
private fun liveTime(a: LiveActivity): String? {
    val now by produceState(System.currentTimeMillis(), a.chronoBase) {
        while (true) {
            value = System.currentTimeMillis()
            delay(200)
        }
    }
    val base = a.chronoBase
        ?: return CLOCK_TEXT.find(a.title)?.value ?: CLOCK_TEXT.find(a.text)?.value
    val ms = if (a.countDown) base - now else now - base
    // A countdown shows 0:01 until it truly reaches zero, like the Clock app.
    val total = if (a.countDown) (ms.coerceAtLeast(0) + 999) / 1000 else ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** Digits that don't shift around as they tick. */
private val TabularDigits = TextStyle(fontFamily = AppFonts.sans, fontFeatureSettings = "tnum")

@Composable
private fun LiveCompact(a: LiveActivity) {
    val color = liveColor(a.kind)
    val shown = when (a.kind) {
        LiveActivity.Kind.Navigation -> LiveActivities.distanceIn(a) ?: a.title
        LiveActivity.Kind.Delivery -> LiveActivities.arrivalIn(a) ?: a.title
        LiveActivity.Kind.Call -> when {
            a.ringing -> "Ringing"
            a.chronoBase != null -> liveTime(a).orEmpty()
            else -> a.title
        }
        else -> liveTime(a) ?: a.title
    }
    Band(
        modifier = Modifier.padding(horizontal = 8.dp),
        left = { LiveIcon(a, 17.dp) },
        right = { FitText(shown, color, maxSize = 13.sp, minSize = 8.sp) },
    )
}

/**
 * One line of text that shrinks until it fits the space it has, so "1:05:00" fits the same
 * pill as "4:59" without making the island wider.
 */
@Composable
private fun FitText(text: String, color: Color, maxSize: TextUnit, minSize: TextUnit) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(contentAlignment = Alignment.CenterEnd) {
        val maxWidthPx = constraints.maxWidth
        val style = TabularDigits.copy(fontWeight = FontWeight.SemiBold)
        val size = remember(text, maxWidthPx) {
            var s = maxSize.value
            while (s > minSize.value &&
                measurer.measure(text, style.copy(fontSize = s.sp), maxLines = 1).size.width > maxWidthPx
            ) s -= 0.5f
            s.sp
        }
        Text(
            text, color = color, fontSize = size, fontWeight = FontWeight.SemiBold,
            style = TabularDigits, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            modifier = AppFonts.centered(size),
        )
    }
}

@Composable
private fun LiveExpanded(a: LiveActivity, switcher: List<Ongoing>) {
    val color = liveColor(a.kind)
    val counts = a.kind != LiveActivity.Kind.Navigation && a.kind != LiveActivity.Kind.Delivery &&
        a.kind != LiveActivity.Kind.Call
    val time = if (counts) liveTime(a) else null
    // For a call the name is the big line, and the time goes under it.
    val callTime = if (a.kind == LiveActivity.Kind.Call && a.chronoBase != null) liveTime(a) else null
    // The big line, then whatever else the app wrote that isn't already shown.
    val primary = time ?: a.title.ifBlank { a.text }
    val details = listOf(callTime.orEmpty(), a.title, a.text, a.subText)
        .filter { it.isNotBlank() && it != primary && (time == null || !it.contains(time)) }
        .distinct()

    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = IslandLayout.HEADER_NUDGE)) {
        Band(
            left = { IslandText(liveLabel(a), color = TextSecondary, size = 12.sp) },
            right = {
                if (switcher.isNotEmpty()) ActivitySwitcher(switcher, currentId = a.key)
                else Icon(painterResource(liveIcon(a.kind)), null, tint = color, modifier = Modifier.size(16.dp))
            },
        )
        ExtraHeightSpacer()
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            // Tapping the icon opens the app (the Clock, Maps...).
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = 0.18f))
                    .pointerInput(a.key) { detectTapGestures(onTap = { IslandController.openLive(a) }) },
                contentAlignment = Alignment.Center,
            ) { LiveIcon(a, if (a.icon != null) 40.dp else 26.dp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    primary, color = if (time != null) color else TextPrimary,
                    fontSize = if (time != null) 30.sp else 18.sp, fontWeight = FontWeight.SemiBold,
                    style = TabularDigits, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                details.take(2).forEach { IslandText(it, color = TextSecondary) }
            }
        }
        a.progress?.let { progress ->
            val shown by animateFloatAsState(progress, tween(600), label = "deliveryProgress")
            Spacer(Modifier.height(10.dp))
            Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(TextPrimary.copy(alpha = 0.18f), cornerRadius = r)
                drawRoundRect(color, size = Size(size.width * shown, size.height), cornerRadius = r)
            }
        }
        if (a.actions.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                a.actions.forEach { action ->
                    val tint = when (action.tone) {
                        LiveAction.Tone.Accept -> ChargeGreen
                        LiveAction.Tone.End -> LowRed
                        // Mute and Speaker shouldn't look like the green Answer button.
                        LiveAction.Tone.Normal -> if (a.kind == LiveActivity.Kind.Call) TextPrimary else color
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(tint.copy(alpha = 0.22f))
                            .pointerInput(action) { detectTapGestures(onTap = { IslandController.runAction(action) }) },
                        contentAlignment = Alignment.Center,
                    ) {
                        IslandText(action.title, color = tint, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Activity switcher

/**
 * A small icon for each ongoing activity, top right of the expanded island, with the one showing
 * highlighted. Swiping sideways moves between them; tapping an icon jumps to it.
 * Shows nothing when only one activity is running.
 */
@Composable
private fun ActivitySwitcher(items: List<Ongoing>, currentId: String) {
    if (items.size < 2) return
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { o ->
            val current = o.id == currentId
            val alpha by animateFloatAsState(if (current) 1f else 0.45f, tween(200), label = "switcherAlpha")
            val ring by animateFloatAsState(if (current) 0.2f else 0f, tween(200), label = "switcherRing")
            Box(
                Modifier
                    .size(24.dp)
                    .graphicsLayer { this.alpha = alpha }
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = ring))
                    .pointerInput(o.id) { detectTapGestures(onTap = { IslandController.showActivity(o) }) },
                contentAlignment = Alignment.Center,
            ) {
                when (o) {
                    is Ongoing.Music -> {
                        val image = remember(o.media.art) { o.media.art?.asImageBitmap() }
                        if (image != null) {
                            Image(
                                image, contentDescription = "Music", contentScale = ContentScale.Crop,
                                modifier = Modifier.size(16.dp).clip(CircleShape),
                            )
                        } else {
                            Icon(
                                painterResource(styled(R.drawable.ic_music, R.drawable.ic_music_pixel)), "Music",
                                tint = TextPrimary, modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    is Ongoing.Live -> LiveIcon(o.activity, 14.dp)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Notifications

/** Icons of the notifications waiting behind this one, overlapping, then how many. */
@Composable
private fun StackBadge(stack: List<NotificationInfo>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
            stack.take(3).forEachIndexed { i, n ->
                val image = remember(n.icon) { n.icon?.asImageBitmap() }
                Box(
                    Modifier
                        .padding(start = (i * 10).dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2C2C2E)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (image != null) {
                        Image(image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(
                            painterResource(styled(R.drawable.ic_bell, R.drawable.ic_bell_pixel)), null,
                            tint = TextPrimary, modifier = Modifier.size(11.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        IslandText("+${stack.size}", color = TextSecondary, size = 12.sp, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun NotificationBanner(n: NotificationInfo, stack: List<NotificationInfo>) {
    Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = IslandLayout.HEADER_NUDGE)) {
        Band(
            left = { IslandText(n.appName, color = TextSecondary, size = 12.sp) },
            right = {
                if (stack.isEmpty()) IslandText("now", color = TextSecondary, size = 12.sp)
                else StackBadge(stack)
            },
        )
        MessageRow(n)
        val actions = n.actions
        if (!actions.isEmpty) {
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val button = Modifier.weight(1f)
                if (actions.reply != null) MessageButton("Reply", button) { IslandController.startReply(n) }
                if (actions.like != null) MessageButton("Like", button) { IslandController.like(n) }
                if (actions.markRead != null) MessageButton("Mark as read", button) { IslandController.markRead(n) }
            }
        }
    }
}

/** Who it's from and what it says. */
@Composable
private fun MessageRow(n: NotificationInfo) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    ) {
        NotificationIcon(n.icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            IslandText(n.title, size = 15.sp, weight = FontWeight.SemiBold)
            if (n.text.isNotBlank()) IslandText(n.text, color = TextSecondary, maxLines = 2)
        }
    }
}

@Composable
private fun MessageButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val click by rememberUpdatedState(onClick)
    Box(
        modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(TextPrimary.copy(alpha = 0.14f))
            .pointerInput(Unit) { detectTapGestures(onTap = { click() }) }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { IslandText(label, weight = FontWeight.Medium) }
}

/** The message with a box to type an answer in. Opens the keyboard by itself. */
@Composable
private fun NotificationReply(n: NotificationInfo) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The island's window only becomes focusable for this, and the keyboard needs that first.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) {
        if (windowFocused) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
    val draft = IslandController.replyDraft
    Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = IslandLayout.HEADER_NUDGE)) {
        Band(
            left = { IslandText(n.appName, color = TextSecondary, size = 12.sp) },
            right = {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .pointerInput(Unit) { detectTapGestures(onTap = { IslandController.closeReply() }) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_close), contentDescription = "Cancel reply",
                        tint = TextSecondary, modifier = Modifier.size(16.dp),
                    )
                }
            },
        )
        MessageRow(n)
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = draft,
                onValueChange = { IslandController.replyDraft = it },
                modifier = Modifier.weight(1f).focusRequester(focus),
                singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp, fontFamily = AppFonts.sans),
                cursorBrush = SolidColor(TextPrimary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(onSend = { IslandController.sendReply() }),
                decorationBox = { field ->
                    Box(
                        Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(TextPrimary.copy(alpha = 0.14f))
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draft.isEmpty()) IslandText("Reply", color = TextSecondary, size = 14.sp)
                        field()
                    }
                },
            )
            MessageButton(if (IslandController.replyFailed) "Try again" else "Send") { IslandController.sendReply() }
        }
    }
}

@Composable
private fun NotificationIcon(icon: Bitmap?) {
    val image = remember(icon) { icon?.asImageBitmap() }
    val shape = RoundedCornerShape(12.dp)
    if (image != null) {
        Image(
            image, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(shape),
        )
    } else {
        Box(
            Modifier.size(40.dp).clip(shape).background(Color(0xFF2C2C2E)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(styled(R.drawable.ic_bell, R.drawable.ic_bell_pixel)), contentDescription = null,
                tint = TextPrimary, modifier = Modifier.size(22.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- Status (expanded with no music)

@Composable
private fun StatusExpanded(b: BatteryInfo) {
    val context = LocalContext.current
    val now by produceState(Date()) {
        while (true) {
            value = Date()
            delay(10_000)
        }
    }
    val time = remember(now) { DateFormat.getTimeFormat(context).format(now) }
    val date = remember(now) {
        DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd"), now).toString()
    }
    val color = batteryColor(b)

    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = IslandLayout.HEADER_NUDGE)) {
        Band(
            left = { IslandText(time, size = 14.sp, weight = FontWeight.SemiBold) },
            right = {
                if (isPixel()) {
                    PixelBattery(b.level, color, Modifier.size(32.dp, 17.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IslandText("${b.level}%", color = color, weight = FontWeight.SemiBold)
                        Spacer(Modifier.width(5.dp))
                        BatteryGlyph(b.level, color, Modifier.size(22.dp, 11.dp))
                    }
                }
            },
        )
        ExtraHeightSpacer()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        ) {
            if (isPixel()) PixelBattery(b.level, color, Modifier.size(54.dp, 26.dp))
            else BatteryGlyph(b.level, color, Modifier.size(54.dp, 26.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                IslandText(
                    timeLeftText(b) ?: if (b.charging) "Charging · ${b.level}%" else "Battery · ${b.level}%",
                    size = 16.sp, weight = FontWeight.SemiBold,
                )
                IslandText(date, color = TextSecondary)
            }
        }
    }
}

/** "Full in 45 min" while charging, "About 6 hr 20 min left" on battery, or null if unknown. */
private fun timeLeftText(b: BatteryInfo): String? {
    val minutes = b.minutesLeft ?: return null
    if (b.charging) return "Full in ${durationText(minutes.coerceAtLeast(1))}"
    // A guess from the drain rate, so round it rather than imply minute-level precision.
    val rounded = if (minutes >= 60) (minutes + 2) / 5 * 5 else minutes.coerceAtLeast(1)
    return "About ${durationText(rounded)} left"
}

private fun durationText(minutes: Int): String {
    val days = minutes / (24 * 60)
    val hours = minutes % (24 * 60) / 60
    val mins = minutes % 60
    return when {
        days > 0 -> if (hours > 0) "$days ${if (days == 1) "day" else "days"} $hours hr" else "$days ${if (days == 1) "day" else "days"}"
        hours > 0 -> if (mins > 0) "$hours hr $mins min" else "$hours hr"
        else -> "$mins min"
    }
}

private val DpSizeConverter = TwoWayConverter<DpSize, AnimationVector2D>(
    convertToVector = { AnimationVector2D(it.width.value, it.height.value) },
    convertFromVector = { DpSize(it.v1.dp, it.v2.dp) },
)
