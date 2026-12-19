package com.kazan.keymapper.input

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Режим «ожидаю ввод»: пока приложение на экране, MainActivity отдаёт сюда
 * нажатые клавиши, кнопки мыши и колесо — для назначения и для тестовых экранов.
 */
object CaptureBus {
    var armed by mutableStateOf(false)
        private set
    var lastInput by mutableStateOf("")
        private set
    var lastMouseDelta by mutableStateOf("")
    private var callback: ((String) -> Unit)? = null

    fun arm(onInput: (String) -> Unit) {
        callback = onInput
        armed = true
    }

    fun cancel() {
        callback = null
        armed = false
    }

    /** Возвращает true, если ввод поглощён режимом назначения. */
    fun deliver(binding: String): Boolean {
        lastInput = binding
        val cb = callback ?: return false
        callback = null
        armed = false
        cb(binding)
        return true
    }
}
