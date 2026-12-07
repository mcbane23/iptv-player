package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.domain.ChannelRules

/*
 * Omiljeni kanali važe u svim listama. Svaka lista (provajder) ima svoje ključeve kanala, pa se isti
 * kanal u drugoj listi prepoznaje po nazivu bez oznake zemlje i kvaliteta (`ChannelRules.variantKey`):
 * „UK: Sky Sports F1 FHD” i „Sky Sports F1 HD” su isti kanal. Kad obe strane imaju oznaku zemlje,
 * zemlja mora da bude ista („RS: Arena 1” nije „HR: Arena 1”).
 */

/** Omiljeni kanal jedne liste, sa nazivom i sekcijom, kao izvor za ostale liste. */
internal data class LiveFavoriteSource(
    val playlistId: Long,
    val channelKey: String,
    val addedAt: Long,
    val sectionId: Long?,
    val name: String,
    val variantKey: String,
)

/** Kanal liste koji može da bude isti kao neki omiljeni iz druge liste. */
internal data class LiveFavoriteCandidate(
    val stableKey: String,
    val name: String,
    val variantKey: String,
    val sortOrder: Int,
)

/** Deo ključa verzije bez zemlje: po njemu se kandidati traže u bazi. */
internal fun variantBase(variantKey: String): String = variantKey.substringAfter('|')

private fun variantCountry(variantKey: String): String = variantKey.substringBefore('|', "")

/** Ključ verzije sačuvan u bazi, a dok ga `ChannelRulesSync` ne izračuna, onaj iz samog naziva. */
internal fun variantKeyOf(name: String, stored: String?): String = stored ?: ChannelRules.variantKey(name)

/** Da li su dva kanala (po ključu verzije) isti kanal. */
internal fun sameLiveChannel(keyA: String, keyB: String): Boolean {
    val base = variantBase(keyA)
    if (base.isEmpty() || base != variantBase(keyB)) return false
    val countryA = variantCountry(keyA)
    val countryB = variantCountry(keyB)
    return countryA.isEmpty() || countryB.isEmpty() || countryA == countryB
}

/**
 * Omiljeni iz drugih lista ([foreign]) koje treba dodati u omiljene jedne liste: za svaki se traži isti
 * kanal među [candidates] te liste. Preskaču se kanali za koje lista već ima omiljenu verziju
 * ([ownKeys] su ključevi verzija njenih omiljenih). Kad lista ima više verzija kanala, dodaje se jedna:
 * ona istog naziva, pa istog kvaliteta, pa prva u listi. Noviji omiljeni imaju prednost (sekcija).
 * Vraća parove (omiljeni iz druge liste, kanal ove liste), bez ponavljanja istog kanala.
 */
internal fun liveFavoritesToAdd(
    ownKeys: List<String>,
    foreign: List<LiveFavoriteSource>,
    candidates: List<LiveFavoriteCandidate>,
): List<Pair<LiveFavoriteSource, LiveFavoriteCandidate>> {
    if (foreign.isEmpty() || candidates.isEmpty()) return emptyList()
    val byBase = candidates.groupBy { variantBase(it.variantKey) }
    val taken = ArrayList(ownKeys)
    val result = ArrayList<Pair<LiveFavoriteSource, LiveFavoriteCandidate>>()
    for (favorite in foreign.sortedByDescending { it.addedAt }) {
        if (taken.any { sameLiveChannel(it, favorite.variantKey) }) continue
        val matches = byBase[variantBase(favorite.variantKey)].orEmpty()
            .filter { sameLiveChannel(it.variantKey, favorite.variantKey) }
        if (matches.isEmpty()) continue
        val quality = ChannelRules.quality(favorite.name)
        val chosen = matches.firstOrNull { it.name.trim().equals(favorite.name.trim(), ignoreCase = true) }
            ?: matches.filter { ChannelRules.quality(it.name) == quality }.minByOrNull { it.sortOrder }
            ?: matches.minBy { it.sortOrder }
        taken += favorite.variantKey
        result += favorite to chosen
    }
    return result
}
