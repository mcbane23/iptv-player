package com.bane23.iptvplayer.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Svi podaci u testovima su izmišljeni. */
class VodCatalogStoreTest {

    private fun item(id: Long, name: String, tmdb: Long? = null, year: Int = 0, rating: String? = null, category: String? = null) =
        VodItem(id = id, name = name, poster = null, rating = rating, extension = "mkv", tmdbId = tmdb, year = year, categoryId = category)

    @Test
    fun `derived columns are computed once from the item`() {
        val row = vodItemEntity(7, "movie", 3, item(11, "SE - Izmišljena Šuma 4K (2020)", tmdb = 900, year = 2020, rating = "7.5"), "SE | Filmovi")
        assertEquals(3, row.position)
        assertEquals("se - izmisljena suma 4k (2020)", row.searchName)
        assertEquals(7.5, row.ratingValue, 0.0)
        assertTrue(row.ultraHd)
        assertEquals("SE", row.language)
        assertEquals("t900", row.groupKey)
    }

    @Test
    fun `item without tmdb id is grouped by cleaned name and year, like titleKey`() {
        val a = item(1, "EN - Izmišljeni Grad (2019)", year = 2019)
        val row = vodItemEntity(1, "movie", 0, a, null)
        assertNull(row.tmdbId)
        assertEquals(titleKey(listOf(a)), row.groupKey)
        assertFalse(row.ultraHd)
    }

    @Test
    fun `4K and language can come from the category name`() {
        val row = vodItemEntity(1, "movie", 0, item(1, "Izmišljeni Most"), "DE | 4K UHD")
        assertTrue(row.ultraHd)
        assertEquals("DE", row.language)
    }

    @Test
    fun `zero tmdb id counts as missing`() {
        val row = vodItemEntity(1, "series", 0, item(1, "Izmišljena Serija", tmdb = 0), null)
        assertNull(row.tmdbId)
        assertTrue(row.groupKey.startsWith("n"))
    }

    @Test
    fun `row converts back to the same list item`() {
        val original = item(5, "Izmišljeni", tmdb = 77, year = 2001, rating = "6.1", category = "12")
        assertEquals(original, vodItemEntity(1, "movie", 0, original, null).toVodItem())
    }

    @Test
    fun `signature changes when the list changes`() {
        val list = listOf(item(1, "A"), item(2, "B"))
        val same = catalogSignature(100, list)
        assertEquals(same, catalogSignature(100, listOf(item(1, "A"), item(2, "B"))))
        assertNotEquals(same, catalogSignature(101, list))
        assertNotEquals(same, catalogSignature(100, list.reversed()))
        assertNotEquals(same, catalogSignature(100, list + item(3, "C")))
    }

    @Test
    fun `items without a name are not grouped together`() {
        assertEquals("i7", groupKeyOf(7, null, "", 0))
        assertEquals("t9", groupKeyOf(7, 9, "", 0))
        assertEquals("nmatrix/1999", groupKeyOf(7, null, "matrix", 1999))
    }

    @Test
    fun `version groups fall back to the item itself`() {
        val a = item(1, "A")
        val b = item(2, "A")
        val groups = VersionGroups(mapOf(1L to listOf(a, b)))
        assertEquals(listOf(a, b), groups.versions(a))
        assertEquals(listOf(b), groups.versions(b))
    }

    @Test
    fun `items without tmdb join the first tmdb title with the same name and year`() {
        val rows = listOf(
            vodItemEntity(1, "movie", 0, item(1, "EN - Izmišljeni", tmdb = 50, year = 2001), null),
            vodItemEntity(1, "movie", 1, item(2, "SR - Izmišljeni", year = 2001), null),
            vodItemEntity(1, "movie", 2, item(3, "DE - Izmišljeni", year = 0), null),
            vodItemEntity(1, "movie", 3, item(4, "Izmišljeni", year = 1985), null),
            vodItemEntity(1, "movie", 4, item(5, "", year = 0), null),
        )
        val joined = joinNameGroups(rows).map { it.groupKey }
        assertEquals("t50", joined[0])
        assertEquals("t50", joined[1])
        assertEquals("t50", joined[2])
        assertEquals(rows[3].groupKey, joined[3])
        assertEquals("i5", joined[4])
    }
}
