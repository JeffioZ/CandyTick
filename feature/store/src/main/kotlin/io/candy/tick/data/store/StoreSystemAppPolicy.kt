package io.candy.tick.data.store

import android.os.Build

/**
 * 系统应用与更新渠道的匹配策略：
 * 防止开启「检查系统应用」后，其他手机品牌的商店对通用系统包名（如 com.android.email）误报不兼容更新。
 */
object StoreSystemAppPolicy {

    val OEM_STORE_IDS: Set<String> = setOf(
        StoreCatalog.ID_XIAOMI,
        StoreCatalog.ID_OPPO,
        StoreCatalog.ID_VIVO,
        StoreCatalog.ID_HUAWEI,
        StoreCatalog.ID_HONOR,
        StoreCatalog.ID_SAMSUNG,
        StoreCatalog.ID_LENOVO,
        StoreCatalog.ID_NUBIA,
    )

    private val BRAND_TO_STORE: Map<String, String> = mapOf(
        "xiaomi" to StoreCatalog.ID_XIAOMI,
        "redmi" to StoreCatalog.ID_XIAOMI,
        "poco" to StoreCatalog.ID_XIAOMI,
        "blackshark" to StoreCatalog.ID_XIAOMI,
        "oppo" to StoreCatalog.ID_OPPO,
        "oneplus" to StoreCatalog.ID_OPPO,
        "realme" to StoreCatalog.ID_OPPO,
        "heytap" to StoreCatalog.ID_OPPO,
        "oplus" to StoreCatalog.ID_OPPO,
        "vivo" to StoreCatalog.ID_VIVO,
        "iqoo" to StoreCatalog.ID_VIVO,
        "honor" to StoreCatalog.ID_HONOR,
        "huawei" to StoreCatalog.ID_HUAWEI,
        "samsung" to StoreCatalog.ID_SAMSUNG,
        "lenovo" to StoreCatalog.ID_LENOVO,
        "motorola" to StoreCatalog.ID_LENOVO,
        "zuk" to StoreCatalog.ID_LENOVO,
        "legion" to StoreCatalog.ID_LENOVO,
        "nubia" to StoreCatalog.ID_NUBIA,
        "zte" to StoreCatalog.ID_NUBIA,
        "redmagic" to StoreCatalog.ID_NUBIA,
    )

    private val AOSP_SYSTEM_PREFIXES = listOf(
        "android.",
        "com.android.",
    )

    private val cachedDeviceOemStoreId: String? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        mapBrandToken(Build.BRAND.orEmpty()) ?: mapBrandToken(Build.MANUFACTURER.orEmpty())
    }

    /**
     * 识别当前设备品牌对应的自家官方商店 ID；
     * 若检测不到品牌，或属于非上述 8 大厂商（如 Pixel、Sony、类原生等），返回 null。
     */
    fun deviceOemStoreId(): String? = cachedDeviceOemStoreId

    fun deviceOemStoreId(brand: String, manufacturer: String): String? =
        mapBrandToken(brand) ?: mapBrandToken(manufacturer)

    private fun mapBrandToken(raw: String): String? {
        if (raw.isEmpty()) return null
        val token = raw.trim().lowercase(java.util.Locale.ROOT)
        if (token.isEmpty()) return null
        return BRAND_TO_STORE[token]
    }

    fun isAospSystemPackage(packageName: String): Boolean {
        val pkg = packageName.lowercase(java.util.Locale.ROOT)
        return AOSP_SYSTEM_PREFIXES.any { pkg.startsWith(it) }
    }

    fun isStoreEligibleForApp(
        app: LocalInstalledApp,
        storeId: String,
        deviceOemStoreId: String? = deviceOemStoreId(),
    ): Boolean {
        if (isAospSystemPackage(app.packageName)) {
            return storeId in OEM_STORE_IDS && deviceOemStoreId != null && storeId == deviceOemStoreId
        }
        if (!app.isSystemApp) return true
        if (storeId in OEM_STORE_IDS) {
            return deviceOemStoreId != null && storeId == deviceOemStoreId
        }
        return true
    }
}
