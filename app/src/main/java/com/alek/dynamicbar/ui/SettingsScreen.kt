@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alek.dynamicbar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.alek.dynamicbar.R
import com.alek.dynamicbar.island.IslandController
import com.alek.dynamicbar.island.NotificationInfo
import com.alek.dynamicbar.service.IslandAccessibilityService
import com.alek.dynamicbar.service.ShizukuSetup
import com.alek.dynamicbar.service.SystemPopups
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.launch
import com.alek.dynamicbar.settings.AccentColor
import com.alek.dynamicbar.settings.AnimationStyle
import com.alek.dynamicbar.settings.IslandSettings
import com.alek.dynamicbar.settings.SettingsStore
import kotlin.math.roundToInt

private enum class Disclosure { Accessibility, Notifications }

@Composable
fun SettingsScreen(resumeTick: Int) {
    val context = LocalContext.current
    val settings by SettingsStore.settings.collectAsState()
    val serviceRunning by IslandAccessibilityService.running.collectAsState()
    val accessibilityOn = remember(resumeTick, serviceRunning) { Permissions.isAccessibilityOn(context) }
    val notificationsOn = remember(resumeTick) { Permissions.isNotificationAccessOn(context) }
    var popupRefresh by remember { mutableIntStateOf(0) }
    val canHidePopups = remember(resumeTick, popupRefresh) { SystemPopups.canControl(context) }
    var disclosure by remember { mutableStateOf<Disclosure?>(null) }
    var previewPinned by remember { mutableStateOf(false) }

    fun set(transform: (IslandSettings) -> IslandSettings) = SettingsStore.update(transform)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // Content scrolls behind the transparent status and navigation bars; the padding
        // only makes sure the first and last items start clear of them.
        val bars = WindowInsets.safeDrawing.asPaddingValues()
        val layoutDirection = LocalLayoutDirection.current
        LazyColumn(
            contentPadding = PaddingValues(
                start = bars.calculateStartPadding(layoutDirection) + 16.dp,
                end = bars.calculateEndPadding(layoutDirection) + 16.dp,
                top = bars.calculateTopPadding() + 24.dp,
                bottom = bars.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    Text("DynamicBar", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Live activities around your camera. Tap the camera to open the island, " +
                            "swipe down on it to open notifications, long-press to come back here.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Section("Setup") {
                    PermissionRow(
                        title = "Island overlay",
                        description = "Draws the island over your status bar.",
                        granted = accessibilityOn,
                        onClick = { disclosure = Disclosure.Accessibility },
                    )
                    PermissionRow(
                        title = "Notifications and music",
                        description = "Shows notifications and lets you control music.",
                        granted = notificationsOn,
                        onClick = { disclosure = Disclosure.Notifications },
                    )
                    if (!accessibilityOn) {
                        Text(
                            "If the DynamicBar switch in Accessibility is greyed out: open App info, " +
                                "tap the menu in the top corner, choose Allow restricted settings, then try again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { Permissions.openAppInfo(context) }) { Text("Open App info") }
                    }
                }
            }

            item {
                Section("Try it") {
                    if (!accessibilityOn) {
                        Text(
                            "Turn on the island overlay first.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { IslandController.showCharging(force = true) }) { Text("Charging") }
                        FilledTonalButton(onClick = { IslandController.showNotification(testNotification(context)) }) {
                            Text("Notification")
                        }
                        FilledTonalButton(onClick = { IslandController.expand() }) { Text("Expand") }
                    }
                }
            }

            item {
                Section("Show in the island") {
                    SwitchRow("Charging", "When you plug in your phone", settings.showCharging) { v ->
                        set { it.copy(showCharging = v) }
                    }
                    SwitchRow("Music", "Now playing, with controls when expanded", settings.showMusic) { v ->
                        set { it.copy(showMusic = v) }
                    }
                    SwitchRow(
                        "Keep music visible", "Stay open while music plays. Off: only flash on new songs",
                        settings.keepMusicWhilePlaying, enabled = settings.showMusic,
                    ) { v -> set { it.copy(keepMusicWhilePlaying = v) } }
                    SwitchRow("Notifications", "Pops down when a notification arrives", settings.showNotifications) { v ->
                        set { it.copy(showNotifications = v) }
                    }
                    if (canHidePopups) {
                        SwitchRow(
                            "Hide Android's pop-ups", "So notifications only appear once, in the island",
                            settings.hideSystemPopups, enabled = settings.showNotifications,
                        ) { v -> set { it.copy(hideSystemPopups = v) } }
                    } else if (settings.showNotifications) {
                        PopupSetup(
                            refreshKey = resumeTick + popupRefresh,
                            showAnyway = settings.showWithoutPopupSetup,
                            onShowAnywayChange = { v -> set { it.copy(showWithoutPopupSetup = v) } },
                            onGranted = {
                                popupRefresh++
                                SystemPopups.recheck.value++
                            },
                        )
                    }
                }
            }

            item {
                Section("Look and feel") {
                    Label("Animation")
                    ChipRow(AnimationStyle.entries, settings.animationStyle, { it.label }) { v ->
                        set { it.copy(animationStyle = v) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Label("Accent color")
                    ChipRow(AccentColor.entries, settings.accent, { it.label }, swatch = { Color(it.argb) }) { v ->
                        set { it.copy(accent = v) }
                    }
                    Spacer(Modifier.height(8.dp))
                    // Moving these shows the matching island shape so you can see the curve change.
                    SliderRow("Pill curve", settings.compactRoundness, 0..100, unit = "%") { v ->
                        set { it.copy(compactRoundness = v) }
                        IslandController.previewWhileAdjusting()
                    }
                    SliderRow("Expanded curve", settings.expandedCorner, 8..56, signed = false) { v ->
                        set { it.copy(expandedCorner = v) }
                        IslandController.expand()
                    }
                }
            }

            item {
                Section("Fit to your camera") {
                    Text(
                        "The island appears while you move a slider.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SwitchRow("Keep preview on", "Leave the island showing until you turn this off", previewPinned) { v ->
                        previewPinned = v
                        IslandController.setPreviewPinned(v)
                    }
                    // Each change shows the island so you can see the result right away.
                    fun adjust(transform: (IslandSettings) -> IslandSettings) {
                        set(transform)
                        IslandController.previewWhileAdjusting()
                    }
                    SliderRow("Horizontal position", settings.offsetX, -40..40) { v -> adjust { it.copy(offsetX = v) } }
                    SliderRow("Vertical position", settings.offsetY, -20..20) { v -> adjust { it.copy(offsetY = v) } }
                    SliderRow("Width", settings.widthAdjust, -40..80) { v -> adjust { it.copy(widthAdjust = v) } }
                    SliderRow("Height", settings.heightAdjust, -10..14) { v -> adjust { it.copy(heightAdjust = v) } }
                    TextButton(onClick = {
                        adjust { it.copy(offsetX = 0, offsetY = 0, widthAdjust = 0, heightAdjust = 0) }
                    }) { Text("Reset size and position") }
                }
            }

            item {
                Section("Timing and behavior") {
                    SliderRow("Notification time", settings.notificationSeconds, 2..10, unit = "s") { v ->
                        set { it.copy(notificationSeconds = v) }
                    }
                    SliderRow("Charging time", settings.chargingSeconds, 2..8, unit = "s") { v ->
                        set { it.copy(chargingSeconds = v) }
                    }
                    SwitchRow("Haptics", "A light tap when the island opens", settings.haptics) { v ->
                        set { it.copy(haptics = v) }
                    }
                    SwitchRow("Hide in landscape", "Keeps videos and games clear", settings.hideInLandscape) { v ->
                        set { it.copy(hideInLandscape = v) }
                    }
                }
            }

            item { Footer() }
        }
    }

    when (disclosure) {
        Disclosure.Accessibility -> DisclosureDialog(
            title = "Island overlay",
            body = "DynamicBar uses the Accessibility API only to draw the island over your status bar " +
                "and to respond when you tap or swipe on it.\n\n" +
                "It does not read what's on your screen, see what you type, or collect or share any data.\n\n" +
                "On the next screen, open DynamicBar and turn it on.",
            onAgree = {
                disclosure = null
                Permissions.openAccessibilitySettings(context)
            },
            onDismiss = { disclosure = null },
        )
        Disclosure.Notifications -> DisclosureDialog(
            title = "Notifications and music",
            body = "DynamicBar reads incoming notifications to show them in the island, and reads what's " +
                "playing so you can control music from it.\n\n" +
                "Nothing leaves your phone.",
            onAgree = {
                disclosure = null
                Permissions.openNotificationAccessSettings(context)
            },
            onDismiss = { disclosure = null },
        )
        null -> Unit
    }
}

/** Version and the Alek Studios mark, which does a little bounce when tapped. */
@Composable
private fun Footer() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    val bounce = remember { Animatable(1f) }

    Column(
        Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(20.dp))
        Text(
            "Version $version",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Alek Studios™",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                }
                .pointerInput(Unit) {
                    detectTapGestures {
                        scope.launch {
                            bounce.animateTo(1.08f, tween(140))
                            bounce.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f))
                        }
                    }
                },
        )
    }
}

