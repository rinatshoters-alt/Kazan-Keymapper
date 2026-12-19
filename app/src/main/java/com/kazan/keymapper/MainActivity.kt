package com.kazan.keymapper

import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.kazan.keymapper.input.CaptureBus
import com.kazan.keymapper.input.Keys
import com.kazan.keymapper.ui.AppViewModel
import com.kazan.keymapper.ui.KazanRoot
import com.kazan.keymapper.ui.KazanTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KazanTheme { KazanRoot(vm) }
        }
    }

    override fun onPause() {
        CaptureBus.cancel()
        super.onPause()
    }

    // Клавиатура: имя клавиши -> назначение / тест
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (CaptureBus.armed && event.keyCode == KeyEvent.KEYCODE_BACK) {
                CaptureBus.cancel()
                return true
            }
            val system = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_HOME
            if (!system && CaptureBus.deliver(Keys.name(event.keyCode))) return true
        }
        return super.dispatchKeyEvent(event)
    }

    // Мышь: нажатия приходят как касания с источником MOUSE
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_MOUSE)) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                val bs = ev.buttonState
                val name = when {
                    bs and MotionEvent.BUTTON_PRIMARY != 0 -> "MOUSE_LEFT"
                    bs and MotionEvent.BUTTON_SECONDARY != 0 -> "MOUSE_RIGHT"
                    bs and MotionEvent.BUTTON_TERTIARY != 0 -> "MOUSE_MIDDLE"
                    bs and MotionEvent.BUTTON_BACK != 0 -> "MOUSE_BACK"
                    bs and MotionEvent.BUTTON_FORWARD != 0 -> "MOUSE_FORWARD"
                    else -> null
                }
                if (name != null && CaptureBus.deliver(name)) return true
            }
            if (CaptureBus.armed) return true
        }
        return super.dispatchTouchEvent(ev)
    }

    // Колесо и боковые кнопки мыши
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_MOUSE)) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_SCROLL -> {
                    val v = ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    val name = if (v > 0f) "WHEEL_UP" else if (v < 0f) "WHEEL_DOWN" else null
                    if (name != null && CaptureBus.deliver(name)) return true
                }
                MotionEvent.ACTION_BUTTON_PRESS -> {
                    val name = when (ev.actionButton) {
                        MotionEvent.BUTTON_BACK -> "MOUSE_BACK"
                        MotionEvent.BUTTON_FORWARD -> "MOUSE_FORWARD"
                        MotionEvent.BUTTON_TERTIARY -> "MOUSE_MIDDLE"
                        else -> null
                    }
                    if (name != null && CaptureBus.deliver(name)) return true
                }
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }
}
