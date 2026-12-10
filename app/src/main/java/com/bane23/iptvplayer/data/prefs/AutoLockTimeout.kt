package com.bane23.iptvplayer.data.prefs

/**
 * Posle koliko minuta bez tastera i dodira se roditeljska zaštita sama ponovo zaključa (Bane, 10. 12. 2026);
 * dok se nešto pušta, vreme ne teče.
 */
object AutoLockTimeout {
    const val OFF = 0
    const val DEFAULT = 30

    /** Vrednosti koje se nude u Podešavanjima, redom. */
    val choices: List<Int> = listOf(OFF, 15, DEFAULT, 60, 120)

    fun fromStored(minutes: Int?): Int = minutes?.takeIf { it in choices } ?: DEFAULT
}
