package io.candy.tick.inspect

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class InspectPrefsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<InspectPrefs> = _state.asStateFlow()

    val current: InspectPrefs get() = _state.value

    fun update(transform: (InspectPrefs) -> InspectPrefs) {
        val next = transform(_state.value)
        if (next == _state.value) return
        _state.value = next
        persist(next)
    }

    fun resetToDefaults(): InspectPrefs {
        val previous = _state.value
        val defaults = InspectPrefs()
        _state.value = defaults
        persist(defaults)
        return previous
    }

    fun restore(snapshot: InspectPrefs) {
        _state.value = snapshot
        persist(snapshot)
    }

    var lastRulesCheckAt: Long
        get() = prefs.getLong(KEY_LAST_RULES_CHECK_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_RULES_CHECK_AT, value).apply()
        }

    var lastRulesAttemptAt: Long
        get() = prefs.getLong(KEY_LAST_RULES_ATTEMPT_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_RULES_ATTEMPT_AT, value).apply()
        }

    private fun loadInitial(): InspectPrefs {
        val raw = prefs.getString(KEY_JSON, null) ?: return InspectPrefs()
        return runCatching { json.decodeFromString<InspectPrefs>(raw) }
            .getOrElse { InspectPrefs() }
    }

    private fun persist(value: InspectPrefs) {
        val encoded = runCatching { json.encodeToString(value) }.getOrNull() ?: return
        prefs.edit().putString(KEY_JSON, encoded).apply()
    }

    companion object {
        private const val PREFS_NAME = "candytick_inspect_prefs"
        private const val KEY_JSON = "inspect_prefs_v1"
        private const val KEY_LAST_RULES_CHECK_AT = "rules_last_check_at"
        private const val KEY_LAST_RULES_ATTEMPT_AT = "rules_last_attempt_at"
    }
}
