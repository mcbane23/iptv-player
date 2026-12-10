package com.bane23.iptvplayer.ui.common

import com.bane23.iptvplayer.data.db.ProgramHit
import org.junit.Assert.assertEquals
import org.junit.Test

class ProgramHitGroupsTest {
    private fun hit(title: String, channel: String, start: Long) =
        ProgramHit(channelId = channel.hashCode().toLong(), channelName = channel, playlistId = 1, stableKey = channel, startMs = start, stopMs = start + 60, title = title)

    @Test
    fun sameTitleGoesIntoOneGroup() {
        val groups = groupProgramHits(
            listOf(hit("World Today", "A", 100), hit("Night Desk", "B", 50), hit("world today ", "C", 10)),
            now = 0,
        )
        assertEquals(listOf("World Today", "Night Desk"), groups.map { it.title })
        assertEquals(listOf("C", "A"), groups[0].hits.map { it.channelName })
    }

    @Test
    fun onAirHitsComeFirst() {
        val groups = groupProgramHits(
            listOf(hit("News", "Later", 200), hit("News", "Now", 90), hit("News", "Earlier", 50)),
            now = 100,
        )
        assertEquals(listOf("Earlier", "Now", "Later"), groups.single().hits.map { it.channelName })
    }
}
