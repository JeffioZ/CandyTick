package io.candy.tick.data.store

import androidx.annotation.StringRes
import io.candy.tick.data.download.SignatureVerdict
import io.candy.tick.data.model.StoreAppUpdate
import io.candy.tick.data.model.StorePreferences
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.model.StoreSignatureRecord
import io.candy.tick.data.model.StoreSourceCheck
import io.candy.tick.data.model.StoreState
import io.candy.tick.feature.store.R

private val apkChecksum = Regex("(?:[a-fA-F0-9]{32}|[a-fA-F0-9]{64})")

fun String.isIndexStore(): Boolean = StoreCatalog.descriptorOf(this)?.speed == StoreQuerySpeed.LOCAL_INDEX

fun StoreReleaseInfo.matchesArtifactChecksum(saved: String): Boolean {
    if (!apkChecksum.matches(checksum)) return true
    if (!apkChecksum.matches(saved)) return !storeId.isIndexStore()
    return checksum.equals(saved, ignoreCase = true)
}

data class StoreDescriptor(
    val id: String,
    @param:StringRes val nameRes: Int,
    val speed: StoreQuerySpeed,
    val implemented: Boolean = true,
    val hasMirrorSetting: Boolean = false,
    val marketPackage: String? = null,
)

/**
 * 商店注册表与候选版本排序策略（O(1) 查找表 + 零多余 Map/Sort 分配的精选器）。
 */
object StoreCatalog {
    fun checksFor(state: StoreState, local: LocalInstalledApp): Map<String, StoreSourceCheck> =
        checksFor(state, local.packageName, local.versionCode, local.signatureSha256)

    private fun checksFor(state: StoreState, packageName: String, version: Long, cert: String): Map<String, StoreSourceCheck> =
        state.sourceChecks[packageName]?.takeIf {
            it.installedVersionCode == version && it.installedCertSha256 == cert
        }?.sources.orEmpty()

    const val ID_TENCENT = "tencent"
    const val ID_WANDOUJIA = "wandoujia"
    const val ID_XIAOMI = "xiaomi"
    const val ID_FDROID = "fdroid"
    const val ID_IZZYONDROID = "izzyondroid"
    const val ID_COOLAPK = "coolapk"
    const val ID_VIVO = "vivo"
    const val ID_OPPO = "oppo"
    const val ID_HUAWEI = "huawei"
    const val ID_HONOR = "honor"
    const val ID_SAMSUNG = "samsung"
    const val ID_LENOVO = "lenovo"
    const val ID_NUBIA = "nubia"
    const val ID_TAPTAP = "taptap"
    const val ID_APPCHINA = "appchina"

