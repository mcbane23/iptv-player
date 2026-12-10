package com.bane23.iptvplayer.ui.common

import com.bane23.iptvplayer.data.db.ProgramHit

/** Pogoci iste emisije u pretrazi: naslov jednom, a ispod kanali i termini. */
data class ProgramHitGroup(val title: String, val hits: List<ProgramHit>)

/**
 * Deli emisije iz pretrage po naslovu (bez razlike u velikim slovima i razmacima na krajevima), da se
 * isti naslov ne ponavlja u svakom redu. Grupe idu redom kojim se naslov prvi put javlja, a u grupi
 * prvo emisije koje traju, pa ostale po vremenu početka.
 */
fun groupProgramHits(hits: List<ProgramHit>, now: Long): List<ProgramHitGroup> =
    hits.groupBy { it.title.trim().lowercase() }
        .values
        .map { group ->
            ProgramHitGroup(
                title = group.first().title.trim(),
                hits = group.sortedWith(compareBy<ProgramHit> { it.startMs > now }.thenBy { it.startMs }),
            )
        }
