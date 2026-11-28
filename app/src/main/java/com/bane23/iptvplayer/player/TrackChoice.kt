package com.bane23.iptvplayer.player

/**
 * Zapis koji je korisnik izabrao u plejeru. Plejer posle svake nove pripreme (zastoj, povratak u
 * aplikaciju, promena dekodera) pravi nove grupe zapisa, pa se izbor po njima više ne prepoznaje;
 * zato se pamti mesto, jezik i naziv zapisa, i po njima se izbor vraća.
 */
data class TrackChoice(
    val groupIndex: Int,
    val trackIndex: Int,
    val language: String?,
    val label: String,
) {
    /** Zapis iz [options] koji odgovara ovom izboru, ili null kad takvog nema. */
    fun find(options: List<TrackOption>): TrackOption? {
        val candidates = options.filter { it.groupIndex != PlayerEngine.EXTERNAL_GROUP }
        // Isti zapis na istom mestu je najsigurniji; inače isti naziv i jezik, pa isti jezik.
        return candidates.firstOrNull { it.groupIndex == groupIndex && it.trackIndex == trackIndex && same(it) }
            ?: candidates.firstOrNull(::same)
            ?: language?.let { lang -> candidates.firstOrNull { it.language == lang } }
    }

    private fun same(option: TrackOption) = option.label == label && option.language == language

    companion object {
        fun of(option: TrackOption) = TrackChoice(option.groupIndex, option.trackIndex, option.language, option.label)
    }
}
