package com.bane23.iptvplayer.data.subtitles

import com.bane23.iptvplayer.player.SubtitleChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SubtitleChoiceIndexTest {

    @Test
    fun `a film has its own key and a series one key for all episodes`() {
        assertEquals("3/m/10", SubtitleChoiceIndex.key(3, itemId = 10, seriesId = null))
        assertEquals("3/s/7", SubtitleChoiceIndex.key(3, itemId = 11, seriesId = 7))
        assertEquals("3/s/7", SubtitleChoiceIndex.key(3, itemId = 12, seriesId = 7))
    }

    @Test
    fun `a new choice replaces the old one and the oldest are dropped`() {
        var index = SubtitleChoiceIndex()
        for (i in 0..SubtitleChoiceIndex.MAX_ITEMS) index = index.with("k$i", SubtitleChoice(language = "sr"))
        assertEquals(SubtitleChoiceIndex.MAX_ITEMS, index.items.size)
        assertFalse("k0" in index.items)
        index = index.with("k1", SubtitleChoice.OFF)
        assertEquals(SubtitleChoice.OFF, index.items["k1"])
        assertEquals("k1", index.items.keys.last())
    }
}
