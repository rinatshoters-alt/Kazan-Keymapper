package com.kazan.keymapper.data

enum class ControlType(val title: String, val hint: String) {
    TAP("Тап", "Одно касание на каждое нажатие"),
    HOLD("Удержание", "Палец на экране, пока нажата клавиша"),
    JOYSTICK("Джойстик", "4 клавиши двигают палец от центра"),
    CAMERA("Камера", "Движение мыши двигает палец в области")
}

/**
 * Один элемент раскладки. x и y — центр в долях экрана (0..1) в ландшафтной ориентации.
 * bindings: для TAP/HOLD — одна привязка; для JOYSTICK — 4 (вверх, влево, вниз, вправо);
 * для CAMERA — пусто (используется движение мыши).
 */
data class ControlItem(
    val id: Int,
    val label: String,
    val type: ControlType,
    val bindings: List<String>,
    val x: Float,
    val y: Float,
    val size: Float = 1f,
    val alpha: Float = 0.85f,
    val radius: Float = 0.12f
)

enum class MacroStepType(val title: String) {
    PRESS("Нажать"),
    WAIT("Пауза"),
    TAP_AT("Касание точки")
}

data class MacroStep(
    val type: MacroStepType,
    val binding: String = "",
    val ms: Int = 100,
    val x: Float = 0.5f,
    val y: Float = 0.5f
)

data class Macro(
    val id: Int,
    val name: String,
    val trigger: String,
    val enabled: Boolean,
    val steps: List<MacroStep>
)

data class MouseSettings(
    val enabled: Boolean = true,
    val sensitivity: Float = 1f,
    val speed: Float = 1f,
    val invertX: Boolean = false,
    val invertY: Boolean = false
)

data class Profile(
    val id: String,
    val name: String,
    val packageName: String?,
    val controls: List<ControlItem>,
    val macros: List<Macro>,
    val mouse: MouseSettings
)

data class AppData(
    val profiles: List<Profile>,
    val activeId: String,
    val mappingEnabled: Boolean = true,
    val autoSelect: Boolean = true,
    val rootMode: Boolean = false
) {
    val active: Profile get() = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
}
