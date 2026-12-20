package com.kazan.keymapper.root

import android.os.SystemClock
import com.kazan.keymapper.service.TouchBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Реальные пальцы на виртуальном сенсорном экране (uinput). Всё вызывается из главного потока.
 * @param natural размер экрана в «естественной» (портретной) ориентации: ширина < высота
 * @param rotation Surface.ROTATION_*: 0, 1, 2, 3
 */
class RootBackend(
    private val engine: RootEngine,
    private val scope: CoroutineScope,
    private val natural: () -> Pair<Int, Int>,
    private val rotation: () -> Int
) : TouchBackend {

    private class Finger(val slot: Int, var x: Float, var y: Float) {
        var isLook = false
        var ax = 0f
        var ay = 0f
        var lastMove = 0L
    }

    private val active = HashMap<String, Finger>()
    private val freeSlots = ArrayDeque<Int>((0..8).toList())
    private val releaseJobs = HashMap<String, Job>()
    private var lookTicker: Job? = null

    private fun send(f: Finger) {
        val (w0, h0) = natural()
        // из ландшафтных координат в естественные
        val (nx, ny) = when (rotation()) {
            1 -> (w0 - 1 - f.y) to f.x
            3 -> f.y to (h0 - 1 - f.x)
            else -> f.x to f.y
        }
        val ix = nx.toInt().coerceIn(0, w0 - 1)
        val iy = ny.toInt().coerceIn(0, h0 - 1)
        engine.send("T ${f.slot} $ix $iy")
    }

    private fun create(id: String, x: Float, y: Float): Finger? {
        val slot = freeSlots.removeFirstOrNull() ?: return null
        val f = Finger(slot, x, y)
        active[id] = f
        send(f)
        return f
    }

    private fun release(id: String) {
        val f = active.remove(id) ?: return
        engine.send("U ${f.slot}")
        freeSlots.addLast(f.slot)
    }

    override fun down(id: String, x: Float, y: Float) {
        releaseJobs.remove(id)?.cancel()
        if (active.containsKey(id)) return
        create(id, x, y)
    }

    override fun up(id: String) {
        releaseJobs.remove(id)?.cancel()
        release(id)
    }

    override fun tap(id: String, x: Float, y: Float, holdMs: Long) {
        releaseJobs.remove(id)?.cancel()
        if (!active.containsKey(id)) create(id, x, y)
        releaseJobs[id] = scope.launch {
            delay(holdMs)
            releaseJobs.remove(id)
            release(id)
        }
    }

    override fun stick(id: String, cx: Float, cy: Float, radiusPx: Float, dirX: Int, dirY: Int) {
        if (dirX == 0 && dirY == 0) {
            up(id)
            return
        }
        val len = sqrt((dirX * dirX + dirY * dirY).toFloat())
        val tx = cx + dirX / len * radiusPx
        val ty = cy + dirY / len * radiusPx
        val f = active[id] ?: create(id, cx, cy) ?: return
        f.x = tx
        f.y = ty
        send(f)
    }

    override fun look(id: String, ax: Float, ay: Float, radiusPx: Float, dx: Float, dy: Float) {
        var f = active[id]
        if (f == null) {
            f = create(id, ax, ay) ?: return
            f.isLook = true
            f.ax = ax
            f.ay = ay
        }
        f.x += dx
        f.y += dy
        f.lastMove = SystemClock.uptimeMillis()
        if (hypot(f.x - f.ax, f.y - f.ay) > radiusPx) {
            // дошли до края области — отпускаем, следующий сдвиг начнётся с центра
            release(id)
            return
        }
        send(f)
        ensureTicker()
    }

    private fun ensureTicker() {
        if (lookTicker?.isActive == true) return
        lookTicker = scope.launch {
            while (true) {
                delay(40)
                val now = SystemClock.uptimeMillis()
                val idle = active.filter { it.value.isLook && now - it.value.lastMove > 120 }.keys
                idle.forEach { release(it) }
                if (active.none { it.value.isLook }) break
            }
        }
    }

    override fun releaseAll() {
        releaseJobs.values.forEach { it.cancel() }
        releaseJobs.clear()
        active.keys.toList().forEach { release(it) }
    }
}
