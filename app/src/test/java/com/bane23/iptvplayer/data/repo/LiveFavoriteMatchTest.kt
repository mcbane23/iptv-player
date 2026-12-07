package com.bane23.iptvplayer.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Svi podaci u testovima su izmišljeni. */
class LiveFavoriteMatchTest {
    private fun key(name: String, country: String? = null) = liveFavoriteKey(name, country)

    private fun source(name: String, addedAt: Long = 0, sectionId: Long? = null, playlistId: Long = 1) =
        LiveFavoriteSource(playlistId, "a-$name", addedAt, sectionId, name, key(name))

    private fun candidates(vararg names: Pair<String, Int>) =
        names.map { (name, order) -> LiveFavoriteCandidate("b-$name-$order", name, key(name), order) }.byBase()

    @Test
    fun `same channel ignores quality and country prefix`() {
        assertTrue(sameLiveChannel(key("UK: Brza Formula FHD"), key("Brza Formula HD")))
        assertTrue(sameLiveChannel(key("RS| Arena Uno"), key("SR: ARENA UNO 4K")))
    }

    @Test
    fun `ignores provider prefix and everything in brackets`() {
        assertEquals("|BRZI SPORT 1", key("BRZI SPORT 1 (UHD/4K) [NOWTV}"))
        assertEquals("|BRZI SPORT 1", key("NOW: BRZI SPORT 1 HD"))
        assertTrue(sameLiveChannel(key("BRZI SPORT 1 (UHD/4K) [NOWTV}", "GB"), key("NOW: BRZI SPORT 1 ᴴᴰ")))
    }

    @Test
    fun `ignores raised vip and raw marks`() {
        assertTrue(sameLiveChannel(key("SR: KANAL JEDAN ᵛᴵᴾ ᴿᴬᵂ"), key("RS| KANAL JEDAN")))
        assertTrue(sameLiveChannel(key("SR: KANAL JEDANᵛᴵᴾ"), key("RS| KANAL JEDAN")))
    }

    @Test
    fun `different countries are different channels`() {
        assertFalse(sameLiveChannel(key("RS: Arena Uno"), key("HR: Arena Uno")))
    }

    @Test
    fun `different names are different channels`() {
        assertFalse(sameLiveChannel(key("Brza Formula"), key("Brza Formula 2")))
        assertFalse(sameLiveChannel(key("(samo zagrada)"), key("[druga]")))
    }

    @Test
    fun `adds one version, preferring the same name`() {
        val adds = liveFavoritesToAdd(
            ownKeys = emptyList(),
            foreign = listOf(source("Brza Formula HD", sectionId = 7)),
            byBase = candidates("Brza Formula FHD" to 1, "Brza Formula HD" to 2, "Nešto drugo" to 0),
        )
        assertEquals(1, adds.size)
        assertEquals("Brza Formula HD", adds[0].second.name)
        assertEquals(7L, adds[0].first.sectionId)
    }

    @Test
    fun `prefers the same quality, then the first in the list`() {
        val sameQuality = liveFavoritesToAdd(
            emptyList(),
            listOf(source("UK: Brza Formula FHD")),
            candidates("Brza Formula HD" to 1, "Brza Formula FHD" to 5),
        )
        assertEquals("Brza Formula FHD", sameQuality.single().second.name)
        val first = liveFavoritesToAdd(
            emptyList(),
            listOf(source("Brza Formula 4K")),
            candidates("Brza Formula HD" to 3, "Brza Formula FHD" to 1),
        )
        assertEquals("Brza Formula FHD", first.single().second.name)
    }

    @Test
    fun `skips channels the list already has as favorite`() {
        val adds = liveFavoritesToAdd(
            ownKeys = listOf(key("Brza Formula SD")),
            foreign = listOf(source("Brza Formula HD")),
            byBase = candidates("Brza Formula HD" to 0),
        )
        assertTrue(adds.isEmpty())
    }

    @Test
    fun `two versions favorite elsewhere add one channel, newest section wins`() {
        val adds = liveFavoritesToAdd(
            ownKeys = emptyList(),
            foreign = listOf(
                source("Brza Formula HD", addedAt = 1, sectionId = 1),
                source("Brza Formula FHD", addedAt = 2, sectionId = 2, playlistId = 3),
            ),
            byBase = candidates("Brza Formula HD" to 0),
        )
        assertEquals(1, adds.size)
        assertEquals(2L, adds[0].first.sectionId)
    }

    @Test
    fun `nothing to add without a match`() {
        assertTrue(liveFavoritesToAdd(emptyList(), listOf(source("Kanal Jedan")), candidates("Kanal Dva" to 0)).isEmpty())
    }
}
