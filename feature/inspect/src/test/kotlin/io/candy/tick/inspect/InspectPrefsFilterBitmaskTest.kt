package io.candy.tick.inspect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class InspectPrefsFilterBitmaskTest {

    @Test
    fun defaultPrefsHasAllFiveFilterBitsSet() {
        assertEquals(0b11111, InspectPrefs().appFilterBitmask())
    }

    @Test
    fun eachFilterToggleProducesUniqueBitmask() {
        val base = InspectPrefs().appFilterBitmask()
        val variants = listOf(
            InspectPrefs(showSystemApps = false).appFilterBitmask(),
            InspectPrefs(showSystemFrameworkApps = false).appFilterBitmask(),
            InspectPrefs(showOverlays = false).appFilterBitmask(),
            InspectPrefs(show64BitApps = false).appFilterBitmask(),
            InspectPrefs(show32BitApps = false).appFilterBitmask(),
        )
        assertEquals(5, variants.toSet().size)
        variants.forEach { assertNotEquals(base, it) }
    }

    @Test
    fun nonFilterPrefsDoNotChangeBitmask() {
        val a = InspectPrefs(sortModeKey = AppSortMode.NAME.key, showTargetApi = true, snapshotHideNoCompChange = false)
        val b = InspectPrefs(sortModeKey = AppSortMode.SIZE.key, showTargetApi = false, snapshotHideNoCompChange = true)
        assertEquals(a.appFilterBitmask(), b.appFilterBitmask())
    }
}
