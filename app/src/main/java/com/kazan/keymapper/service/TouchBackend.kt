package com.kazan.keymapper.service

/**
 * Что умеет «пальцевый» движок. Координаты — в пикселях ландшафтного экрана.
 * Есть две реализации: GestureEngine (службa специальных возможностей) и RootBackend (root + uinput).
 */
interface TouchBackend {
    fun down(id: String, x: Float, y: Float)
    fun up(id: String)
    fun tap(id: String, x: Float, y: Float, holdMs: Long = 60)
    fun stick(id: String, cx: Float, cy: Float, radiusPx: Float, dirX: Int, dirY: Int)
    fun look(id: String, ax: Float, ay: Float, radiusPx: Float, dx: Float, dy: Float)
    fun releaseAll()
}
