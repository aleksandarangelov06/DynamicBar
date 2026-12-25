@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alek.dynamicbar.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.alek.dynamicbar.R
import com.alek.dynamicbar.island.ConnectedDevice
import com.alek.dynamicbar.island.IslandController
import com.alek.dynamicbar.island.IslandLayout
import com.alek.dynamicbar.island.NotificationInfo
import com.alek.dynamicbar.island.OutputKind
import com.alek.dynamicbar.service.AudioLevels
import com.alek.dynamicbar.service.AudioRoutes
import com.alek.dynamicbar.service.IslandAccessibilityService
import com.alek.dynamicbar.service.IslandTileService
import com.alek.dynamicbar.service.ShizukuSetup
import com.alek.dynamicbar.service.SystemPopups
import com.alek.dynamicbar.settings.AccentColor
import com.alek.dynamicbar.settings.AnimationStyle
import com.alek.dynamicbar.settings.IconStyle
import com.alek.dynamicbar.settings.IslandColor
import com.alek.dynamicbar.settings.IslandSettings
import com.alek.dynamicbar.settings.SettingsStore
import com.alek.dynamicbar.settings.islandArgb
import com.alek.dynamicbar.update.AppUpdater
import com.alek.dynamicbar.update.PatchNotes
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class Disclosure { Accessibility, Notifications, MusicSync, Bluetooth }

