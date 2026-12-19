package io.candy.tick.data.model

internal fun AppState.withStorePreferenceFor(
    packageName: String,
    observed: Boolean = false,
    transform: (StorePreferences) -> StorePreferences,
): AppState {
    val prefs = transform(settings.storePrefs)
    val previous = storeState.observedPreferencePackages
    val seen = when {
        packageName !in prefs.trackedPackages -> previous - packageName
        observed -> previous + packageName
        else -> previous
    }
    val previouslySeen = storeState.seenUpdateVersions[packageName] ?: 0L
    val skippedThrough = maxOf(settings.storePrefs.skippedVersions[packageName] ?: 0L, prefs.skippedVersions[packageName] ?: 0L)
    val seenVersions = if (skippedThrough > previouslySeen) {
        storeState.seenUpdateVersions + (packageName to skippedThrough)
    } else storeState.seenUpdateVersions
    if (prefs == settings.storePrefs && seen == previous && seenVersions == storeState.seenUpdateVersions) return this
    return copy(
        settings = settings.copy(storePrefs = prefs),
        storeState = storeState.copy(
            observedPreferencePackages = seen,
            seenUpdateVersions = seenVersions,
            sourceChecks = if (packageName in prefs.excludedPackages) storeState.sourceChecks - packageName else storeState.sourceChecks,
        ),
    )
}
