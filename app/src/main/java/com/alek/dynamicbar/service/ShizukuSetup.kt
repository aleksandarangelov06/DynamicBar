package com.alek.dynamicbar.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

/**
 * Uses Shizuku (a free app) to grant DynamicBar the permission that hides Android's
 * notification pop-ups, without a PC. Shizuku runs with the same rights as a USB connection;
 * the user starts it once with Wireless debugging.
 */
object ShizukuSetup {
    const val PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 4242

    enum class State { NotInstalled, NotRunning, NeedsPermission, Ready, TooOld }

    private val _binderAlive = MutableStateFlow(false)
    /** Changes when Shizuku starts or stops, so the UI can refresh. */
    val binderAlive: StateFlow<Boolean> = _binderAlive.asStateFlow()

    fun init() {
        Shizuku.addBinderReceivedListenerSticky { _binderAlive.value = true }
        Shizuku.addBinderDeadListener { _binderAlive.value = false }
    }

    fun state(context: Context): State {
        if (!isInstalled(context)) return State.NotInstalled
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) return State.NotRunning
        if (Shizuku.isPreV11()) return State.TooOld
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return State.NeedsPermission
        return State.Ready
    }

    private fun isInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    /** Asks the user to let DynamicBar use Shizuku. Returns true if they allowed it. */
    suspend fun requestPermission(): Boolean = suspendCancellableCoroutine { cont ->
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode != REQUEST_CODE) return
                Shizuku.removeRequestPermissionResultListener(this)
                if (cont.isActive) cont.resume(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        cont.invokeOnCancellation { Shizuku.removeRequestPermissionResultListener(listener) }
        Shizuku.requestPermission(REQUEST_CODE)
    }

    /**
     * Runs `pm grant` through Shizuku. The grant is permanent (it survives reboots),
     * so Shizuku isn't needed afterwards.
     */
    suspend fun grantPopupPermission(context: Context): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            // Shizuku keeps newProcess private to nudge apps toward its larger service API;
            // for a one-off shell command this is the standard approach.
            val newProcess = Shizuku::class.java.getDeclaredMethod(
                "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java,
            ).apply { isAccessible = true }
            val command = arrayOf(
                "pm", "grant", context.packageName, android.Manifest.permission.WRITE_SECURE_SETTINGS,
            )
            val process = newProcess.invoke(null, command, null, null) as Process
            process.waitFor()
        }
        SystemPopups.canControl(context)
    }

    fun openShizuku(context: Context) {
        context.packageManager.getLaunchIntentForPackage(PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?.let { context.startActivity(it) }
    }

    fun openStorePage(context: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PACKAGE"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(market) }.isFailure) {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PACKAGE"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