/** The pages under the home screen, laid out like Pixel's Settings app. */
private enum class Page(val title: String, val icon: Int) {
    Setup("Setup", R.drawable.ic_setup),
    TryIt("Try it", R.drawable.ic_touch),
    Show("Show in the island", R.drawable.ic_island),
    Style("Colors and style", R.drawable.ic_palette),
    Shape("Shape", R.drawable.ic_shape),
    Fit("Fit to your camera", R.drawable.ic_fit),
    Timing("Timing and behavior", R.drawable.ic_timer),
    Updates("App updates", R.drawable.ic_update),
}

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
    var audioRefresh by remember { mutableIntStateOf(0) }
    val audioOn = remember(resumeTick, audioRefresh) { AudioLevels.hasPermission(context) }
    var audioDenied by remember { mutableStateOf(false) }
    var bluetoothRefresh by remember { mutableIntStateOf(0) }
    val bluetoothOn = remember(resumeTick, bluetoothRefresh) { AudioRoutes.hasBluetoothPermission(context) }
    val bluetoothPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        bluetoothRefresh++
        AudioRoutes.enableBattery()
    }
    val audioPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        audioRefresh++
        audioDenied = !granted
    }
    var previewPinned by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    BackHandler(enabled = page != null) { page = null }

    fun set(transform: (IslandSettings) -> IslandSettings) = SettingsStore.update(transform)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        // Pages slide sideways like Pixel's Settings: in from the right, back out to the right.
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val dir = if (targetState != null) 1 else -1
                (slideInHorizontally(tween(300)) { it / 5 * dir } + fadeIn(tween(220, delayMillis = 60)))
                    .togetherWith(slideOutHorizontally(tween(300)) { -it / 5 * dir } + fadeOut(tween(120)))
            },
            label = "settingsPage",
        ) { current ->
            PageList(title = current?.title ?: "DynamicBar", onBack = if (current != null) ({ page = null }) else null) {
                when (current) {
                    null -> {
                        item {
                            MainSwitch("Use DynamicBar", settings.islandEnabled) { v ->
                                set { it.copy(islandEnabled = v) }
                                IslandTileService.requestUpdate(context)
                            }
                        }
                        val needed = listOf(accessibilityOn, notificationsOn).count { !it }
                        item {
                            Group {
                                NavTile(
                                    Page.Setup, if (needed == 0) "All set" else "$needed to turn on",
                                    highlight = needed > 0,
                                ) { page = it }
                                NavTile(Page.TryIt, "Show each kind of island") { page = it }
                            }
                        }
                        item {
                            Group {
                                NavTile(Page.Show, "Music, notifications and more") { page = it }
                                NavTile(
                                    Page.Style,
                                    "${settings.iconStyle.label} icons, ${settings.islandColor.label.lowercase()} island",
                                ) { page = it }
                                NavTile(Page.Shape, "Corners and how tall the open island is") { page = it }
                                NavTile(Page.Fit, "Line the pill up with your camera") { page = it }
                                NavTile(Page.Timing, "How long things show, haptics, landscape") { page = it }
                            }
                        }
                        item {
                            val version = remember { AppUpdater.installedVersion(context) }
                            Group { NavTile(Page.Updates, "Version $version") { page = it } }
                        }
                        item { Footer() }
                    }

                    Page.Setup -> {
                        item {
                            Group {
                                PermissionTile(
                                    "Island overlay", "Draws the island over your status bar",
                                    accessibilityOn,
                                ) { disclosure = Disclosure.Accessibility }
                                PermissionTile(
                                    "Notifications and music", "Shows notifications and lets you control music",
                                    notificationsOn,
                                ) { disclosure = Disclosure.Notifications }
                                PermissionTile(
                                    "Music sync (optional)", "Makes the equalizer bars move with the beat of your music",
                                    audioOn,
                                ) { disclosure = Disclosure.MusicSync }
                            }
                        }
                        if (audioDenied && !audioOn) {
                            item {
                                Note(
                                    "Android didn't allow music sync. To turn it on later, open App info, " +
                                        "tap Permissions, then Microphone.",
                                )
                                TextButton(onClick = { Permissions.openAppInfo(context) }) { Text("Open App info") }
                            }
                        }
                        if (!accessibilityOn || !notificationsOn) {
                            item {
                                Note(
                                    "Android blocks these for apps installed from an APK. If it says access was denied " +
                                        "or the switch is greyed out: open App info, tap the menu in the top corner, " +
                                        "choose Allow restricted settings, then tap Turn on again.",
                                )
                                TextButton(onClick = { Permissions.openAppInfo(context) }) { Text("Open App info") }
                            }
                        }
                    }

                    Page.TryIt -> {
                        if (!accessibilityOn) item { Note("Turn on the island overlay in Setup first.") }
                        item { TryItGroup() }
                    }

                    Page.Show -> {
                        item {
                            Group {
                                SwitchTile("Charging", "When you plug in your phone", settings.showCharging) { v ->
                                    set { it.copy(showCharging = v) }
                                }
                                SwitchTile("Music", "Now playing, with controls when expanded", settings.showMusic) { v ->
                                    set { it.copy(showMusic = v) }
                                }
                                SwitchTile(
                                    "Keep music visible", "Stay open while music plays. Off: only flash on new songs",
                                    settings.keepMusicWhilePlaying, enabled = settings.showMusic,
                                ) { v -> set { it.copy(keepMusicWhilePlaying = v) } }
                                SwitchTile("Alarms", "Alarms and finished timers while they ring", settings.showTimers) { v ->
                                    set { it.copy(showTimers = v) }
                                }
                                SwitchTile("Calls", "Answer or decline, then a timer while you talk", settings.showCalls) { v ->
                                    set { it.copy(showCalls = v) }
                                }
                                SwitchTile("Deliveries and rides", "How far away your order or driver is", settings.showDeliveries) { v ->
                                    set { it.copy(showDeliveries = v) }
                                }
                                SwitchTile("Navigation", "The next turn from Google Maps or Waze", settings.showNavigation) { v ->
                                    set { it.copy(showNavigation = v) }
                                }
                                SwitchTile("Bluetooth devices", "When headphones or speakers connect", settings.showDevices) { v ->
                                    set { it.copy(showDevices = v) }
                                }
                                if (settings.showDevices && !bluetoothOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    ActionTile(null, "Show headphone battery", "Needs the Nearby devices permission") {
                                        disclosure = Disclosure.Bluetooth
                                    }
                                }
                            }
                        }
                        item {
                            GroupTitle("Notifications")
                            Group {
                                SwitchTile(
                                    "Notifications", "Pops down when a notification arrives. More arriving at once stack up",
                                    settings.showNotifications,
                                ) { v -> set { it.copy(showNotifications = v) } }
                                if (canHidePopups) {
                                    SwitchTile(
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
                    }

                    Page.Style -> {
                        item {
                            Group {
                                // Shows the charging island so the new battery and icons are visible right away.
                                ChoiceTile("Icon style", null, IconStyle.entries, settings.iconStyle, { it.label }) { v ->
                                    set { it.copy(iconStyle = v) }
                                    IslandController.previewWhileAdjusting()
                                }
                                ChoiceTile(
                                    "Island color", "Black blends into the camera. Other colors make the island stand out",
                                    IslandColor.entries, settings.islandColor, { it.label },
                                    swatch = { Color(settings.copy(islandColor = it).islandArgb(context)) },
                                ) { v ->
                                    set { it.copy(islandColor = v) }
                                    IslandController.previewWhileAdjusting()
                                }
                                if (settings.islandColor == IslandColor.Custom) {
                                    SliderTile("Hue", settings.customHue, 0..359, unit = "°", signed = false) { v ->
                                        set { it.copy(customHue = v) }
                                        IslandController.previewWhileAdjusting()
                                    }
                                    SliderTile("Brightness", settings.customShade, 0..100, unit = "%", signed = false) { v ->
                                        set { it.copy(customShade = v) }
                                        IslandController.previewWhileAdjusting()
                                    }
                                }
                                ChoiceTile(
                                    "Accent color", null, AccentColor.entries, settings.accent, { it.label },
                                    swatch = { Color(it.argb) },
                                ) { v -> set { it.copy(accent = v) } }
                                ChoiceTile("Animation", null, AnimationStyle.entries, settings.animationStyle, { it.label }) { v ->
                                    set { it.copy(animationStyle = v) }
                                }
                            }
                        }
                    }

                    Page.Shape -> {
                        item { Note("The island appears while you move a slider, so you can see the change.") }
                        item {
                            Group {
                                SwitchTile("Keep preview on", "Leave the island showing until you turn this off", previewPinned) { v ->
                                    previewPinned = v
                                    IslandController.setPreviewPinned(v)
                                }
                            }
                        }
                        item {
                            Group {
                                SliderTile("Pill curve", settings.compactRoundness, 0..100, unit = "%") { v ->
                                    set { it.copy(compactRoundness = v) }
                                    IslandController.previewWhileAdjusting()
                                }
                                SliderTile("Expanded curve", settings.expandedCorner, 8..56, signed = false) { v ->
                                    set { it.copy(expandedCorner = v) }
                                    IslandController.expand()
                                }
                                SliderTile("Expanded height", settings.expandedHeight, IslandLayout.EXPANDED_HEIGHT_RANGE) { v ->
                                    set { it.copy(expandedHeight = v) }
                                    IslandController.expand()
                                }
                            }
                        }
                        item {
                            GroupTitle("Try it")
                            TryItGroup()
                        }
                    }

                    Page.Fit -> {
                        // Each change shows the island so you can see the result right away.
                        fun adjust(transform: (IslandSettings) -> IslandSettings) {
                            set(transform)
                            IslandController.previewWhileAdjusting()
                        }
                        item { Note("The island appears while you move a slider.") }
                        item {
                            Group {
                                SwitchTile("Keep preview on", "Leave the island showing until you turn this off", previewPinned) { v ->
                                    previewPinned = v
                                    IslandController.setPreviewPinned(v)
                                }
                            }
                        }
                        item {
                            Group {
                                SliderTile("Horizontal position", settings.offsetX, -40..40) { v -> adjust { it.copy(offsetX = v) } }
                                SliderTile("Vertical position", settings.offsetY, -20..20) { v -> adjust { it.copy(offsetY = v) } }
                                SliderTile("Width", settings.widthAdjust, -40..80) { v -> adjust { it.copy(widthAdjust = v) } }
                                SliderTile("Height", settings.heightAdjust, -10..14) { v -> adjust { it.copy(heightAdjust = v) } }
                            }
                        }
                        item {
                            TextButton(onClick = {
                                adjust { it.copy(offsetX = 0, offsetY = 0, widthAdjust = 0, heightAdjust = 0) }
                            }) { Text("Reset size and position") }
                        }
                    }

                    Page.Timing -> {
                        item {
                            Group {
                                SliderTile("Notification time", settings.notificationSeconds, 2..10, unit = "s") { v ->
                                    set { it.copy(notificationSeconds = v) }
                                }
                                SliderTile("Charging time", settings.chargingSeconds, 2..8, unit = "s") { v ->
                                    set { it.copy(chargingSeconds = v) }
                                }
                            }
                        }
                        item {
                            Group {
                                SwitchTile("Haptics", "A light tap when the island opens", settings.haptics) { v ->
                                    set { it.copy(haptics = v) }
                                }
                                SwitchTile("Hide in landscape", "Keeps videos and games clear", settings.hideInLandscape) { v ->
                                    set { it.copy(hideInLandscape = v) }
                                }
                            }
                        }
                    }

                    Page.Updates -> item { UpdatesPage() }
                }
            }
        }
    }

    when (disclosure) {
        Disclosure.Accessibility -> DisclosureDialog(
            title = "Island overlay",
            body = "DynamicBar uses the Accessibility API only to draw the island over your status bar " +
                "and to respond when you tap or swipe on it.\n\n" +
                "It does not read what's on your screen, see what you type in other apps, or collect or share any data.\n\n" +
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
                "playing so you can control music from it. It can also press the buttons on a message or call for you, " +
                "such as Reply, Mark as read and Answer, only when you tap them.\n\n" +
                "DynamicBar never sends your notifications anywhere. Replies go through the app they came from.",
            onAgree = {
                disclosure = null
                Permissions.openNotificationAccessSettings(context)
            },
            onDismiss = { disclosure = null },
        )
        Disclosure.Bluetooth -> DisclosureDialog(
            title = "Headphone battery",
            body = "To show how much battery your headphones have when they connect, DynamicBar needs " +
                "Android's Nearby devices permission.\n\n" +
                "It only reads the battery level of Bluetooth devices you've already paired. It doesn't " +
                "scan for devices or connect to anything.",
            onAgree = {
                disclosure = null
                bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            },
            onDismiss = { disclosure = null },
        )
        Disclosure.MusicSync -> DisclosureDialog(
            title = "Music sync",
            body = "To move the equalizer with your music, DynamicBar measures how loud the bass, mids " +
                "and treble are in the sound your phone is playing.\n\n" +
                "Android groups this under the microphone permission, but DynamicBar never turns on " +
                "the microphone. Nothing is recorded, saved or shared.",
            onAgree = {
                disclosure = null
                audioPermission.launch(Manifest.permission.RECORD_AUDIO)
            },
            onDismiss = { disclosure = null },
        )
        null -> Unit
    }
}

private enum class UpdatePhase { Idle, Checking, Current, Available, Downloading, Permission, Error }

/** Checks GitHub for a newer release and installs it, like Alek Weather's App updates card. */
@Composable
private fun UpdatesPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(UpdatePhase.Idle) }
    var release by remember { mutableStateOf<AppUpdater.Release?>(null) }
    var pct by remember { mutableIntStateOf(0) }
    val current = remember { AppUpdater.installedVersion(context) }
    var auto by remember { mutableStateOf(AppUpdater.autoEnabled(context)) }
    var canNotify by remember { mutableStateOf(AppUpdater.canNotify(context)) }
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = AppUpdater.canNotify(context)
    }

    fun check() {
        phase = UpdatePhase.Checking
        scope.launch {
            phase = try {
                val latest = AppUpdater.fetchLatest(context)
                release = latest
                if (latest.apkUrl != null && AppUpdater.isNewer(latest.version, current)) UpdatePhase.Available
                else UpdatePhase.Current
            } catch (e: Exception) {
                UpdatePhase.Error
            }
        }
    }

    fun install() {
        val url = release?.apkUrl ?: return
        if (!AppUpdater.canInstall(context)) {
            phase = UpdatePhase.Permission
            AppUpdater.openInstallPermission(context)
            return
        }
        pct = 0
        phase = UpdatePhase.Downloading
        scope.launch {
            try {
                AppUpdater.downloadAndInstall(context, url) { pct = it }
                phase = UpdatePhase.Available // Still offered if the installer is cancelled.
            } catch (e: Exception) {
                phase = UpdatePhase.Error
            }
        }
    }

    val status = when (phase) {
        UpdatePhase.Idle -> "Tap Check to look for a new version"
        UpdatePhase.Available -> "A new version is ready to install"
        UpdatePhase.Checking -> "Checking for updates..."
        UpdatePhase.Current -> "You're on the latest version"
        UpdatePhase.Downloading -> "Downloading... $pct%"
        UpdatePhase.Permission -> "Allow installs from DynamicBar, then tap Update again"
        UpdatePhase.Error -> "Couldn't check for updates. Try again later"
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Group {
            Tile {
                Column(Modifier.weight(1f)) {
                    TileTitle(if (phase == UpdatePhase.Available) "Version ${release?.version} available" else "Version $current")
                    TileSummary(status)
                }
                Spacer(Modifier.width(12.dp))
                if (phase == UpdatePhase.Available || phase == UpdatePhase.Permission) {
                    Button(onClick = { install() }) { Text("Update") }
                } else {
                    FilledTonalButton(
                        onClick = { check() },
                        enabled = phase != UpdatePhase.Checking && phase != UpdatePhase.Downloading,
                    ) { Text("Check") }
                }
            }
        }
        Group {
            SwitchTile(
                "Update automatically",
                if (AppUpdater.canInstallSilently()) {
                    "New versions download in the background and install while your screen is off"
                } else {
                    "New versions download in the background, then a notification lets you install them"
                },
                auto,
            ) { on ->
                auto = on
                AppUpdater.setAutoEnabled(context, on)
            }
            if (auto && !canNotify && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActionTile(null, "Allow update notifications", "So you hear about new versions") {
                    notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        Column {
            GroupTitle("What's new")
            Group {
                PatchNotes.all.forEach { version ->
                    Tile {
                        Column(Modifier.weight(1f)) {
                            TileTitle("Version ${version.name}")
                            Spacer(Modifier.height(4.dp))
                            version.changes.forEach { TileSummary(it) }
                        }
                    }
                }
            }
        }
    }
}

/** Version and the Alek Studios mark, which does a little bounce when tapped. */
/** Buttons that show each kind of island. Used on the Try it page and under the Shape sliders. */
@Composable
private fun TryItGroup() {
    val context = LocalContext.current
    Group {
        ActionTile(R.drawable.ic_bolt, "Charging", "The battery level when you plug in") {
            IslandController.showCharging(force = true)
        }
        ActionTile(R.drawable.ic_bell, "Notification", "A banner that drops down from the camera") {
            IslandController.showNotification(testNotification(context))
        }
        ActionTile(R.drawable.ic_island, "Expand", "The island opened up, as if you tapped it") {
            IslandController.expand()
        }
        ActionTile(R.drawable.ic_bluetooth, "Bluetooth", "Headphones connecting") {
            IslandController.showDevice(
                ConnectedDevice("demo", "Headphones", OutputKind.Bluetooth, battery = 80)
            )
        }
    }
}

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
        Spacer(Modifier.height(24.dp))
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

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TILE_CORNER))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TileTitle("One more step for notifications")
        TileSummary(
            "Android shows its own pop-up for every notification, so without this step they'd " +
                "appear twice. Island notifications stay off until it's done.",
        )
        TileSummary("Easiest: the free Shizuku app. No PC needed, and you only do it once.")

        when (state) {
            ShizukuSetup.State.NotInstalled ->
                Button(onClick = { ShizukuSetup.openStorePage(context) }) { Text("Get Shizuku") }

            ShizukuSetup.State.NotRunning -> {
                TileSummary("Open Shizuku and start it with Wireless debugging, then come back here.")
                Button(onClick = { ShizukuSetup.openShizuku(context) }) { Text("Open Shizuku") }
            }

            ShizukuSetup.State.TooOld -> {
                TileSummary("Your copy of Shizuku is too old. Update it, then come back.")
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
            TileSummary("Turn on USB debugging, plug in your phone, and run this on your PC:")
            SelectionContainer {
                Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { clipboard.setText(AnnotatedString(command)) }) { Text("Copy command") }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TileTitle("Show anyway")
                TileSummary("Use island notifications now. They'll appear twice.")
            }
            Spacer(Modifier.width(16.dp))
            PixelSwitch(showAnyway, onChange = onShowAnywayChange)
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
// Modeled on Pixel's Settings app: tiles grouped into a card with big outer corners, small inner
// corners and a thin gap between tiles.

private val GROUP_CORNER = 28.dp
private val TILE_CORNER = 4.dp

/** A page: big title (with a round back button on inner pages), then its groups. */
@Composable
private fun PageList(title: String, onBack: (() -> Unit)?, content: LazyListScope.() -> Unit) {
    // Content scrolls behind the transparent status and navigation bars; the padding
    // only makes sure the first and last items start clear of them.
    val bars = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = bars.calculateStartPadding(layoutDirection) + 16.dp,
            end = bars.calculateEndPadding(layoutDirection) + 16.dp,
            top = bars.calculateTopPadding() + 16.dp,
            bottom = bars.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_back), contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                }
                Text(
                    title,
                    fontSize = if (onBack != null) 30.sp else 36.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = if (onBack != null) 0.dp else 16.dp),
                )
            }
        }
        content()
    }
}

