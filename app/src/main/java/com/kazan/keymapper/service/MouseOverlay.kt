package com.kazan.keymapper.service

import android.content.Context
import android.graphics.PixelFormat
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * Невидимое полноэкранное окно, которое получает мышь через Pointer Capture.
 * Окно НЕ принимает касания пальцем (FLAG_NOT_TOUCHABLE), поэтому наши же виртуальные
 * касания и ваши пальцы проходят сквозь него в игру.
 *
 * Ограничение Android: Pointer Capture работает только у окна, которое в фокусе.
 * Некоторые игры при потере фокуса ставят паузу — это нужно проверять на устройстве.
 */
class MouseOverlay(
    private val context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onMouseButton(binding: String, down: Boolean)
        fun onWheel(up: Boolean)
        fun onMouseMove(dx: Float, dy: Float)
    }

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: CaptureView? = null
    private var lastButtons = 0

    val isShown: Boolean get() = view != null

    private val buttonMap = listOf(
        MotionEvent.BUTTON_PRIMARY to "MOUSE_LEFT",
        MotionEvent.BUTTON_SECONDARY to "MOUSE_RIGHT",
        MotionEvent.BUTTON_TERTIARY to "MOUSE_MIDDLE",
        MotionEvent.BUTTON_BACK to "MOUSE_BACK",
        MotionEvent.BUTTON_FORWARD to "MOUSE_FORWARD"
    )

    fun show() {
        if (view != null) return
        try {
            val v = CaptureView(context)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSPARENT
            )
            wm.addView(v, lp)
            view = v
            v.post {
                v.requestFocus()
                v.requestPointerCapture()
            }
        } catch (e: Exception) {
            view = null
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        lastButtons = 0
        try {
            v.releasePointerCapture()
        } catch (_: Exception) {
        }
        try {
            wm.removeView(v)
        } catch (_: Exception) {
        }
    }

    private fun handle(e: MotionEvent, relative: Boolean) {
        val bs = e.buttonState
        val changed = bs xor lastButtons
        if (changed != 0) {
            for ((mask, name) in buttonMap) {
                if (changed and mask != 0) listener.onMouseButton(name, bs and mask != 0)
            }
            lastButtons = bs
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_SCROLL -> {
                val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (v > 0f) listener.onWheel(true) else if (v < 0f) listener.onWheel(false)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_HOVER_MOVE -> {
                if (relative) {
                    var dx = e.x
                    var dy = e.y
                    for (i in 0 until e.historySize) {
                        dx += e.getHistoricalX(i)
                        dy += e.getHistoricalY(i)
                    }
                    if (dx != 0f || dy != 0f) listener.onMouseMove(dx, dy)
                }
            }
        }
    }

    private inner class CaptureView(context: Context) : View(context) {
        init {
            isFocusable = true
            isFocusableInTouchMode = true
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (hasWindowFocus) {
                requestFocus()
                requestPointerCapture()
            }
        }

        override fun onCapturedPointerEvent(event: MotionEvent): Boolean {
            handle(event, relative = true)
            return true
        }

        override fun onGenericMotionEvent(event: MotionEvent): Boolean {
            handle(event, relative = false)
            return true
        }
    }
}
