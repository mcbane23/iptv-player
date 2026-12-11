package com.bane23.iptvplayer.data.repo

import androidx.room.withTransaction
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.db.VodItemEntity
import com.bane23.iptvplayer.data.text.SearchText
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Spiskovi filmova i serija u bazi (tabela `vod_items`). Ceo spisak liste se upisuje odjednom kad stigne,
 * a ekrani posle čitaju samo ono što prikazuju, umesto da ceo katalog drže u memoriji.
 */
@Singleton
class VodCatalogStore @Inject constructor(private val db: AppDatabase) {

    private val dao get() = db.vodItemDao()

    /**
     * Zamenjuje spisak [kind] liste [playlistId] sa [items] (redom kojim ih šalje provajder). Upisuje se u
     * jednoj transakciji, pa ekrani do kraja upisa vide stari spisak, a posle odmah ceo novi.
     * [categoryNames]: naziv kategorije po ID-ju, za jezik i 4K kad ih naziv stavke ne kaže.
     */
    suspend fun replace(playlistId: Long, kind: VodKind, items: List<VodItem>, categoryNames: Map<String, String>) {
        val kindKey = kindKey(kind)
        db.withTransaction {
            dao.deleteKind(playlistId, kindKey)
            val batch = ArrayList<VodItemEntity>(BATCH)
            items.forEachIndexed { position, item ->
                batch.add(vodItemEntity(playlistId, kindKey, position, item, item.categoryId?.let(categoryNames::get)))
                if (batch.size == BATCH) {
                    dao.insertAll(batch)
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) dao.insertAll(batch)
            dao.joinNameGroups(playlistId, kindKey)
        }
    }

    suspend fun count(playlistId: Long, kind: VodKind): Int = dao.count(playlistId, kindKey(kind))

    /** Sadržaj kategorije iz baze, redom kojim ga šalje provajder; prazno kad je nema u upisanom spisku. */
    suspend fun category(playlistId: Long, kind: VodKind, categoryId: String): List<VodItem> =
        dao.inCategory(playlistId, kindKey(kind), categoryId).map { it.toVodItem() }

    companion object {
        private const val BATCH = 1_000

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
        groupKey = if (tmdb != null) "t$tmdb" else "n$nameKey/${item.year}",
    )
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
