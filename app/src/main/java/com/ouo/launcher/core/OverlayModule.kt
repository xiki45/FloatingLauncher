package com.ouo.launcher.core

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.ouo.launcher.theme.MonetColors

/**
 * Host callbacks exposed to every module mounted inside the floating overlay base.
 */
interface OverlayHostContext {
    val appContext: Context

    /** Collapse the floating panel back to the edge trigger handle. */
    fun dismissPanel()

    /**
     * Request whether the overlay window should accept keyboard/IME focus.
     * Clipboard module needs focus=true (both for EditText typing and Android 10+ clipboard read).
     */
    fun setWindowFocusable(focusable: Boolean)

    /** Show a brief status message. */
    fun showToast(message: String)
}

/**
 * Extensible module contract for the launcher base.
 * New tools/modules only need to implement this interface and register in [ModuleRegistry].
 */
interface OverlayModule {
    val id: String
    val title: String

    /** Whether this module requires window focus (IME + clipboard read on Android 10+). */
    val requiresFocus: Boolean
        get() = false

    fun createView(context: Context, host: OverlayHostContext): View = View(context)

    /**
     * Material 3 Compose UI entry point for this module inside [com.ouo.launcher.overlay.OverlayPanelView].
     * Defaults to wrapping [createView] via [AndroidView] for backwards compatibility.
     */
    @Composable
    fun Content(host: OverlayHostContext) {
        AndroidView(
            factory = { ctx -> createView(ctx, host) },
            modifier = Modifier.fillMaxSize()
        )
    }

    fun onShow() {}

    fun onHide() {}

    fun onWindowFocusGained() {}

    fun onThemeChanged(colors: MonetColors) {}

    /**
     * Optional hook for continuous slide-from-edge gestures started on the edge trigger handle.
     * Receives raw screen coordinates (rawX, rawY) and MotionEvent action.
     */
    fun onExternalSlideEvent(action: Int, rawX: Float, rawY: Float): Boolean = false

    fun onDestroy() {}
}
