package com.kazan.keymapper.data

object Defaults {
    private fun c(
        id: Int, label: String, type: ControlType, b: List<String>,
        x: Float, y: Float, size: Float = 1f, radius: Float = 0.12f
    ) = ControlItem(id, label, type, b, x, y, size, 0.85f, radius)

    fun pubg() = Profile(
        id = "pubg",
        name = "PUBG Mobile",
        packageName = "com.tencent.ig",
        controls = listOf(
            c(1, "Движение", ControlType.JOYSTICK, listOf("W", "A", "S", "D"), 0.15f, 0.70f, radius = 0.13f),
            c(2, "Огонь", ControlType.HOLD, listOf("MOUSE_LEFT"), 0.88f, 0.60f, 1.3f),
            c(3, "Прицел", ControlType.TAP, listOf("MOUSE_RIGHT"), 0.80f, 0.42f),
            c(4, "Прыжок", ControlType.TAP, listOf("SPACE"), 0.93f, 0.78f),
            c(5, "Присесть", ControlType.TAP, listOf("C"), 0.86f, 0.88f),
            c(6, "Бег", ControlType.TAP, listOf("SHIFT_LEFT"), 0.15f, 0.42f),
            c(7, "Перезарядка", ControlType.TAP, listOf("R"), 0.70f, 0.80f),
            c(8, "Взаимодействие", ControlType.TAP, listOf("F"), 0.60f, 0.52f),
            c(9, "Оружие +", ControlType.TAP, listOf("WHEEL_UP"), 0.52f, 0.92f),
            c(10, "Оружие −", ControlType.TAP, listOf("WHEEL_DOWN"), 0.42f, 0.92f),
            c(11, "Камера", ControlType.CAMERA, emptyList(), 0.65f, 0.45f, radius = 0.20f)
        ),
        macros = emptyList(),
        mouse = MouseSettings()
    )

    fun minecraft() = Profile(
        id = "minecraft",
        name = "Minecraft",
        packageName = "com.mojang.minecraftpe",
        controls = listOf(
            c(1, "Движение", ControlType.JOYSTICK, listOf("W", "A", "S", "D"), 0.15f, 0.70f, radius = 0.13f),
            c(2, "Ломать / бить", ControlType.HOLD, listOf("MOUSE_LEFT"), 0.88f, 0.60f, 1.3f),
            c(3, "Использовать", ControlType.TAP, listOf("MOUSE_RIGHT"), 0.78f, 0.45f),
            c(4, "Прыжок", ControlType.TAP, listOf("SPACE"), 0.93f, 0.78f),
            c(5, "Красться", ControlType.TAP, listOf("SHIFT_LEFT"), 0.86f, 0.90f),
            c(6, "Инвентарь", ControlType.TAP, listOf("E"), 0.62f, 0.92f),
            c(7, "Слот +", ControlType.TAP, listOf("WHEEL_UP"), 0.55f, 0.92f),
            c(8, "Слот −", ControlType.TAP, listOf("WHEEL_DOWN"), 0.45f, 0.92f),
            c(9, "Камера", ControlType.CAMERA, emptyList(), 0.62f, 0.42f, radius = 0.22f)
        ),
        macros = emptyList(),
        mouse = MouseSettings()
    )

    fun general() = Profile(
        id = "general",
        name = "Общий профиль",
        packageName = null,
        controls = emptyList(),
        macros = emptyList(),
        mouse = MouseSettings()
    )

    fun appData() = AppData(listOf(pubg(), minecraft(), general()), "pubg")
}
