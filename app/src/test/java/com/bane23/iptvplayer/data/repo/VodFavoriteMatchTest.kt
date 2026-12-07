package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.data.db.VodFavoriteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Svi podaci u testovima su izmišljeni. */
class VodFavoriteMatchTest {
    private fun item(id: Long, name: String, tmdbId: Long? = null, year: Int = 0) =
        VodItem(id = id, name = name, poster = null, rating = null, extension = null, tmdbId = tmdbId, year = year)

    private fun favorite(playlistId: Long, itemId: Long, name: String, tmdbId: Long? = null, year: Int = 0, addedAt: Long = 0) =
        VodFavoriteEntity(
            playlistId = playlistId,
            kind = "series",
            itemId = itemId,
            name = name,
            poster = null,
            extension = null,
            addedAt = addedAt,
            tmdbId = tmdbId,
            year = year,
        )

    @Test
    fun `name key drops language tag, year and quality`() {
        assertEquals("zlatnapeskara", favoriteNameKey("EN - Zlatna peskara (2019)"))
        assertEquals("zlatnapeskara", favoriteNameKey("[EX-YU] Zlatna Peskara 2019"))
        assertEquals("zlatnapeskara", favoriteNameKey("4K-SRB: Zlatna peskara HD"))
        assertEquals("zlatnapeskara", favoriteNameKey("Zlatna peskara"))
    }

    @Test
    fun `name key keeps hyphenated titles`() {
        assertEquals("mravcovek", favoriteNameKey("Mrav-Čovek").let { it.replace("č", "c") })
        assertEquals("ab", favoriteNameKey("a-b"))
    }

    @Test
    fun `tmdb decides when both sides have it`() {
        assertTrue(sameTitle(5, "Jedno", 0, 5, "Sasvim drugo", 0))
        assertFalse(sameTitle(5, "Isto ime", 0, 6, "Isto ime", 0))
    }

    @Test
    fun `without tmdb the name and year decide`() {
        assertTrue(sameTitle(null, "EN - Tiha reka", 2020, 7, "SRB | Tiha reka", 2020))
        assertTrue(sameTitle(null, "Tiha reka", 0, null, "EN - Tiha reka (2020)", 2020))
        assertFalse(sameTitle(null, "Tiha reka", 2018, null, "Tiha reka", 2020))
        assertFalse(sameTitle(null, "Tiha reka", 0, null, "Brza reka", 0))
        assertFalse(sameTitle(null, "2020", 0, null, "(2020)", 0))
    }

    @Test
    fun `favorites of another list are found by tmdb or name`() {
        val foreign = listOf(
            favorite(1, 11, "EN - Tiha reka", tmdbId = 100),
            favorite(1, 12, "EN - Plava kuća"),
            favorite(1, 13, "EN - Nema je ovde", tmdbId = 300),
        )
        val catalog = listOf(
            item(21, "Tiha reka (S)", tmdbId = 100),
            item(22, "SRB - Plava kuća", tmdbId = 200),
            item(23, "Nešto treće", tmdbId = 400),
        )
        val adds = favoritesToAdd(own = emptyList(), foreign = foreign, catalog = catalog)
        assertEquals(listOf(11L to 21L, 12L to 22L), adds.map { (f, i) -> f.itemId to i.id })
    }

    @Test
    fun `favorites already in this list are not added again`() {
        val own = listOf(favorite(2, 21, "Tiha reka", tmdbId = 100))
        val foreign = listOf(favorite(1, 11, "EN - Tiha reka", tmdbId = 100), favorite(3, 31, "Tiha reka", tmdbId = 100))
        val catalog = listOf(item(21, "Tiha reka", tmdbId = 100), item(22, "DE - Tiha reka", tmdbId = 100))
        assertTrue(favoritesToAdd(own, foreign, catalog).isEmpty())
    }

    @Test
    fun `same title from two lists is added once`() {
        val foreign = listOf(favorite(1, 11, "Tiha reka", tmdbId = 100), favorite(3, 31, "EN - Tiha reka", tmdbId = 100))
        val catalog = listOf(item(21, "Tiha reka", tmdbId = 100))
        assertEquals(listOf(21L), favoritesToAdd(emptyList(), foreign, catalog).map { it.second.id })
    }

    @Test
    fun `version with the same name, then english, is chosen`() {
        val catalog = listOf(
            item(21, "DE - Tiha reka", tmdbId = 100),
            item(22, "EN - Tiha reka", tmdbId = 100),
            item(23, "SRB - Tiha reka", tmdbId = 100),
        )
        val sameName = favoritesToAdd(emptyList(), listOf(favorite(1, 11, "SRB - Tiha reka", tmdbId = 100)), catalog)
        assertEquals(23L, sameName.single().second.id)
        val english = favoritesToAdd(emptyList(), listOf(favorite(1, 11, "IT - Tiha reka", tmdbId = 100)), catalog)
        assertEquals(22L, english.single().second.id)
    }
}
