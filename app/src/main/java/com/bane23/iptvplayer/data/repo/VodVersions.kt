package com.bane23.iptvplayer.data.repo

/*
 * Verzije istog filma ili serije: provajder isti naslov često ima više puta, na različitim jezicima
 * (EN, SE, PL…) ili u različitom kvalitetu (HD, 4K). U Omiljenima, pretrazi i na Početnoj se prikazuje
 * jedna kartica po naslovu, a verzija se bira na ekranu detalja (Bane, 7. 12. 2026).
 *
 * Ista stavka se prepoznaje po TMDB ID-ju, a kad ga jedna strana nema, po nazivu (bez oznake jezika,
 * godine i kvaliteta) i godini, isto kao kod omiljenih koji važe u svim listama.
 */

/** Šta korisnik voli kad naslov postoji u više verzija; vidi [chooseVersion]. */
data class VersionPrefs(
    /** Oznaka jezika iz [VERSION_LANGUAGES], npr. „EN” ili „SE”. */
    val language: String = ENGLISH,
    /** 4K kad postoji (inače HD). */
    val prefer4k: Boolean = false,
    /** Verzija koju je korisnik poslednju izabrao ili pustio, po ključu naslova ([VersionIndex.key]). */
    val picks: Map<String, Long> = emptyMap(),
)

const val ENGLISH = "EN"

/**
 * Jezici koji se nude u Podešavanjima, sa oznakama koje provajderi koriste za njih. Prva oznaka je
 * ona koja se pamti i prikazuje. Engleski obuhvata i UK, US i AMZ (vidi [englishRank]).
 */
val VERSION_LANGUAGES: List<Pair<String, Set<String>>> = listOf(
    ENGLISH to setOf("EN", "ENG", "UK", "GB", "GBR", "US", "USA", "AMZ"),
    "EXYU" to setOf("EXYU", "EX-YU", "YU", "SRB", "RS", "HR", "CRO", "BIH", "BA", "MNE", "CG", "MK", "SLO", "SI"),
    "DE" to setOf("DE", "GER", "DEU"),
    "FR" to setOf("FR", "FRA"),
    "IT" to setOf("IT", "ITA"),
    "ES" to setOf("ES", "ESP", "SPA"),
    "PT" to setOf("PT", "POR", "BR"),
    "NL" to setOf("NL", "NED", "NLD"),
    "PL" to setOf("PL", "POL"),
    "SE" to setOf("SE", "SW", "SWE", "SV"),
    "NO" to setOf("NO", "NOR"),
    "DK" to setOf("DK", "DA", "DAN"),
    "FI" to setOf("FI", "FIN"),
    "TR" to setOf("TR", "TUR"),
    "RU" to setOf("RU", "RUS"),
    "GR" to setOf("GR", "GRE", "EL"),
    "HU" to setOf("HU", "HUN"),
    "RO" to setOf("RO", "ROM", "ROU"),
    "BG" to setOf("BG", "BUL"),
    "AL" to setOf("AL", "ALB", "SQ"),
    "AR" to setOf("AR", "ARA"),
)

private val LANGUAGE_OF_TAG: Map<String, String> =
    VERSION_LANGUAGES.flatMap { (code, tags) -> tags.map { it to code } }.toMap()

/** Oznaka ispred naziva („SE - …”, „[EX-YU] …”, „PL: …”). */
private val VERSION_TAG = Regex("^[\\s\\[(|*#•★-]*([A-Z]{2,4}(?:-[A-Z]{2,4})?)\\s*(?:[:|\\])•★]|\\s[-–]\\s)")

