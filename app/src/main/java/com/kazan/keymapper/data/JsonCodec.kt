package com.kazan.keymapper.data

import org.json.JSONArray
import org.json.JSONObject

object JsonCodec {

    private fun <T> JSONArray.mapObjects(f: (JSONObject) -> T): List<T> =
        (0 until length()).map { f(getJSONObject(it)) }

    private fun JSONObject.strList(key: String): List<String> {
        val a = optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).map { a.getString(it) }
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, def: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: def

    // ---------- encode ----------

    fun encode(c: ControlItem): JSONObject = JSONObject()
        .put("id", c.id).put("label", c.label).put("type", c.type.name)
        .put("bindings", JSONArray(c.bindings))
        .put("x", c.x.toDouble()).put("y", c.y.toDouble())
        .put("size", c.size.toDouble()).put("alpha", c.alpha.toDouble())
        .put("radius", c.radius.toDouble())

    fun encode(s: MacroStep): JSONObject = JSONObject()
        .put("type", s.type.name).put("binding", s.binding).put("ms", s.ms)
        .put("x", s.x.toDouble()).put("y", s.y.toDouble())

    fun encode(m: Macro): JSONObject = JSONObject()
        .put("id", m.id).put("name", m.name).put("trigger", m.trigger).put("enabled", m.enabled)
        .put("steps", JSONArray().also { a -> m.steps.forEach { a.put(encode(it)) } })

    fun encode(m: MouseSettings): JSONObject = JSONObject()
        .put("enabled", m.enabled).put("sensitivity", m.sensitivity.toDouble())
        .put("speed", m.speed.toDouble()).put("invertX", m.invertX).put("invertY", m.invertY)

    fun encode(p: Profile): JSONObject = JSONObject()
        .put("id", p.id).put("name", p.name)
        .put("packageName", p.packageName ?: JSONObject.NULL)
        .put("controls", JSONArray().also { a -> p.controls.forEach { a.put(encode(it)) } })
        .put("macros", JSONArray().also { a -> p.macros.forEach { a.put(encode(it)) } })
        .put("mouse", encode(p.mouse))

    fun encode(d: AppData): String = JSONObject()
        .put("activeId", d.activeId)
        .put("mappingEnabled", d.mappingEnabled)
        .put("autoSelect", d.autoSelect)
        .put("rootMode", d.rootMode)
        .put("profiles", JSONArray().also { a -> d.profiles.forEach { a.put(encode(it)) } })
        .toString()

    // ---------- decode ----------

    fun decodeControl(o: JSONObject) = ControlItem(
        id = o.getInt("id"),
        label = o.optString("label", "Кнопка"),
        type = enumOr(o.optString("type"), ControlType.TAP),
        bindings = o.strList("bindings"),
        x = o.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
        y = o.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f),
        size = o.optDouble("size", 1.0).toFloat().coerceIn(0.4f, 3f),
        alpha = o.optDouble("alpha", 0.85).toFloat().coerceIn(0.1f, 1f),
        radius = o.optDouble("radius", 0.12).toFloat().coerceIn(0.04f, 0.5f)
    )

    fun decodeStep(o: JSONObject) = MacroStep(
        type = enumOr(o.optString("type"), MacroStepType.WAIT),
        binding = o.optString("binding", ""),
        ms = o.optInt("ms", 100).coerceIn(0, 60_000),
        x = o.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
        y = o.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f)
    )

    fun decodeMacro(o: JSONObject) = Macro(
        id = o.getInt("id"),
        name = o.optString("name", "Макрос"),
        trigger = o.optString("trigger", ""),
        enabled = o.optBoolean("enabled", true),
        steps = (o.optJSONArray("steps") ?: JSONArray()).mapObjects { decodeStep(it) }
    )

    fun decodeMouse(o: JSONObject?) = if (o == null) MouseSettings() else MouseSettings(
        enabled = o.optBoolean("enabled", true),
        sensitivity = o.optDouble("sensitivity", 1.0).toFloat().coerceIn(0.1f, 5f),
        speed = o.optDouble("speed", 1.0).toFloat().coerceIn(0.1f, 5f),
        invertX = o.optBoolean("invertX", false),
        invertY = o.optBoolean("invertY", false)
    )

    fun decodeProfile(o: JSONObject) = Profile(
        id = o.getString("id"),
        name = o.optString("name", "Профиль"),
        packageName = if (o.isNull("packageName")) null else o.optString("packageName").ifBlank { null },
        controls = (o.optJSONArray("controls") ?: JSONArray()).mapObjects { decodeControl(it) },
        macros = (o.optJSONArray("macros") ?: JSONArray()).mapObjects { decodeMacro(it) },
        mouse = decodeMouse(o.optJSONObject("mouse"))
    )

    fun decodeProfile(text: String): Profile = decodeProfile(JSONObject(text))

    fun decodeApp(text: String): AppData {
        val o = JSONObject(text)
        val profiles = (o.optJSONArray("profiles") ?: JSONArray()).mapObjects { decodeProfile(it) }
        if (profiles.isEmpty()) return Defaults.appData()
        val active = o.optString("activeId", profiles.first().id)
        return AppData(
            profiles = profiles,
            activeId = if (profiles.any { it.id == active }) active else profiles.first().id,
            mappingEnabled = o.optBoolean("mappingEnabled", true),
            autoSelect = o.optBoolean("autoSelect", true),
            rootMode = o.optBoolean("rootMode", false)
        )
    }
}
