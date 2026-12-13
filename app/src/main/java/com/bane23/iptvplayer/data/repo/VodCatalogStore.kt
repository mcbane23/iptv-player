package com.bane23.iptvplayer.data.repo

import android.os.SystemClock
import android.util.Log
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.db.DbTiming
import com.bane23.iptvplayer.data.db.VodItemEntity
import com.bane23.iptvplayer.data.db.VodSlotEntity
import com.bane23.iptvplayer.data.db.VodSearchRow
import com.bane23.iptvplayer.data.text.SearchText
import javax.inject.Inject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Spiskovi filmova i serija u bazi (tabela `vod_items`). Ceo spisak liste se upisuje odjednom kad stigne,
 * a ekrani posle čitaju samo ono što prikazuju, umesto da ceo katalog drže u memoriji.
 */
@Singleton
class VodCatalogStore @Inject constructor(private val db: AppDatabase) {

    private val dao get() = db.vodItemDao()

    /** Važeći skup redova po listi i vrsti ("12/movie" -> "movie:b"), vidi VodSlotEntity. */
    private val slots = ConcurrentHashMap<String, String>()

    private val writeLock = Mutex()

    /**
     * Zamenjuje spisak [kind] liste [playlistId] sa [items] (redom kojim ih šalje provajder). Novi spisak se
     * upisuje pod drugom oznakom (vidi VodSlotEntity), u kratkim upisima sa predahom, pa ostali upisi i
     * čitanja ne čekaju. Ekrani do kraja upisa vide stari spisak, a posle odmah ceo novi.
     * [categoryNames]: naziv kategorije po ID-ju, za jezik i 4K kad ih naziv stavke ne kaže.
     */
    suspend fun replace(playlistId: Long, kind: VodKind, items: List<VodItem>, categoryNames: Map<String, String>) =
        writeLock.withLock {
            val started = SystemClock.elapsedRealtime()
            val base = kindKey(kind)
            val current = slot(playlistId, kind)
            val next = if (current == base) base + SECOND_SLOT else base
            // Ostatak prekinutog upisa (aplikacija ugašena usred upisa).
            deleteSlot(playlistId, next)
            // Grupe po nazivu se izračunaju pre upisa, da baza bude zauzeta samo za sam upis.
            val anchors = withContext(Dispatchers.Default) { NameAnchors(items) }
            // Redovi baze se prave po delovima: ceo spisak redova uz ceo spisak stavki ne staje u memoriju
            // slabijeg uređaja (projektor, 192 MB, pao sa stotinama hiljada filmova, 11. 12. 2026).
            var position = 0
            for (chunk in items.chunked(BATCH)) {
                val rows = chunk.map { item ->
                    anchors.apply(vodItemEntity(playlistId, next, position++, item, item.categoryId?.let(categoryNames::get)))
                }
                dao.insertAll(rows)
                delay(PAUSE_MS)
            }
            // Jedan mali upis: od sada svi čitaju novi spisak.
            dao.setSlot(VodSlotEntity(playlistId, base, next))
            slots["$playlistId/$base"] = next
            // Ko je baš sada čitao stari spisak stigne da ga dočita.
            delay(OLD_SLOT_GRACE_MS)
            deleteSlot(playlistId, current)
            Log.i(DbTiming.TAG, "spisak $base liste $playlistId (${items.size}) upisan za ${SystemClock.elapsedRealtime() - started} ms")
        }

    /**
     * Posao koji ne sme da teče uporedo sa upisom spiska (pravljenje indeksa reči, vidi VodSearchIndex).
     */
    suspend fun <T> exclusive(block: suspend () -> T): T = writeLock.withLock { block() }

    private suspend fun deleteSlot(playlistId: Long, key: String) {
        while (dao.deleteKindPart(playlistId, key, BATCH) > 0) delay(PAUSE_MS)
    }

    /** Oznaka važećeg spiska [kind] liste (vidi VodSlotEntity). */
    private suspend fun slot(playlistId: Long, kind: VodKind): String {
        val base = kindKey(kind)
        val key = "$playlistId/$base"
        slots[key]?.let { return it }
        val active = dao.activeSlot(playlistId, base) ?: base
        slots[key] = active
        return active
    }

    suspend fun count(playlistId: Long, kind: VodKind): Int = dao.count(playlistId, slot(playlistId, kind))

    /** Sadržaj kategorije iz baze, redom kojim ga šalje provajder; prazno kad je nema u upisanom spisku. */
    suspend fun category(playlistId: Long, kind: VodKind, categoryId: String): List<VodItem> =
        dao.inCategory(playlistId, slot(playlistId, kind), categoryId).map { it.toVodItem() }

