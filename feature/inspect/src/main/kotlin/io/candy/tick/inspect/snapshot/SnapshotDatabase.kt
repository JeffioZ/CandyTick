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
                payload_json TEXT NOT NULL,
                PRIMARY KEY (timestamp, package_name)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_snapshot_items_ts ON snapshot_items(timestamp)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            io.candy.tick.util.runQuietly {
                db.execSQL("ALTER TABLE snapshots_meta ADD COLUMN recent_packages TEXT NOT NULL DEFAULT ''")
            }
        }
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

    suspend fun saveSnapshot(
        timestamp: Long,
        items: List<SnapshotAppRecord>,
        keepPrevious: Boolean,
        autoRemoveThreshold: Int = -1,
    ) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (!keepPrevious) {
                db.delete("snapshot_items", null, null)
                db.delete("snapshots_meta", null, null)
            }
            val recentPackages = extractRecentPackages(items).joinToString(",")
            val metaValues = ContentValues().apply {
                put("timestamp", timestamp)
                put("app_count", items.size)
                put("recent_packages", recentPackages)
            }
            db.insertWithOnConflict("snapshots_meta", null, metaValues, SQLiteDatabase.CONFLICT_REPLACE)

            db.compileStatement(
                "INSERT OR REPLACE INTO snapshot_items (timestamp, package_name, payload_json) VALUES (?, ?, ?)",
            ).use { stmt ->
                for (item in items) {
                    stmt.clearBindings()
                    stmt.bindLong(1, timestamp)
                    stmt.bindString(2, item.packageName)
                    stmt.bindString(3, json.encodeToString(item))
                    stmt.executeInsert()
                }
            }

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
        db.beginTransaction()
        try {
            db.delete("snapshot_items", "timestamp = ?", arrayOf(timestamp.toString()))
            db.delete("snapshots_meta", "timestamp = ?", arrayOf(timestamp.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val metas = listSnapshots()
        val entries = metas.map { meta ->
            SnapshotBackupEntry(
                timestamp = meta.timestamp,
                items = loadSnapshotItems(meta.timestamp),
            )
        }
        json.encodeToString(
            SnapshotBackupEnvelope(
                exportedAt = System.currentTimeMillis(),
                snapshots = entries,
            ),
        )
    }

    suspend fun importBackupJson(rawJson: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val envelope = json.decodeFromString<SnapshotBackupEnvelope>(rawJson)
            require(envelope.snapshots.isNotEmpty()) { "Backup contains no snapshots" }
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (entry in envelope.snapshots) {
                    db.delete("snapshot_items", "timestamp = ?", arrayOf(entry.timestamp.toString()))
                    val recentPackages = extractRecentPackages(entry.items).joinToString(",")
                    val metaValues = ContentValues().apply {
                        put("timestamp", entry.timestamp)
                        put("app_count", entry.items.size)
                        put("recent_packages", recentPackages)
                    }
                    db.insertWithOnConflict("snapshots_meta", null, metaValues, SQLiteDatabase.CONFLICT_REPLACE)
                    db.compileStatement(
                        "INSERT OR REPLACE INTO snapshot_items (timestamp, package_name, payload_json) VALUES (?, ?, ?)",
                    ).use { stmt ->
                        for (item in entry.items) {
                            stmt.clearBindings()
                            stmt.bindLong(1, entry.timestamp)
                            stmt.bindString(2, item.packageName)
                            stmt.bindString(3, json.encodeToString(item))
                            stmt.executeInsert()
                        }
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            envelope.snapshots.size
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
        private const val DB_VERSION = 2
    }
}
