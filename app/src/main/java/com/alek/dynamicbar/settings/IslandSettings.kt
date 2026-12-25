package com.alek.dynamicbar.settings

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AnimationStyle(val label: String, val damping: Float, val stiffness: Float) {
    Smooth("Smooth", 0.82f, 380f),
    Bouncy("Bouncy", 0.6f, 420f),
    Snappy("Snappy", 1f, 900f),
}

/** How the island's icons are drawn. Pixel matches Android's own rounded icons and battery. */
enum class IconStyle(val label: String) {
    Classic("Classic"),
    Pixel("Pixel"),
}

/**
 * The island's background. Black blends into the camera hole; the others make the island stand
 * out. [argb] is null for the two that are worked out at runtime.
 */
enum class IslandColor(val label: String, val argb: Long?) {
    Black("Black", 0xFF000000),
    Graphite("Graphite", 0xFF1F1F22),
    Midnight("Midnight", 0xFF0D1B36),
    Plum("Plum", 0xFF2A1238),
    Forest("Forest", 0xFF0F2A1A),
    Wine("Wine", 0xFF3A0F1C),
    Wallpaper("Wallpaper", null),
    Custom("Custom", null),
}

enum class AccentColor(val label: String, val argb: Long) {
    Auto("Album art", 0xFF34C759),
    Green("Green", 0xFF34C759),
    Blue("Blue", 0xFF0A84FF),
    Purple("Purple", 0xFFBF5AF2),
    Orange("Orange", 0xFFFF9F0A),
    Pink("Pink", 0xFFFF375F),
    White("White", 0xFFFFFFFF),
}

data class IslandSettings(
    /** Master switch, also flipped by the Quick Settings tile. */
    val islandEnabled: Boolean = true,
    val showCharging: Boolean = true,
    val showMusic: Boolean = true,
    val showNotifications: Boolean = true,
    val showTimers: Boolean = true,
    val showNavigation: Boolean = true,
    val showCalls: Boolean = true,
    val showDeliveries: Boolean = true,
    val showDevices: Boolean = true,
    /** Turn off Android's own notification pop-ups so notifications only show in the island. */
    val hideSystemPopups: Boolean = true,
    /** Show notifications in the island even when Android's pop-ups can't be hidden (they appear twice). */
    val showWithoutPopupSetup: Boolean = false,
    /** Keep the compact music island visible the whole time music plays. Off = only flash on track change. */
    val keepMusicWhilePlaying: Boolean = true,
    val hideInLandscape: Boolean = true,
    val haptics: Boolean = true,
    val animationStyle: AnimationStyle = AnimationStyle.Smooth,
    val accent: AccentColor = AccentColor.Auto,
    val iconStyle: IconStyle = IconStyle.Classic,
    val islandColor: IslandColor = IslandColor.Black,
    /** For [IslandColor.Custom]: hue 0-359 and lightness 0-100 (mapped to a dark range). */
    val customHue: Int = 220,
    val customShade: Int = 50,
    /** Fine-tuning so the pill lines up with the camera on any phone. All in dp. */
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val widthAdjust: Int = 0,
    val heightAdjust: Int = 0,
    /** Corner curve of the small pill, 0-100% (100 = fully round ends). */
    val compactRoundness: Int = 100,
    /** Corner radius of the expanded island and notification banner, in dp. */
    val expandedCorner: Int = 36,
    /** Extra height for the island when it's tapped open, in dp. The added space goes around its content. */
    val expandedHeight: Int = 0,
    val notificationSeconds: Int = 4,
    val chargingSeconds: Int = 3,
)

/** The island's background color as ARGB, working out Wallpaper and Custom. */
fun IslandSettings.islandArgb(context: Context): Int = when (islandColor) {
    // Material You's darkest accent tone, so it follows the wallpaper and stays dark under white text.
    IslandColor.Wallpaper -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getColor(android.R.color.system_accent1_900)
    } else 0xFF000000.toInt()
    IslandColor.Custom -> {
        // Lightness stays between 4% and 34% so white text on the island stays readable.
        val lightness = 0.04f + customShade.coerceIn(0, 100) / 100f * 0.30f
        ColorUtils.HSLToColor(floatArrayOf(customHue.coerceIn(0, 359).toFloat(), 0.6f, lightness))
    }
    else -> islandColor.argb!!.toInt()
}

/** App-wide settings, persisted in SharedPreferences and exposed as a flow so the island updates live. */
object SettingsStore {
    private var prefs: SharedPreferences? = null
    private val _settings = MutableStateFlow(IslandSettings())
    val settings: StateFlow<IslandSettings> = _settings.asStateFlow()
    val current: IslandSettings get() = _settings.value

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.getSharedPreferences("island_settings", Context.MODE_PRIVATE)
        prefs = p
        _settings.value = read(p)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val save = Runnable { prefs?.let { write(it, _settings.value) } }

