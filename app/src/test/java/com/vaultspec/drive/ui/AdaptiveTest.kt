package com.vaultspec.drive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveTest {
    @Test fun phonePortraitHasTheBottomBarAndOnePane() {
        val l = layoutFor(411f, null, 2.625f)
        assertEquals(Nav.Bar, l.nav)
        assertFalse(l.twoPane)
        assertNull(l.split)
    }

    @Test fun smallTabletPortraitHasTheRailAndOnePane() {
        val l = layoutFor(800f, null, 2f)
        assertEquals(Nav.Rail, l.nav)
        assertFalse(l.twoPane)
    }

    @Test fun phoneLandscapeAndTabletsOpenFilesBesideTheList() {
        val l = layoutFor(915f, null, 2.625f)
        assertEquals(Nav.Rail, l.nav)
        assertTrue(l.twoPane)
        val s = l.split!!
        // 915 − 88 = 827 right of the rail; the pane takes 42% (347) raised to its 360 minimum
        assertEquals(827f - 360f, s.listWidth, 0.01f)
        assertEquals(0f, s.gap, 0.01f)
    }

    @Test fun wideTabletsGetTheSidebarAndACappedPane() {
        val l = layoutFor(1600f, null, 2f)
        assertEquals(Nav.Sidebar, l.nav)
        assertEquals(1600f - SIDEBAR_WIDTH - 560f, l.split!!.listWidth, 0.01f)
    }

    @Test fun aBookHingeSplitsThePanesAtTheHinge() {
        // A two-screen device: 1114 px per screen, an 84 px hinge, density 2.5 → hinge from 445.6 dp to 479.2 dp
        val hinge = Hinge(vertical = true, halfOpened = true, separating = true, left = 1114, top = 0, right = 1198, bottom = 1350)
        val l = layoutFor(904f, hinge, 2.5f)
        assertTrue(l.twoPane)
        val s = l.split!!
        assertEquals(1114 / 2.5f - RAIL_WIDTH, s.listWidth, 0.01f)
        assertEquals(84 / 2.5f, s.gap, 0.01f)
        assertNull(l.tabletop)
    }

    @Test fun aHalfOpenFoldSplitsEvenBelowTheTabletWidth() {
        // An unfolded foldable in portrait, held like a book: 700 dp wide, fold in the middle (no width)
        val hinge = Hinge(vertical = true, halfOpened = true, separating = false, left = 1225, top = 0, right = 1225, bottom = 2200)
        val l = layoutFor(700f, hinge, 3.5f)
        assertTrue(l.twoPane)
        assertEquals(350f - RAIL_WIDTH, l.split!!.listWidth, 0.01f)
    }

    @Test fun aFlatFoldDoesNotSplit() {
        val hinge = Hinge(vertical = true, halfOpened = false, separating = false, left = 1225, top = 0, right = 1225, bottom = 2200)
        val l = layoutFor(700f, hinge, 3.5f)
        assertFalse(l.twoPane)
    }

    @Test fun aHingeTooNearTheEdgeFallsBackToTheUsualSplit() {
        val hinge = Hinge(vertical = true, halfOpened = true, separating = true, left = 500, top = 0, right = 500, bottom = 2000)
        val l = layoutFor(1000f, hinge, 2f)
        assertTrue(l.twoPane)
        assertEquals(0f, l.split!!.gap, 0.01f)
    }

    @Test fun tabletopKeepsThePhotoAboveTheFold() {
        val hinge = Hinge(vertical = false, halfOpened = true, separating = false, left = 0, top = 1100, right = 1800, bottom = 1100)
        val l = layoutFor(700f, hinge, 2.5f)
        assertNotNull(l.tabletop)
        // The preview area starts 150 px down and is 2000 px tall: 950 px above the fold
        val split = tabletopSplit(l.tabletop, 150f, 2000f)!!
        assertEquals(950f, split.first, 0.01f)
        assertEquals(0f, split.second, 0.01f)
    }

    @Test fun tabletopNeedsRoomOnBothSides() {
        val hinge = Hinge(vertical = false, halfOpened = true, separating = false, left = 0, top = 300, right = 1800, bottom = 300)
        assertNull(tabletopSplit(hinge, 150f, 2000f))
        assertNull(tabletopSplit(null, 0f, 2000f))
    }
}