private val ULTRA = Regex("(?<![\\p{L}\\p{N}])(4K|UHD|2160P)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)

/** Oznaka verzije ispred naziva, a kad je nema, ispred naziva kategorije; null kad je nema nigde. */
internal fun versionTag(name: String, category: String?): String? =
    VERSION_TAG.find(name.withoutQuality())?.groupValues?.get(1)
        ?: category?.let { VERSION_TAG.find(it.withoutQuality())?.groupValues?.get(1) }

/** Jezik verzije kao oznaka iz [VERSION_LANGUAGES] (ili sama oznaka kad je tamo nema); null kad se ne zna. */
internal fun versionLanguage(name: String, category: String?): String? {
    if (englishRank(name, category) != null) return ENGLISH
    val tag = versionTag(name, category) ?: return null
    return LANGUAGE_OF_TAG[tag] ?: LANGUAGE_OF_TAG[tag.replace("-", "")] ?: tag
}

/** Da li je verzija u 4K (oznaka 4K, UHD ili 2160p u nazivu ili u nazivu kategorije). */
internal fun isUltraHd(name: String, category: String?): Boolean =
    ULTRA.containsMatchIn(name) || (category != null && ULTRA.containsMatchIn(category))

/**
 * Verzija koja se otvara kad je korisnik ne bira (Bane): poslednja izabrana ili puštena za taj naslov
 * ([VersionPrefs.picks], pa [playedHere]), pa jezik i kvalitet iz Podešavanja, pa engleska
 * (EN, UK/GB, US, AMZ), pa prva iz spiska. [categoryNames]: naziv kategorije po ID-ju.
 */
internal fun chooseVersion(
    key: String,
    versions: List<VodItem>,
    prefs: VersionPrefs,
    playedHere: Set<Long> = emptySet(),
    categoryNames: Map<String, String> = emptyMap(),
): VodItem {
    if (versions.size == 1) return versions.single()
    prefs.picks[key]?.let { id -> versions.firstOrNull { it.id == id }?.let { return it } }
    versions.firstOrNull { it.id in playedHere }?.let { return it }
    fun category(item: VodItem) = item.categoryId?.let(categoryNames::get)
    fun language(item: VodItem) = versionLanguage(item.name, category(item))
    val inLanguage = versions.filter { language(it) == prefs.language }
        .ifEmpty { versions.filter { language(it) == ENGLISH } }
        .ifEmpty { versions }
    val inQuality = inLanguage.filter { isUltraHd(it.name, category(it)) == prefs.prefer4k }.ifEmpty { inLanguage }
    return inQuality.minBy { englishRank(it.name, category(it)) ?: Int.MAX_VALUE }
}

/**
 * Verzije naslova u spisku liste ([catalog]). Indeks po TMDB ID-ju se pravi odmah; indeks po nazivu
 * (sporiji, jer se naziv svake stavke sređuje) tek kad zatreba stavka bez TMDB ID-ja.
 */
internal class VersionIndex(private val catalog: List<VodItem>) : VersionLookup {
    private val byId: Map<Long, VodItem> = catalog.associateBy { it.id }
    private val position: Map<Long, Int> = HashMap<Long, Int>(catalog.size * 2).also { map ->
        catalog.forEachIndexed { index, item -> map.putIfAbsent(item.id, index) }
    }
    private val byTmdb: Map<Long, List<VodItem>> = catalog.filter { it.tmdb != null }.groupBy { it.tmdb!! }

    /** Stavke po sređenom nazivu; samo one bez TMDB ID-ja, odnosno samo one sa njim. */
    private val namesWithout: Map<String, List<VodItem>> by lazy { nameIndex(catalog.filter { it.tmdb == null }) }
    private val namesWith: Map<String, List<VodItem>> by lazy { nameIndex(catalog.filter { it.tmdb != null }) }

    private fun nameIndex(items: List<VodItem>): Map<String, List<VodItem>> {
        val map = HashMap<String, MutableList<VodItem>>()
        for (item in items) {
            val key = favoriteNameKey(item.name)
            if (key.isNotEmpty()) map.getOrPut(key) { ArrayList(2) }.add(item)
        }
        return map
    }

    /**
     * Sve verzije naslova kome pripada [item], redom iz spiska liste; bar sama stavka. Stavka koje nema
     * u spisku (npr. omiljeni iz starijeg spiska) traži se po svom TMDB ID-ju, nazivu i godini.
     */
    override fun versions(item: VodItem): List<VodItem> {
        val own = byId[item.id] ?: item
        val tmdb = own.tmdb ?: item.tmdb
        val name = favoriteNameKey(own.name)
        val result = LinkedHashMap<Long, VodItem>()
        if (tmdb != null) {
            byTmdb[tmdb]?.forEach { result[it.id] = it }
            // Iste verzije bez TMDB ID-ja, po nazivu i godini nekog od nađenih.
            if (name.isNotEmpty()) {
                val years = result.values.map { it.year }.plus(own.year)
                namesWithout[name]?.filter { candidate -> years.any { sameYear(it, candidate.year) } }?.forEach { result[it.id] = it }
            }
        } else if (name.isNotEmpty()) {
            val matches = namesWith[name].orEmpty().filter { sameYear(it.year, own.year) }
            // Naziv odgovara stavci sa TMDB ID-jem: ide se preko nje, da grupa bude ista kao njena.
            val anchor = matches.firstOrNull()?.tmdb
            if (anchor != null) return versions(byTmdb.getValue(anchor).first())
            namesWithout[name]?.filter { sameYear(it.year, own.year) }?.forEach { result[it.id] = it }
        }
        if (result.isEmpty()) result[own.id] = own
        return result.values.sortedBy { position[it.id] ?: Int.MAX_VALUE }
    }

    /** Stalni ključ naslova za pamćenje izabrane verzije: TMDB ID, a bez njega naziv i godina. */
    fun key(item: VodItem): String = titleKey(versions(item).ifEmpty { listOf(item) })
}

/** Verzije naslova kome pripada stavka. */
internal interface VersionLookup {
    /** Sve verzije naslova kome pripada [item], redom iz spiska liste; bar sama stavka. */
    fun versions(item: VodItem): List<VodItem>
}

/** Verzije pročitane iz baze za određene stavke (vidi VodCatalogStore.versionGroups), po ID-ju stavke. */
internal class VersionGroups(private val byItem: Map<Long, List<VodItem>>) : VersionLookup {
    override fun versions(item: VodItem): List<VodItem> = byItem[item.id].orEmpty().ifEmpty { listOf(item) }
}

/** Ključ naslova od njegovih verzija: TMDB ID ako ga neka ima, inače sređen naziv i godina prve. */
internal fun titleKey(versions: List<VodItem>): String {
    versions.firstNotNullOfOrNull { it.tmdb }?.let { return "t$it" }
    val first = versions.first()
    return "n${favoriteNameKey(first.name)}/${first.year}"
}

private val VodItem.tmdb: Long? get() = tmdbId?.takeIf { it > 0 }

private fun sameYear(a: Int, b: Int): Boolean = a <= 0 || b <= 0 || a == b

/**
 * Jedna kartica po naslovu, na mestu prve verzije iz [items]: verzija koju bira [choose] (od svih verzija
 * iz [index]), sa ID-jevima svih verzija u [VodItem.versions]. Bez [index] (spisak liste nije učitan)
 * spajaju se samo verzije koje su i same u [items], po TMDB ID-ju, pa nazivu i godini.
 */
internal fun mergeVersions(
    items: List<VodItem>,
    index: VersionLookup?,
    choose: (key: String, versions: List<VodItem>) -> VodItem,
): List<VodItem> {
    if (items.isEmpty()) return items
    val groups: List<List<VodItem>> = if (index != null) {
        items.map { item -> index.versions(item).ifEmpty { listOf(item) } }
    } else {
        val names = items.map { favoriteNameKey(it.name) }
        items.mapIndexed { i, item ->
            items.filterIndexed { j, other ->
                val a = item.tmdb
                val b = other.tmdb
                when {
                    other.id == item.id -> true
                    a != null && b != null -> a == b
                    else -> names[i].isNotEmpty() && names[i] == names[j] && sameYear(item.year, other.year)
                }
            }
        }
    }
    val seen = HashSet<Long>()
    val result = ArrayList<VodItem>(items.size)
    for ((position, versions) in groups.withIndex()) {
        val item = items[position]
        if (item.id in seen) continue
        versions.mapTo(seen) { it.id }
        seen += item.id
        if (versions.size < 2) {
            result += item
            continue
        }
        val chosen = choose(titleKey(versions), versions)
        result += chosen.copy(versions = versions.map { it.id })
    }
    return result
}
