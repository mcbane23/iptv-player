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

class SpeedOfTest {
    @Test
    fun `speed from bytes per second`() {
        val result = ListCheckRepository.speedOf(120, listOf(1_000_000L, 2_000_000L, 3_000_000L), live = false)!!
        assertEquals(16.0, result.averageMbps, 0.001)
        assertEquals(8.0, result.minMbps, 0.001)
        assertEquals(24.0, result.maxMbps, 0.001)
        assertEquals(120L, result.latencyMs)
    }

    @Test
    fun `no data means no result`() {
        assertEquals(null, ListCheckRepository.speedOf(0, emptyList(), live = true))
    }
}
