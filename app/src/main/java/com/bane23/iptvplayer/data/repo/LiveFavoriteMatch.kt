package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.domain.ChannelRules
import java.text.Normalizer

/*
 * Omiljeni kanali važe u svim listama. Svaka lista (provajder) ima svoje ključeve kanala, pa se isti
 * kanal u drugoj listi prepoznaje po nazivu bez oznaka koje provajderi dodaju: oznake ispred naziva
 * („UK: ”, „NOW: ”, „RS| ”), sve u zagradama („(UHD/4K)”, „[NOWTV}”), oznake kvaliteta i „VIP”/„RAW”.
 * „UK: Sky Sports F1 FHD” i „NOW: SKY SPORTS F1 ᴴᴰ” su isti kanal. Kad oba kanala imaju zemlju, ona
 * mora da bude ista („RS: Arena 1” nije „HR: Arena 1”).
 */

/** Omiljeni kanal jedne liste, sa nazivom i sekcijom, kao izvor za ostale liste. */
internal data class LiveFavoriteSource(
    val playlistId: Long,
    val channelKey: String,
    val addedAt: Long,
    val sectionId: Long?,
    val name: String,
    /** Ključ za poređenje, vidi [liveFavoriteKey]. */
    val key: String,
)

/** Kanal liste koji može da bude isti kao neki omiljeni iz druge liste. */
internal data class LiveFavoriteCandidate(
    val stableKey: String,
    val name: String,
    val key: String,
    val sortOrder: Int,
)

/** Oznaka ispred naziva: „UK: ”, „NOW: ”, „|RS| ”, „SR| ”, „UK - ”. */
private val LEAD_TAG = Regex("^[\\s|*#•★-]*[\\p{L}\\p{N}]{2,4}\\s*(?:[:|•★]|\\s[-–]\\s)\\s*")

/** Sve u zagradama, i kad zagrade nisu iste vrste („[NOWTV}”). */
private val BRACKETS = Regex("[\\[({][^\\[\\](){}]*[\\])}]")

private const val EDGE_BEFORE = "(?<![\\p{L}\\p{N}])"
private const val EDGE_AFTER = "(?![\\p{L}\\p{N}])"
private val TAGS = Regex(
    "$EDGE_BEFORE(UHD|4K|8K|2160P|FHD|FULL ?HD|1080P|HD|720P|SD|576P|480P|HEVC|H\\.?265|H\\.?264|VIP|RAW)$EDGE_AFTER",
)
private val SEPARATORS = Regex("[^\\p{L}\\p{N}+]+")

/** Male i izdignute oznake („ᴴᴰ”, „ᵛᴵᴾ”) zalepljene za naziv: razmak ispred, da ostanu posebna reč. */
private val RAISED = Regex("[\\u02B0-\\u02FF\\u1D2C-\\u1D6A\\u2070-\\u209F]+")

/**
 * Ključ za prepoznavanje istog kanala u drugoj listi: „zemlja|naziv”. Zemlja je ona sačuvana uz kanal
 * ([country], iz naziva ili kategorije), a dok je nema, ona iz naziva; prazna kad je ne znamo.
 */
internal fun liveFavoriteKey(name: String, country: String?): String {
    var text = Normalizer.normalize(RAISED.replace(name, " $0"), Normalizer.Form.NFKC).uppercase().trim()
    text = BRACKETS.replace(text, " ")
    // Oznaka ispred može biti i dvostruka („UK: NOW: …”).
    repeat(2) { text = LEAD_TAG.replace(text, "") }
    text = TAGS.replace(text, " ")
    val base = SEPARATORS.replace(text, " ").trim()
    val code = country ?: ChannelRules.country(name)
    return code.orEmpty() + "|" + base
}

internal fun keyBase(key: String): String = key.substringAfter('|')

private fun keyCountry(key: String): String = key.substringBefore('|', "")

/** Da li su dva kanala (po [liveFavoriteKey]) isti kanal. */
internal fun sameLiveChannel(keyA: String, keyB: String): Boolean {
    val base = keyBase(keyA)
    if (base.isEmpty() || base != keyBase(keyB)) return false
    val countryA = keyCountry(keyA)
    val countryB = keyCountry(keyB)
    return countryA.isEmpty() || countryB.isEmpty() || countryA == countryB
}

/** Kandidati grupisani po nazivu bez zemlje, za brzo traženje. */
internal fun List<LiveFavoriteCandidate>.byBase(): Map<String, List<LiveFavoriteCandidate>> = groupBy { keyBase(it.key) }

/**
 * Omiljeni iz drugih lista ([foreign]) koje treba dodati u omiljene jedne liste: za svaki se traži isti
 * kanal među kandidatima te liste ([byBase]). Preskaču se kanali za koje lista već ima omiljenu verziju
 * ([ownKeys] su ključevi njenih omiljenih). Kad lista ima više verzija kanala, dodaje se jedna: ona
 * istog naziva, pa istog kvaliteta, pa prva u listi. Noviji omiljeni imaju prednost (sekcija).
 * Vraća parove (omiljeni iz druge liste, kanal ove liste), bez ponavljanja istog kanala.
 */
internal fun liveFavoritesToAdd(
    ownKeys: List<String>,
    foreign: List<LiveFavoriteSource>,
    byBase: Map<String, List<LiveFavoriteCandidate>>,
): List<Pair<LiveFavoriteSource, LiveFavoriteCandidate>> {
    if (foreign.isEmpty() || byBase.isEmpty()) return emptyList()
    val taken = ArrayList(ownKeys)
    val result = ArrayList<Pair<LiveFavoriteSource, LiveFavoriteCandidate>>()
    for (favorite in foreign.sortedByDescending { it.addedAt }) {
        if (taken.any { sameLiveChannel(it, favorite.key) }) continue
        val matches = byBase[keyBase(favorite.key)].orEmpty().filter { sameLiveChannel(it.key, favorite.key) }
        if (matches.isEmpty()) continue
        val quality = ChannelRules.quality(favorite.name)
        val chosen = matches.firstOrNull { it.name.trim().equals(favorite.name.trim(), ignoreCase = true) }
            ?: matches.filter { ChannelRules.quality(it.name) == quality }.minByOrNull { it.sortOrder }
            ?: matches.minBy { it.sortOrder }
        taken += chosen.key
        result += favorite to chosen
    }
    return result
}
