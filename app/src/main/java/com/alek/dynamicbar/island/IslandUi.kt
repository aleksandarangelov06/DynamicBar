@file:OptIn(ExperimentalFoundationApi::class)

package com.alek.dynamicbar.island

import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alek.dynamicbar.R
import com.alek.dynamicbar.settings.AccentColor
import com.alek.dynamicbar.settings.IslandSettings
import com.alek.dynamicbar.settings.SettingsStore
import kotlinx.coroutines.delay
import java.util.Date
import java.util.Locale

private val TextPrimary = Color.White
private val TextSecondary = Color(0xFF98989F)
private val ChargeGreen = Color(0xFF34C759)
private val LowRed = Color(0xFFFF453A)

/** The strip at the top of the island that the camera sits in the middle of. */
private data class BandMetrics(val height: Dp, val gap: Dp)

private val LocalBand = staticCompositionLocalOf { BandMetrics(36.dp, 42.dp) }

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
    val hidden = content is IslandContent.Hidden
    val alpha by animateFloatAsState(
        targetValue = if (hidden) 0f else 1f,
        animationSpec = if (hidden) tween(240, delayMillis = 80) else tween(120),
        label = "islandAlpha",
    )
    val band = BandMetrics(
        height = IslandLayout.compactHeight(geometry, settings),
        gap = IslandLayout.cameraGap(geometry, settings),
    )
    val accent = accentColor(settings, content)

    CompositionLocalProvider(LocalBand provides band) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(
                Modifier
                    .size(size)
                    .graphicsLayer {
                        this.alpha = alpha
                        shape = RoundedCornerShape(corner)
                        clip = true
                    }
                    .background(Color.Black)
                    .islandGestures()
            ) {
                AnimatedContent(
                    targetState = content,
                    modifier = Modifier.fillMaxSize(),
                    contentKey = { it::class },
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
        is IslandContent.NotificationBanner -> NotificationBanner(c.info)
        is IslandContent.StatusExpanded -> StatusExpanded(c.battery)
        is IslandContent.MusicExpanded -> MusicExpanded(c.media, accent)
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
    lineHeight = size * 1.25f,
    modifier = modifier,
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
                        maxLines = 1, softWrap = false,
                    )
                }
            }
        },
    )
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
private fun MusicExpanded(m: MediaInfo, accent: Color) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Band(
            left = { IslandText("Now playing", color = TextSecondary, size = 12.sp) },
            right = { Equalizer(m.isPlaying, accent, Modifier.size(20.dp, 14.dp)) },
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            AlbumArt(m.art, 54.dp, 12.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    m.title.ifBlank { "Unknown title" },
                    color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, modifier = Modifier.basicMarquee(),
                )
                if (m.artist.isNotBlank()) IslandText(m.artist, color = TextSecondary, size = 14.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        SeekBar(m)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(R.drawable.ic_prev, "Previous", 30.dp) { IslandController.previous() }
            ControlButton(
                if (m.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                if (m.isPlaying) "Pause" else "Play", 38.dp,
            ) { IslandController.playPause() }
            ControlButton(R.drawable.ic_next, "Next", 30.dp) { IslandController.next() }
        }
    }
}

@Composable
private fun AlbumArt(art: Bitmap?, size: Dp, corner: Dp) {
    val image = remember(art) { art?.asImageBitmap() }
    val shape = RoundedCornerShape(corner)
    if (image != null) {
        Image(
            image, contentDescription = "Album art", contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(shape),
        )
    } else {
        Box(
            Modifier.size(size).clip(shape).background(Color(0xFF2C2C2E)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_music), contentDescription = null,
                tint = TextSecondary, modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}

/** Four bouncing bars. They settle flat when playback pauses. */
@Composable
private fun Equalizer(playing: Boolean, color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "eq")
    val bars = listOf(430, 560, 370, 500).mapIndexed { i, duration ->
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
    val activity by animateFloatAsState(if (playing) 1f else 0f, tween(400), label = "eqActivity")
    Canvas(modifier) {
        val gap = size.width * 0.14f
        val barW = (size.width - gap * (bars.size - 1)) / bars.size
        bars.forEachIndexed { i, bar ->
            val frac = 0.18f + (bar.value - 0.18f) * activity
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
private fun ControlButton(icon: Int, label: String, size: Dp, onClick: () -> Unit) {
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
            .clip(CircleShape)
            .background(if (pressed) TextPrimary.copy(alpha = 0.12f) else Color.Transparent)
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
            Icon(painterResource(res), contentDescription = label, tint = TextPrimary, modifier = Modifier.size(size))
        }
    }
}

// ---------------------------------------------------------------- Notifications

@Composable
private fun NotificationBanner(n: NotificationInfo) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Band(
            left = { IslandText(n.appName, color = TextSecondary, size = 12.sp) },
            right = { IslandText("now", color = TextSecondary, size = 12.sp) },
        )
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
                painterResource(R.drawable.ic_bell), contentDescription = null,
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

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Band(
            left = { IslandText(time, size = 14.sp, weight = FontWeight.SemiBold) },
            right = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IslandText("${b.level}%", color = color, weight = FontWeight.SemiBold)
                    Spacer(Modifier.width(5.dp))
                    BatteryGlyph(b.level, color, Modifier.size(22.dp, 11.dp))
                }
            },
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        ) {
            BatteryGlyph(b.level, color, Modifier.size(54.dp, 26.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                IslandText(
                    if (b.charging) "Charging · ${b.level}%" else "Battery · ${b.level}%",
                    size = 16.sp, weight = FontWeight.SemiBold,
                )
                IslandText(date, color = TextSecondary)
            }
        }
    }
}

private val DpSizeConverter = TwoWayConverter<DpSize, AnimationVector2D>(
    convertToVector = { AnimationVector2D(it.width.value, it.height.value) },
    convertFromVector = { DpSize(it.v1.dp, it.v2.dp) },
)