    /**
     * Changes take effect at once; saving waits until they stop for a moment, so dragging a
     * slider doesn't rewrite every setting dozens of times a second.
     */
    fun update(transform: (IslandSettings) -> IslandSettings) {
        val next = transform(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        handler.removeCallbacks(save)
        handler.postDelayed(save, SAVE_DELAY_MS)
    }

    private const val SAVE_DELAY_MS = 400L

    private fun read(p: SharedPreferences): IslandSettings {
        val d = IslandSettings()
        return IslandSettings(
            islandEnabled = p.getBoolean("islandEnabled", d.islandEnabled),
            showCharging = p.getBoolean("showCharging", d.showCharging),
            showTimers = p.getBoolean("showTimers", d.showTimers),
            showNavigation = p.getBoolean("showNavigation", d.showNavigation),
            showCalls = p.getBoolean("showCalls", d.showCalls),
            showDeliveries = p.getBoolean("showDeliveries", d.showDeliveries),
            showDevices = p.getBoolean("showDevices", d.showDevices),
            islandColor = enumOr(p.getString("islandColor", null), d.islandColor),
            customHue = p.getInt("customHue", d.customHue),
            customShade = p.getInt("customShade", d.customShade),
            showMusic = p.getBoolean("showMusic", d.showMusic),
            showNotifications = p.getBoolean("showNotifications", d.showNotifications),
            hideSystemPopups = p.getBoolean("hideSystemPopups", d.hideSystemPopups),
            showWithoutPopupSetup = p.getBoolean("showWithoutPopupSetup", d.showWithoutPopupSetup),
            keepMusicWhilePlaying = p.getBoolean("keepMusicWhilePlaying", d.keepMusicWhilePlaying),
            hideInLandscape = p.getBoolean("hideInLandscape", d.hideInLandscape),
            haptics = p.getBoolean("haptics", d.haptics),
            animationStyle = enumOr(p.getString("animationStyle", null), d.animationStyle),
            accent = enumOr(p.getString("accent", null), d.accent),
            iconStyle = enumOr(p.getString("iconStyle", null), d.iconStyle),
            offsetX = p.getInt("offsetX", d.offsetX),
            offsetY = p.getInt("offsetY", d.offsetY),
            widthAdjust = p.getInt("widthAdjust", d.widthAdjust),
            heightAdjust = p.getInt("heightAdjust", d.heightAdjust),
            compactRoundness = p.getInt("compactRoundness", d.compactRoundness),
            expandedCorner = p.getInt("expandedCorner", d.expandedCorner),
            expandedHeight = p.getInt("expandedHeight", d.expandedHeight),
            notificationSeconds = p.getInt("notificationSeconds", d.notificationSeconds),
            chargingSeconds = p.getInt("chargingSeconds", d.chargingSeconds),
        )
    }

    private fun write(p: SharedPreferences, s: IslandSettings) {
        p.edit()
            .putBoolean("islandEnabled", s.islandEnabled)
            .putBoolean("showCharging", s.showCharging)
            .putBoolean("showTimers", s.showTimers)
            .putBoolean("showNavigation", s.showNavigation)
            .putBoolean("showCalls", s.showCalls)
            .putBoolean("showDeliveries", s.showDeliveries)
            .putBoolean("showDevices", s.showDevices)
            .putString("islandColor", s.islandColor.name)
            .putInt("customHue", s.customHue)
            .putInt("customShade", s.customShade)
            .putBoolean("showMusic", s.showMusic)
            .putBoolean("showNotifications", s.showNotifications)
            .putBoolean("hideSystemPopups", s.hideSystemPopups)
            .putBoolean("showWithoutPopupSetup", s.showWithoutPopupSetup)
            .putBoolean("keepMusicWhilePlaying", s.keepMusicWhilePlaying)
            .putBoolean("hideInLandscape", s.hideInLandscape)
            .putBoolean("haptics", s.haptics)
            .putString("animationStyle", s.animationStyle.name)
            .putString("accent", s.accent.name)
            .putString("iconStyle", s.iconStyle.name)
            .putInt("offsetX", s.offsetX)
            .putInt("offsetY", s.offsetY)
            .putInt("widthAdjust", s.widthAdjust)
            .putInt("heightAdjust", s.heightAdjust)
            .putInt("compactRoundness", s.compactRoundness)
            .putInt("expandedCorner", s.expandedCorner)
            .putInt("expandedHeight", s.expandedHeight)
            .putInt("notificationSeconds", s.notificationSeconds)
            .putInt("chargingSeconds", s.chargingSeconds)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}
