package com.bane23.iptvplayer.ui.common.player

import com.bane23.iptvplayer.player.TrackOption
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackTextTest {
    private fun option(label: String, language: String?) = TrackOption(0, 0, label, false, language)

    @Test
    fun codesBecomeLanguageNames() {
        assertEquals("English", option("en", "en").displayLabel(Locale.ENGLISH))
        assertEquals("Serbian", option("hbs-srp", "hbs-srp").displayLabel(Locale.ENGLISH))
        assertEquals("German", option("ger", "ger").displayLabel(Locale.ENGLISH))
        assertEquals("French", option("fra", "fra").displayLabel(Locale.ENGLISH))
    }

    @Test
    fun providerLabelIsKept() {
        assertEquals("Director's commentary · English", option("Director's commentary · en", "en").displayLabel(Locale.ENGLISH))
        assertEquals("English", option("English · en", "en").displayLabel(Locale.ENGLISH))
    }

    @Test
    fun unknownCodeOrNoLanguageStaysAsIs() {
        assertEquals("qqx", option("qqx", "qqx").displayLabel(Locale.ENGLISH))
        assertEquals("2", option("2", null).displayLabel(Locale.ENGLISH))
    }
}
