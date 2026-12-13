package com.bane23.iptvplayer.data.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {

    @Test
    fun `normalize drops case and marks`() {
        assertEquals("sasa i djordje", SearchText.normalize("  Šaša i Đorđe "))
    }

    @Test
    fun `one wrong letter still matches`() {
        assertTrue(SearchText.near("planeta zemlja", "planrta"))
    }

    @Test
    fun `one missing letter still matches`() {
        assertTrue(SearchText.near("planeta zemlja", "plneta"))
    }

    @Test
    fun `one extra letter still matches`() {
        assertTrue(SearchText.near("planeta zemlja", "plaaneta"))
    }

    @Test
    fun `two wrong letters do not match`() {
        assertFalse(SearchText.near("planeta zemlja", "plxnxta"))
    }

    @Test
    fun `short queries need an exact match`() {
        assertFalse(SearchText.near("vesti", "best"))
    }

    @Test
    fun `exact results come before close ones`() {
        val items = listOf("planina" to 1, "planeta dva" to 2, "plameta" to 3, "more" to 4, "planeta" to 5)
        assertEquals(listOf(2, 5, 3), SearchText.search(items, "planeta", limit = 10))
    }

    @Test
    fun `limit counts exact and close results together`() {
        val items = listOf("plameta" to 1, "planeta" to 2, "planeta dva" to 3, "plaketa" to 4)
        assertEquals(listOf(2, 3, 1), SearchText.search(items, "planeta", limit = 3))
        assertEquals(listOf(2, 3), SearchText.search(items, "planeta", limit = 2))
    }

    @Test
    fun `favorites come first, exact before close`() {
        val items = listOf("planeta" to 1, "plameta" to 2, "planeta dva" to 3, "plameta tri" to 4, "planeta 5" to 5)
        val favorites = setOf(2, 3)
        assertEquals(listOf(3, 2, 1, 5, 4), SearchText.search(items, "planeta", limit = 10) { it in favorites })
    }

    @Test
    fun `favorites are kept even past the limit`() {
        val items = listOf("planeta 1" to 1, "planeta 2" to 2, "planeta 3" to 3, "plameta" to 4)
        assertEquals(listOf(4, 1), SearchText.search(items, "planeta", limit = 2) { it == 4 })
    }

    @Test
    fun `favoritesFirst keeps order inside groups`() {
        val merged = SearchText.favoritesFirst(listOf(1, 2, 3), listOf(4, 5, 6)) { it % 2 == 0 }
        assertEquals(listOf(2, 4, 6, 1, 3, 5), merged)
    }

    @Test
    fun `every one-edit match contains one of the near parts`() {
        val needle = "planeta"
        val (first, second) = SearchText.nearParts(needle)
        assertEquals("pla" to "neta", first to second)
        val names = listOf("plameta hd", "planta", "planetta", "xplaneta", "pianeta", "planeto", "lplaneta")
        for (name in names) {
            assertTrue(name, SearchText.near(name, needle))
            assertTrue(name, first in name || second in name)
        }
    }

    @Test
    fun `short query uses whole text as both parts`() {
        assertEquals("abc" to "abc", SearchText.nearParts("abc"))
    }

    @Test
    fun `search column is never empty`() {
        assertEquals(" ", SearchText.searchColumn("  "))
        assertEquals("rts 1", SearchText.searchColumn("RTS 1"))
    }

    @Test
    fun `nearRank prefers a missing letter at word start`() {
        val spider = SearchText.nearRank("spider-man", "spidr")
        val spirits = SearchText.nearRank("spirits", "spidr")
        val inside = SearchText.nearRank("the spiders", "spidr")
        assertEquals(0, spider)
        assertEquals(0, inside)
        assertEquals(2, spirits)
        assertEquals(1, SearchText.nearRank("xspider", "spidr"))
        assertEquals(SearchText.NO_MATCH, SearchText.nearRank("korra", "spidr"))
    }

    @Test
    fun `nearRank agrees with near`() {
        val names = listOf("planeta zemlja", "plameta", "planina", "zemlja planeta", "plneta", "plaaneta", "more")
        for (needle in listOf("planeta", "plneta", "plaaneta", "zemlja")) {
            for (name in names) {
                if (needle in name) continue
                assertEquals("$name / $needle", SearchText.near(name, needle), SearchText.nearRank(name, needle) != SearchText.NO_MATCH)
            }
        }
    }

    @Test
    fun `closer typo matches come first`() {
        val items = listOf("spirits" to 1, "korra" to 2, "spider-man" to 3, "amazing spider" to 4)
        assertEquals(listOf(3, 4, 1), SearchText.search(items, "spidr", limit = 10))
    }

    @Test
    fun `words split like the simple fts tokenizer`() {
        assertEquals(listOf("spider", "man", "2002"), SearchText.words("spider-man (2002)"))
        assertEquals(listOf("en", "4k", "the", "batman"), SearchText.words("en - 4k | the batman"))
        assertEquals(listOf("пауk"), SearchText.words("пауk"))
        assertEquals(emptyList<String>(), SearchText.words(" -- "))
    }

    @Test
    fun `wordsMatch needs every query word at a word start`() {
        assertTrue(SearchText.wordsMatch("spider-man (2002)", "spider"))
        assertTrue(SearchText.wordsMatch("spider-man (2002)", "man spi"))
        assertTrue(SearchText.wordsMatch("spiderman", "spider"))
        assertFalse(SearchText.wordsMatch("spiderman", "man"))
        assertFalse(SearchText.wordsMatch("spider-man", "spider woman"))
    }

    @Test
    fun `wordsQuery builds prefix queries`() {
        assertEquals("spider* man*", SearchText.wordsQuery("spider-man"))
        assertEquals("spi* man*", SearchText.wordsQuery("spidr man", prefixLength = 3))
        assertEquals("", SearchText.wordsQuery("--"))
    }

    @Test
    fun `search by words treats word starts as exact`() {
        val items = listOf("amazing spiderman" to 1, "spider-man" to 2, "spidr x" to 3)
        assertEquals(listOf(1, 2, 3), SearchText.search(items, "spider", limit = 10, exactMatch = { SearchText.wordsMatch(it, "spider") }))
    }
}
