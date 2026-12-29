package com.imbigdark.wavesnap.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "wavesnap_prefs")

enum class CloseCorner {
    TOP_END,
    TOP_START,
}

enum class ComputeDelegate {
    CPU,
    GPU,
}

data class UserSettings(
    val triggerEnabled: Boolean = true,
    val chordWindowMs: Int = 180,
    val waveEnabled: Boolean = true,
    val hapticEnabled: Boolean = true,
    val closeCorner: CloseCorner = CloseCorner.TOP_END,
    val closeButtonAlpha: Float = 0.72f,
    val delegate: ComputeDelegate = ComputeDelegate.CPU,
    val enableLatinLinkAssist: Boolean = true,
    val persianFastModel: Boolean = false,
)

class AppPreferences(private val context: Context) {

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val corner = prefs[KEY_CLOSE_CORNER]
            ?.let { runCatching { CloseCorner.valueOf(it) }.getOrNull() }
            ?: CloseCorner.TOP_END
        val delegate = prefs[KEY_DELEGATE]
            ?.let { runCatching { ComputeDelegate.valueOf(it) }.getOrNull() }
            ?: ComputeDelegate.CPU

        UserSettings(
            triggerEnabled = prefs[KEY_TRIGGER_ENABLED] ?: true,
            chordWindowMs = (prefs[KEY_CHORD_WINDOW_MS] ?: 180).coerceIn(100, 350),
            waveEnabled = prefs[KEY_WAVE_ENABLED] ?: true,
            hapticEnabled = prefs[KEY_HAPTIC_ENABLED] ?: true,
            closeCorner = corner,
            closeButtonAlpha = (prefs[KEY_CLOSE_ALPHA] ?: 0.72f).coerceIn(0.35f, 1.0f),
            delegate = delegate,
            enableLatinLinkAssist = prefs[KEY_LATIN_LINK_ASSIST] ?: true,
            persianFastModel = prefs[KEY_PERSIAN_FAST_MODEL] ?: false,
        )
    }

    suspend fun setTriggerEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_TRIGGER_ENABLED] = enabled }
    }

    suspend fun setChordWindowMs(ms: Int) {
        context.dataStore.edit { it[KEY_CHORD_WINDOW_MS] = ms.coerceIn(100, 350) }
    }

    suspend fun setWaveEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_WAVE_ENABLED] = enabled }
    }

    suspend fun setHapticEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HAPTIC_ENABLED] = enabled }
    }

    suspend fun setCloseCorner(corner: CloseCorner) {
        context.dataStore.edit { it[KEY_CLOSE_CORNER] = corner.name }
    }

    suspend fun setCloseButtonAlpha(alpha: Float) {
        context.dataStore.edit { it[KEY_CLOSE_ALPHA] = alpha.coerceIn(0.35f, 1.0f) }
    }

    suspend fun setDelegate(delegate: ComputeDelegate) {
        context.dataStore.edit { it[KEY_DELEGATE] = delegate.name }
    }

    suspend fun setLatinLinkAssist(enabled: Boolean) {
        context.dataStore.edit { it[KEY_LATIN_LINK_ASSIST] = enabled }
    }

    suspend fun setPersianFastModel(fast: Boolean) {
        context.dataStore.edit { it[KEY_PERSIAN_FAST_MODEL] = fast }
    }

    private companion object {
        val KEY_TRIGGER_ENABLED = booleanPreferencesKey("trigger_enabled")
        val KEY_CHORD_WINDOW_MS = intPreferencesKey("chord_window_ms")
        val KEY_WAVE_ENABLED = booleanPreferencesKey("wave_enabled")
        val KEY_HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val KEY_CLOSE_CORNER = stringPreferencesKey("close_corner")
        val KEY_CLOSE_ALPHA = floatPreferencesKey("close_alpha")
        val KEY_DELEGATE = stringPreferencesKey("compute_delegate")
        val KEY_LATIN_LINK_ASSIST = booleanPreferencesKey("latin_link_assist")
        val KEY_PERSIAN_FAST_MODEL = booleanPreferencesKey("persian_fast_model")
    }
}
