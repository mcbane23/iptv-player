package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.domain.ChannelRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Svi podaci u testovima su izmišljeni. */
class LiveFavoriteMatchTest {
    private fun source(name: String, addedAt: Long = 0, sectionId: Long? = null, playlistId: Long = 1) =
        LiveFavoriteSource(playlistId, "a-$name", addedAt, sectionId, name, ChannelRules.variantKey(name))

    private fun candidate(name: String, sortOrder: Int = 0) =
        LiveFavoriteCandidate("b-$name-$sortOrder", name, ChannelRules.variantKey(name), sortOrder)

    @Test
    fun `same channel ignores quality and country prefix`() {
        assertTrue(sameLiveChannel(ChannelRules.variantKey("UK: Brza Formula FHD"), ChannelRules.variantKey("Brza Formula HD")))
        assertTrue(sameLiveChannel(ChannelRules.variantKey("RS| Arena Uno"), ChannelRules.variantKey("RS: ARENA UNO 4K")))
    }

    @Test
    fun `different countries are different channels`() {
        assertFalse(sameLiveChannel(ChannelRules.variantKey("RS: Arena Uno"), ChannelRules.variantKey("HR: Arena Uno")))
    }

    @Test
    fun `different names are different channels`() {
        assertFalse(sameLiveChannel(ChannelRules.variantKey("Brza Formula"), ChannelRules.variantKey("Brza Formula 2")))
        assertFalse(sameLiveChannel("|", "|"))
    }

    @Test
    fun `adds one version, preferring the same name`() {
        val adds = liveFavoritesToAdd(
            ownKeys = emptyList(),
            foreign = listOf(source("Brza Formula HD", sectionId = 7)),
            candidates = listOf(candidate("Brza Formula FHD", 1), candidate("Brza Formula HD", 2), candidate("Nešto drugo", 0)),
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
            listOf(candidate("Brza Formula HD", 1), candidate("Brza Formula FHD", 5)),
        )
        assertEquals("Brza Formula FHD", sameQuality.single().second.name)
        val first = liveFavoritesToAdd(
            emptyList(),
            listOf(source("Brza Formula 4K")),
            listOf(candidate("Brza Formula HD", 3), candidate("Brza Formula FHD", 1)),
        )
        assertEquals("Brza Formula FHD", first.single().second.name)
    }

    @Test
    fun `skips channels the list already has as favorite`() {
        val adds = liveFavoritesToAdd(
            ownKeys = listOf(ChannelRules.variantKey("Brza Formula SD")),
            foreign = listOf(source("Brza Formula HD")),
            candidates = listOf(candidate("Brza Formula HD")),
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
            candidates = listOf(candidate("Brza Formula HD")),
        )
        assertEquals(1, adds.size)
        assertEquals(2L, adds[0].first.sectionId)
    }

    @Test
    fun `nothing to add without a match`() {
        assertTrue(liveFavoritesToAdd(emptyList(), listOf(source("Kanal Jedan")), listOf(candidate("Kanal Dva"))).isEmpty())
    }
}
