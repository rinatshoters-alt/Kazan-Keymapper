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
import com.kazan.keymapper.root.LinuxKeys
import com.kazan.keymapper.root.RootBackend
import com.kazan.keymapper.root.RootEngine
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
    private lateinit var gestureEngine: GestureEngine
    private var rootEngine: RootEngine? = null
    private var rootBackend: RootBackend? = null
    private var rootActive = false
    private var rootStarting = false
    private var rootGen = 0

    /** Текущий «движок пальцев»: root (uinput) или жесты специальных возможностей. */
    private val engine: TouchBackend
        get() = if (rootActive) (rootBackend ?: gestureEngine) else gestureEngine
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
        gestureEngine = GestureEngine(this, scope) { screen() }
        gestureEngine.start()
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
        rootActive = false
        rootEngine?.stop()
        rootEngine = null
        rootBackend = null
        if (this::gestureEngine.isInitialized) gestureEngine.stop()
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
        manageRoot(d.rootMode)

        profile = p
        live = shouldLive
        boundKeys = buildSet {
            p.controls.forEach { addAll(it.bindings) }
            p.macros.filter { it.enabled }.forEach { add(it.trigger) }
        }

        // В root-режиме клавиатуру и мышь забирает помощник, окно-перехватчик не нужно.
        rootEngine?.setGrab(shouldLive && rootActive)

        val needOverlay = shouldLive && !rootActive && p.mouse.enabled && (
            p.controls.any { it.type == ControlType.CAMERA } ||
                boundKeys.any { Keys.isMouse(it) }
            )
        if (needOverlay) overlay.show() else overlay.hide()

        Runtime.mappingLive.value = shouldLive
        Runtime.overlayOn.value = overlay.isShown
        Runtime.status.value = when {
            !d.mappingEnabled -> "Маппинг выключен (F8 — включить)"
            shouldLive && screen() == null -> "Поверните телефон в ландшафт"
            shouldLive -> "Активен профиль «${p.name}»" + if (rootActive) " · root" else ""
            else -> "Ожидание: профиль «${p.name}»"
        }
    }

    private fun releaseEverything() {
        held.clear()
        stickDirs.clear()
        macroJobs.values.forEach { it.cancel() }
        macroJobs.clear()
        if (this::gestureEngine.isInitialized) gestureEngine.releaseAll()
        rootBackend?.releaseAll()
    }

    // ---------- root-режим ----------

    @Suppress("DEPRECATION")
    private fun naturalSize(): Pair<Int, Int> {
        val dm = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm.defaultDisplay.getRealMetrics(dm)
        return minOf(dm.widthPixels, dm.heightPixels) to maxOf(dm.widthPixels, dm.heightPixels)
    }

    @Suppress("DEPRECATION")
    private fun rotation(): Int =
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation

    private fun manageRoot(wanted: Boolean) {
        if (wanted && !rootActive && !rootStarting) startRoot()
        else if (!wanted && (rootActive || rootStarting)) stopRoot()
    }

    private fun startRoot() {
        rootStarting = true
        val gen = ++rootGen
        Runtime.rootStatus.value = "Запуск root-режима…"
        scope.launch {
            val (w, h) = naturalSize()
            val eng = RootEngine(this@KeymapService, scope, rootListener)
            val ok = eng.start(w, h)
            if (gen != rootGen) {          // за время запуска режим выключили
                eng.stop()
                return@launch
            }
            rootStarting = false
            if (ok) {
                releaseEverything()
                rootEngine = eng
                rootBackend = RootBackend(eng, scope, { naturalSize() }, { rotation() })
                rootActive = true
            } else {
                store.update { it.copy(rootMode = false) }
            }
            recompute()
        }
    }

    private fun stopRoot() {
        rootGen++
        releaseEverything()
        rootActive = false
        rootStarting = false
        rootEngine?.stop()
        rootEngine = null
        rootBackend = null
        recompute()
    }

    private fun toggleMapping() {
        val on = !store.data.value.mappingEnabled
        store.update { it.copy(mappingEnabled = on) }
        Toast.makeText(this, if (on) "Kazan Keymapper: включён" else "Kazan Keymapper: выключен", Toast.LENGTH_SHORT).show()
    }

    private val rootListener = object : RootEngine.Listener {
        override fun onKey(code: Int, down: Boolean) {
            val name = LinuxKeys.name(code) ?: return
            if (name == "F8") {
                if (down) toggleMapping()
                return
            }
            if (!live || name !in boundKeys) return
            if (down) {
                if (held.add(name)) press(name)
            } else {
                if (held.remove(name)) release(name)
            }
        }

        override fun onRel(dx: Int, dy: Int) {
            onMouseMove(dx.toFloat(), dy.toFloat())
        }

        override fun onWheel(v: Int) {
            this@KeymapService.onWheel(v > 0)
        }

        override fun onStopped(reason: String) {
            releaseEverything()
            rootActive = false
            rootEngine = null
            rootBackend = null
            store.update { it.copy(rootMode = false) }
            recompute()
        }
    }

    // ---------- клавиатура ----------

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (foreground == packageName) return false     // внутри нашего приложения ввод обрабатывает MainActivity
        if (rootActive) return false                    // в root-режиме ввод идёт через помощника

        if (event.keyCode == KeyEvent.KEYCODE_F8) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) toggleMapping()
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
