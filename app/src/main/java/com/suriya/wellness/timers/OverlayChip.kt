package com.suriya.wellness.timers

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.suriya.wellness.R

/**
 * The optional mm:ss pill over other apps (spec F2: Visibility while running). It is an
 * accessibility overlay, which the service may draw without the "display over other apps"
 * permission. Draggable; it remembers where it was put until the service restarts.
 *
 * [show] and [hide] may be called from any thread: views only work on the main one, so they post there.
 */
class OverlayChip(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var view: TextView? = null
    private var posX = 0
    private var posY = 0

    /** Shows (or updates) the chip with [remainingMs] left. */
    fun show(remainingMs: Long) {
        main.post { showNow(remainingMs) }
    }

    fun hide() {
        main.post { hideNow() }
    }

    private fun showNow(remainingMs: Long) {
        val text = format(remainingMs)
        view?.let {
            if (it.text != text) it.text = text
            return
        }
        val chip = createView(text)
        try {
            windows.addView(chip, params())
            view = chip
        } catch (e: WindowManager.BadTokenException) {
            // The service was just switched off. The chip is optional; the timer must not depend on it.
            Log.w("OverlayChip", "Could not show the countdown", e)
        }
    }

    private fun hideNow() {
        view?.let { runCatching { windows.removeView(it) } }
        view = null
    }

    @SuppressLint("ClickableViewAccessibility") // Dragging only; the chip has no action.
    private fun createView(text: String) = TextView(service).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(service, R.color.overlay_chip_fg))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        background = ContextCompat.getDrawable(service, R.drawable.overlay_chip_bg)
        val h = dp(12)
        val v = dp(6)
        setPadding(h, v, h, v)
        elevation = dp(3).toFloat()
        // The ongoing notification already says this; a value read out every second would be noise.
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        var downX = 0f
        var downY = 0f
        var startX = 0f
        var startY = 0f
        setOnTouchListener { v2, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY; startX = posX.toFloat(); startY = posY.toFloat()
                }
                MotionEvent.ACTION_MOVE -> {
                    // Gravity is top-end, so x grows to the left.
                    posX = (startX - (event.rawX - downX)).toInt().coerceAtLeast(0)
                    posY = (startY + (event.rawY - downY)).toInt().coerceAtLeast(0)
                    windows.updateViewLayout(v2, params())
                }
            }
            true
        }
    }

    private fun params() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.END
        if (posX == 0 && posY == 0) {
            posX = dp(16)
            posY = dp(56)
        }
        x = posX
        y = posY
    }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()

    private fun format(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 999) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}
