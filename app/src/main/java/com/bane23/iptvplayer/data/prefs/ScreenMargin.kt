package com.bane23.iptvplayer.data.prefs

/**
 * Margine ekrana na TV-u: koliko procenata širine i visine ostaje prazno uz svaku ivicu, za
 * televizore i projektore koji prikazuju sliku malo uvećanu pa odsecaju ivice (overscan).
 * Video u plejeru ostaje preko celog ekrana; margine važe za ostale ekrane aplikacije.
 */
object ScreenMargin {
    /** Bane, 1. 12. 2026: podrazumevano 1% (2% je bilo previše), malo prostora i na TV-u koji ne odseca ništa. */
    const val DEFAULT = 1

    /** Vrednosti koje se nude, redom. Najviše 8%, da prikaz ne postane previše sitan. */
    val choices: List<Int> = listOf(0, 1, 2, 3, 4, 5, 6, 8)

    /** Sačuvana vrednost, ili podrazumevana kad ništa nije sačuvano ili vrednost više nije u ponudi. */
    fun fromStored(percent: Int?): Int = percent?.takeIf { it in choices } ?: DEFAULT
}
