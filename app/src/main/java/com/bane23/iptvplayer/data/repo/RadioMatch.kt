package com.bane23.iptvplayer.data.repo

/**
 * Šta se računa kao radio stanica (Bane, 1. 12. 2026): stanica koju Xtream panel označi kao radio, i
 * svaki kanal iz kategorije čiji naziv sadrži reč „radio”, jer mnogi provajderi radio ubace kao obične
 * kanale. Takvi kanali ostaju i u Uživo.
 */
object RadioMatch {
    /** Vrednost `stream_type` kojom Xtream označava radio stanicu. */
    const val XTREAM_RADIO = "radio_streams"

    private val words = listOf("radio", "радио")

    fun isRadioCategory(name: String?): Boolean {
        val lower = name?.lowercase() ?: return false
        return words.any { it in lower }
    }

    fun isRadio(streamType: String?, categoryName: String?): Boolean =
        streamType?.trim()?.lowercase() == XTREAM_RADIO || isRadioCategory(categoryName)
}
