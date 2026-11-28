package com.bane23.iptvplayer.player

import kotlinx.serialization.Serializable

/**
 * Zapis koji je korisnik izabrao u plejeru. Plejer posle svake nove pripreme (zastoj, povratak u
 * aplikaciju, promena dekodera) pravi nove grupe zapisa, pa se izbor po njima više ne prepoznaje;
 * zato se pamti mesto, jezik i naziv zapisa, i po njima se izbor vraća. Više zapisa može da ima isti
 * naziv (npr. dva „en”), pa se pamti i koji je po redu među njima ([ordinal]).
 */
data class TrackChoice(
    val groupIndex: Int,
    val trackIndex: Int,
    val language: String?,
    val label: String,
    val ordinal: Int = 0,
) {
    /** Zapis iz [options] koji odgovara ovom izboru, ili null kad takvog nema. */
    fun find(options: List<TrackOption>): TrackOption? {
        val candidates = options.filter { it.groupIndex != EXTERNAL_TRACK_GROUP }
        // Isti zapis na istom mestu je najsigurniji; inače isti naziv i jezik, pa isti jezik.
        return candidates.firstOrNull { groupIndex != ANY_GROUP && it.groupIndex == groupIndex && it.trackIndex == trackIndex && same(it) }
            ?: candidates.filter(::same).let { it.getOrNull(ordinal) ?: it.firstOrNull() }
            ?: language?.takeIf { it.isNotEmpty() }?.let { lang -> candidates.firstOrNull { it.language == lang } }
    }

    private fun same(option: TrackOption) = option.label == label && option.language == language

    companion object {
        /** Mesto zapisa nije poznato (izbor zapamćen iz ranijeg gledanja): traži se po nazivu i jeziku. */
        const val ANY_GROUP = -2

        /** Izbor [option] iz spiska titlova [options] (spisak treba zbog zapisa sa istim nazivom). */
        fun of(option: TrackOption, options: List<TrackOption>) =
            TrackChoice(option.groupIndex, option.trackIndex, option.language, option.label, ordinalOf(option, options))

        /** Koji je po redu [option] među zapisima sa istim nazivom i jezikom (od 0). */
        fun ordinalOf(option: TrackOption, options: List<TrackOption>): Int = options
            .filter { it.groupIndex != EXTERNAL_TRACK_GROUP && it.label == option.label && it.language == option.language }
            .indexOfFirst { it.groupIndex == option.groupIndex && it.trackIndex == option.trackIndex }
            .coerceAtLeast(0)
    }
}

/** Titl izabran u plejeru za film ili seriju: isključen, ili zapis po jeziku i nazivu. */
@Serializable
data class SubtitleChoice(
    val off: Boolean = false,
    val language: String? = null,
    val label: String = "",
    /** Koji je po redu među titlovima sa istim nazivom i jezikom (od 0). */
    val ordinal: Int = 0,
) {
    /** Zapis koji treba tražiti među titlovima sadržaja; null kad je titl isključen. */
    val track: TrackChoice? get() = if (off) null else TrackChoice(TrackChoice.ANY_GROUP, 0, language, label, ordinal)

    companion object {
        val OFF = SubtitleChoice(off = true)

        fun of(option: TrackOption, options: List<TrackOption>) =
            SubtitleChoice(language = option.language, label = option.label, ordinal = TrackChoice.ordinalOf(option, options))
    }
}
