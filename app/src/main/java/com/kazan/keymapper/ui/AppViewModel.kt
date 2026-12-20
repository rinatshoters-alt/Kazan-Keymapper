package com.kazan.keymapper.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import com.kazan.keymapper.KazanApp
import com.kazan.keymapper.data.AppData
import com.kazan.keymapper.data.ControlItem
import com.kazan.keymapper.data.ControlType
import com.kazan.keymapper.data.Defaults
import com.kazan.keymapper.data.JsonCodec
import com.kazan.keymapper.data.Macro
import com.kazan.keymapper.data.MacroStep
import com.kazan.keymapper.data.MouseSettings
import com.kazan.keymapper.data.Profile
import java.io.File

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = KazanApp.instance.store
    val data = store.data
    val loaded = store.loaded

    var selectedControl by mutableStateOf<Int?>(null)
    var selectedMacro by mutableStateOf<Int?>(null)
    var bgVersion by mutableIntStateOf(0)

    private fun toast(text: String) = Toast.makeText(getApplication(), text, Toast.LENGTH_SHORT).show()

    private fun editActive(f: (Profile) -> Profile) {
        store.updateProfile(store.data.value.activeId, f)
    }

    // ---------- общие ----------

    fun setMapping(on: Boolean) = store.update { it.copy(mappingEnabled = on) }
    fun setAutoSelect(on: Boolean) = store.update { it.copy(autoSelect = on) }
    fun setRootMode(on: Boolean) = store.update { it.copy(rootMode = on) }

    fun resetAll() {
        store.update { Defaults.appData() }
        selectedControl = null
        selectedMacro = null
    }

    // ---------- профили ----------

    fun setActive(id: String) {
        selectedControl = null
        selectedMacro = null
        store.update { it.copy(activeId = id) }
    }

    fun newProfile(name: String, packageName: String? = null) {
        val id = "p" + System.currentTimeMillis()
        val p = Profile(id, name.ifBlank { "Новый профиль" }, packageName, emptyList(), emptyList(), MouseSettings())
        store.update { it.copy(profiles = it.profiles + p, activeId = id) }
        selectedControl = null
    }

    fun duplicateProfile(id: String) {
        val src = store.data.value.profiles.firstOrNull { it.id == id } ?: return
        val newId = "p" + System.currentTimeMillis()
        val copy = src.copy(id = newId, name = src.name + " (копия)", packageName = null)
        val bg = bgFile(id)
        if (bg.exists()) runCatching { bg.copyTo(bgFile(newId), overwrite = true) }
        store.update { it.copy(profiles = it.profiles + copy) }
    }

    fun deleteProfile(id: String) {
        val d = store.data.value
        if (d.profiles.size <= 1) {
            toast("Нельзя удалить последний профиль")
            return
        }
        bgFile(id).delete()
        store.update { cur ->
            val left = cur.profiles.filter { it.id != id }
            cur.copy(profiles = left, activeId = if (cur.activeId == id) left.first().id else cur.activeId)
        }
        selectedControl = null
    }

    fun renameProfile(id: String, name: String) =
        store.updateProfile(id) { it.copy(name = name.ifBlank { it.name }) }

    fun setPackage(id: String, pkg: String?) = store.updateProfile(id) { it.copy(packageName = pkg) }

    fun exportJson(id: String): String? =
        store.data.value.profiles.firstOrNull { it.id == id }?.let { JsonCodec.encode(it).toString(2) }

    fun importText(text: String): Boolean = try {
        val p = JsonCodec.decodeProfile(text.trim())
        val id = "p" + System.currentTimeMillis()
        val taken = store.data.value.profiles.any { it.name == p.name }
        val imported = p.copy(id = id, name = if (taken) p.name + " (импорт)" else p.name)
        store.update { it.copy(profiles = it.profiles + imported, activeId = id) }
        true
    } catch (e: Exception) {
        false
    }

    fun writeTo(uri: Uri, text: String) {
        runCatching {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            toast("Сохранено")
        }.onFailure { toast("Не удалось сохранить файл") }
    }

    fun readFrom(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { String(it.readBytes()) }
    }.getOrNull()

    // ---------- элементы раскладки ----------

    fun addControl(type: ControlType) {
        var newId = 0
        editActive { p ->
            newId = (p.controls.maxOfOrNull { it.id } ?: 0) + 1
            val (label, bindings) = when (type) {
                ControlType.TAP -> "Тап $newId" to listOf("")
                ControlType.HOLD -> "Удержание $newId" to listOf("")
                ControlType.JOYSTICK -> "Джойстик" to listOf("", "", "", "")
                ControlType.CAMERA -> "Камера" to emptyList<String>()
            }
            val radius = if (type == ControlType.CAMERA) 0.2f else 0.12f
            p.copy(controls = p.controls + ControlItem(newId, label, type, bindings, 0.5f, 0.5f, 1f, 0.85f, radius))
        }
        selectedControl = newId
    }

    fun moveControl(id: Int, dx: Float, dy: Float) = updateControl(id) {
        it.copy(x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f))
    }

    fun updateControl(id: Int, f: (ControlItem) -> ControlItem) = editActive { p ->
        p.copy(controls = p.controls.map { if (it.id == id) f(it) else it })
    }

    fun changeType(id: Int, type: ControlType) = updateControl(id) { c ->
        val need = when (type) {
            ControlType.TAP, ControlType.HOLD -> 1
            ControlType.JOYSTICK -> 4
            ControlType.CAMERA -> 0
        }
        val b = (c.bindings + List(need) { "" }).take(need)
        c.copy(type = type, bindings = b, radius = if (type == ControlType.CAMERA && c.radius < 0.15f) 0.2f else c.radius)
    }

    fun setBinding(id: Int, index: Int, value: String) = updateControl(id) { c ->
        val list = c.bindings.toMutableList()
        while (list.size <= index) list.add("")
        list[index] = value
        c.copy(bindings = list)
    }

    fun deleteControl(id: Int) {
        editActive { p -> p.copy(controls = p.controls.filter { it.id != id }) }
        if (selectedControl == id) selectedControl = null
    }

    // ---------- мышь ----------

    fun updateMouse(f: (MouseSettings) -> MouseSettings) = editActive { it.copy(mouse = f(it.mouse)) }

    // ---------- макросы ----------

    fun addMacro() {
        var newId = 0
        editActive { p ->
            newId = (p.macros.maxOfOrNull { it.id } ?: 0) + 1
            p.copy(macros = p.macros + Macro(newId, "Макрос $newId", "", true, emptyList()))
        }
        selectedMacro = newId
    }

    fun updateMacro(id: Int, f: (Macro) -> Macro) = editActive { p ->
        p.copy(macros = p.macros.map { if (it.id == id) f(it) else it })
    }

    fun deleteMacro(id: Int) {
        editActive { p -> p.copy(macros = p.macros.filter { it.id != id }) }
        if (selectedMacro == id) selectedMacro = null
    }

    fun addStep(macroId: Int, step: MacroStep) = updateMacro(macroId) { it.copy(steps = it.steps + step) }

    fun updateStep(macroId: Int, index: Int, f: (MacroStep) -> MacroStep) = updateMacro(macroId) { m ->
        m.copy(steps = m.steps.mapIndexed { i, s -> if (i == index) f(s) else s })
    }

    fun deleteStep(macroId: Int, index: Int) = updateMacro(macroId) { m ->
        m.copy(steps = m.steps.filterIndexed { i, _ -> i != index })
    }

    fun moveStep(macroId: Int, index: Int, delta: Int) = updateMacro(macroId) { m ->
        val to = index + delta
        if (to !in m.steps.indices) m else {
            val l = m.steps.toMutableList()
            val s = l.removeAt(index)
            l.add(to, s)
            m.copy(steps = l)
        }
    }

    // ---------- фон редактора (скриншот игры) ----------

    private fun bgFile(profileId: String) = File(getApplication<Application>().filesDir, "bg_$profileId.jpg")

    fun hasBackground(profileId: String) = bgFile(profileId).exists()

    fun loadBackground(profileId: String): ImageBitmap? {
        val f = bgFile(profileId)
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
    }

    fun saveBackground(profileId: String, uri: Uri) {
        runCatching {
            val cr = getApplication<Application>().contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1600) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: error("decode")
            bgFile(profileId).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bgVersion++
        }.onFailure { toast("Не удалось открыть изображение") }
    }

    fun removeBackground(profileId: String) {
        bgFile(profileId).delete()
        bgVersion++
    }
}
