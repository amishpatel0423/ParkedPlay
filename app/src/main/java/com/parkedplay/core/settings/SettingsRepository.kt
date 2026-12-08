package com.parkedplay.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.parkedplay.core.sources.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val Context.dataStore by preferencesDataStore(name = "settings")

/** Persistent user settings. The debug override is deliberately NOT stored here (see GateRepository). */
class SettingsRepository(context: Context, private val scope: CoroutineScope) {

    private val store = context.applicationContext.dataStore

    private val KEY_AUDIO = booleanPreferencesKey("allow_audio_while_driving")
    private val KEY_RECENTS = stringPreferencesKey("recent_sources")

    /** Off by default: blocked video also stops audio unless the user opts in. */
    val allowAudioWhileDriving: StateFlow<Boolean> =
        store.data.map { it[KEY_AUDIO] ?: false }.stateIn(scope, SharingStarted.Eagerly, false)

    val recents: StateFlow<List<Source>> =
        store.data.map { prefs ->
            prefs[KEY_RECENTS].orEmpty().lines().mapNotNull { Source.decode(it) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun setAllowAudioWhileDriving(enabled: Boolean) {
        scope.launch { store.edit { it[KEY_AUDIO] = enabled } }
    }

    fun addRecent(source: Source) {
        if (source is Source.Mirror) return
        scope.launch {
            store.edit { prefs ->
                val current = prefs[KEY_RECENTS].orEmpty().lines().mapNotNull { Source.decode(it) }
                val updated = (listOf(source) + current.filter { it != source }).take(MAX_RECENTS)
                prefs[KEY_RECENTS] = updated.joinToString("\n") { it.encode() }
            }
        }
    }

    fun clearRecents() {
        scope.launch { store.edit { it.remove(KEY_RECENTS) } }
    }

    private companion object {
        const val MAX_RECENTS = 8
    }
}