    /** Ceo spisak (kategorija „sve”), redom kojim ga šalje provajder. */
    suspend fun all(playlistId: Long, kind: VodKind): List<VodItem> = dao.all(playlistId, slot(playlistId, kind)).map { it.toVodItem() }

    /**
     * Kandidati za pretragu [needle] (već sređen tekst), redom iz spiska; konačan izbor pravi
     * SearchText.search. Svaki prolaz kroz spisak od stotine hiljada stavki na slabom uređaju traje (oko
     * 1,5 s na projektoru), pa se spisak prolazi što ređe:
     * - za upit dovoljno dug za poklapanje uz grešku prvo se traže stavke koje sadrže bar jedan deo upita
     *   (vidi SearchText.nearParts); među njima su i sve koje sadrže ceo upit. Kad ih je manje od [nearLimit],
     *   spisak je pređen do kraja i to je sve.
     * - inače (kraći upit, ili su delovi upita toliko česti da je granica dostignuta) traže se još i stavke
     *   koje sadrže ceo upit, najviše [exactLimit]: taj prolaz staje čim ih nađe dovoljno.
     * Omiljeni ([favorites]) se čitaju posebno, pa ne zavise od granica.
     */
    suspend fun searchRows(
        playlistId: Long,
        kind: VodKind,
        needle: String,
        exactLimit: Int,
        nearLimit: Int,
        favorites: Collection<Long>,
    ): List<VodSearchRow> {
        val kindKey = slot(playlistId, kind)
        val rows = LinkedHashMap<Long, VodSearchRow>()
        for (chunk in favorites.distinct().chunked(CHUNK)) {
            for (row in dao.searchRowsByIds(playlistId, kindKey, chunk)) rows[row.itemId] = row
        }
        var complete = false
        if (needle.length >= SearchText.MIN_NEAR_LENGTH) {
            val (first, second) = SearchText.nearParts(needle)
            val near = dao.searchRows(playlistId, kindKey, likeContains(first), likeContains(second), nearLimit)
            complete = near.size < nearLimit
            if (!complete) {
                val whole = likeContains(needle)
                for (row in dao.searchRows(playlistId, kindKey, whole, whole, exactLimit)) rows.putIfAbsent(row.itemId, row)
            }
            for (row in near) rows.putIfAbsent(row.itemId, row)
        } else {
            val whole = likeContains(needle)
            for (row in dao.searchRows(playlistId, kindKey, whole, whole, exactLimit)) rows.putIfAbsent(row.itemId, row)
        }
        return rows.values.toList()
    }

    /**
     * Kandidati za pretragu po rečima (indeks `vod_search`), redom iz spiska: stavke čije reči počinju rečima
     * upita [needle], najviše [exactLimit]; kad ih je manje i upit je dovoljno dug za poklapanje uz grešku,
     * i stavke čije reči počinju sa prva tri slova reči upita (najviše [nearLimit]), za SearchText.nearRank.
     * Omiljeni ([favorites]) se čitaju posebno, po ID-ju.
     */
    suspend fun searchWordRows(
        playlistId: Long,
        kind: VodKind,
        needle: String,
        exactLimit: Int,
        nearLimit: Int,
        favorites: Collection<Long>,
    ): List<VodSearchRow> {
        val kindKey = slot(playlistId, kind)
        val rows = LinkedHashMap<Long, VodSearchRow>()
        for (chunk in favorites.distinct().chunked(CHUNK)) {
            for (row in dao.searchRowsByIds(playlistId, kindKey, chunk)) rows[row.itemId] = row
        }
        val exactQuery = SearchText.wordsQuery(needle)
        if (exactQuery.isEmpty()) return rows.values.toList()
        val exact = dao.searchWords(playlistId, kindKey, exactQuery, exactLimit)
        for (row in exact) rows.putIfAbsent(row.itemId, row)
        if (needle.length >= SearchText.MIN_NEAR_LENGTH && exact.size < exactLimit) {
            val nearQuery = SearchText.wordsQuery(needle, NEAR_PREFIX)
            if (nearQuery != exactQuery) {
                for (row in dao.searchWords(playlistId, kindKey, nearQuery, nearLimit)) rows.putIfAbsent(row.itemId, row)
            }
        }
        return rows.values.toList()
    }

