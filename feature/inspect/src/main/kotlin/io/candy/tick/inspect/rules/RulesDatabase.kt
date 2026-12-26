package io.candy.tick.inspect.rules

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import io.candy.tick.inspect.RuleEntity
import io.candy.tick.inspect.RulesStatus
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class LocalRulesMetadata(
    val schemaVersion: Int = 5,
    val dataVersion: Int = 0,
    val sourceRevision: String = "",
    val ruleCount: Int = 0,
)

/**
 * Pure native Android SQLiteDatabase reader for LibChecker-Rules v5 (`rules_table`).
 * Zero Room / KSP dependency, stored under `filesDir/inspect_rules` so `CacheManager` never clears it.
 */
class RulesDatabase(context: Context) {
    private val appContext = context.applicationContext
    private val rulesDir: File = File(appContext.filesDir, "inspect_rules")
    private val json = Json { ignoreUnknownKeys = true }

    private val rwLock = java.util.concurrent.locks.ReentrantReadWriteLock()
    @Volatile
    private var loaded: Boolean = false
    private var db: SQLiteDatabase? = null
    private var regexCacheByType: Map<Int, List<Pair<Regex, RuleEntity>>> = emptyMap()
    private var hasLabelEnColumn: Boolean = false
    private var hasPriorityColumn: Boolean = false
    private var metadata: LocalRulesMetadata = LocalRulesMetadata()
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    val activeDbFile: File get() = File(rulesDir, "rules.db")
    val activeMetadataFile: File get() = File(rulesDir, "metadata.json")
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
            if (sidecar.exists()) io.candy.tick.util.runQuietly { sidecar.delete() }
        }
    }

    private fun reloadLocked() {
        try {
            closeLocked()
            val backupDb = File(rulesDir, "rules.db.bak")
            val backupMeta = File(rulesDir, "metadata.json.bak")
            if (!activeDbFile.isFile && backupDb.isFile) {
                backupDb.renameTo(activeDbFile)
            }
            if (!activeMetadataFile.isFile && backupMeta.isFile) {
                backupMeta.renameTo(activeMetadataFile)
            }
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
                val columns = inspectColumnsLocked(opened)
                require(REQUIRED_COLUMNS.all { it in columns }) { "rules_table missing required columns" }
                hasLabelEnColumn = "labelEn" in columns
                hasPriorityColumn = "priority" in columns
                metadata = if (parsedMeta.ruleCount <= 0) {
                    parsedMeta.copy(ruleCount = queryTotalCountLocked(opened))
                } else {
                    parsedMeta
                }
                regexCacheByType = loadRegexRulesLocked(opened)
            }.isSuccess
            if (initOk) {
                db = opened
            } else {
                io.candy.tick.util.runQuietly { opened.close() }
                metadata = LocalRulesMetadata()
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
            val database = db ?: return null
            queryExactLocked(database, name, type)?.let { return it }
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
        io.candy.tick.util.runQuietly { db?.close() }
        db = null
        regexCacheByType = emptyMap()
    }

    private fun readMetadataLocked(): LocalRulesMetadata {
        if (!activeMetadataFile.isFile) return LocalRulesMetadata()
        return runCatching {
            json.decodeFromString<LocalRulesMetadata>(activeMetadataFile.readText())
        }.getOrElse { LocalRulesMetadata() }
    }

    private fun inspectColumnsLocked(database: SQLiteDatabase): Set<String> {
        val result = mutableSetOf<String>()
        database.rawQuery("PRAGMA table_info(rules_table)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0) result += cursor.getString(nameIdx)
            }
        }
        return result
    }

    private fun queryTotalCountLocked(database: SQLiteDatabase): Int = runCatching {
        database.rawQuery("SELECT COUNT(*) FROM rules_table", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }.getOrDefault(0)

    private fun queryExactLocked(database: SQLiteDatabase, name: String, type: Int): RuleEntity? {
        val labelEnExpr = if (hasLabelEnColumn) "labelEn" else "NULL"
        val priorityExpr = if (hasPriorityColumn) "priority" else "0"
        val orderClause = if (hasPriorityColumn) "ORDER BY priority DESC" else ""
        val sql = "SELECT _id, name, label, $labelEnExpr, type, iconIndex, isRegexRule, regexName, $priorityExpr " +
            "FROM rules_table WHERE name = ? AND type = ? AND isRegexRule = 0 $orderClause LIMIT 1"
        return runCatching {
            database.rawQuery(sql, arrayOf(name, type.toString())).use { cursor ->
                if (!cursor.moveToFirst()) return null
                cursorToRule(cursor)
            }
        }.getOrNull()
    }

    private fun loadRegexRulesLocked(database: SQLiteDatabase): Map<Int, List<Pair<Regex, RuleEntity>>> {
        val labelEnExpr = if (hasLabelEnColumn) "labelEn" else "NULL"
        val priorityExpr = if (hasPriorityColumn) "priority" else "0"
        val orderClause = if (hasPriorityColumn) "ORDER BY priority DESC, _id ASC" else "ORDER BY _id ASC"
        val sql = "SELECT _id, name, label, $labelEnExpr, type, iconIndex, isRegexRule, regexName, $priorityExpr " +
            "FROM rules_table WHERE isRegexRule = 1 $orderClause"
        val grouped = mutableMapOf<Int, MutableList<Pair<Regex, RuleEntity>>>()
        runCatching {
            database.rawQuery(sql, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val entity = cursorToRule(cursor)
                    val compiled = runCatching { Regex(entity.name) }.getOrNull() ?: continue
                    grouped.getOrPut(entity.type) { mutableListOf() }.add(compiled to entity)
                }
            }
        }.onFailure { /* ignore corrupt regex rows */ }
        return grouped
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
                val columns = mutableSetOf<String>()
                db.rawQuery("PRAGMA table_info(rules_table)", null).use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) {
                        if (nameIdx >= 0) columns += c.getString(nameIdx)
                    }
                }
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
