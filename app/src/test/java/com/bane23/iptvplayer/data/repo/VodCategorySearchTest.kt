package com.bane23.iptvplayer.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class VodCategorySearchTest {
    private fun item(id: Long, name: String) = VodItem(id = id, name = name, poster = null, rating = null, extension = "mp4")

    private val items = listOf(
        item(1, "Noćna smena"),
        item(2, "Tiha obala"),
        item(3, "Prva NOC"),
        item(4, "Đurđevdan u gradu"),
    )

    private fun ids(query: String) = searchVodItems(items, query).map { it.id }

    @Test
    fun `blank query returns the same list`() {
        assertSame(items, searchVodItems(items, "  "))
    }

    @Test
    fun `case and accents are ignored and order is kept`() {
        assertEquals(listOf(1L, 3L), ids("noć"))
        assertEquals(listOf(1L, 3L), ids("NOC"))
    }

    @Test
    fun `dj matches the letter dj`() {
        assertEquals(listOf(4L), ids("djurdj"))
        assertEquals(listOf(4L), ids("đurđ"))
    }

    @Test
    fun `no match gives an empty list`() {
        assertEquals(emptyList<Long>(), ids("xyz"))
    }
}
