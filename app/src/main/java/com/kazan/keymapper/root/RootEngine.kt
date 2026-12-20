package com.kazan.keymapper.root

import android.content.Context
import com.kazan.keymapper.service.Runtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * Запускает native-помощник kazanrootd через su и говорит с ним текстом.
 *
 * Помощник сам читает внешнюю клавиатуру/мышь из /dev/input, умеет «забирать» их
 * (EVIOCGRAB), чтобы Android их не видел, и создаёт виртуальный сенсорный экран (uinput).
 */
class RootEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val listener: Listener
) {
    interface Listener {
        fun onKey(code: Int, down: Boolean)
        fun onRel(dx: Int, dy: Int)
        fun onWheel(v: Int)
        fun onStopped(reason: String)
    }

    private var process: Process? = null
    private var out: OutputStream? = null
    private var readJob: Job? = null
    @Volatile private var ready = false
    private var grabbed: Boolean? = null
    val isRunning: Boolean get() = process != null && out != null

    /** @return true, если root получен и помощник запущен. */
    suspend fun start(naturalW: Int, naturalH: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            setStatus("Запрашиваю root…")
            if (!checkSu()) {
                setStatus("Root не получен. Разрешите доступ для Kazan Keymapper в менеджере root.")
                return@withContext false
            }
            val src = File(context.applicationInfo.nativeLibraryDir, "libkazanroot.so")
            if (!src.exists()) {
                setStatus("В APK нет root-помощника (нужен arm64 и свежая сборка из GitHub Actions).")
                return@withContext false
            }
            val dst = "/data/local/tmp/kazanrootd"
            val cp = ProcessBuilder("su", "-c", "cp '${src.absolutePath}' $dst && chmod 755 $dst").start()
            if (!cp.waitFor(10, TimeUnit.SECONDS) || cp.exitValue() != 0) {
                setStatus("Не удалось скопировать помощника в $dst")
                return@withContext false
            }

            val p = ProcessBuilder("su", "-c", dst).start()
            process = p
            out = p.outputStream
            ready = false
            Runtime.rootDevices.value = emptyList()

            // stderr — только чтобы не забился канал
            scope.launch(Dispatchers.IO) {
                try {
                    BufferedReader(InputStreamReader(p.errorStream)).forEachLine { }
                } catch (_: Exception) {
                }
            }
            readJob = scope.launch(Dispatchers.IO) { readLoop(p) }

            send("INIT $naturalW $naturalH")
            var waited = 0
            while (!ready && waited < 4000 && process != null) {
                delay(100)
                waited += 100
            }
            if (!ready) {
                stop()
                setStatus("Помощник не создал виртуальный экран (uinput недоступен?).")
                return@withContext false
            }
            delay(600) // даём Android время заметить новое устройство
            setStatus("Root-режим работает")
            true
        } catch (e: Exception) {
            stop()
            setStatus("Ошибка запуска root: ${e.message}")
            false
        }
    }

    private fun checkSu(): Boolean = try {
        val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        val finished = p.waitFor(15, TimeUnit.SECONDS)
        if (!finished) {
            p.destroy()
            false
        } else {
            p.inputStream.bufferedReader().readText().contains("uid=0")
        }
    } catch (e: Exception) {
        false
    }

    private suspend fun readLoop(p: Process) {
        try {
            val reader = BufferedReader(InputStreamReader(p.inputStream))
            while (true) {
                val line = reader.readLine() ?: break
                handle(line)
            }
        } catch (_: Exception) {
        }
        if (process === p) {
            withContext(Dispatchers.Main) { stopInternal("Помощник остановился") }
        }
    }

    private suspend fun handle(line: String) {
        if (line.isEmpty()) return
        val t = line.split(' ')
        when (t[0]) {
            "READY" -> ready = true
            "D" -> {
                val name = line.removePrefix("D ").trim()
                withContext(Dispatchers.Main) { Runtime.rootDevices.value = Runtime.rootDevices.value + name }
            }
            "E" -> withContext(Dispatchers.Main) { setStatus("Помощник: ${line.removePrefix("E ")}") }
            "K" -> if (t.size >= 3) {
                val code = t[1].toIntOrNull() ?: return
                val down = t[2] == "1"
                withContext(Dispatchers.Main.immediate) { listener.onKey(code, down) }
            }
            "R" -> if (t.size >= 3) {
                val dx = t[1].toIntOrNull() ?: return
                val dy = t[2].toIntOrNull() ?: return
                withContext(Dispatchers.Main.immediate) { listener.onRel(dx, dy) }
            }
            "W" -> if (t.size >= 2) {
                val v = t[1].toIntOrNull() ?: return
                withContext(Dispatchers.Main.immediate) { listener.onWheel(v) }
            }
        }
    }

    /** Вызывать из главного потока. */
    fun send(line: String) {
        val o = out ?: return
        try {
            synchronized(this) {
                o.write((line + "\n").toByteArray())
                o.flush()
            }
        } catch (e: Exception) {
            stopInternal("Связь с помощником потеряна")
        }
    }

    fun setGrab(on: Boolean) {
        if (grabbed == on) return
        grabbed = on
        send("GRAB ${if (on) 1 else 0}")
    }

    fun stop() {
        stopInternal(null)
    }

    private fun stopInternal(reason: String?) {
        val p = process ?: return
        process = null
        try {
            out?.write("QUIT\n".toByteArray())
            out?.flush()
        } catch (_: Exception) {
        }
        try {
            out?.close()
        } catch (_: Exception) {
        }
        out = null
        ready = false
        grabbed = null
        readJob?.cancel()
        readJob = null
        scope.launch(Dispatchers.IO) {
            try {
                if (!p.waitFor(1500, TimeUnit.MILLISECONDS)) p.destroy()
            } catch (_: Exception) {
            }
        }
        if (reason != null) {
            setStatus(reason)
            listener.onStopped(reason)
        } else {
            setStatus("Root-режим выключен")
        }
    }

    private fun setStatus(s: String) {
        Runtime.rootStatus.value = s
    }
}
