package com.bane23.iptvplayer.ui.common

import com.bane23.iptvplayer.domain.ChannelGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveStartGroupTest {

    @Test
    fun `app start opens recently watched when there are any`() {
        assertEquals(ChannelGroups.RECENT, LiveStartGroup.of(recentCount = 3, favoriteCount = 5))
    }

    @Test
    fun `without recent channels favorites open, then all channels`() {
        assertEquals(ChannelGroups.FAVORITES, LiveStartGroup.of(recentCount = 0, favoriteCount = 2))
        assertEquals(ChannelGroups.ALL, LiveStartGroup.of(recentCount = 0, favoriteCount = 0))
    }

    @Test
    fun `a picked group is remembered once and the starting group is not`() {
        val memory = LiveCategoryMemory(startedWith = ChannelGroups.RECENT)
        assertNull(memory.changed(ChannelGroups.RECENT))
        assertEquals(9L, memory.changed(9L))
        assertNull(memory.changed(9L))
        assertEquals(ChannelGroups.ALL, memory.changed(ChannelGroups.ALL))
    }
}
