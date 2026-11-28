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
        assertNull(TrackChoice(2, 0, null, "1").find(listOf(option(EXTERNAL_TRACK_GROUP, 0, "1", null))))
    }

    @Test
    fun `a choice from an earlier episode is found by name and then by language`() {
        assertEquals(tracks[2], SubtitleChoice(language = "sr", label = "Forced · sr").track!!.find(tracks))
        assertEquals(tracks[1], SubtitleChoice(language = "sr").track!!.find(tracks))
        assertNull(SubtitleChoice.OFF.track)
        assertNull(SubtitleChoice(language = null).track!!.find(tracks))
    }

    @Test
    fun `the second of two tracks with the same name stays the second`() {
        val twoEnglish = listOf(option(2, 0, "en", "en"), option(3, 0, "en", "en"))
        val saved = SubtitleChoice.of(twoEnglish[1], twoEnglish)
        assertEquals(1, saved.ordinal)
        val nextTime = listOf(option(5, 0, "en", "en"), option(6, 0, "en", "en"))
        assertEquals(nextTime[1], saved.track!!.find(nextTime))
        assertEquals(nextTime[0], SubtitleChoice.of(twoEnglish[0], twoEnglish).track!!.find(nextTime))
        // Sledeća epizoda ima samo jedan takav titl: uzima se on.
        assertEquals(nextTime[0], saved.track!!.find(nextTime.take(1)))
    }
}
