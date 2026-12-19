package com.kazan.keymapper.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.util.DisplayMetrics
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.kazan.keymapper.KazanApp
import com.kazan.keymapper.data.ControlItem
import com.kazan.keymapper.data.ControlType
import com.kazan.keymapper.data.Macro
import com.kazan.keymapper.data.MacroStepType
import com.kazan.keymapper.data.Profile
import com.kazan.keymapper.input.Keys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Сервис специальных возможностей:
 *  1. фильтрует события клавиатуры (flagRequestFilterKeyEvents) — работает поверх любого приложения;
 *  2. получает мышь через MouseOverlay (Pointer Capture);
 *  3. превращает привязки в касания через GestureEngine (dispatchGesture).
 *
 * Сервис НЕ читает содержимое экрана: события окон используются только чтобы узнать имя
 * пакета приложения на переднем плане (для автоматического выбора профиля).
 */
class KeymapService : AccessibilityService(), MouseOverlay.Listener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: GestureEngine
    private lateinit var overlay: MouseOverlay
    private val store get() = KazanApp.instance.store

    private var profile: Profile? = null
    private var live = false
    private var boundKeys: Set<String> = emptySet()
    private val held = HashSet<String>()
    private val stickDirs = HashMap<Int, BooleanArray>()
    private val macroJobs = HashMap<Int, Job>()
    private var foreground = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        engine = GestureEngine(this, scope) { screen() }
        engine.start()
        overlay = MouseOverlay(this, this)
        Runtime.serviceConnected.value = true
        Runtime.status.value = "Сервис запущен"
        scope.launch {
            store.data.collect { recompute() }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        if (pkg == foreground) return
        foreground = pkg
        Runtime.foregroundPackage.value = pkg
        val d = store.data.value
        if (d.autoSelect && pkg != packageName) {
            d.profiles.firstOrNull { it.packageName == pkg }?.let { match ->
                if (match.id != d.activeId) store.update { it.copy(activeId = match.id) }
            }
        }
        recompute()
    }

    override fun onInterrupt() {
        releaseEverything()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        releaseEverything()
        if (this::overlay.isInitialized) overlay.hide()
        if (this::engine.isInitialized) engine.stop()
        scope.cancel()
        Runtime.serviceConnected.value = false
        Runtime.mappingLive.value = false
        Runtime.overlayOn.value = false
        Runtime.status.value = "Сервис не запущен"
    }

    // ---------- состояние ----------

    @Suppress("DEPRECATION")
    private fun screen(): Pair<Int, Int>? {
        val dm = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm.defaultDisplay.getRealMetrics(dm)
        // Раскладка хранится для ландшафта; в портрете не работаем.
        return if (dm.widthPixels >= dm.heightPixels) dm.widthPixels to dm.heightPixels else null
    }

    private fun recompute() {
        val d = store.data.value
        val p = d.active
        val shouldLive = d.mappingEnabled &&
            foreground != packageName &&
            (p.packageName == null || p.packageName == foreground)

        if (!shouldLive || profile?.id != p.id) releaseEverything()

        profile = p
        live = shouldLive
        boundKeys = buildSet {
            p.controls.forEach { addAll(it.bindings) }
            p.macros.filter { it.enabled }.forEach { add(it.trigger) }
        }

        val needOverlay = shouldLive && p.mouse.enabled && (
            p.controls.any { it.type == ControlType.CAMERA } ||
                boundKeys.any { Keys.isMouse(it) }
            )
        if (needOverlay) overlay.show() else overlay.hide()

        Runtime.mappingLive.value = shouldLive
        Runtime.overlayOn.value = overlay.isShown
        Runtime.status.value = when {
            !d.mappingEnabled -> "Маппинг выключен (F8 — включить)"
            shouldLive && screen() == null -> "Поверните телефон в ландшафт"
            shouldLive -> "Активен профиль «${p.name}»"
            else -> "Ожидание: профиль «${p.name}»"
        }
    }

    private fun releaseEverything() {
        held.clear()
        stickDirs.clear()
        macroJobs.values.forEach { it.cancel() }
        macroJobs.clear()
        if (this::engine.isInitialized) engine.releaseAll()
    }

    // ---------- клавиатура ----------

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (foreground == packageName) return false     // внутри нашего приложения ввод обрабатывает MainActivity

        if (event.keyCode == KeyEvent.KEYCODE_F8) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val on = !store.data.value.mappingEnabled
                store.update { it.copy(mappingEnabled = on) }
                Toast.makeText(this, if (on) "Kazan Keymapper: включён" else "Kazan Keymapper: выключен", Toast.LENGTH_SHORT).show()
            }
            return true
        }

        if (!live) return false
        val name = Keys.name(event.keyCode)
        if (name !in boundKeys) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0 && held.add(name)) press(name)
            }
            KeyEvent.ACTION_UP -> {
                if (held.remove(name)) release(name)
            }
        }
        return true
    }

    // ---------- мышь ----------

    override fun onMouseButton(binding: String, down: Boolean) {
        if (!live || binding !in boundKeys) return
        if (down) {
            if (held.add(binding)) press(binding)
        } else {
            if (held.remove(binding)) release(binding)
        }
    }

    override fun onWheel(up: Boolean) {
        if (!live) return
        val b = if (up) "WHEEL_UP" else "WHEEL_DOWN"
        if (b !in boundKeys) return
        press(b)
        scope.launch {
            delay(70)
            release(b)
        }
    }

    override fun onMouseMove(dx: Float, dy: Float) {
        val p = profile ?: return
        if (!live) return
        val scr = screen() ?: return
        val m = p.mouse
        val k = m.sensitivity * m.speed * 2f
        val sx = dx * k * (if (m.invertX) -1f else 1f)
        val sy = dy * k * (if (m.invertY) -1f else 1f)
        for (c in p.controls) {
            if (c.type == ControlType.CAMERA) {
                engine.look(
                    "c${c.id}", c.x * scr.first, c.y * scr.second,
                    c.radius * scr.second, sx, sy
                )
            }
        }
    }

    // ---------- привязки -> касания ----------

    private fun press(binding: String) {
        val p = profile ?: return
        val macro = p.macros.firstOrNull { it.enabled && it.trigger == binding }
        if (macro != null) {
            runMacro(macro)
            return
        }
        pressControls(p, binding)
    }

    private fun release(binding: String) {
        val p = profile ?: return
        releaseControls(p, binding)
    }

    private fun pressControls(p: Profile, binding: String) {
        val scr = screen() ?: return
        for (c in p.controls) {
            when (c.type) {
                ControlType.TAP -> if (c.bindings.firstOrNull() == binding) {
                    engine.tap("c${c.id}", c.x * scr.first, c.y * scr.second)
                }
                ControlType.HOLD -> if (c.bindings.firstOrNull() == binding) {
                    engine.down("c${c.id}", c.x * scr.first, c.y * scr.second)
                }
                ControlType.JOYSTICK -> {
                    val i = c.bindings.indexOf(binding)
                    if (i in 0..3) {
                        stickDirs.getOrPut(c.id) { BooleanArray(4) }[i] = true
                        applyStick(c, scr)
                    }
                }
                ControlType.CAMERA -> Unit
            }
        }
    }

    private fun releaseControls(p: Profile, binding: String) {
        val scr = screen() ?: return
        for (c in p.controls) {
            when (c.type) {
                ControlType.HOLD -> if (c.bindings.firstOrNull() == binding) engine.up("c${c.id}")
                ControlType.JOYSTICK -> {
                    val i = c.bindings.indexOf(binding)
                    if (i in 0..3) {
                        stickDirs.getOrPut(c.id) { BooleanArray(4) }[i] = false
                        applyStick(c, scr)
                    }
                }
                else -> Unit
            }
        }
    }

    private fun applyStick(c: ControlItem, scr: Pair<Int, Int>) {
        val d = stickDirs[c.id] ?: return
        // порядок привязок: вверх, влево, вниз, вправо
        val dirY = (if (d[2]) 1 else 0) - (if (d[0]) 1 else 0)
        val dirX = (if (d[3]) 1 else 0) - (if (d[1]) 1 else 0)
        engine.stick("c${c.id}", c.x * scr.first, c.y * scr.second, c.radius * scr.second, dirX, dirY)
    }

    // ---------- макросы ----------

    /**
     * Макрос выполняется один раз на нажатие триггера и не повторяется, пока идёт.
     * Автоповтор (серийная стрельба и т.п.) намеренно не поддерживается.
     */
    private fun runMacro(m: Macro) {
        if (macroJobs[m.id]?.isActive == true) return
        macroJobs[m.id] = scope.launch {
            val p = profile ?: return@launch
            val scr = screen() ?: return@launch
            for ((index, s) in m.steps.take(MAX_MACRO_STEPS).withIndex()) {
                when (s.type) {
                    MacroStepType.WAIT -> delay(s.ms.coerceIn(0, MAX_STEP_MS).toLong())
                    MacroStepType.PRESS -> {
                        if (s.binding.isNotEmpty()) {
                            pressControls(p, s.binding)
                            delay(s.ms.coerceIn(30, MAX_STEP_MS).toLong())
                            releaseControls(p, s.binding)
                        }
                    }
                    MacroStepType.TAP_AT -> {
                        engine.tap("m${m.id}_$index", s.x * scr.first, s.y * scr.second, s.ms.coerceIn(30, 2000).toLong())
                        delay(s.ms.coerceIn(30, 2000).toLong() + 30)
                    }
                }
            }
        }
    }

    companion object {
        private const val MAX_MACRO_STEPS = 50
        private const val MAX_STEP_MS = 10_000
    }
}
