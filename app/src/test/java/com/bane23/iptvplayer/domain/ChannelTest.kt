package com.bane23.iptvplayer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelTest {

    private fun channel(start: Long?, stop: Long?) = Channel(
        id = 1,
        playlistId = 1,
        categoryId = null,
        name = "Test kanal",
        logo = null,
        number = null,
        sortOrder = 0,
        nowTitle = "Emisija",
        nowStartMs = start,
        nowStopMs = stop,
    )

    @Test
    fun progressIsShareOfProgramThatPassed() {
        assertEquals(0.25f, channel(1_000, 5_000).nowProgress(2_000)!!, 0.0001f)
    }

    @Test
    fun progressStaysBetweenZeroAndOne() {
        assertEquals(0f, channel(1_000, 5_000).nowProgress(500)!!, 0f)
        assertEquals(1f, channel(1_000, 5_000).nowProgress(9_000)!!, 0f)
    }

    @Test
    fun noProgressWithoutGuideOrWithBrokenTimes() {
        assertNull(channel(null, null).nowProgress(2_000))
        assertNull(channel(5_000, 5_000).nowProgress(5_000))
    }

    @Test
    fun `next is first programme starting after now even when programmes overlap`() {
        fun p(start: Long, stop: Long, title: String) = Program(start, stop, title, null)
        val upcoming = listOf(
            p(1_000, 9_000, "Stara emisija sa predugim krajem"),
            p(1_500, 3_000, "Odela"),
            p(3_000, 5_000, "Smrtonosnih 60"),
        )
        val result = nowNextOf(upcoming, nowMs = 2_000)
        assertEquals("Odela", result.now?.title)
        assertEquals("Smrtonosnih 60", result.next?.title)
    }

    @Test
    fun `nothing on now keeps next`() {
        val result = nowNextOf(listOf(Program(5_000, 6_000, "Kasnije", null)), nowMs = 2_000)
        assertNull(result.now)
        assertEquals("Kasnije", result.next?.title)
    }
}