    /** ID-jevi stavki u kategorijama [categoryIds]. */
    suspend fun idsInCategories(playlistId: Long, kind: VodKind, categoryIds: Collection<String>): List<Long> =
        categoryIds.distinct().chunked(CHUNK).flatMap { dao.idsInCategories(playlistId, slot(playlistId, kind), it) }

    /** Stavke [ids] redom kojim su date; ID kojeg nema u upisanom spisku se preskače. */
    suspend fun itemsInOrder(playlistId: Long, kind: VodKind, ids: List<Long>): List<VodItem> {
        val byId = byIds(playlistId, kind, ids).associateBy { it.id }
        return ids.mapNotNull(byId::get)
    }

    /** ID-jevi stavki [ids] i svih njihovih verzija (ista grupa, vidi [groupKeyOf]). */
    suspend fun withVersions(playlistId: Long, kind: VodKind, ids: Collection<Long>): Set<Long> {
        val all = HashSet<Long>(ids)
        for (chunk in ids.distinct().chunked(CHUNK)) all += dao.versionIdsOf(playlistId, slot(playlistId, kind), chunk)
        return all
    }

    /** Najskorije dodato van kategorija [excluded], najnovije prvo. */
    suspend fun recent(playlistId: Long, kind: VodKind, excluded: Collection<String>, limit: Int): List<VodItem> =
        // Prazan spisak u `NOT IN ()` nije svuda isti, pa ide vrednost koje nema.
        dao.recent(playlistId, slot(playlistId, kind), excluded.toList().ifEmpty { listOf(NO_CATEGORY) }, limit).map { it.toVodItem() }

    suspend fun byIds(playlistId: Long, kind: VodKind, ids: Collection<Long>): List<VodItem> =
        ids.distinct().chunked(CHUNK).flatMap { dao.byIds(playlistId, slot(playlistId, kind), it) }.map { it.toVodItem() }

    suspend fun byTmdb(playlistId: Long, kind: VodKind, tmdbIds: Collection<Long>): List<VodItem> =
        tmdbIds.distinct().chunked(CHUNK).flatMap { dao.byTmdb(playlistId, slot(playlistId, kind), it) }.map { it.toVodItem() }

    suspend fun firstWithExtension(playlistId: Long, kind: VodKind): VodItem? =
        dao.firstWithExtension(playlistId, slot(playlistId, kind))?.toVodItem()

    /**
     * Verzije naslova za svaku stavku iz [items]: stavke iz iste grupe (vidi [groupKeyOf]), redom iz spiska.
     * Stavka koje nema u upisanom spisku (npr. omiljena iz starijeg spiska) traži se po svom TMDB ID-ju,
     * odnosno nazivu i godini. Dva upita po 500 stavki, umesto celog spiska u memoriji.
     */
    internal suspend fun versionGroups(playlistId: Long, kind: VodKind, items: List<VodItem>): VersionGroups {
        val kindKey = slot(playlistId, kind)
        val groupOf = HashMap<Long, String>(items.size * 2)
        for (chunk in items.map { it.id }.distinct().chunked(CHUNK)) {
            for (row in dao.byIds(playlistId, kindKey, chunk)) groupOf[row.itemId] = row.groupKey
        }
        for (item in items) {
            if (item.id !in groupOf) {
                groupOf[item.id] = groupKeyOf(item.id, item.tmdbId?.takeIf { it > 0 }, favoriteNameKey(item.name), item.year)
            }
        }
        val groups = HashMap<String, MutableList<VodItem>>()
        for (chunk in groupOf.values.distinct().chunked(CHUNK)) {
            for (row in dao.inGroups(playlistId, kindKey, chunk)) groups.getOrPut(row.groupKey) { ArrayList(2) }.add(row.toVodItem())
        }
        return VersionGroups(groupOf.mapValues { (_, key) -> groups[key].orEmpty() })
    }

    companion object {
        private const val BATCH = 1_000

        /** Oznaka drugog skupa redova istog spiska (vidi VodSlotEntity). */
        private const val SECOND_SLOT = ":b"

        /** Predah između kratkih upisa, da ostali upiti dođu na red. */
        private const val PAUSE_MS = 15L

        private const val OLD_SLOT_GRACE_MS = 2_000L

        /** Toliko prvih slova svake reči upita mora da bude tačno za poklapanje uz grešku. */
        private const val NEAR_PREFIX = 3

        /** Najviše vrednosti u jednom `IN (...)` (SQLite dozvoljava 999 parametara). */
        private const val CHUNK = 500
        private const val NO_CATEGORY = "\u0000"

        private fun likeContains(text: String): String =
            "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

        fun kindKey(kind: VodKind): String = if (kind == VodKind.MOVIES) "movie" else "series"
    }
}

