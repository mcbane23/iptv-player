package com.bane23.iptvplayer.data.repo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioMatchTest {
    @Test
    fun xtreamRadioTypeIsRadio() {
        assertTrue(RadioMatch.isRadio("radio_streams", "Muzika"))
        assertTrue(RadioMatch.isRadio(" Radio_Streams ", null))
        assertFalse(RadioMatch.isRadio("live", "Sport"))
        assertFalse(RadioMatch.isRadio(null, null))
    }

    @Test
    fun radioCategoryNamesMatch() {
        assertTrue(RadioMatch.isRadioCategory("RADIO"))
        assertTrue(RadioMatch.isRadioCategory("Primer | Radio stanice"))
        assertTrue(RadioMatch.isRadioCategory("Радио"))
        assertTrue(RadioMatch.isRadio("live", "Radio"))
        assertFalse(RadioMatch.isRadioCategory("Filmovi"))
        assertFalse(RadioMatch.isRadioCategory(""))
    }
}