/** Tiles stacked with a thin gap; the group's outer corners are big and round. */
@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(GROUP_CORNER)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/** A small colored heading above a group, like Pixel's category titles. */
@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
    )
}

/** Small explanatory text that sits outside the tiles. */
@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
}

/** One row of a group. [onClick] makes the whole tile tappable. */
@Composable
private fun Tile(
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(TILE_CORNER))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .alpha(if (enabled) 1f else 0.38f),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun TileIcon(icon: Int) {
    Icon(
        painterResource(icon), contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp),
    )
    Spacer(Modifier.width(20.dp))
}

@Composable
private fun TileTitle(text: String) =
    Text(text, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface)

@Composable
private fun TileSummary(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, fontSize = 14.sp, lineHeight = 19.sp, color = color)

/** A tile on the home page that opens [page]. [highlight] colors the summary when something needs doing. */
@Composable
private fun NavTile(page: Page, summary: String, highlight: Boolean = false, onOpen: (Page) -> Unit) {
    Tile(onClick = { onOpen(page) }) {
        TileIcon(page.icon)
        Column(Modifier.weight(1f)) {
            TileTitle(page.title)
            TileSummary(
                summary,
                if (highlight) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A tile that does something right away when tapped. */
@Composable
private fun ActionTile(icon: Int?, title: String, summary: String, onClick: () -> Unit) {
    Tile(onClick = onClick) {
        if (icon != null) TileIcon(icon)
        Column(Modifier.weight(1f)) {
            TileTitle(title)
            TileSummary(summary)
        }
    }
}

/** The big switch at the top of the home page, in the accent color, like Pixel's "Use ..." switches. */
@Composable
private fun MainSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(GROUP_CORNER))
            .background(
                if (checked) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            .clickable { onChange(!checked) }
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title, fontSize = 20.sp, fontWeight = FontWeight.Medium,
            color = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        PixelSwitch(checked, onChange = onChange)
    }
}

@Composable
private fun PermissionTile(title: String, summary: String, granted: Boolean, onClick: () -> Unit) {
    Tile {
        Column(Modifier.weight(1f)) {
            TileTitle(title)
            TileSummary(summary)
        }
        Spacer(Modifier.width(16.dp))
        if (granted) {
            Text("On", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        } else {
            Button(onClick = onClick) { Text("Turn on") }
        }
    }
}

/** Pixel's switch: a check in the knob when on, a cross when off. */
@Composable
private fun PixelSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        thumbContent = {
            Icon(
                painterResource(if (checked) R.drawable.ic_check else R.drawable.ic_close),
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}

/** Tapping anywhere on the tile flips the switch, like in Pixel's Settings. */
@Composable
private fun SwitchTile(
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Tile(onClick = { onChange(!checked) }, enabled = enabled) {
        Column(Modifier.weight(1f)) {
            TileTitle(title)
            TileSummary(summary)
        }
        Spacer(Modifier.width(16.dp))
        PixelSwitch(checked, enabled, onChange)
    }
}

@Composable
private fun SliderTile(
    label: String,
    value: Int,
    range: IntRange,
    unit: String = "dp",
    signed: Boolean = unit == "dp",
    onChange: (Int) -> Unit,
) {
    Tile {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TileTitle(label) }
                Text(
                    (if (signed && value > 0) "+" else "") + "$value $unit",
                    fontSize = 14.sp,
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
}

/** A tile with a title, optional summary, and a row of chips to pick one option. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceTile(
    title: String,
    summary: String?,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    swatch: ((T) -> Color)? = null,
    onSelect: (T) -> Unit,
) {
    Tile {
        Column(Modifier.weight(1f)) {
            TileTitle(title)
            if (summary != null) TileSummary(summary)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    FilterChip(
                        selected = option == selected,
                        onClick = { onSelect(option) },
                        label = { Text(label(option)) },
                        leadingIcon = swatch?.let { colorOf ->
                            {
                                Box(Modifier.size(14.dp).clip(CircleShape).background(colorOf(option)))
                            }
                        },
                    )
                }
            }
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
