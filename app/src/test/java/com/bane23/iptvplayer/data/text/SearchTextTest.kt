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
}