/**
 * Otisak spiska: vreme osvežavanja liste, broj stavki i zbir njihovih ID-jeva i mesta. Kad se razlikuje od
 * upisanog, spisak se upisuje u bazu ponovo.
 */
internal fun catalogSignature(stamp: Long, items: List<VodItem>): String {
    var sum = 0L
    items.forEachIndexed { index, item -> sum = sum * 31 + item.id * (index + 1) + item.added }
    return "${catalogSignaturePrefix(stamp)}${items.size}:$sum"
}

/** Početak otiska spiska preuzetog posle osvežavanja liste [stamp]. */
internal fun catalogSignaturePrefix(stamp: Long): String = "v1:$stamp:"

/** Red tabele `vod_items` za stavku [item]; sve izvedene kolone se računaju ovde, jednom. */
internal fun vodItemEntity(playlistId: Long, kind: String, position: Int, item: VodItem, categoryName: String?): VodItemEntity {
    val tmdb = item.tmdbId?.takeIf { it > 0 }
    val nameKey = favoriteNameKey(item.name)
    return VodItemEntity(
        playlistId = playlistId,
        kind = kind,
        itemId = item.id,
        position = position,
        name = item.name,
        poster = item.poster,
        rating = item.rating,
        ratingValue = item.rating?.toDoubleOrNull() ?: 0.0,
        extension = item.extension,
        tmdbId = tmdb,
        added = item.added,
        year = item.year,
        categoryId = item.categoryId,
        searchName = SearchText.normalize(item.name),
        nameKey = nameKey,
        ultraHd = isUltraHd(item.name, categoryName),
        language = versionLanguage(item.name, categoryName),
        // Isti oblik kao titleKey u VodVersions.kt, da sačuvani izbori verzija važe i dalje.
        groupKey = groupKeyOf(item.id, tmdb, nameKey, item.year),
    )
}

/** Grupa verzija: TMDB ID, a bez njega sređen naziv i godina; stavka bez naziva je sama svoja grupa. */
internal fun groupKeyOf(itemId: Long, tmdb: Long?, nameKey: String, year: Int): String = when {
    tmdb != null -> "t$tmdb"
    nameKey.isNotEmpty() -> "n$nameKey/$year"
    else -> "i$itemId"
}

/**
 * Stavka bez TMDB ID-ja ide u grupu prve stavke (po redu iz spiska) sa TMDB ID-jem koja ima isti sređen naziv
 * i godinu (godina 0 odgovara svakoj), isto kao kod prepoznavanja omiljenih u drugim listama. Računa se u
 * memoriji: isto to kao jedna SQL naredba sa podupitom za svaki red trajalo je na velikom spisku više minuta
 * i za to vreme držalo bazu (11. 12. 2026). Pamte se samo nazivi koji se zaista spajaju, ne redovi.
 */
internal class NameAnchors(items: List<VodItem>) {
    /** Sređen naziv -> (TMDB ID, godina) stavki sa TMDB ID-jem, redom iz spiska. */
    private val anchors = HashMap<String, MutableList<Anchor>>()

    private class Anchor(val tmdbId: Long, val year: Int)

    init {
        val wanted = HashSet<String>()
        for (item in items) {
            if (item.tmdbId?.takeIf { it > 0 } != null) continue
            val key = favoriteNameKey(item.name)
            if (key.isNotEmpty()) wanted.add(key)
        }
        if (wanted.isNotEmpty()) {
            for (item in items) {
                val tmdb = item.tmdbId?.takeIf { it > 0 } ?: continue
                val key = favoriteNameKey(item.name)
                if (key in wanted) anchors.getOrPut(key) { ArrayList(1) }.add(Anchor(tmdb, item.year))
            }
        }
    }

    fun apply(row: VodItemEntity): VodItemEntity {
        if (row.tmdbId != null || row.nameKey.isEmpty()) return row
        val anchor = anchors[row.nameKey]?.firstOrNull { it.year == row.year || it.year == 0 || row.year == 0 } ?: return row
        return row.copy(groupKey = "t${anchor.tmdbId}")
    }
}

/** Stavka spiska iz reda baze. */
internal fun VodItemEntity.toVodItem(): VodItem =
    VodItem(
        id = itemId,
        name = name,
        poster = poster,
        rating = rating,
        extension = extension,
        tmdbId = tmdbId,
        added = added,
        year = year,
        categoryId = categoryId,
    )
