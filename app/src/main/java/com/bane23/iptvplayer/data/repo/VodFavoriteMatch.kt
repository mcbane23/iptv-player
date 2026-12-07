package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.data.db.VodFavoriteEntity

/*
 * Omiljeni filmovi i serije važe u svim listama. Svaka lista (provajder) ima svoje ID-jeve, pa se isti
 * film ili serija u drugoj listi prepoznaje po TMDB ID-ju, a kad ga jedna strana nema, po nazivu i godini.
 */

/** Oznaka jezika ili zemlje ispred naziva („EN - …”, „[EX-YU] …”, „SRB: …”). */
private val TAG_LEAD = Regex("^[\\s\\[(|*#•★-]*[A-Z]{2,4}(?:-[A-Z]{2,4})?\\s*(?:[:|\\])•★]|\\s[-–]\\s)\\s*")

/** Godina u zagradi ili na kraju naziva. */
private val YEAR_PART = Regex("[\\[(]\\s*(?:19|20)\\d{2}\\s*[\\])]|\\s(?:19|20)\\d{2}\\s*$")

/** Oznake kvaliteta koje nisu deo naziva. */
private val QUALITY_WORD = Regex("(?<![\\p{L}\\p{N}])(?:4k|uhd|fhd|hd|sd|hevc)(?![\\p{L}\\p{N}])")

private val NOT_LETTER_OR_DIGIT = Regex("[^\\p{L}\\p{N}]+")

/** Naziv bez oznake jezika, godine i kvaliteta, malim slovima i bez razmaka i znakova. */
internal fun favoriteNameKey(name: String): String {
    var text = name.withoutQuality().trim()
    text = TAG_LEAD.replace(text, "")
    text = YEAR_PART.replace(text, " ")
    text = QUALITY_WORD.replace(text.lowercase(), " ")
    return NOT_LETTER_OR_DIGIT.replace(text, "")
}

/** Da li su dve stavke isti film, odnosno serija. */
internal fun sameTitle(
    tmdbA: Long?,
    nameA: String,
    yearA: Int,
    tmdbB: Long?,
    nameB: String,
    yearB: Int,
): Boolean {
    val a = tmdbA?.takeIf { it > 0 }
    val b = tmdbB?.takeIf { it > 0 }
    if (a != null && b != null) return a == b
    if (yearA > 0 && yearB > 0 && yearA != yearB) return false
    val key = favoriteNameKey(nameA)
    return key.isNotEmpty() && key == favoriteNameKey(nameB)
}

internal fun VodFavoriteEntity.sameAs(item: VodItem): Boolean =
    sameTitle(tmdbId, name, year, item.tmdbId, item.name, item.year)

internal fun VodFavoriteEntity.sameAs(other: VodFavoriteEntity): Boolean =
    sameTitle(tmdbId, name, year, other.tmdbId, other.name, other.year)

/**
 * Omiljeni iz drugih lista ([foreign]) koje treba dodati u omiljene ove liste: za svaki se traži isti
 * film ili serija u [catalog] ove liste. Preskaču se oni koji su već među omiljenima ove liste ([own]).
 * Kad lista ima više verzija (npr. po jezicima), bira se verzija istog naziva, pa engleska, pa prva.
 * Vraća parove (omiljeni iz druge liste, stavka ove liste), bez ponavljanja iste stavke.
 */
internal fun favoritesToAdd(
    own: List<VodFavoriteEntity>,
    foreign: List<VodFavoriteEntity>,
    catalog: List<VodItem>,
): List<Pair<VodFavoriteEntity, VodItem>> {
    if (foreign.isEmpty() || catalog.isEmpty()) return emptyList()
    val ownIds = own.mapTo(HashSet()) { it.itemId }
    val byTmdb = catalog.filter { (it.tmdbId ?: 0) > 0 }.groupBy { it.tmdbId!! }
    val byName = HashMap<String, MutableList<VodItem>>()
    for (item in catalog) {
        val key = favoriteNameKey(item.name)
        if (key.isNotEmpty()) byName.getOrPut(key) { ArrayList() }.add(item)
    }
    val taken = HashSet<Long>()
    val result = ArrayList<Pair<VodFavoriteEntity, VodItem>>()
    for (favorite in foreign) {
        if (own.any { it.sameAs(favorite) }) continue
        val tmdb = favorite.tmdbId?.takeIf { it > 0 }
        val candidates = (tmdb?.let { byTmdb[it] } ?: emptyList()).ifEmpty {
            byName[favoriteNameKey(favorite.name)].orEmpty().filter { favorite.sameAs(it) }
        }
        if (candidates.isEmpty()) continue
        if (candidates.any { it.id in ownIds || it.id in taken }) continue
        val chosen = candidates.firstOrNull { it.name.equals(favorite.name, ignoreCase = true) }
            ?: candidates.minBy { englishRank(it.name, null) ?: Int.MAX_VALUE }
        taken += chosen.id
        result += favorite to chosen
    }
    return result
}
