package com.kazan.keymapper.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Превращает «виртуальные пальцы» в цепочку жестов AccessibilityService.dispatchGesture.
 *
 * Каждый палец — это непрерывный штрих (StrokeDescription.willContinue). Движок
 * отправляет жест длиной SLICE_MS, по завершении сразу отправляет следующий, продолжая
 * те же штрихи. Так палец «удерживается» на экране, пока нажата клавиша.
 * Все методы вызываются из главного потока сервиса.
 */
class GestureEngine(
    private val service: AccessibilityService,
    private val scope: CoroutineScope,
    private val screenSize: () -> Pair<Int, Int>?
) : TouchBackend {
    private enum class Kind { POINT, STICK, LOOK }

    private class Touch(val id: String, val kind: Kind, x: Float, y: Float) {
        var cx = x; var cy = y          // где палец сейчас
        var tx = x; var ty = y          // куда он должен прийти в следующем отрезке
        var wantDown = true
        var minUpAt = 0L
        var stroke: GestureDescription.StrokeDescription? = null
        var ending = false
        // для камеры
        var ax = x; var ay = y; var radius = 0f
        var pdx = 0f; var pdy = 0f
        var lastMove = 0L
    }

    private val touches = LinkedHashMap<String, Touch>()
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { pump() }
    }

    fun stop() {
        job?.cancel()
        job = null
        touches.clear()
    }

    /** Отпустить все пальцы (смена профиля, выход из игры). */
    override fun releaseAll() {
        for (t in touches.values) t.wantDown = false
        signal.trySend(Unit)
    }

    // ---------- API для нажатий ----------

    override fun down(id: String, x: Float, y: Float) {
        val old = touches[id]
        if (old != null && !old.ending && old.kind == Kind.POINT) {
            old.wantDown = true
            old.minUpAt = 0L
            return
        }
        touches[id] = Touch(id, Kind.POINT, x, y)
        signal.trySend(Unit)
    }

    override fun up(id: String) {
        val t = touches[id] ?: return
        t.wantDown = false
        signal.trySend(Unit)
    }

    override fun tap(id: String, x: Float, y: Float, holdMs: Long) {
        down(id, x, y)
        touches[id]?.let {
            it.wantDown = false
            it.minUpAt = SystemClock.uptimeMillis() + holdMs
        }
        signal.trySend(Unit)
    }

    /** dirX/dirY в -1..0..1, радиус в пикселях. (0,0) — отпустить стик. */
    override fun stick(id: String, cx: Float, cy: Float, radiusPx: Float, dirX: Int, dirY: Int) {
        if (dirX == 0 && dirY == 0) {
            up(id)
            return
        }
        var t = touches[id]
        if (t == null || t.ending || t.kind != Kind.STICK) {
            t = Touch(id, Kind.STICK, cx, cy)
            touches[id] = t
        }
        val len = sqrt((dirX * dirX + dirY * dirY).toFloat())
        t.tx = cx + dirX / len * radiusPx
        t.ty = cy + dirY / len * radiusPx
        t.wantDown = true
        signal.trySend(Unit)
    }

    /** Сдвиг камеры: dx, dy в пикселях экрана. */
    override fun look(id: String, ax: Float, ay: Float, radiusPx: Float, dx: Float, dy: Float) {
        var t = touches[id]
        if (t == null || t.ending || t.kind != Kind.LOOK) {
            t = Touch(id, Kind.LOOK, ax, ay)
            t.radius = radiusPx
            touches[id] = t
        }
        t.pdx += dx
        t.pdy += dy
        t.lastMove = SystemClock.uptimeMillis()
        signal.trySend(Unit)
    }

    // ---------- цикл отправки жестов ----------

    private suspend fun pump() {
        while (currentCoroutineContext().isActive) {
            if (touches.isEmpty()) {
                signal.receive()
                continue
            }
            val screen = screenSize()
            if (screen == null) {
                touches.clear()
                continue
            }
            val maxX = (screen.first - 1).toFloat()
            val maxY = (screen.second - 1).toFloat()
            val now = SystemClock.uptimeMillis()

            val strokes = ArrayList<GestureDescription.StrokeDescription>()
            val used = ArrayList<Touch>()

            for (t in touches.values.toList()) {
                if (strokes.size >= MAX_POINTERS) break
                when (t.kind) {
                    Kind.POINT -> if (!t.wantDown && now >= t.minUpAt) t.ending = true
                    Kind.STICK -> if (!t.wantDown) t.ending = true
                    Kind.LOOK -> {
                        if (t.pdx == 0f && t.pdy == 0f) {
                            if (now - t.lastMove > LOOK_IDLE_MS) t.ending = true
                        } else {
                            var nx = t.cx + t.pdx
                            var ny = t.cy + t.pdy
                            t.pdx = 0f; t.pdy = 0f
                            val ddx = nx - t.ax
                            val ddy = ny - t.ay
                            val dist = hypot(ddx, ddy)
                            if (dist > t.radius && dist > 0f) {
                                nx = t.ax + ddx * t.radius / dist
                                ny = t.ay + ddy * t.radius / dist
                                t.ending = true      // дошли до края — отпускаем и начнём заново
                            }
                            t.tx = nx; t.ty = ny
                        }
                    }
                }
                val path = Path()
                val sx = t.cx.coerceIn(0f, maxX)
                val sy = t.cy.coerceIn(0f, maxY)
                val ex = t.tx.coerceIn(0f, maxX)
                val ey = t.ty.coerceIn(0f, maxY)
                path.moveTo(sx, sy)
                if (ex != sx || ey != sy) path.lineTo(ex, ey)
                val willContinue = !t.ending
                val prev = t.stroke
                val stroke = if (prev == null) {
                    GestureDescription.StrokeDescription(path, 0, SLICE_MS, willContinue)
                } else {
                    prev.continueStroke(path, 0, SLICE_MS, willContinue)
                }
                t.stroke = stroke
                t.cx = ex; t.cy = ey
                strokes.add(stroke)
                used.add(t)
            }

            if (strokes.isEmpty()) {
                delay(10)
                continue
            }

            val builder = GestureDescription.Builder()
            strokes.forEach { builder.addStroke(it) }

            val ok = try {
                suspendCancellableCoroutine<Boolean> { cont ->
                    val accepted = service.dispatchGesture(
                        builder.build(),
                        object : AccessibilityService.GestureResultCallback() {
                            override fun onCompleted(gestureDescription: GestureDescription?) {
                                if (cont.isActive) cont.resume(true)
                            }

                            override fun onCancelled(gestureDescription: GestureDescription?) {
                                if (cont.isActive) cont.resume(false)
                            }
                        },
                        null
                    )
                    if (!accepted && cont.isActive) cont.resume(false)
                }
            } catch (e: Exception) {
                false
            }

            if (ok) {
                for (done in used) if (done.ending) touches.values.removeAll { it === done }
            } else {
                // жест отменён системой (например, пользователь коснулся экрана пальцем)
                touches.clear()
                delay(30)
            }
        }
    }

    companion object {
        private const val SLICE_MS = 40L
        private const val MAX_POINTERS = 9
        private const val LOOK_IDLE_MS = 120L
    }
}