    /** 固定顺序：主流厂商商店 → 综合与社区商店 → 开源商店（开关不重排，保持肌肉记忆）。 */
    val all: List<StoreDescriptor> = listOf(
        StoreDescriptor(ID_XIAOMI, R.string.store_name_xiaomi, StoreQuerySpeed.FAST_BATCH, implemented = true, marketPackage = "com.xiaomi.market"),
        StoreDescriptor(ID_HUAWEI, R.string.store_name_huawei, StoreQuerySpeed.FAST_BATCH, implemented = true, marketPackage = "com.huawei.appmarket"),
        StoreDescriptor(ID_HONOR, R.string.store_name_honor, StoreQuerySpeed.FAST_BATCH, implemented = true, marketPackage = "com.hihonor.appmarket"),
        StoreDescriptor(ID_OPPO, R.string.store_name_oppo, StoreQuerySpeed.FAST_BATCH, implemented = true, marketPackage = "com.heytap.market"),
        StoreDescriptor(ID_VIVO, R.string.store_name_vivo, StoreQuerySpeed.FAST_BATCH, implemented = true, marketPackage = "com.bbk.appstore"),
        StoreDescriptor(ID_SAMSUNG, R.string.store_name_samsung, StoreQuerySpeed.FAST_BATCH, implemented = true, marketPackage = "com.sec.android.app.samsungapps"),
        StoreDescriptor(ID_LENOVO, R.string.store_name_lenovo, StoreQuerySpeed.SLOW_PER_APP, implemented = true, marketPackage = "com.lenovo.leos.appstore"),
        StoreDescriptor(ID_NUBIA, R.string.store_name_nubia, StoreQuerySpeed.SLOW_PER_APP, implemented = true, marketPackage = "cn.nubia.neostore"),
        StoreDescriptor(ID_COOLAPK, R.string.store_name_coolapk, StoreQuerySpeed.SLOW_PER_APP, implemented = true, marketPackage = "com.coolapk.market"),
        StoreDescriptor(ID_TENCENT, R.string.store_name_tencent, StoreQuerySpeed.SLOW_PER_APP, implemented = true, marketPackage = "com.tencent.android.qqdownloader"),
        StoreDescriptor(ID_WANDOUJIA, R.string.store_name_wandoujia, StoreQuerySpeed.FAST_BATCH, implemented = true, marketPackage = "com.wandoujia.phoenix2"),
        StoreDescriptor(ID_TAPTAP, R.string.store_name_taptap, StoreQuerySpeed.FAST_BATCH, implemented = true, marketPackage = "com.taptap"),
        StoreDescriptor(ID_APPCHINA, R.string.store_name_appchina, StoreQuerySpeed.SLOW_PER_APP, implemented = true, marketPackage = "com.yingyonghui.market"),
        StoreDescriptor(ID_FDROID, R.string.store_name_fdroid, StoreQuerySpeed.LOCAL_INDEX, implemented = true, hasMirrorSetting = true),
        StoreDescriptor(ID_IZZYONDROID, R.string.store_name_izzyondroid, StoreQuerySpeed.LOCAL_INDEX, implemented = true),
    )

    private val descriptorById: Map<String, StoreDescriptor> = all.associateBy { it.id }
    private val catalogIndexById: Map<String, Int> = all.withIndex().associate { (i, desc) -> desc.id to i }

    fun descriptorOf(id: String): StoreDescriptor? = descriptorById[id]

    fun eligibleCandidates(
        update: StoreAppUpdate,
        prefs: StorePreferences,
        local: LocalInstalledApp? = null,
    ): List<StoreReleaseInfo> {
        if (update.packageName in prefs.excludedPackages) return emptyList()
        val isSystem = local?.isSystemApp ?: update.isSystemApp
        if (isSystem == true && !prefs.includeSystemApps) return emptyList()
        val version = local?.versionCode ?: update.installedVersionCode
        val oem = StoreSystemAppPolicy.deviceOemStoreId()
        val installed = local ?: LocalInstalledApp(
            update.packageName, update.displayName, version, update.installedVersionName, isSystem == true,
        )
        return update.candidates.filter { candidate ->
            candidate.storeId in prefs.enabledStores && candidate.versionCode > version &&
                StoreSystemAppPolicy.isStoreEligibleForApp(installed, candidate.storeId, oem)
        }
    }

    fun actionableCandidate(
        update: StoreAppUpdate,
        prefs: StorePreferences,
        signatures: Map<String, StoreSignatureRecord>,
        local: LocalInstalledApp? = null,
        includeSkipped: Boolean = false,
        matches: (StoreReleaseInfo) -> Boolean = { true },
    ): StoreReleaseInfo? {
        val skippedThrough = prefs.skippedVersions[update.packageName] ?: 0L
        val candidates = eligibleCandidates(update, prefs, local).filter {
            (includeSkipped || it.versionCode > skippedThrough) && matches(it)
        }
        if (candidates.isEmpty()) return null
        val localCert = local?.signatureSha256 ?: update.installedCertSha256
        val candidateByStore = if (candidates.size > 1) candidates.associateBy { it.storeId } else null
        return selectBestCandidate(candidates, prefs.enabledStores, prefs.pinnedSources[update.packageName]) { id ->
            val candidate = candidateByStore?.get(id) ?: candidates.first { it.storeId == id }
            validSignatureVerdict(signatures["${update.packageName}|$id"], localCert, candidate)
        }
    }

