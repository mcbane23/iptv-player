package com.bane23.iptvplayer.ui.common.player

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatLengthTest {
    @Test
    fun hoursAndMinutes() = assertEquals("1 h 58 min", formatLength((1 * 3600 + 58 * 60) * 1000L))

    @Test
    fun wholeHours() = assertEquals("2 h", formatLength(2 * 3600 * 1000L))

    @Test
    fun minutesOnly() = assertEquals("45 min", formatLength(45 * 60 * 1000L + 30_000L))

    @Test
    fun underAMinute() = assertEquals("45 s", formatLength(45_000L))

    @Test
    fun negativeIsZero() = assertEquals("0 s", formatLength(-5_000L))
}
