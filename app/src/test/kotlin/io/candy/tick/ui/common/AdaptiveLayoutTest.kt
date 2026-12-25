package io.candy.tick.ui.common

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    private data class DeviceProfile(
        val name: String,
        val widthDp: Dp,
        val heightDp: Dp,
        val expectRail: Boolean,
        val expectShortViewport: Boolean,
        val expectExpandedGlassRail: Boolean,
    )

    private val deviceMatrix = listOf(
        DeviceProfile("small_phone_portrait", 360.dp, 780.dp, expectRail = false, expectShortViewport = false, expectExpandedGlassRail = false),
        DeviceProfile("standard_phone_portrait", 411.dp, 915.dp, expectRail = false, expectShortViewport = false, expectExpandedGlassRail = false),
        DeviceProfile("compact_just_below_rail", 599.dp, 800.dp, expectRail = false, expectShortViewport = false, expectExpandedGlassRail = false),
        DeviceProfile("split_screen_exact_breakpoint", 600.dp, 800.dp, expectRail = true, expectShortViewport = false, expectExpandedGlassRail = false),
        DeviceProfile("foldable_inner_portrait", 673.dp, 841.dp, expectRail = true, expectShortViewport = false, expectExpandedGlassRail = false),
        DeviceProfile("small_phone_landscape", 740.dp, 360.dp, expectRail = true, expectShortViewport = true, expectExpandedGlassRail = false),
        DeviceProfile("standard_phone_landscape", 851.dp, 393.dp, expectRail = true, expectShortViewport = true, expectExpandedGlassRail = false),
        DeviceProfile("compact_landscape_split", 600.dp, 420.dp, expectRail = true, expectShortViewport = true, expectExpandedGlassRail = false),
        DeviceProfile("tablet_portrait", 800.dp, 1280.dp, expectRail = true, expectShortViewport = false, expectExpandedGlassRail = false),
        DeviceProfile("foldable_inner_landscape", 841.dp, 673.dp, expectRail = true, expectShortViewport = false, expectExpandedGlassRail = true),
        DeviceProfile("tablet_landscape", 1280.dp, 800.dp, expectRail = true, expectShortViewport = false, expectExpandedGlassRail = true),
    )

    @Test
    fun deviceMatrixResolvesNavigationAndRailWidthCleanly() {
        val defaultExpanded = 250.dp
        val railMargin = 12.dp
        for (device in deviceMatrix) {
            assertEquals(
                "${device.name}: shouldUseNavigationRail",
                device.expectRail,
                AdaptiveLayout.shouldUseNavigationRail(device.widthDp),
            )
            assertEquals(
                "${device.name}: isShortViewport",
                device.expectShortViewport,
                AdaptiveLayout.isShortViewport(device.heightDp),
            )
            if (device.expectRail) {
                val railWidth = AdaptiveLayout.glassRailExpandedWidth(
                    maxWidth = device.widthDp,
                    maxHeight = device.heightDp,
                    defaultExpandedWidth = defaultExpanded,
                )
                val expectedRailWidth = if (device.expectExpandedGlassRail) defaultExpanded else AdaptiveLayout.CompactGlassRailWidth
                assertEquals("${device.name}: glassRailExpandedWidth", expectedRailWidth, railWidth)

                val remaining = device.widthDp - (railWidth + railMargin)
                assertTrue(
                    "${device.name}: remaining content width ($remaining) must be >= 380dp",
                    remaining >= 380.dp,
                )
            }
        }
    }

    @Test
    fun sheetViewportHeightPreservesPortraitBaselineAndPreventsLandscapeOverflow() {
        // Portrait baseline (915dp) must match legacy coerceIn values exactly (zero portrait regression)
        assertEquals(
            380.dp,
            AdaptiveLayout.sheetViewportHeight(
                windowHeight = 915.dp,
                fraction = 0.48f,
                minHeight = 260.dp,
                maxHeight = 380.dp,
                maxViewportFraction = 0.52f,
            ),
        )
        assertEquals(
            480.dp,
            AdaptiveLayout.sheetViewportHeight(
                windowHeight = 915.dp,
                fraction = 0.56f,
                minHeight = 360.dp,
                maxHeight = 480.dp,
                maxViewportFraction = 0.56f,
            ),
        )
        assertEquals(
            340.dp,
            AdaptiveLayout.sheetViewportHeight(
                windowHeight = 915.dp,
                fraction = 0.40f,
                minHeight = 280.dp,
                maxHeight = 340.dp,
                maxViewportFraction = 0.52f,
            ),
        )

        // Short landscape phones (360dp & 393dp): must NEVER exceed maxViewportFraction ceiling
        for (shortHeight in listOf(360.dp, 393.dp, 411.dp, 420.dp)) {
            val propsHeight = AdaptiveLayout.sheetViewportHeight(
                windowHeight = shortHeight,
                fraction = 0.48f,
                minHeight = 260.dp,
                maxHeight = 380.dp,
                maxViewportFraction = 0.52f,
            )
            assertTrue(
                "props sheet ($propsHeight) must stay <= 52% of $shortHeight",
                propsHeight <= shortHeight * 0.52f + 0.5.dp,
            )
            assertTrue("props sheet ($propsHeight) must remain usable (>= 120dp)", propsHeight >= 120.dp)

            val elfHeight = AdaptiveLayout.sheetViewportHeight(
                windowHeight = shortHeight,
                fraction = 0.56f,
                minHeight = 360.dp,
                maxHeight = 480.dp,
                maxViewportFraction = 0.56f,
            )
            assertTrue(
                "elf sheet ($elfHeight) must stay <= 56% of $shortHeight",
                elfHeight <= shortHeight * 0.56f + 0.5.dp,
            )
            assertTrue("elf sheet ($elfHeight) must remain usable (>= 120dp)", elfHeight >= 120.dp)
        }
    }

    @Test
    fun portraitPhonesNeverActivateRail() {
        assertFalse(AdaptiveLayout.shouldUseNavigationRail(320.dp))
        assertFalse(AdaptiveLayout.shouldUseNavigationRail(360.dp))
        assertFalse(AdaptiveLayout.shouldUseNavigationRail(393.dp))
        assertFalse(AdaptiveLayout.shouldUseNavigationRail(411.dp))
        assertFalse(AdaptiveLayout.shouldUseNavigationRail(599.dp))
    }
}
