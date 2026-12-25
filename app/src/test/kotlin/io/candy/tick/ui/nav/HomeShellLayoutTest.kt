package io.candy.tick.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeShellLayoutTest {

    @Test
    fun expandedGlassRailReservesOnlyPanelFootprintOnFoldableInnerScreen() {
        // 262.dp * 3.0 density = 786px on a 2448px landscape / 1848px portrait foldable inner screen
        val footprintPx = 786f
        val landscapeInset = computeGlassRailContentInsetPx(footprintPx, progress = 1f, maxWidthPx = 2448)
        assertEquals(786, landscapeInset)
        assertEquals(1662, 2448 - landscapeInset)

        val portraitInset = computeGlassRailContentInsetPx(footprintPx, progress = 1f, maxWidthPx = 1848)
        assertEquals(786, portraitInset)
        assertEquals(1062, 1848 - portraitInset)
    }

    @Test
    fun collapsedGlassRailRestoresFullContentWidth() {
        assertEquals(0, computeGlassRailContentInsetPx(786f, progress = 0f, maxWidthPx = 2448))
        assertEquals(393, computeGlassRailContentInsetPx(786f, progress = 0.5f, maxWidthPx = 2448))
    }

    @Test
    fun insetNeverSquashesContentToZeroWidthAndClampsOutOfRangeProgress() {
        val tightInset = computeGlassRailContentInsetPx(railFootprintPx = 1200f, progress = 1f, maxWidthPx = 800)
        assertTrue("Content width must stay positive", 800 - tightInset > 0)
        assertEquals(799, tightInset)

        assertEquals(0, computeGlassRailContentInsetPx(786f, progress = -0.2f, maxWidthPx = 1848))
        assertEquals(786, computeGlassRailContentInsetPx(786f, progress = 1.5f, maxWidthPx = 1848))
        assertEquals(0, computeGlassRailContentInsetPx(786f, progress = 1f, maxWidthPx = 0))
    }
}
