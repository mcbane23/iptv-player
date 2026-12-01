package com.bane23.iptvplayer.data.repo

import org.junit.Assert.assertEquals
import org.junit.Test

class ListCheckLevelsTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `server speed`() {
        assertEquals(CheckLevel.OK, ListCheckRepository.serverLevel(140))
        assertEquals(CheckLevel.WARN, ListCheckRepository.serverLevel(2_000))
    }

    @Test
    fun `stream speed`() {
        assertEquals(CheckLevel.OK, ListCheckRepository.streamLevel(900))
        assertEquals(CheckLevel.WARN, ListCheckRepository.streamLevel(2_800))
        assertEquals(CheckLevel.FAIL, ListCheckRepository.streamLevel(null))
    }

    @Test
    fun `guide coverage`() {
        val full = ListStats(channels = 100, movies = null, series = null, guideUntil = now + day, guideChannels = 90)
        assertEquals(CheckLevel.OK, ListCheckRepository.guideLevel(full))
        assertEquals(90, full.guidePercent)
        assertEquals(10, full.withoutGuide)
        assertEquals(CheckLevel.WARN, ListCheckRepository.guideLevel(full.copy(guideChannels = 30)))
        assertEquals(CheckLevel.FAIL, ListCheckRepository.guideLevel(full.copy(guideUntil = null)))
        assertEquals(CheckLevel.FAIL, ListCheckRepository.guideLevel(full.copy(guideChannels = 0)))
    }

    @Test
    fun `empty list has no percent`() {
        val empty = ListStats(channels = 0, movies = null, series = null, guideUntil = null, guideChannels = 0)
        assertEquals(0, empty.guidePercent)
        assertEquals(0, empty.withoutGuide)
    }

    @Test
    fun `account state`() {
        assertEquals(CheckLevel.OK, ListCheckRepository.accountLevel(true, "Active", now + 30 * day, now))
        assertEquals(CheckLevel.OK, ListCheckRepository.accountLevel(true, "Active", null, now))
        assertEquals(CheckLevel.WARN, ListCheckRepository.accountLevel(true, "Active", now + 3 * day, now))
        assertEquals(CheckLevel.FAIL, ListCheckRepository.accountLevel(true, "Expired", null, now))
        assertEquals(CheckLevel.FAIL, ListCheckRepository.accountLevel(true, "Active", now - day, now))
        assertEquals(CheckLevel.FAIL, ListCheckRepository.accountLevel(false, null, null, now))
    }
}
