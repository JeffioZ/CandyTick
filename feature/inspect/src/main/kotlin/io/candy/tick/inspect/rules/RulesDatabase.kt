package io.candy.tick.inspect.rules

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import io.candy.tick.data.AppJson
import io.candy.tick.inspect.RuleEntity
import io.candy.tick.inspect.RulesStatus
import io.candy.tick.util.runQuietly
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
data class LocalRulesMetadata(
    val schemaVersion: Int = 5,
    val dataVersion: Int = 0,
    val sourceRevision: String = "",
    val ruleCount: Int = 0,
)

/**
 * Pure native Android SQLiteDatabase reader for LibChecker-Rules v5 (`rules_table`).
 * Preloads exact-match rules into an O(1) in-memory `HashMap` per type alongside compiled regexes
 * during `reloadLocked()` (~1-2 MB heap), eliminating 1,500–2,500+ per-lookup SQLite `rawQuery` calls.
 */
class RulesDatabase(context: Context) {
    private val appContext = context.applicationContext
    private val rulesDir: File = File(appContext.filesDir, "inspect_rules")

    private val rwLock = java.util.concurrent.locks.ReentrantReadWriteLock()
    @Volatile
    private var loaded: Boolean = false
    private var db: SQLiteDatabase? = null
    private var exactCacheByType: Map<Int, Map<String, RuleEntity>> = emptyMap()
    private var regexCacheByType: Map<Int, List<Pair<Regex, RuleEntity>>> = emptyMap()
    private var metadata: LocalRulesMetadata = LocalRulesMetadata()
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    val activeDbFile: File = File(rulesDir, "rules.db")
    val activeMetadataFile: File = File(rulesDir, "metadata.json")
    val storageDir: File get() = rulesDir
    val hasLocalDb: Boolean
        get() {
            rwLock.readLock().lock()
            return try {
                activeDbFile.isFile
            } finally {
                rwLock.readLock().unlock()
            }
        }

    fun ensureLoaded() {
        if (loaded) return
        rwLock.writeLock().lock()
        try {
            if (loaded) return
            reloadLocked()
        } finally {
            rwLock.writeLock().unlock()
        }
    }

    fun status(latestRemoteVersion: Int? = null): RulesStatus {
        ensureLoaded()
        rwLock.readLock().lock()
        try {
            val meta = metadata
            val hasDb = activeDbFile.isFile
            return RulesStatus(
                dataVersion = meta.dataVersion,
                ruleCount = meta.ruleCount,
                sourceRevision = meta.sourceRevision,
                hasLocalDb = hasDb,
                latestRemoteVersion = latestRemoteVersion,
                hasUpdate = latestRemoteVersion != null && latestRemoteVersion > meta.dataVersion,
            )
        } finally {
            rwLock.readLock().unlock()
        }
    }

    fun reload() {
        rwLock.writeLock().lock()
        try {
            reloadLocked()
            _revision.value += 1
        } finally {
            rwLock.writeLock().unlock()
        }
    }

    /**
     * Atomically closes the active SQLite handle, runs [swap] while holding the write lock,
     * cleans stale journal sidecars, and guarantees [reloadLocked] runs in `finally`.
     */
    fun replaceFiles(swap: () -> Unit) {
        rwLock.writeLock().lock()
        try {
            closeLocked()
            try {
                swap()
                deleteSqliteSidecarsLocked()
            } finally {
                reloadLocked()
                _revision.value += 1
            }
        } finally {
            rwLock.writeLock().unlock()
        }
    }

