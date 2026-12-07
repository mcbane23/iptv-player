package com.bane23.iptvplayer.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Svi podaci u testovima su izmišljeni. */
class VodVersionsTest {
    private fun item(id: Long, name: String, tmdbId: Long? = null, year: Int = 0, category: String? = null) =
        VodItem(id = id, name = name, poster = null, rating = null, extension = null, tmdbId = tmdbId, year = year, categoryId = category)

    private val catalog = listOf(
        item(1, "EN - Ledena obala", tmdbId = 500, year = 2023),
        item(2, "SE - Ledena obala", tmdbId = 500, year = 2023),
        item(3, "4K-EN - Ledena obala", tmdbId = 500, year = 2023),
        item(4, "PL - Ledena obala (2023)", year = 2023),
        item(5, "EN - Tiha luka", tmdbId = 600),
        item(6, "EN - Noćni voz", year = 2019),
        item(7, "DE - Noćni voz", year = 2019),
        item(8, "EN - Noćni voz", year = 1990),
    )

    @Test
    fun `versions are found by tmdb and by name and year`() {
        val index = VersionIndex(catalog)
        assertEquals(listOf(1L, 2L, 3L, 4L), index.versions(catalog[1]).map { it.id })
        // Stavka bez TMDB ID-ja ide u grupu stavke sa njim istog naziva i godine.
        assertEquals(listOf(1L, 2L, 3L, 4L), index.versions(catalog[3]).map { it.id })
        assertEquals(listOf(5L), index.versions(catalog[4]).map { it.id })
        // Isti naziv, druga godina: drugi film.
        assertEquals(listOf(6L, 7L), index.versions(catalog[6]).map { it.id })
        assertEquals(listOf(8L), index.versions(catalog[7]).map { it.id })
    }

    @Test
    fun `title key uses tmdb, else name and year`() {
        val index = VersionIndex(catalog)
        assertEquals("t500", index.key(catalog[3]))
        assertEquals(index.key(catalog[5]), index.key(catalog[6]))
        assertTrue(index.key(catalog[5]) != index.key(catalog[7]))
    }

    @Test
    fun `language and quality of a version`() {
        assertEquals(ENGLISH, versionLanguage("UK - Ledena obala", null))
        assertEquals("SE", versionLanguage("SE - Ledena obala", null))
        assertEquals("SE", versionLanguage("SWE: Ledena obala", null))
        assertEquals("EXYU", versionLanguage("[EX-YU] Ledena obala", null))
        assertEquals("PL", versionLanguage("Ledena obala", "PL - Serije"))
        assertNull(versionLanguage("Ledena obala", "Drama"))
        assertTrue(isUltraHd("4K-EN - Ledena obala", null))
        assertTrue(isUltraHd("Ledena obala", "UHD filmovi"))
        assertFalse(isUltraHd("EN - Ledena obala", "Drama"))
    }

    @Test
    fun `remembered version wins, then played, then settings, then english`() {
        val versions = catalog.take(4)
        assertEquals(2L, chooseVersion("t500", versions, VersionPrefs(picks = mapOf("t500" to 2L)), playedHere = setOf(4L)).id)
        assertEquals(4L, chooseVersion("t500", versions, VersionPrefs(), playedHere = setOf(4L)).id)
        assertEquals(2L, chooseVersion("t500", versions, VersionPrefs(language = "SE")).id)
        assertEquals(1L, chooseVersion("t500", versions, VersionPrefs()).id)
        assertEquals(3L, chooseVersion("t500", versions, VersionPrefs(prefer4k = true)).id)
        // Jezika iz podešavanja nema: engleska.
        assertEquals(1L, chooseVersion("t500", versions, VersionPrefs(language = "FR")).id)
        // Zapamćena verzija koje više nema se ne računa.
        assertEquals(1L, chooseVersion("t500", versions, VersionPrefs(picks = mapOf("t500" to 99L))).id)
    }

    @Test
    fun `one card per title keeps the first position and all version ids`() {
        val index = VersionIndex(catalog)
        val hits = listOf(catalog[1], catalog[4], catalog[3], catalog[0])
        val merged = mergeVersions(hits, index) { _, versions -> versions.first() }
        assertEquals(listOf(1L, 5L), merged.map { it.id })
        assertEquals(listOf(1L, 2L, 3L, 4L), merged[0].versions)
        assertEquals(emptyList<Long>(), merged[1].versions)
    }

    @Test
    fun `without the catalog only versions in the list are merged`() {
        val favorites = listOf(item(2, "SE - Ledena obala", tmdbId = 500), item(5, "EN - Tiha luka", tmdbId = 600), item(1, "EN - Ledena obala", tmdbId = 500))
        val merged = mergeVersions(favorites, null) { _, versions -> versions.last() }
        assertEquals(listOf(1L, 5L), merged.map { it.id })
        assertEquals(listOf(2L, 1L), merged[0].versions)
    }
}
