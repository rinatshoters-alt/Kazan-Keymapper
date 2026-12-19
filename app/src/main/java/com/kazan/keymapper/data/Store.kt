package com.kazan.keymapper.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "kazan_keymapper")
private val KEY_DATA = stringPreferencesKey("app_data_v1")

/**
 * Единый источник правды: и интерфейс, и сервис читают одно и то же состояние.
 * Изменения сохраняются в DataStore с небольшой задержкой (debounce).
 */
class Store(private val context: Context, private val scope: CoroutineScope) {

    private val _data = MutableStateFlow(Defaults.appData())
    val data: StateFlow<AppData> = _data.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private var saveJob: Job? = null

    init {
        scope.launch {
            try {
                val raw = context.dataStore.data.first()[KEY_DATA]
                if (raw != null) _data.value = JsonCodec.decodeApp(raw)
            } catch (_: Exception) {
                // повреждённые данные — остаёмся на значениях по умолчанию
            }
            _loaded.value = true
        }
    }

    fun update(transform: (AppData) -> AppData) {
        _data.update(transform)
        scheduleSave()
    }

    fun updateProfile(id: String, transform: (Profile) -> Profile) {
        update { d -> d.copy(profiles = d.profiles.map { if (it.id == id) transform(it) else it }) }
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(300)
            val text = JsonCodec.encode(_data.value)
            context.dataStore.edit { it[KEY_DATA] = text }
        }
    }
}
