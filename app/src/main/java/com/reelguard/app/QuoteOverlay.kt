package com.reelguard.app

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager

/** Shows the quote popup on top of Instagram/YouTube. TYPE_ACCESSIBILITY_OVERLAY needs no extra permission. */
class QuoteOverlay(private val service: AccessibilityService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private val failsafe = Runnable { hide() }

    val isShowing: Boolean get() = view != null

    fun show(todayCount: Int) {
        if (view != null) return
        val v = QuoteView.create(service, todayCount) { hide() }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            wm.addView(v, lp)
            view = v
            // Safety net so a forgotten popup can never trap the screen forever.
            handler.postDelayed(failsafe, 45_000)
        } catch (_: Throwable) {
        }
    }

    fun hide() {
        handler.removeCallbacks(failsafe)
        val v = view ?: return
        view = null
        v.animate().alpha(0f).setDuration(180).withEndAction {
            try { wm.removeView(v) } catch (_: Throwable) {}
        }.start()
    }
}
