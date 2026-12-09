package com.alek.dynamicbar.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AnimationStyle(val label: String, val damping: Float, val stiffness: Float) {
    Smooth("Smooth", 0.82f, 380f),
    Bouncy("Bouncy", 0.6f, 420f),
    Snappy("Snappy", 1f, 900f),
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
    val showCharging: Boolean = true,
    val showMusic: Boolean = true,
    val showNotifications: Boolean = true,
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
    /** Fine-tuning so the pill lines up with the camera on any phone. All in dp. */
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val widthAdjust: Int = 0,
    val heightAdjust: Int = 0,
    /** Corner curve of the small pill, 0-100% (100 = fully round ends). */
    val compactRoundness: Int = 100,
    /** Corner radius of the expanded island and notification banner, in dp. */
    val expandedCorner: Int = 36,
    val notificationSeconds: Int = 4,
    val chargingSeconds: Int = 3,
)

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

    fun update(transform: (IslandSettings) -> IslandSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs?.let { write(it, next) }
    }

    private fun read(p: SharedPreferences): IslandSettings {
        val d = IslandSettings()
        return IslandSettings(
            showCharging = p.getBoolean("showCharging", d.showCharging),
            showMusic = p.getBoolean("showMusic", d.showMusic),
            showNotifications = p.getBoolean("showNotifications", d.showNotifications),
            hideSystemPopups = p.getBoolean("hideSystemPopups", d.hideSystemPopups),
            showWithoutPopupSetup = p.getBoolean("showWithoutPopupSetup", d.showWithoutPopupSetup),
            keepMusicWhilePlaying = p.getBoolean("keepMusicWhilePlaying", d.keepMusicWhilePlaying),
            hideInLandscape = p.getBoolean("hideInLandscape", d.hideInLandscape),
            haptics = p.getBoolean("haptics", d.haptics),
            animationStyle = enumOr(p.getString("animationStyle", null), d.animationStyle),
            accent = enumOr(p.getString("accent", null), d.accent),
            offsetX = p.getInt("offsetX", d.offsetX),
            offsetY = p.getInt("offsetY", d.offsetY),
            widthAdjust = p.getInt("widthAdjust", d.widthAdjust),
            heightAdjust = p.getInt("heightAdjust", d.heightAdjust),
            compactRoundness = p.getInt("compactRoundness", d.compactRoundness),
            expandedCorner = p.getInt("expandedCorner", d.expandedCorner),
            notificationSeconds = p.getInt("notificationSeconds", d.notificationSeconds),
            chargingSeconds = p.getInt("chargingSeconds", d.chargingSeconds),
        )
    }

    private fun write(p: SharedPreferences, s: IslandSettings) {
        p.edit()
            .putBoolean("showCharging", s.showCharging)
            .putBoolean("showMusic", s.showMusic)
            .putBoolean("showNotifications", s.showNotifications)
            .putBoolean("hideSystemPopups", s.hideSystemPopups)
            .putBoolean("showWithoutPopupSetup", s.showWithoutPopupSetup)
            .putBoolean("keepMusicWhilePlaying", s.keepMusicWhilePlaying)
            .putBoolean("hideInLandscape", s.hideInLandscape)
            .putBoolean("haptics", s.haptics)
            .putString("animationStyle", s.animationStyle.name)
            .putString("accent", s.accent.name)
            .putInt("offsetX", s.offsetX)
            .putInt("offsetY", s.offsetY)
            .putInt("widthAdjust", s.widthAdjust)
            .putInt("heightAdjust", s.heightAdjust)
            .putInt("compactRoundness", s.compactRoundness)
            .putInt("expandedCorner", s.expandedCorner)
            .putInt("notificationSeconds", s.notificationSeconds)
            .putInt("chargingSeconds", s.chargingSeconds)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}
