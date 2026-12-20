package io.candy.tick.core.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * 表级精确变更通知总线：
 * 每次事务提交只广播受影响的表名，彻底消除单大 JSON 状态变更触发全 App 无关页面重组的风暴。
 */
class TableChangeBus {
    private val changes = MutableSharedFlow<Set<String>>(extraBufferCapacity = 64)

    fun notifyChanged(vararg tables: String) {
        if (tables.isNotEmpty()) {
            changes.tryEmit(tables.toSet())
        }
    }

    fun observe(vararg tables: String): Flow<Unit> {
        val watched = tables.toSet()
        return changes
            .filter { changed -> changed.any { it in watched } }
            .map { Unit }
            .onStart { emit(Unit) }
    }
}

/**
 * L4 业务主数据库（原生 Android SQLite + WAL 并发模式）：
 * 零反射、零 KSP/插件升级阻力；为仓库订阅、同步内脏、13 家应用商店监控与通用元数据提供 O(1) 索引读写。
 */
class CandyTickDatabase(
    context: Context,
    val changeBus: TableChangeBus = TableChangeBus(),
) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION,
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
        db.setForeignKeyConstraintsEnabled(true)
        db.rawQuery("PRAGMA synchronous = NORMAL", null).close()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SUBSCRIPTIONS (
                uid TEXT PRIMARY KEY,
                provider_id TEXT NOT NULL,
                remote_id TEXT NOT NULL,
                owner TEXT NOT NULL,
                repo TEXT NOT NULL,
                added_at_ms INTEGER NOT NULL,
                pinned_at_ms INTEGER,
                payload_json TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sub_provider ON $TABLE_SUBSCRIPTIONS(provider_id)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_REPO_SYNC (
                uid TEXT PRIMARY KEY,
                last_sync_ms INTEGER NOT NULL,
                has_unread INTEGER NOT NULL DEFAULT 0,
                payload_json TEXT NOT NULL,
                FOREIGN KEY(uid) REFERENCES $TABLE_SUBSCRIPTIONS(uid) ON DELETE CASCADE
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_STORE_UPDATES (
                package_name TEXT PRIMARY KEY,
                checked_at_ms INTEGER NOT NULL,
                unread INTEGER NOT NULL DEFAULT 0,
                payload_json TEXT NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_STORE_SIGNATURES (
                sig_key TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_STORE_HEALTH (
                store_id TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_STORE_SOURCE_CHECKS (
                package_name TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_KV_META (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 为全新 v2 架构基线，后续版本在此按序执行增量 ALTER / CREATE MIGRATION
    }

    inline fun <T> inTransaction(
        vararg affectedTables: String,
        block: (SQLiteDatabase) -> T,
    ): T {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        var committed = false
        return try {
            val result = block(db)
            db.setTransactionSuccessful()
            committed = true
            result
        } finally {
            db.endTransaction()
            if (committed && affectedTables.isNotEmpty()) {
                changeBus.notifyChanged(*affectedTables)
            }
        }
    }

    companion object {
        const val DB_NAME = "candytick_v2.db"
        const val DB_VERSION = 1

        const val TABLE_SUBSCRIPTIONS = "subscriptions"
        const val TABLE_REPO_SYNC = "repo_sync_state"
        const val TABLE_STORE_UPDATES = "store_updates"
        const val TABLE_STORE_SIGNATURES = "store_signatures"
        const val TABLE_STORE_HEALTH = "store_health"
        const val TABLE_STORE_SOURCE_CHECKS = "store_source_checks"
        const val TABLE_KV_META = "app_kv_meta"
    }
}
