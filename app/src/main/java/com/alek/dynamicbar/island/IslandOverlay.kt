package com.alek.dynamicbar.island

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.alek.dynamicbar.settings.IslandSettings
import com.alek.dynamicbar.settings.SettingsStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Two overlay windows over the camera cutout:
 *
 *  - The drawing window is as big as the island can ever get and never moves or resizes,
 *    so animations are perfectly steady. It ignores touches, so it never blocks the status bar.
 *  - The touch window is invisible and exactly the size of the island. It moves and resizes freely
 *    (that's never visible) and forwards its touches to the drawing window.
 */
class IslandOverlay(private val context: Context) {

    private companion object {
        /** Long enough for the opening app to settle and the island to finish collapsing. */
        const val LAUNCH_HIDE_MS = 500L
    }

    private val wm = context.getSystemService(WindowManager::class.java)
    private val owner = OverlayOwner()
    private val scope = MainScope()
    private val geometry = MutableStateFlow(computeGeometry())

    private var drawRoot: FrameLayout? = null
    private var touchRoot: TouchView? = null
    private var suppressed = false

    private val drawParams = baseParams(
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
    ).apply {
        title = "DynamicBar"
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    }

    private val touchParams = baseParams(
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    ).apply { title = "DynamicBar touch" }

    private fun baseParams(extraFlags: Int) = WindowManager.LayoutParams(
        1, 1,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            extraFlags,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        windowAnimations = 0
    }

    fun attach() {
        if (drawRoot != null) return
        owner.start()

        val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val g by geometry.collectAsState()
                IslandHost(geometry = g)
            }
        }
        val draw = object : FrameLayout(context) {
            // Only gets keys while a reply is being typed.
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP) IslandController.closeReply()
                return true
            }
        }.apply {
            addView(compose, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
        }
        val touch = TouchView(context).apply {
            onOutsideTouch = { IslandController.onOutsideTouch() }
            forward = { ev -> forwardTouch(ev) }
        }
        drawRoot = draw
        touchRoot = touch

        layoutDrawWindow()
        layoutTouchWindow()
        wm.addView(draw, drawParams)
        wm.addView(touch, touchParams)

        scope.launch {
            combine(IslandController.content, SettingsStore.settings, geometry) { _, _, _ -> }
                .collect { onStateChanged() }
        }
    }

    fun detach() {
        scope.cancel()
        touchRoot?.let { runCatching { wm.removeView(it) } }
        drawRoot?.let { runCatching { wm.removeView(it) } }
        touchRoot = null
        drawRoot = null
        owner.stop()
    }

    fun onConfigurationChanged() {
        geometry.value = computeGeometry()
    }

    /**
     * Launch options for opening Settings from the island: a plain cross-fade.
     * Android's own launch animations (the default one, and growing out of the island) leave
     * trails of old frames behind when the launch starts from an overlay like this one, so the
     * screen looks like a camera pointed at a mirror. A custom fade avoids them.
     */
    fun launchOptions(): Bundle =
        ActivityOptions.makeCustomAnimation(context, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()

    private var launchHideJob: Job? = null

    /**
     * Hides the island for a moment while an app opens from it, then shows it again already
     * collapsed. Starting an app keeps this process busy for a few frames; if the island shrinks
     * on screen during that time it leaves copies of its earlier sizes behind (a mirror-in-a-mirror
     * look), so it shrinks out of sight instead.
     */
    fun hideWhileLaunching() {
        val draw = drawRoot ?: return
        draw.visibility = View.INVISIBLE
        launchHideJob?.cancel()
        launchHideJob = scope.launch {
            delay(LAUNCH_HIDE_MS)
            drawRoot?.visibility = if (suppressed) View.GONE else View.VISIBLE
        }
    }

    fun hapticTick() {
        if (SettingsStore.current.haptics) {
            touchRoot?.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    // ---- Windows ----

    private fun onStateChanged() {
        val draw = drawRoot ?: return
        val touch = touchRoot ?: return
        val g = geometry.value
        val s = SettingsStore.current

        val hide = (g.landscape && s.hideInLandscape) || !s.islandEnabled
        if (hide != suppressed) {
            suppressed = hide
            draw.visibility = when {
                hide -> View.GONE
                launchHideJob?.isActive == true -> View.INVISIBLE
                else -> View.VISIBLE
            }
            touchParams.flags = if (hide) touchParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            else touchParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            if (hide) {
                IslandController.collapse()
                IslandController.closeReply()
            }
        }

        // The keyboard only types into a focusable window. The rest of the time the app below keeps focus.
        val typing = !hide && IslandController.content.value is IslandContent.NotificationReply
        val flags = if (typing) drawParams.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else drawParams.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val focusChanged = flags != drawParams.flags
        drawParams.flags = flags

        if (layoutDrawWindow() || focusChanged) update(draw, drawParams)
        if (layoutTouchWindow()) update(touch, touchParams)
    }

    /** Fixed-size drawing window. Only changes when the geometry or size settings change. */
    private fun layoutDrawWindow(): Boolean {
        val g = geometry.value
        val s = SettingsStore.current
        val max = IslandLayout.maxSize(g, s)
        val pad = 16f // room for spring overshoot
        val w = ((max.width.value + pad * 2) * g.density).roundToInt()
        val h = ((max.height.value + pad) * g.density).roundToInt()
        return setBounds(drawParams, w, h, g, s)
    }

    /** Touch window matches the island's target size. When hidden it's a tap target on the camera. */
    private fun layoutTouchWindow(): Boolean {
        val g = geometry.value
        val s = SettingsStore.current
        val c = IslandController.content.value
        val size = IslandLayout.size(c, g, s)
        var w = size.width.value
        var h = size.height.value
        if (c is IslandContent.Hidden) {
            w = max(w, 56f)
            h = max(h, IslandLayout.compactHeight(g, s).value)
        }
        return setBounds(
            touchParams, (w * g.density).roundToInt(), (h * g.density).roundToInt(), g, s,
            shiftPx = IslandLayout.shiftPx(c, g, s),
        )
    }

    /** Centers a window on the island's center line. Even widths keep both windows pixel-aligned. */
    private fun setBounds(
        p: WindowManager.LayoutParams,
        width: Int,
        height: Int,
        g: IslandGeometry,
        s: IslandSettings,
        shiftPx: Int = 0,
    ): Boolean {
        val w = width + (width and 1)
        val x = IslandLayout.centerXPx(g, s) + shiftPx - w / 2
        val y = IslandLayout.topPx(g, s)
        if (p.width == w && p.height == height && p.x == x && p.y == y) return false
        p.width = w
        p.height = height
        p.x = x
        p.y = y
        return true
    }

    private fun update(view: View, p: WindowManager.LayoutParams) {
        if (view.isAttachedToWindow) runCatching { wm.updateViewLayout(view, p) }
    }

    private val touchLoc = IntArray(2)
    private val drawLoc = IntArray(2)

    private fun forwardTouch(ev: MotionEvent) {
        val draw = drawRoot ?: return
        val touch = touchRoot ?: return
        touch.getLocationOnScreen(touchLoc)
        draw.getLocationOnScreen(drawLoc)
        val copy = MotionEvent.obtain(ev)
        copy.offsetLocation((touchLoc[0] - drawLoc[0]).toFloat(), (touchLoc[1] - drawLoc[1]).toFloat())
        draw.dispatchTouchEvent(copy)
        copy.recycle()
    }

    // ---- Cutout detection ----

    @Suppress("DEPRECATION")
    private fun computeGeometry(): IslandGeometry {
        val display = wm.defaultDisplay
        val density = context.resources.displayMetrics.density
        val screenWidth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds.width()
        } else {
            Point().also { display.getRealSize(it) }.x
        }
        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val rect = display.cutout?.boundingRectTop
        if (rect != null && !rect.isEmpty) {
            // A camera far off to one side (corner hole-punch) gets a centered island instead.
            val offCenter = abs(rect.centerX() - screenWidth / 2) > screenWidth * 0.2f
            return IslandGeometry(
                density = density,
                screenWidthPx = screenWidth,
                cutoutCenterXPx = if (offCenter) screenWidth / 2 else rect.centerX(),
                cutoutCenterYPx = rect.centerY(),
                cutoutHeightPx = rect.height(),
                landscape = landscape,
            )
        }

        // No top cutout: sit centered in the status bar.
        @SuppressLint("InternalInsetResource", "DiscouragedApi")
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = if (id > 0) context.resources.getDimensionPixelSize(id) else (24 * density).roundToInt()
        return IslandGeometry(
            density = density,
            screenWidthPx = screenWidth,
            cutoutCenterXPx = screenWidth / 2,
            cutoutCenterYPx = statusBar / 2,
            cutoutHeightPx = (statusBar * 0.7f).roundToInt(),
            landscape = landscape,
        )
    }
}

/** Invisible view filling the touch window. Hands every touch to the drawing window. */
private class TouchView(context: Context) : View(context) {
    var onOutsideTouch: (() -> Unit)? = null
    var forward: ((MotionEvent) -> Unit)? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onOutsideTouch?.invoke()
            return false
        }
        forward?.invoke(ev)
        return true
    }
}

/** Compose needs a lifecycle and saved-state owner; a service window doesn't have one, so we provide it. */
private class OverlayOwner : SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    fun start() {
        savedState.performAttach()
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
