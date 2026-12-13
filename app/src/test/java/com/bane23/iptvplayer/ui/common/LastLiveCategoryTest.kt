package com.bane23.iptvplayer.ui.common

import com.bane23.iptvplayer.data.repo.LockRepository
import com.bane23.iptvplayer.domain.Category
import com.bane23.iptvplayer.domain.ChannelGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastLiveCategoryTest {

    private val news = Category(id = 5, name = "Vesti", channelCount = 2)
    private val sport = Category(id = 9, name = "Sport", channelCount = 4)

    @Test
    fun `a picked category is remembered right away`() {
        val memory = LiveCategoryMemory(startedWith = ChannelGroups.RECENT)
        assertEquals(sport.id, memory.changed(sport.id))
    }

    @Test
    fun `the group the screen started with is not written again`() {
        val memory = LiveCategoryMemory(startedWith = sport.id)
        assertNull(memory.changed(sport.id))
        assertEquals(news.id, memory.changed(news.id))
        assertNull(memory.changed(news.id))
        assertEquals(sport.id, memory.changed(sport.id))
    }

    @Test
    fun `remembered category opens after restart even when ids changed on refresh`() {
        val token = LastLiveCategory.token(sport.id, listOf(news, sport))
        val refreshed = listOf(news.copy(id = 105), sport.copy(id = 109))
        assertEquals(109L, LastLiveCategory.resolve(token, refreshed, hasRecent = true))
    }

    @Test
    fun `remembered category is found while it is locked`() {
        val token = LastLiveCategory.token(sport.id, listOf(sport))
        val locked = listOf(sport.copy(id = 12, name = LockRepository.LOCK_MARK + sport.name, locked = true))
        assertEquals(12L, LastLiveCategory.resolve(token, locked, hasRecent = true))
        assertEquals(token, LastLiveCategory.token(12, locked))
    }

    @Test
    fun `recent opens only when it was the last group and still has channels`() {
        val token = LastLiveCategory.token(ChannelGroups.RECENT, emptyList())
        assertEquals(ChannelGroups.RECENT, LastLiveCategory.resolve(token, listOf(news), hasRecent = true))
        assertNull(LastLiveCategory.resolve(token, listOf(news), hasRecent = false))
    }
}