    /** 校验签名缓存是否仍与当前本机证书一致；若重装后证书变更则视为 UNKNOWN。 */
    fun validSignatureVerdict(
        record: StoreSignatureRecord?,
        localCertSha256: String,
        candidate: StoreReleaseInfo? = null,
    ): SignatureVerdict {
        if (record == null) return SignatureVerdict.UNKNOWN
        if (candidate != null && (record.versionCode != candidate.versionCode || !candidate.matchesArtifactChecksum(record.checksum) ||
                localCertSha256.isBlank() || record.localCertSha256.isBlank())) return SignatureVerdict.UNKNOWN
        if (localCertSha256.isNotBlank() && record.localCertSha256.isNotBlank() &&
            !record.localCertSha256.equals(localCertSha256, ignoreCase = true)
        ) {
            return SignatureVerdict.UNKNOWN
        }
        return when (record.verdict) {
            "MATCH" -> SignatureVerdict.MATCH
            "DIFFERENT" -> SignatureVerdict.DIFFERENT
            else -> SignatureVerdict.UNKNOWN
        }
    }

    fun confirmedCandidate(
        update: StoreAppUpdate,
        prefs: StorePreferences,
        state: StoreState,
        local: LocalInstalledApp? = null,
    ): StoreReleaseInfo? {
        val checks = if (local != null) checksFor(state, local) else checksFor(
            state, update.packageName, update.installedVersionCode, update.installedCertSha256,
        )
        return actionableCandidate(update, prefs, state.signatures, local) { checks[it.storeId]?.confirms(it) == true }
    }

    fun sortByDefaultPriority(
        storeIds: Collection<String>,
        deviceOemStoreId: String? = StoreSystemAppPolicy.deviceOemStoreId(),
    ): List<String> = storeIds.distinct().sortedWith(
        compareBy<String> { if (deviceOemStoreId != null && it == deviceOemStoreId) 0 else 1 }
            .thenBy { catalogIndexById[it] ?: Int.MAX_VALUE },
    )

    /**
     * 单趟无排序/无 Map 分配最优候选挑选：
     * 1. 排除已知签名不兼容的商店；
     * 2. 若用户固定了来源且该来源有可用候选，优先；
     * 3. 否则按「版本号更高 > 签名已知一致 > 商店优先级靠前」选出最佳候选。
     */
    fun selectBestCandidate(
        candidates: List<StoreReleaseInfo>,
        enabledOrder: List<String>,
        pinnedStoreId: String? = null,
        verdictOf: (storeId: String) -> SignatureVerdict = { SignatureVerdict.UNKNOWN },
    ): StoreReleaseInfo? {
        if (candidates.isEmpty()) return null
        val hasPin = !pinnedStoreId.isNullOrBlank()
        var best: StoreReleaseInfo? = null
        var bestMatch = false
        var bestRank = Int.MAX_VALUE

        for (i in candidates.indices) {
            val c = candidates[i]
            val verdict = verdictOf(c.storeId)
            if (verdict == SignatureVerdict.DIFFERENT) continue
            if (hasPin && c.storeId == pinnedStoreId) return c
            val isMatch = verdict == SignatureVerdict.MATCH
            val rank = enabledOrder.indexOf(c.storeId).let { if (it >= 0) it else Int.MAX_VALUE }
            if (best == null ||
                c.versionCode > best.versionCode ||
                (c.versionCode == best.versionCode && (
                    (isMatch && !bestMatch) ||
                        (isMatch == bestMatch && rank < bestRank)
                    ))
            ) {
                best = c
                bestMatch = isMatch
                bestRank = rank
            }
        }
        return best
    }
}
