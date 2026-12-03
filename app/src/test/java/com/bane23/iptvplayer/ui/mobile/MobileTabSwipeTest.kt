package com.bane23.iptvplayer.ui.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class MobileTabSwipeTest {

    @Test
    fun swipeLeftOrUpGoesToNextSection() {
        assertEquals(1, swipeStep(-100f, 50f))
        assertEquals(1, swipeStep(-50f, 50f))
    }

    @Test
    fun swipeRightOrDownGoesToPreviousSection() {
        assertEquals(-1, swipeStep(100f, 50f))
    }

    @Test
    fun shortSwipeChangesNothing() {
        assertEquals(0, swipeStep(-49f, 50f))
        assertEquals(0, swipeStep(20f, 50f))
    }

    @Test
    fun neighborStopsAtEnds() {
        assertEquals(1, neighborIndex(0, 5, 1))
        assertEquals(0, neighborIndex(0, 5, -1))
        assertEquals(4, neighborIndex(4, 5, 1))
        assertEquals(3, neighborIndex(4, 5, -1))
    }

    @Test
    fun unknownSectionStaysPut() {
        assertEquals(-1, neighborIndex(-1, 5, 1))
        assertEquals(0, neighborIndex(0, 0, 1))
    }
}
