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

    private val lock = Any()
    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<InspectPrefs> = _state.asStateFlow()

    val current: InspectPrefs get() = _state.value

    fun update(transform: (InspectPrefs) -> InspectPrefs) {
        synchronized(lock) {
            val next = transform(_state.value)
            if (next == _state.value) return
            _state.value = next
            persist(next)
        }
    }

    fun resetToDefaults(): InspectPrefs = synchronized(lock) {
        val previous = _state.value
        val defaults = InspectPrefs()
        _state.value = defaults
        persist(defaults)
        previous
    }

    fun restore(snapshot: InspectPrefs) {
        synchronized(lock) {
            _state.value = snapshot
            persist(snapshot)
        }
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

    fun cachedAppsTabCount(filterKey: Int): Int? {
        if (!prefs.contains(KEY_CACHED_APPS_COUNT)) return null
        if (prefs.getInt(KEY_CACHED_APPS_FILTER_KEY, -1) != filterKey) return null
        return prefs.getInt(KEY_CACHED_APPS_COUNT, -1).takeIf { it >= 0 }
    }

    fun saveAppsTabCount(filterKey: Int, count: Int) {
        val normalized = count.coerceAtLeast(0)
        if (prefs.contains(KEY_CACHED_APPS_COUNT) &&
            prefs.getInt(KEY_CACHED_APPS_FILTER_KEY, -1) == filterKey &&
            prefs.getInt(KEY_CACHED_APPS_COUNT, -1) == normalized
        ) {
            return
        }
        prefs.edit()
            .putInt(KEY_CACHED_APPS_FILTER_KEY, filterKey)
            .putInt(KEY_CACHED_APPS_COUNT, normalized)
            .apply()
    }

    fun cachedSnapshotDiffCount(hideNoCompChange: Boolean): Int? {
        if (!prefs.contains(KEY_CACHED_SNAPSHOT_DIFF_COUNT)) return null
        if (prefs.getBoolean(KEY_CACHED_SNAPSHOT_HIDE_NO_COMP, !hideNoCompChange) != hideNoCompChange) return null
        return prefs.getInt(KEY_CACHED_SNAPSHOT_DIFF_COUNT, -1).takeIf { it >= 0 }
    }

    fun saveSnapshotDiffCount(hideNoCompChange: Boolean, count: Int) {
        val normalized = count.coerceAtLeast(0)
        if (prefs.contains(KEY_CACHED_SNAPSHOT_DIFF_COUNT) &&
            prefs.getBoolean(KEY_CACHED_SNAPSHOT_HIDE_NO_COMP, !hideNoCompChange) == hideNoCompChange &&
            prefs.getInt(KEY_CACHED_SNAPSHOT_DIFF_COUNT, -1) == normalized
        ) {
            return
        }
        prefs.edit()
            .putBoolean(KEY_CACHED_SNAPSHOT_HIDE_NO_COMP, hideNoCompChange)
            .putInt(KEY_CACHED_SNAPSHOT_DIFF_COUNT, normalized)
            .apply()
    }

    fun clearTabCountCache() {
        prefs.edit()
            .remove(KEY_CACHED_APPS_FILTER_KEY)
            .remove(KEY_CACHED_APPS_COUNT)
            .remove(KEY_CACHED_SNAPSHOT_HIDE_NO_COMP)
            .remove(KEY_CACHED_SNAPSHOT_DIFF_COUNT)
            .apply()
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
        private const val KEY_CACHED_APPS_FILTER_KEY = "tab_cache_apps_filter_key"
        private const val KEY_CACHED_APPS_COUNT = "tab_cache_apps_count"
        private const val KEY_CACHED_SNAPSHOT_HIDE_NO_COMP = "tab_cache_snap_hide_no_comp"
        private const val KEY_CACHED_SNAPSHOT_DIFF_COUNT = "tab_cache_snap_diff_count"
    }
}

fun InspectPrefs.appFilterBitmask(): Int =
    (if (showSystemApps) 1 else 0) or
        (if (showSystemFrameworkApps) 2 else 0) or
        (if (showOverlays) 4 else 0) or
        (if (show64BitApps) 8 else 0) or
        (if (show32BitApps) 16 else 0)
