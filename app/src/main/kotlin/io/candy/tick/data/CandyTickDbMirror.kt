package io.candy.tick.data

import android.content.ContentValues
import io.candy.tick.core.data.db.CandyTickDatabase
import io.candy.tick.data.model.AppState
import io.candy.tick.util.runQuietly
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val dbMirrorJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/**
 * 将 [AppState] 按域增量镜像写入 L4 原生 SQLite WAL 数据库（[CandyTickDatabase]），
 * 并仅对实际发生变化的表触发 [CandyTickDatabase.changeBus] 精确表级广播。
 */
internal class CandyTickDbMirror(
    private val database: CandyTickDatabase,
) {
    @Volatile
    private var lastSynced: AppState? = null

    fun syncIfNeeded(state: AppState) {
        val prev = lastSynced
        val reposChanged = prev == null || prev.repos != state.repos
        val syncChanged = prev == null || prev.snapshots != state.snapshots
        val storeUpdatesChanged = prev == null || prev.storeState.updates != state.storeState.updates
        val storeHealthChanged = prev == null || prev.storeState.health != state.storeState.health
        if (!reposChanged && !syncChanged && !storeUpdatesChanged && !storeHealthChanged) return

        val affected = buildList {
            if (reposChanged) add(CandyTickDatabase.TABLE_SUBSCRIPTIONS)
            if (syncChanged) add(CandyTickDatabase.TABLE_REPO_SYNC)
            if (storeUpdatesChanged) add(CandyTickDatabase.TABLE_STORE_UPDATES)
            if (storeHealthChanged) add(CandyTickDatabase.TABLE_STORE_HEALTH)
        }.toTypedArray()

        runQuietly {
            database.inTransaction(*affected) { db ->
                if (reposChanged) {
                    db.delete(CandyTickDatabase.TABLE_SUBSCRIPTIONS, null, null)
                    state.repos.forEach { repo ->
                        val uid = "${repo.provider}:${repo.id}"
                        val cv = ContentValues().apply {
                            put("uid", uid)
                            put("provider_id", repo.provider)
                            put("remote_id", repo.id.toString())
                            put("owner", repo.owner)
                            put("repo", repo.repo)
                            put("added_at_ms", repo.addedAt.toEpochMilli())
                            val pinnedAt = repo.pinnedAt
                            if (pinnedAt != null) put("pinned_at_ms", pinnedAt.toEpochMilli()) else putNull("pinned_at_ms")
                            put("payload_json", dbMirrorJson.encodeToString(repo))
                        }
                        db.insertWithOnConflict(
                            CandyTickDatabase.TABLE_SUBSCRIPTIONS,
                            null,
                            cv,
                            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                        )
                    }
                }
                if (syncChanged || reposChanged) {
                    val repoUids = state.repos.associate { it.id to "${it.provider}:${it.id}" }
                    db.delete(CandyTickDatabase.TABLE_REPO_SYNC, null, null)
                    state.snapshots.forEach { (id, snap) ->
                        val uid = repoUids[id] ?: return@forEach
                        val cv = ContentValues().apply {
                            put("uid", uid)
                            put("last_sync_ms", snap.lastSyncAt.toEpochMilli())
                            put("has_unread", if (snap.activity.hasUnread) 1 else 0)
                            put("payload_json", dbMirrorJson.encodeToString(snap))
                        }
                        db.insertWithOnConflict(
                            CandyTickDatabase.TABLE_REPO_SYNC,
                            null,
                            cv,
                            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                        )
                    }
                }
                if (storeUpdatesChanged) {
                    db.delete(CandyTickDatabase.TABLE_STORE_UPDATES, null, null)
                    state.storeState.updates.forEach { (pkg, update) ->
                        val cv = ContentValues().apply {
                            put("package_name", pkg)
                            put("checked_at_ms", update.checkedAt.toEpochMilli())
                            put("unread", if (update.unread) 1 else 0)
                            put("payload_json", dbMirrorJson.encodeToString(update))
                        }
                        db.insertWithOnConflict(
                            CandyTickDatabase.TABLE_STORE_UPDATES,
                            null,
                            cv,
                            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                        )
                    }
                }
                if (storeHealthChanged) {
                    db.delete(CandyTickDatabase.TABLE_STORE_HEALTH, null, null)
                    state.storeState.health.forEach { (storeId, health) ->
                        val cv = ContentValues().apply {
                            put("store_id", storeId)
                            put("payload_json", dbMirrorJson.encodeToString(health))
                        }
                        db.insertWithOnConflict(
                            CandyTickDatabase.TABLE_STORE_HEALTH,
                            null,
                            cv,
                            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                        )
                    }
                }
            }
            lastSynced = state
        }
    }
}
