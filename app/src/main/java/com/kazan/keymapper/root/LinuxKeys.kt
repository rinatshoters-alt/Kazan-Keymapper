package com.kazan.keymapper.root

/** Коды клавиш Linux (evdev) -> имена, которые использует приложение (как у Android KeyEvent). */
object LinuxKeys {
    private val map: Map<Int, String> = buildMap {
        put(1, "ESCAPE")
        val digits = "1234567890"
        digits.forEachIndexed { i, c -> put(2 + i, c.toString()) }
        put(12, "MINUS"); put(13, "EQUALS"); put(14, "DEL"); put(15, "TAB")
        "QWERTYUIOP".forEachIndexed { i, c -> put(16 + i, c.toString()) }
        put(26, "LEFT_BRACKET"); put(27, "RIGHT_BRACKET"); put(28, "ENTER"); put(29, "CTRL_LEFT")
        "ASDFGHJKL".forEachIndexed { i, c -> put(30 + i, c.toString()) }
        put(39, "SEMICOLON"); put(40, "APOSTROPHE"); put(41, "GRAVE"); put(42, "SHIFT_LEFT"); put(43, "BACKSLASH")
        "ZXCVBNM".forEachIndexed { i, c -> put(44 + i, c.toString()) }
        put(51, "COMMA"); put(52, "PERIOD"); put(53, "SLASH"); put(54, "SHIFT_RIGHT")
        put(56, "ALT_LEFT"); put(57, "SPACE"); put(58, "CAPS_LOCK")
        for (i in 0..9) put(59 + i, "F${i + 1}")
        put(87, "F11"); put(88, "F12")
        put(97, "CTRL_RIGHT"); put(100, "ALT_RIGHT")
        put(102, "MOVE_HOME"); put(103, "DPAD_UP"); put(104, "PAGE_UP")
        put(105, "DPAD_LEFT"); put(106, "DPAD_RIGHT"); put(107, "MOVE_END")
        put(108, "DPAD_DOWN"); put(109, "PAGE_DOWN"); put(110, "INSERT"); put(111, "FORWARD_DEL")
        // кнопки мыши
        put(272, "MOUSE_LEFT"); put(273, "MOUSE_RIGHT"); put(274, "MOUSE_MIDDLE")
        put(275, "MOUSE_BACK"); put(276, "MOUSE_FORWARD")
    }

    fun name(code: Int): String? = map[code]
}
