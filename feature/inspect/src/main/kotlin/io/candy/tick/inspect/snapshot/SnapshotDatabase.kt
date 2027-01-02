package io.candy.tick.inspect.snapshot

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.candy.tick.inspect.SnapshotAppRecord
import io.candy.tick.inspect.SnapshotMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SnapshotBackupEnvelope(
    val formatVersion: Int = 1,
    val exportedAt: Long,
    val snapshots: List<SnapshotBackupEntry>,
)

@Serializable
data class SnapshotBackupEntry(
    val timestamp: Long,
    val items: List<SnapshotAppRecord>,
)

/**
 * Lightweight per-package fingerprint stored alongside `payload_json` so unchanged packages
 * can be skipped without deserializing full component/native/DEX JSON payloads.
 */
data class SnapshotItemStamp(
    val packageName: String,
    val versionCode: Long,
    val lastUpdateTime: Long,
    val entriesScanned: Boolean,
)

/**
 * Independent SQLite database for CandyTick snapshots (`candytick_snapshots.db`).
 * Stored in app database directory (not `cacheDir`), so `CacheManager` never touches it.
 */
class SnapshotDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        io.candy.tick.util.runQuietly { db.enableWriteAheadLogging() }
        io.candy.tick.util.runQuietly { db.rawQuery("PRAGMA synchronous = NORMAL", null).use { it.moveToFirst() } }
        io.candy.tick.util.runQuietly { db.rawQuery("PRAGMA busy_timeout = 5000", null).use { it.moveToFirst() } }
        io.candy.tick.util.runQuietly { db.rawQuery("PRAGMA auto_vacuum = INCREMENTAL", null).use { it.moveToFirst() } }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS snapshots_meta (
                timestamp INTEGER PRIMARY KEY,
                app_count INTEGER NOT NULL,
                recent_packages TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS snapshot_items (
                timestamp INTEGER NOT NULL,
                package_name TEXT NOT NULL,
                version_code INTEGER NOT NULL DEFAULT -1,
                last_update_time INTEGER NOT NULL DEFAULT -1,
                entries_scanned INTEGER NOT NULL DEFAULT 0,
                payload_json TEXT NOT NULL,
                PRIMARY KEY (timestamp, package_name)
            )
            """.trimIndent(),
        )
        createCurrentCacheTable(db)
    }

    private fun tableColumns(db: SQLiteDatabase, table: String): Set<String> {
        val cols = HashSet<String>()
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val idx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (idx >= 0) cols += c.getString(idx)
            }
        }
        return cols
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            val metaCols = tableColumns(db, "snapshots_meta")
            if ("recent_packages" !in metaCols) {
                db.execSQL("ALTER TABLE snapshots_meta ADD COLUMN recent_packages TEXT NOT NULL DEFAULT ''")
            }
        }
        if (oldVersion < 3) {
            val itemCols = tableColumns(db, "snapshot_items")
            if ("version_code" !in itemCols) {
                db.execSQL("ALTER TABLE snapshot_items ADD COLUMN version_code INTEGER NOT NULL DEFAULT -1")
            }
            if ("last_update_time" !in itemCols) {
                db.execSQL("ALTER TABLE snapshot_items ADD COLUMN last_update_time INTEGER NOT NULL DEFAULT -1")
            }
            if ("entries_scanned" !in itemCols) {
                db.execSQL("ALTER TABLE snapshot_items ADD COLUMN entries_scanned INTEGER NOT NULL DEFAULT 0")
            }
            createCurrentCacheTable(db)
        }
        io.candy.tick.util.runQuietly { db.execSQL("DROP INDEX IF EXISTS idx_snapshot_items_ts") }
    }

    private fun createCurrentCacheTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS snapshot_current_cache (
                package_name TEXT PRIMARY KEY,
                version_code INTEGER NOT NULL,
                last_update_time INTEGER NOT NULL,
                entries_scanned INTEGER NOT NULL DEFAULT 1,
                payload_json TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }

    suspend fun listSnapshots(): List<SnapshotMeta> = withContext(Dispatchers.IO) {
        val rawRows = mutableListOf<Triple<Long, Int, String>>()
        readableDatabase.rawQuery(
            "SELECT timestamp, app_count, recent_packages FROM snapshots_meta ORDER BY timestamp DESC",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rawRows += Triple(
                    cursor.getLong(0),
                    cursor.getInt(1),
                    cursor.getString(2).orEmpty(),
                )
            }
        }
        rawRows.map { (ts, count, rawRecent) ->
            val recent = if (rawRecent.isNotBlank()) {
                rawRecent.split(',').filter { it.isNotBlank() }
            } else if (count > 0) {
                backfillRecentPackages(ts)
            } else {
                emptyList()
            }
            SnapshotMeta(
                timestamp = ts,
                appCount = count,
                recentPackages = recent,
            )
        }
    }

    private fun backfillRecentPackages(timestamp: Long): List<String> {
        val items = mutableListOf<SnapshotAppRecord>()
        readableDatabase.rawQuery(
            "SELECT payload_json FROM snapshot_items WHERE timestamp = ?",
            arrayOf(timestamp.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val raw = cursor.getString(0) ?: continue
                runCatching { json.decodeFromString<SnapshotAppRecord>(raw) }
                    .getOrNull()
                    ?.let { items += it }
            }
        }
        val picked = extractRecentPackages(items)
        if (picked.isNotEmpty()) {
            io.candy.tick.util.runQuietly {
                val values = ContentValues().apply {
                    put("recent_packages", picked.joinToString(","))
                }
                writableDatabase.update("snapshots_meta", values, "timestamp = ?", arrayOf(timestamp.toString()))
            }
        }
        return picked
    }

    private fun extractRecentPackages(items: List<SnapshotAppRecord>, limit: Int = 5): List<String> {
        val picked = items.asSequence()
            .filter { !it.isSystem }
            .sortedByDescending { it.lastUpdateTime }
            .take(limit)
            .map { it.packageName }
            .toMutableList()
        if (picked.size < limit) {
            items.asSequence()
                .filter { it.isSystem && it.packageName !in picked }
                .sortedByDescending { it.lastUpdateTime }
                .take(limit - picked.size)
                .forEach { picked += it.packageName }
        }
        return picked
    }

    suspend fun loadSnapshotStamps(timestamp: Long): Map<String, SnapshotItemStamp> = withContext(Dispatchers.IO) {
        val result = linkedMapOf<String, SnapshotItemStamp>()
        var needsBackfill = false
        readableDatabase.rawQuery(
            "SELECT package_name, version_code, last_update_time, entries_scanned FROM snapshot_items WHERE timestamp = ?",
            arrayOf(timestamp.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val pkg = cursor.getString(0) ?: continue
                val versionCode = cursor.getLong(1)
                if (versionCode == STAMP_UNBACKFILLED) {
                    needsBackfill = true
                    break
                }
                if (versionCode == STAMP_CORRUPT) continue
                val lastUpdateTime = cursor.getLong(2)
                val entriesScanned = cursor.getInt(3) != 0
                result[pkg] = SnapshotItemStamp(
                    packageName = pkg,
                    versionCode = versionCode,
                    lastUpdateTime = lastUpdateTime,
                    entriesScanned = entriesScanned,
                )
            }
        }
        if (needsBackfill) backfillItemStamps(timestamp) else result
    }

    private fun backfillItemStamps(timestamp: Long): Map<String, SnapshotItemStamp> {
        val rawRows = mutableListOf<Pair<String, String>>()
        readableDatabase.rawQuery(
            "SELECT package_name, payload_json FROM snapshot_items WHERE timestamp = ?",
            arrayOf(timestamp.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val pkg = cursor.getString(0) ?: continue
                val raw = cursor.getString(1) ?: continue
                rawRows += pkg to raw
            }
        }
        val result = linkedMapOf<String, SnapshotItemStamp>()
        val updates = ArrayList<Triple<String, SnapshotItemStamp?, Boolean>>(rawRows.size)
        for ((pkg, raw) in rawRows) {
            val decoded = runCatching { json.decodeFromString<SnapshotAppRecord>(raw) }.getOrNull()
            if (decoded != null) {
                val stamp = SnapshotItemStamp(
                    packageName = decoded.packageName,
                    versionCode = decoded.versionCode,
                    lastUpdateTime = decoded.lastUpdateTime,
                    entriesScanned = decoded.packageEntries.isNotEmpty(),
                )
                result[decoded.packageName] = stamp
                updates += Triple(pkg, stamp, true)
            } else {
                updates += Triple(pkg, null, false)
            }
        }
        io.candy.tick.util.runQuietly {
            val db = writableDatabase
            db.beginTransactionNonExclusive()
            try {
                db.compileStatement(
                    "UPDATE snapshot_items SET version_code = ?, last_update_time = ?, entries_scanned = ? WHERE timestamp = ? AND package_name = ?",
                ).use { stmt ->
                    for ((pkg, stamp, valid) in updates) {
                        stmt.clearBindings()
                        if (valid && stamp != null) {
                            stmt.bindLong(1, stamp.versionCode)
                            stmt.bindLong(2, stamp.lastUpdateTime)
                            stmt.bindLong(3, if (stamp.entriesScanned) 1L else 0L)
                        } else {
                            stmt.bindLong(1, STAMP_CORRUPT)
                            stmt.bindLong(2, STAMP_UNBACKFILLED)
                            stmt.bindLong(3, 0L)
                        }
                        stmt.bindLong(4, timestamp)
                        stmt.bindString(5, pkg)
                        stmt.executeUpdateDelete()
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        return result
    }

    suspend fun loadSnapshotItems(timestamp: Long): List<SnapshotAppRecord> = withContext(Dispatchers.IO) {
        val result = mutableListOf<SnapshotAppRecord>()
        readableDatabase.rawQuery(
            "SELECT payload_json FROM snapshot_items WHERE timestamp = ?",
            arrayOf(timestamp.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val raw = cursor.getString(0) ?: continue
                runCatching { json.decodeFromString<SnapshotAppRecord>(raw) }
                    .getOrNull()
                    ?.let { result += it }
            }
        }
        result
    }

    suspend fun loadSnapshotItemsByPackages(
        timestamp: Long,
        packageNames: Collection<String>,
    ): Map<String, SnapshotAppRecord> = withContext(Dispatchers.IO) {
        val distinct = packageNames.distinct()
        if (distinct.isEmpty()) return@withContext emptyMap()
        val result = linkedMapOf<String, SnapshotAppRecord>()
        val tsArg = timestamp.toString()
        val db = readableDatabase
        for (chunk in distinct.chunked(SQLITE_IN_CHUNK_SIZE)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val args = Array(chunk.size + 1) { idx -> if (idx == 0) tsArg else chunk[idx - 1] }
            db.rawQuery(
                "SELECT payload_json FROM snapshot_items WHERE timestamp = ? AND package_name IN ($placeholders)",
                args,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val raw = cursor.getString(0) ?: continue
                    runCatching { json.decodeFromString<SnapshotAppRecord>(raw) }
                        .getOrNull()
                        ?.let { result[it.packageName] = it }
                }
            }
        }
        result
    }

    suspend fun loadCurrentCacheRecords(
        packageNames: Collection<String>,
    ): Map<String, SnapshotAppRecord> = withContext(Dispatchers.IO) {
        val distinct = packageNames.distinct()
        if (distinct.isEmpty()) return@withContext emptyMap()
        val result = linkedMapOf<String, SnapshotAppRecord>()
        val db = readableDatabase
        for (chunk in distinct.chunked(SQLITE_IN_CHUNK_SIZE)) {
            val placeholders = chunk.joinToString(",") { "?" }
            db.rawQuery(
                "SELECT payload_json FROM snapshot_current_cache WHERE package_name IN ($placeholders)",
                chunk.toTypedArray(),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val raw = cursor.getString(0) ?: continue
                    runCatching { json.decodeFromString<SnapshotAppRecord>(raw) }
                        .getOrNull()
                        ?.let { result[it.packageName] = it }
                }
            }
        }
        result
    }

    suspend fun loadAllCurrentCacheRecords(): Map<String, SnapshotAppRecord> = withContext(Dispatchers.IO) {
        val result = linkedMapOf<String, SnapshotAppRecord>()
        readableDatabase.rawQuery(
            "SELECT payload_json FROM snapshot_current_cache",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val raw = cursor.getString(0) ?: continue
                runCatching { json.decodeFromString<SnapshotAppRecord>(raw) }
                    .getOrNull()
                    ?.let { result[it.packageName] = it }
            }
        }
        result
    }

    suspend fun syncCurrentCache(
        upsert: Collection<SnapshotAppRecord> = emptyList(),
        removePackages: Collection<String> = emptyList(),
        pruneNotInPackages: Set<String>? = null,
    ) = withContext(Dispatchers.IO) {
        if (upsert.isEmpty() && removePackages.isEmpty() && pruneNotInPackages == null) return@withContext
        // Encode JSON outside the SQLite write lock to minimize transaction hold time
        val encodedUpsert = if (upsert.isEmpty()) emptyList() else upsert.map { it to json.encodeToString(it) }
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            if (encodedUpsert.isNotEmpty()) {
                db.compileStatement(
                    "INSERT OR REPLACE INTO snapshot_current_cache (package_name, version_code, last_update_time, entries_scanned, payload_json) VALUES (?, ?, ?, ?, ?)",
                ).use { stmt ->
                    for ((item, encoded) in encodedUpsert) {
                        stmt.clearBindings()
                        stmt.bindString(1, item.packageName)
                        stmt.bindLong(2, item.versionCode)
                        stmt.bindLong(3, item.lastUpdateTime)
                        stmt.bindLong(4, 1L)
                        stmt.bindString(5, encoded)
                        stmt.executeInsert()
                    }
                }
            }
            val toDelete = linkedSetOf<String>()
            toDelete.addAll(removePackages)
            if (pruneNotInPackages != null) {
                db.rawQuery("SELECT package_name FROM snapshot_current_cache", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val pkg = cursor.getString(0) ?: continue
                        if (pkg !in pruneNotInPackages) toDelete += pkg
                    }
                }
            }
            if (toDelete.isNotEmpty()) {
                for (chunk in toDelete.chunked(SQLITE_IN_CHUNK_SIZE)) {
                    val placeholders = chunk.joinToString(",") { "?" }
                    db.delete("snapshot_current_cache", "package_name IN ($placeholders)", chunk.toTypedArray())
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun clearCurrentCache() = withContext(Dispatchers.IO) {
        io.candy.tick.util.runQuietly {
            writableDatabase.delete("snapshot_current_cache", null, null)
        }
    }

    suspend fun saveSnapshot(
        timestamp: Long,
        items: List<SnapshotAppRecord>,
        keepPrevious: Boolean,
        autoRemoveThreshold: Int = -1,
    ) = withContext(Dispatchers.IO) {
        val recentPackages = extractRecentPackages(items).joinToString(",")
        val encodedItems = items.map { it to json.encodeToString(it) }
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            if (!keepPrevious) {
                db.delete("snapshot_items", null, null)
                db.delete("snapshots_meta", null, null)
            }
            val metaValues = ContentValues().apply {
                put("timestamp", timestamp)
                put("app_count", items.size)
                put("recent_packages", recentPackages)
            }
            db.insertWithOnConflict("snapshots_meta", null, metaValues, SQLiteDatabase.CONFLICT_REPLACE)
            insertSnapshotItemsLocked(db, timestamp, encodedItems, forceScanned = true)
            db.delete("snapshot_current_cache", null, null)

            if (keepPrevious && autoRemoveThreshold > 0) {
                pruneBeyondLimitLocked(db, autoRemoveThreshold)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun deleteSnapshot(timestamp: Long) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            db.delete("snapshot_items", "timestamp = ?", arrayOf(timestamp.toString()))
            db.delete("snapshots_meta", "timestamp = ?", arrayOf(timestamp.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        io.candy.tick.util.runQuietly {
            db.rawQuery("PRAGMA incremental_vacuum(256)", null).use { it.moveToFirst() }
        }
    }

    /**
     * Streams already-serialized `payload_json` rows into the backup envelope without
     * deserializing/re-serializing Kotlin objects (~10x faster, ~3x lower peak RAM).
     * Reads raw rows inside a short snapshot transaction (read-only on API 35+, non-exclusive on API < 35)
     * and validates JSON outside the transaction so concurrent writers are not blocked.
     */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val db = readableDatabase
        val rawSnapshots = ArrayList<Pair<Long, List<String>>>()
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            db.beginTransactionReadOnly()
        } else {
            db.beginTransactionNonExclusive()
        }
        try {
            val timestamps = mutableListOf<Long>()
            db.rawQuery("SELECT timestamp FROM snapshots_meta ORDER BY timestamp DESC", null).use { c ->
                while (c.moveToNext()) timestamps += c.getLong(0)
            }
            for (ts in timestamps) {
                val rows = ArrayList<String>()
                db.rawQuery(
                    "SELECT payload_json FROM snapshot_items WHERE timestamp = ? AND version_code != ?",
                    arrayOf(ts.toString(), STAMP_CORRUPT.toString()),
                ).use { c ->
                    while (c.moveToNext()) {
                        val raw = c.getString(0)?.trim()
                        if (!raw.isNullOrEmpty() && raw.startsWith("{") && raw.endsWith("}")) {
                            rows += raw
                        }
                    }
                }
                rawSnapshots += ts to rows
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val out = StringBuilder(64 * 1024)
        out.append("{\"formatVersion\":1,\"exportedAt\":")
            .append(System.currentTimeMillis())
            .append(",\"snapshots\":[")
        rawSnapshots.forEachIndexed { snapIdx, (ts, rows) ->
            if (snapIdx > 0) out.append(',')
            out.append("{\"timestamp\":").append(ts).append(",\"items\":[")
            var itemIdx = 0
            for (raw in rows) {
                val validObj = runCatching {
                    json.parseToJsonElement(raw) is kotlinx.serialization.json.JsonObject
                }.getOrDefault(false)
                if (!validObj) continue
                if (itemIdx > 0) out.append(',')
                out.append(raw)
                itemIdx++
            }
            out.append("]}")
        }
        out.append("]}")
        out.toString()
    }

    suspend fun importBackupJson(rawJson: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val envelope = json.decodeFromString<SnapshotBackupEnvelope>(rawJson)
            require(envelope.formatVersion == 1) { "Unsupported backup formatVersion=${envelope.formatVersion}" }
            require(envelope.snapshots.isNotEmpty()) { "Backup contains no snapshots" }
            val prepared = envelope.snapshots.map { entry ->
                Triple(
                    entry.timestamp,
                    extractRecentPackages(entry.items).joinToString(","),
                    entry.items.map { it to json.encodeToString(it) },
                )
            }
            val db = writableDatabase
            db.beginTransactionNonExclusive()
            try {
                for ((ts, recentPackages, encodedItems) in prepared) {
                    db.delete("snapshot_items", "timestamp = ?", arrayOf(ts.toString()))
                    val metaValues = ContentValues().apply {
                        put("timestamp", ts)
                        put("app_count", encodedItems.size)
                        put("recent_packages", recentPackages)
                    }
                    db.insertWithOnConflict("snapshots_meta", null, metaValues, SQLiteDatabase.CONFLICT_REPLACE)
                    insertSnapshotItemsLocked(db, ts, encodedItems, forceScanned = true)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            envelope.snapshots.size
        }
    }

    private fun insertSnapshotItemsLocked(
        db: SQLiteDatabase,
        timestamp: Long,
        encodedItems: List<Pair<SnapshotAppRecord, String>>,
        forceScanned: Boolean,
    ) {
        db.compileStatement(
            "INSERT OR REPLACE INTO snapshot_items (timestamp, package_name, version_code, last_update_time, entries_scanned, payload_json) VALUES (?, ?, ?, ?, ?, ?)",
        ).use { stmt ->
            for ((item, encoded) in encodedItems) {
                stmt.clearBindings()
                stmt.bindLong(1, timestamp)
                stmt.bindString(2, item.packageName)
                stmt.bindLong(3, item.versionCode)
                stmt.bindLong(4, item.lastUpdateTime)
                stmt.bindLong(5, if (forceScanned || item.packageEntries.isNotEmpty()) 1L else 0L)
                stmt.bindString(6, encoded)
                stmt.executeInsert()
            }
        }
    }

    private fun pruneBeyondLimitLocked(db: SQLiteDatabase, maxKeep: Int) {
        val timestamps = mutableListOf<Long>()
        db.rawQuery("SELECT timestamp FROM snapshots_meta ORDER BY timestamp DESC", null).use { c ->
            while (c.moveToNext()) timestamps += c.getLong(0)
        }
        if (timestamps.size <= maxKeep) return
        val toDelete = timestamps.drop(maxKeep)
        for (ts in toDelete) {
            db.delete("snapshot_items", "timestamp = ?", arrayOf(ts.toString()))
            db.delete("snapshots_meta", "timestamp = ?", arrayOf(ts.toString()))
        }
    }

    companion object {
        private const val DB_NAME = "candytick_snapshots.db"
        private const val DB_VERSION = 3
        private const val SQLITE_IN_CHUNK_SIZE = 500
        private const val STAMP_UNBACKFILLED = -1L
        private const val STAMP_CORRUPT = -2L
    }
}
