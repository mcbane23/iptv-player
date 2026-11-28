package com.bane23.iptvplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackChoiceTest {

    private fun option(group: Int, track: Int, label: String, language: String?) =
        TrackOption(group, track, label, selected = false, language = language)

    private val tracks = listOf(
        option(2, 0, "en", "en"),
        option(3, 0, "Srpski · sr", "sr"),
        option(4, 0, "Forced · sr", "sr"),
    )

    @Test
    fun `the same track is found again after a new prepare`() {
        val choice = TrackChoice(4, 0, "sr", "Forced · sr")
        assertEquals(tracks[2], choice.find(tracks))
    }

    @Test
    fun `a moved track is found by its name and language`() {
        val choice = TrackChoice(1, 0, "sr", "Forced · sr")
        assertEquals(tracks[2], choice.find(tracks))
    }

    @Test
    fun `without the same name the same language is used`() {
        val choice = TrackChoice(7, 0, "sr", "Serbian")
        assertEquals(tracks[1], choice.find(tracks))
    }

    @Test
    fun `nothing matches when the language is missing`() {
        assertNull(TrackChoice(2, 0, "de", "de").find(tracks))
        assertNull(TrackChoice(2, 0, null, "1").find(listOf(option(PlayerEngine.EXTERNAL_GROUP, 0, "1", null))))
    }

    @Test
    fun `a choice from an earlier episode is found by name and then by language`() {
        assertEquals(tracks[2], SubtitleChoice(language = "sr", label = "Forced · sr").track!!.find(tracks))
        assertEquals(tracks[1], SubtitleChoice(language = "sr").track!!.find(tracks))
        assertNull(SubtitleChoice.OFF.track)
        assertNull(SubtitleChoice(language = null).track!!.find(tracks))
    }
}
