package com.alek.dynamicbar.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Turns Android's own heads-up notification pop-ups off while the island shows notifications,
 * so they aren't shown twice.
 *
 * Needs WRITE_SECURE_SETTINGS, which apps can't request. It's granted once over USB:
 *   adb shell pm grant com.alek.dynamicbar android.permission.WRITE_SECURE_SETTINGS
 * (install.ps1 does this.) Without it, this does nothing and both pop-ups appear.
 */
object SystemPopups {
    private const val KEY = "heads_up_notifications_enabled"

    /** Bumped when the app opens, so a permission granted since the last check gets applied. */
    val recheck = MutableStateFlow(0)

    fun canControl(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun setSuppressed(context: Context, suppressed: Boolean) {
        if (!canControl(context)) return
        val want = if (suppressed) 0 else 1
        runCatching {
            if (Settings.Global.getInt(context.contentResolver, KEY, 1) != want) {
                Settings.Global.putInt(context.contentResolver, KEY, want)
            }
        }
    }
}
