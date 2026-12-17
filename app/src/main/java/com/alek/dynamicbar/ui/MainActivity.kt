package com.alek.dynamicbar.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import com.alek.dynamicbar.island.AppFonts
import com.alek.dynamicbar.island.IslandController
import com.alek.dynamicbar.service.IslandAccessibilityService
import com.alek.dynamicbar.service.IslandNotificationListener
import com.alek.dynamicbar.service.SystemPopups
import com.alek.dynamicbar.update.AppUpdater
import com.alek.dynamicbar.update.UpdateWorker

class MainActivity : ComponentActivity() {

    /** Bumped on resume so permission state is re-checked after returning from Settings. */
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Fully transparent status and navigation bars (the app is always dark, so light icons).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Stop Android adding its own translucent scrim behind the 3-button navigation bar.
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
        setContent {
            val context = LocalContext.current
            val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                dynamicDarkColorScheme(context)
            } else darkColorScheme()
            MaterialTheme(colorScheme = scheme, typography = AppFonts.typography()) {
                SettingsScreen(resumeTick = resumeTick.intValue)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppUpdater.foreground = true
        if (AppUpdater.autoEnabled(this)) UpdateWorker.checkSoon(this)
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
        SystemPopups.recheck.value++
    }

    override fun onStop() {
        super.onStop()
        IslandController.setPreviewPinned(false)
        AppUpdater.foreground = false
    }
}

object Permissions {
    fun isAccessibilityOn(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(context, IslandAccessibilityService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun isNotificationAccessOn(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun openAccessibilitySettings(context: Context) {
        val component = ComponentName(context, IslandAccessibilityService::class.java).flattenToString()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            // Asks Settings to scroll to and highlight our entry, where supported.
            putExtra(":settings:fragment_args_key", component)
            putExtra(":settings:show_fragment_args", Bundle().apply {
                putString(":settings:fragment_args_key", component)
            })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openNotificationAccessSettings(context: Context) {
        val component = ComponentName(context, IslandNotificationListener::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(detail) }.isSuccess) return
        }
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun openAppInfo(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