    private fun deleteSqliteSidecarsLocked() {
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            val sidecar = File(rulesDir, "rules.db$suffix")
            if (sidecar.exists()) runQuietly { sidecar.delete() }
        }
    }

    private fun reloadLocked() {
        try {
            closeLocked()
            AtomicFilePairPublisher.recoverBackups(activeDbFile, activeMetadataFile)
            if (!activeDbFile.isFile) {
                metadata = LocalRulesMetadata()
                return
            }
            val parsedMeta = readMetadataLocked()
            val opened = runCatching {
                SQLiteDatabase.openDatabase(
                    activeDbFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                )
            }.getOrNull()
            if (opened == null) {
                metadata = LocalRulesMetadata()
                return
            }

            val initOk = runCatching {
                val columns = inspectColumns(opened)
                require(REQUIRED_COLUMNS.all { it in columns }) { "rules_table missing required columns" }
                val hasLabelEn = "labelEn" in columns
                val hasPriority = "priority" in columns
                val (exactMap, regexMap, loadedRows) = loadAllRulesLocked(opened, hasLabelEn, hasPriority)
                exactCacheByType = exactMap
                regexCacheByType = regexMap
                metadata = if (parsedMeta.ruleCount <= 0) {
                    parsedMeta.copy(ruleCount = loadedRows)
                } else {
                    parsedMeta
                }
            }.isSuccess
            if (initOk) {
                // All exact + regex rules are now in memory; close SQLite handle immediately to free page cache & FDs
                runQuietly { opened.close() }
                db = null
            } else {
                runQuietly { opened.close() }
                metadata = LocalRulesMetadata()
                exactCacheByType = emptyMap()
                regexCacheByType = emptyMap()
            }
        } finally {
            loaded = true
        }
    }

    fun match(name: String, type: Int): RuleEntity? {
        if (name.isBlank()) return null
        ensureLoaded()
        rwLock.readLock().lock()
        try {
            exactCacheByType[type]?.get(name)?.let { return it }
            val regexList = regexCacheByType[type] ?: return null
            for ((regex, entity) in regexList) {
                if (regex.containsMatchIn(name)) {
                    return entity
                }
            }
            return null
        } finally {
            rwLock.readLock().unlock()
        }
    }

    fun close() {
        rwLock.writeLock().lock()
        try {
            closeLocked()
        } finally {
            rwLock.writeLock().unlock()
        }
    }

    private fun closeLocked() {
        runQuietly { db?.close() }
        db = null
        exactCacheByType = emptyMap()
        regexCacheByType = emptyMap()
        loaded = false
    }

    private fun readMetadataLocked(): LocalRulesMetadata {
        if (!activeMetadataFile.isFile) return LocalRulesMetadata()
        return runCatching {
            AppJson.IgnoreUnknown.decodeFromString<LocalRulesMetadata>(activeMetadataFile.readText())
        }.getOrElse { LocalRulesMetadata() }
    }

    private fun loadAllRulesLocked(
        database: SQLiteDatabase,
        hasLabelEn: Boolean,
        hasPriority: Boolean,
    ): Triple<Map<Int, Map<String, RuleEntity>>, Map<Int, List<Pair<Regex, RuleEntity>>>, Int> {
        val labelEnExpr = if (hasLabelEn) "labelEn" else "NULL"
        val priorityExpr = if (hasPriority) "priority" else "0"
        val orderClause = if (hasPriority) "ORDER BY priority DESC, _id ASC" else "ORDER BY _id ASC"
        val sql = "SELECT _id, name, label, $labelEnExpr, type, iconIndex, isRegexRule, regexName, $priorityExpr " +
            "FROM rules_table $orderClause"
        val exactGrouped = HashMap<Int, HashMap<String, RuleEntity>>()
        val regexGrouped = HashMap<Int, MutableList<Pair<Regex, RuleEntity>>>()
        var totalCount = 0
        database.rawQuery(sql, null).use { cursor ->
            while (cursor.moveToNext()) {
                totalCount++
                val entity = cursorToRule(cursor)
                if (entity.isRegexRule) {
                    val compiled = runCatching { Regex(entity.name) }.getOrNull() ?: continue
                    regexGrouped.getOrPut(entity.type) { ArrayList() }.add(compiled to entity)
                } else {
                    exactGrouped.getOrPut(entity.type) { HashMap() }.putIfAbsent(entity.name, entity)
                }
            }
        }
        return Triple(exactGrouped, regexGrouped, totalCount)
    }

    private fun cursorToRule(cursor: android.database.Cursor): RuleEntity = RuleEntity(
        id = cursor.getInt(0),
        name = cursor.getString(1).orEmpty(),
        label = cursor.getString(2).orEmpty(),
        labelEn = if (cursor.isNull(3)) null else cursor.getString(3),
        type = cursor.getInt(4),
        iconIndex = cursor.getInt(5),
        isRegexRule = cursor.getInt(6) != 0,
        regexName = if (cursor.isNull(7)) null else cursor.getString(7),
        priority = cursor.getInt(8),
    )

    companion object {
        private val REQUIRED_COLUMNS = setOf("_id", "name", "label", "type", "iconIndex", "isRegexRule", "regexName")

        internal fun inspectColumns(database: SQLiteDatabase): Set<String> {
            val result = mutableSetOf<String>()
            database.rawQuery("PRAGMA table_info(rules_table)", null).use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) result += cursor.getString(nameIdx)
                }
            }
            return result
        }

        fun validateSqliteFile(file: File): Int {
            require(file.isFile && file.length() > 0L) { "rules.db is missing or empty" }
            val opened = SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            )
            return opened.use { db ->
                db.rawQuery("PRAGMA quick_check", null).use { c ->
                    require(c.moveToFirst() && c.getString(0).equals("ok", ignoreCase = true)) {
                        "rules.db integrity check failed"
                    }
                }
                val columns = inspectColumns(db)
                require(REQUIRED_COLUMNS.all { it in columns }) {
                    "rules_table missing required columns"
                }
                db.rawQuery("SELECT COUNT(*) FROM rules_table", null).use { c ->
                    require(c.moveToFirst()) { "rules_table unreadable" }
                    val count = c.getInt(0)
                    require(count > 0) { "rules_table is empty" }
                    count
                }
            }
        }
    }
}
