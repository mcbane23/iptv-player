package com.bane23.iptvplayer.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Izmišljeni filmovi; proverava da zaključan sadržaj ne promakne u spiskove (Početna, pretraga). */
class LockedVodTest {
    private fun item(id: Long, category: String? = null, versions: List<Long> = emptyList()) =
        VodItem(id = id, name = "Film $id", poster = null, rating = null, extension = "mkv", categoryId = category, versions = versions)

    @Test
    fun `locked category ids are read per playlist and kind`() {
        val keys = setOf(
            LockRepository.vodKey(1, false, "7"),
            LockRepository.vodKey(1, false, "8"),
            LockRepository.vodKey(1, true, "9"),
            LockRepository.vodKey(2, false, "10"),
            LockRepository.liveKey(1, "Kategorija A"),
            LockRepository.itemKey(LockRepository.KIND_MOVIE, 1, "11"),
        )
        assertEquals(setOf("7", "8"), LockRepository.vodCategoryIds(keys, 1, series = false))
        assertEquals(setOf("9"), LockRepository.vodCategoryIds(keys, 1, series = true))
        assertEquals(setOf("10"), LockRepository.vodCategoryIds(keys, 2, series = false))
    }

    @Test
    fun `nothing locked keeps the same list`() {
        val list = listOf(item(1), item(2))
        assertSame(list, withoutLockedItems(list, LockedVod.NONE))
    }

    @Test
    fun `items with a locked id are removed`() {
        val list = listOf(item(1, "5"), item(2, "5"), item(3, "6"))
        val shown = withoutLockedItems(list, LockedVod(ids = setOf(2), categoryIds = emptySet()))
        assertEquals(listOf(1L, 3L), shown.map { it.id })
    }

    @Test
    fun `items listed under a locked category are removed even if its own list did not return them`() {
        val list = listOf(item(1, "5"), item(2, "7"), item(3), item(4, "7"))
        val shown = withoutLockedItems(list, LockedVod(ids = emptySet(), categoryIds = setOf("7")))
        assertEquals(listOf(1L, 3L), shown.map { it.id })
    }

    @Test
    fun `locked versions drop out of a merged card`() {
        val list = listOf(
            item(1, "5", versions = listOf(1, 2, 3)),
            item(4, "5", versions = listOf(4, 5)),
            item(6, "5", versions = listOf(6, 7)),
        )
        val shown = withoutLockedItems(list, LockedVod(ids = setOf(2, 5, 6), categoryIds = emptySet()))
        assertEquals(listOf(1L, 4L), shown.map { it.id })
        assertEquals(listOf(1L, 3L), shown[0].versionIds)
        assertEquals(listOf(4L), shown[1].versionIds)
    }

    @Test
    fun `channel locks hide locked categories and single channels`() {
        val locks = ChannelLocks(
            categoryIds = setOf(40L),
            channelKeys = setOf(LockRepository.itemKey(LockRepository.KIND_CHANNEL, 1, "kanal-b")),
        )
        assertTrue(locks.hides(1, 40, "kanal-a"))
        assertTrue(locks.hides(1, 41, "kanal-b"))
        assertFalse(locks.hides(2, 41, "kanal-b"))
        assertFalse(locks.hides(1, null, "kanal-c"))
        assertTrue(ChannelLocks.NONE.isEmpty)
    }
}
