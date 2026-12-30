package com.pardeepshyoran.vimusic.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomSheetBoundsTest {

    @Test
    fun clampBottomSheetBounds_normalPortraitBoundsPreserved() {
        val bounds = clampBottomSheetBounds(
            dismissedBound = 0.dp,
            collapsedBound = 96.dp,
            expandedBound = 800.dp
        )

        assertEquals(0.dp, bounds.dismissed)
        assertEquals(96.dp, bounds.collapsed)
        assertEquals(800.dp, bounds.expanded)
    }

    @Test
    fun clampBottomSheetBounds_shrunkPipBoundsNeverInvert() {
        val bounds = clampBottomSheetBounds(
            dismissedBound = 0.dp,
            collapsedBound = 96.dp,
            expandedBound = 60.dp
        )

        assertEquals(0.dp, bounds.dismissed)
        assertEquals(60.dp, bounds.collapsed)
        assertEquals(60.dp, bounds.expanded)
        assertTrue(bounds.dismissed <= bounds.collapsed)
        assertTrue(bounds.collapsed <= bounds.expanded)
    }

    @Test
    fun clampBottomSheetBounds_zeroAndNegativeTransientBoundsClamped() {
        val zeroExpanded = clampBottomSheetBounds(
            dismissedBound = 16.dp,
            collapsedBound = 96.dp,
            expandedBound = 0.dp
        )
        assertEquals(0.dp, zeroExpanded.dismissed)
        assertEquals(0.dp, zeroExpanded.collapsed)
        assertEquals(0.dp, zeroExpanded.expanded)

        val negativeAll = clampBottomSheetBounds(
            dismissedBound = (-10).dp,
            collapsedBound = (-5).dp,
            expandedBound = (-50).dp
        )
        assertEquals(0.dp, negativeAll.dismissed)
        assertEquals(0.dp, negativeAll.collapsed)
        assertEquals(0.dp, negativeAll.expanded)
    }

    @Test
    fun clampBottomSheetBounds_dismissedAboveExpandedClampedToExpanded() {
        val bounds = clampBottomSheetBounds(
            dismissedBound = 120.dp,
            collapsedBound = 200.dp,
            expandedBound = 100.dp
        )

        assertEquals(100.dp, bounds.dismissed)
        assertEquals(100.dp, bounds.collapsed)
        assertEquals(100.dp, bounds.expanded)
    }

    @Test
    fun anchorTarget_resolvesAcrossShrinkAndRestore() {
        val normal = clampBottomSheetBounds(0.dp, 96.dp, 840.dp)
        val shrunk = clampBottomSheetBounds(0.dp, 96.dp, 64.dp)
        val restored = clampBottomSheetBounds(0.dp, 96.dp, 840.dp)

        assertEquals(840.dp, anchorTarget(expandedAnchor, normal))
        assertEquals(64.dp, anchorTarget(expandedAnchor, shrunk))
        assertEquals(840.dp, anchorTarget(expandedAnchor, restored))

        assertEquals(96.dp, anchorTarget(collapsedAnchor, normal))
        assertEquals(64.dp, anchorTarget(collapsedAnchor, shrunk))
        assertEquals(96.dp, anchorTarget(collapsedAnchor, restored))

        assertEquals(0.dp, anchorTarget(dismissedAnchor, normal))
        assertEquals(0.dp, anchorTarget(dismissedAnchor, shrunk))
        assertEquals(0.dp, anchorTarget(dismissedAnchor, restored))

        // Unknown anchor falls back to collapsed bound
        assertEquals(96.dp, anchorTarget(-1, normal))
        assertEquals(64.dp, anchorTarget(99, shrunk))
        assertEquals(96.dp, anchorTarget(99, restored))
    }

    @Test
    fun isWithinAnchorEpsilon_handlesSubThresholdAndLargerOffsets() {
        assertTrue(isWithinAnchorEpsilon(800.dp, 800.dp))
        assertTrue(isWithinAnchorEpsilon(799.51.dp, 800.dp))
        assertTrue(isWithinAnchorEpsilon(800.5.dp, 800.dp))
        assertTrue(isWithinAnchorEpsilon(799.5.dp, 800.dp))

        assertFalse(isWithinAnchorEpsilon(799.49.dp, 800.dp))
        assertFalse(isWithinAnchorEpsilon(800.51.dp, 800.dp))
        assertFalse(isWithinAnchorEpsilon(788.dp, 800.dp))
        assertFalse(isWithinAnchorEpsilon(96.dp, 800.dp))
    }
}
