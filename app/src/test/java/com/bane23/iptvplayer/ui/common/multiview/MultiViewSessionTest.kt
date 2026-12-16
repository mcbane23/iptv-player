package com.bane23.iptvplayer.ui.common.multiview

import com.bane23.iptvplayer.domain.Channel
import org.junit.Assert.assertEquals
import org.junit.Test

class MultiViewSessionTest {

    private fun channel(id: Long, key: String = "k$id") =
        Channel(id = id, playlistId = 1, categoryId = 1, name = "Kanal $id", logo = null, number = null, sortOrder = id.toInt(), stableKey = key)

    @Test
    fun addsToFirstEmptyTile() {
        val session = MultiViewSession()
        session.add(channel(1))
        session.add(channel(2))
        assertEquals(listOf(1L, 2L, null, null), session.channels.map { it?.id })
        assertEquals(2, session.count)
        assertEquals(1, session.active)
    }

    @Test
    fun fullTwoTilesSwitchToFour() {
        val session = MultiViewSession()
        session.add(channel(1))
        session.add(channel(2))
        session.add(channel(3))
        assertEquals(4, session.count)
        assertEquals(listOf(1L, 2L, 3L, null), session.channels.map { it?.id })
        assertEquals(2, session.active)
    }

    @Test
    fun fullFourTilesReplaceTileWithSound() {
        val session = MultiViewSession()
        (1L..4L).forEach { session.add(channel(it)) }
        session.save(session.channels, 4, active = 1)
        session.add(channel(5))
        assertEquals(listOf(1L, 5L, 3L, 4L), session.channels.map { it?.id })
        assertEquals(1, session.active)
    }

    @Test
    fun channelAlreadyShownOnlyGetsSound() {
        val session = MultiViewSession()
        session.add(channel(1))
        session.add(channel(2))
        // Isti kanal posle osvežavanja liste ima novi ID, ali isti stalni ključ.
        session.add(channel(10, key = "k1"))
        assertEquals(listOf(1L, 2L, null, null), session.channels.map { it?.id })
        assertEquals(0, session.active)
    }
}
