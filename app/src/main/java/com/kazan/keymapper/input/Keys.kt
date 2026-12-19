package com.kazan.keymapper.input

import android.view.KeyEvent

object Keys {
    const val NONE = ""

    fun name(keyCode: Int): String =
        KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")

    fun isMouse(binding: String) = binding.startsWith("MOUSE_") || binding.startsWith("WHEEL_")

    fun pretty(binding: String): String = when (binding) {
        "" -> "не назначено"
        "MOUSE_LEFT" -> "ЛКМ"
        "MOUSE_RIGHT" -> "ПКМ"
        "MOUSE_MIDDLE" -> "СКМ"
        "MOUSE_BACK" -> "Мышь: назад"
        "MOUSE_FORWARD" -> "Мышь: вперёд"
        "WHEEL_UP" -> "Колесо ↑"
        "WHEEL_DOWN" -> "Колесо ↓"
        "SPACE" -> "Space"
        "SHIFT_LEFT" -> "L-Shift"
        "SHIFT_RIGHT" -> "R-Shift"
        "CTRL_LEFT" -> "L-Ctrl"
        "CTRL_RIGHT" -> "R-Ctrl"
        "ALT_LEFT" -> "L-Alt"
        "ALT_RIGHT" -> "R-Alt"
        "DPAD_UP" -> "↑"
        "DPAD_DOWN" -> "↓"
        "DPAD_LEFT" -> "←"
        "DPAD_RIGHT" -> "→"
        else -> binding
    }

    /** Короткая подпись для кнопки на холсте. */
    fun short(binding: String): String = when (binding) {
        "" -> "?"
        "MOUSE_LEFT" -> "ЛКМ"
        "MOUSE_RIGHT" -> "ПКМ"
        "MOUSE_MIDDLE" -> "СКМ"
        "MOUSE_BACK" -> "М◀"
        "MOUSE_FORWARD" -> "М▶"
        "WHEEL_UP" -> "Кол↑"
        "WHEEL_DOWN" -> "Кол↓"
        "SPACE" -> "Spc"
        "SHIFT_LEFT", "SHIFT_RIGHT" -> "Shft"
        "CTRL_LEFT", "CTRL_RIGHT" -> "Ctrl"
        "ALT_LEFT", "ALT_RIGHT" -> "Alt"
        else -> if (binding.length > 5) binding.take(5) else binding
    }
}
