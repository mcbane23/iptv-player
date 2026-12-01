package com.bane23.iptvplayer.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenMarginTest {
    @Test
    fun `nothing stored means one percent`() {
        assertEquals(1, ScreenMargin.fromStored(null))
    }

    @Test
    fun `stored choice is kept`() {
        assertEquals(0, ScreenMargin.fromStored(0))
        assertEquals(5, ScreenMargin.fromStored(5))
        assertEquals(8, ScreenMargin.fromStored(8))
    }

    @Test
    fun `value that is not offered falls back to default`() {
        assertEquals(ScreenMargin.DEFAULT, ScreenMargin.fromStored(7))
        assertEquals(ScreenMargin.DEFAULT, ScreenMargin.fromStored(50))
        assertEquals(ScreenMargin.DEFAULT, ScreenMargin.fromStored(-1))
    }
}