/**
 * Shown when Android's pop-ups can't be hidden yet. Walks the user through Shizuku (no PC),
 * offers the USB command as a second option, and lets them show notifications anyway.
 */
@Composable
private fun PopupSetup(
    refreshKey: Int,
    showAnyway: Boolean,
    onShowAnywayChange: (Boolean) -> Unit,
    onGranted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val shizukuAlive by ShizukuSetup.binderAlive.collectAsState()
    var localTick by remember { mutableIntStateOf(0) }
    val state = remember(refreshKey, shizukuAlive, localTick) { ShizukuSetup.state(context) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showPc by remember { mutableStateOf(false) }
    val command = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("One more step for notifications", fontWeight = FontWeight.SemiBold)
            Text(
                "Android shows its own pop-up for every notification, so without this step they'd " +
                    "appear twice. Island notifications stay off until it's done.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Easiest: the free Shizuku app. No PC needed, and you only do it once.",
                style = MaterialTheme.typography.bodySmall,
            )

            when (state) {
                ShizukuSetup.State.NotInstalled ->
                    Button(onClick = { ShizukuSetup.openStorePage(context) }) { Text("Get Shizuku") }

                ShizukuSetup.State.NotRunning -> {
                    Text(
                        "Open Shizuku and start it with Wireless debugging, then come back here.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = { ShizukuSetup.openShizuku(context) }) { Text("Open Shizuku") }
                }

                ShizukuSetup.State.TooOld -> {
                    Text("Your copy of Shizuku is too old. Update it, then come back.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { ShizukuSetup.openStorePage(context) }) { Text("Update Shizuku") }
                }

                ShizukuSetup.State.NeedsPermission, ShizukuSetup.State.Ready ->
                    Button(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                error = null
                                val allowed = state == ShizukuSetup.State.Ready || ShizukuSetup.requestPermission()
                                val granted = allowed && ShizukuSetup.grantPopupPermission(context)
                                busy = false
                                localTick++
                                if (granted) onGranted()
                                else error = if (!allowed) "Shizuku access wasn't allowed. Tap to try again."
                                else "That didn't work. Try the PC option below."
                            }
                        },
                    ) { Text(if (busy) "Setting up..." else "Set up with Shizuku") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            TextButton(onClick = { showPc = !showPc }) {
                Text(if (showPc) "Hide PC option" else "Have a PC? Use USB instead")
            }
            if (showPc) {
                Text(
                    "Turn on USB debugging, plug in your phone, and run this on your PC:",
                    style = MaterialTheme.typography.bodySmall,
                )
                SelectionContainer {
                    Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { clipboard.setText(AnnotatedString(command)) }) { Text("Copy command") }
            }

            SwitchRow(
                "Show anyway", "Use island notifications now. They'll appear twice.",
                showAnyway, onChange = onShowAnywayChange,
            )
        }
    }
}

private fun testNotification(context: android.content.Context): NotificationInfo {
    val px = (40 * context.resources.displayMetrics.density).toInt()
    val icon = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.toBitmap(px, px)
    return NotificationInfo(
        key = "dynamicbar-test",
        packageName = context.packageName,
        appName = "DynamicBar",
        title = "Hello from the island",
        text = "This is how your notifications will look. Tap to open, swipe up to dismiss.",
        icon = icon,
        contentIntent = null,
        autoCancel = false,
    )
}

// ---------------------------------------------------------------- Building blocks

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            content()
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun PermissionRow(title: String, description: String, granted: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        if (granted) {
            Text("On", color = Color(0xFF34C759), fontWeight = FontWeight.SemiBold)
        } else {
            Button(onClick = onClick) { Text("Turn on") }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Int,
    range: IntRange,
    unit: String = "dp",
    signed: Boolean = unit == "dp",
    onChange: (Int) -> Unit,
) {
    Column {
        Row {
            Text(label, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(
                (if (signed && value > 0) "+" else "") + "$value $unit",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    swatch: ((T) -> Color)? = null,
    onSelect: (T) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
                leadingIcon = swatch?.let { colorOf ->
                    {
                        Surface(
                            modifier = Modifier.size(14.dp).clip(CircleShape),
                            color = colorOf(option),
                        ) {}
                    }
                },
            )
        }
    }
}

@Composable
private fun DisclosureDialog(title: String, body: String, onAgree: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { Button(onClick = onAgree) { Text("Continue") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}
