package io.candy.tick.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import io.candy.tick.util.InstalledRepoHintExtractor
import io.candy.tick.util.RepoHintSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledRepoCandidate(
    val packageName: String,
    val appLabel: String,
    val owner: String,
    val repo: String,
    val source: RepoHintSource,
) {
    val fullName: String get() = "$owner/$repo"
    val normalizedKey: String get() = "${owner.lowercase()}/${repo.lowercase()}"
}

/**
 * 纯本地扫描本机已安装应用的开源仓库线索：
 * - 仅读取用户安装及已更新系统应用的 `AndroidManifest` `<meta-data>` 与包名；
 * - 零网络请求、不依赖第三方商店索引、不上传任何应用列表。
 */
object InstalledRepoDiscovery {

    suspend fun scanInstalled(context: Context): List<InstalledRepoCandidate> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val apps = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
            }
        }.getOrDefault(emptyList())

        val dedup = LinkedHashMap<String, InstalledRepoCandidate>()
        for (app in apps) {
            val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem && !isUpdatedSystem) continue

            val meta = LinkedHashMap<String, String>()
            val bundle = app.metaData
            if (bundle != null) {
                for (key in bundle.keySet()) {
                    @Suppress("DEPRECATION")
                    val value = bundle.get(key) as? String ?: continue
                    if (value.isNotBlank()) meta[key] = value
                }
            }

            val hint = InstalledRepoHintExtractor.extractBest(app.packageName, meta) ?: continue
            val label = runCatching { pm.getApplicationLabel(app).toString().trim() }
                .getOrDefault("")
                .ifEmpty { app.packageName }

            val candidate = InstalledRepoCandidate(
                packageName = app.packageName,
                appLabel = label,
                owner = hint.owner,
                repo = hint.repo,
                source = hint.source,
            )
            val existing = dedup[candidate.normalizedKey]
            if (existing == null || (existing.source != RepoHintSource.MANIFEST && candidate.source == RepoHintSource.MANIFEST)) {
                dedup[candidate.normalizedKey] = candidate
            }
        }

        dedup.values.sortedWith(
            compareBy<InstalledRepoCandidate> { if (it.source == RepoHintSource.MANIFEST) 0 else 1 }
                .thenBy { it.appLabel.lowercase() },
        )
    }
}
