package com.bane23.iptvplayer.data.repo

import androidx.room.withTransaction
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.db.FavoriteEntity
import com.bane23.iptvplayer.data.db.FavoriteListItemEntity
import com.bane23.iptvplayer.data.db.LiveFavoriteRow
import com.bane23.iptvplayer.data.db.PlaylistEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Omiljeni kanali zajednički svim listama (vidi `LiveFavoriteMatch.kt`). Kanal označen u jednoj listi
 * odmah postaje omiljen i u ostalim listama koje imaju isti kanal, u istoj sekciji. Lista koja se
 * doda ili osveži preuzima omiljene ostalih lista ([syncAll]). Uklanjanje iz omiljenih važi u svim
 * listama ([removeEverywhere]). Spojene liste se prikazuju zajedno, pa se između njih ne prenosi.
 */
@Singleton
class LiveFavoriteSync @Inject constructor(private val db: AppDatabase) {
    private val favoriteDao = db.favoriteDao()
    private val listDao = db.favoriteListDao()
    private val channelDao = db.channelDao()
    private val playlistDao = db.playlistDao()
    private val lock = Mutex()

    /** Svaka lista preuzima omiljene kanale ostalih lista koje još nema. */
    suspend fun syncAll() = lock.withLock {
        val playlists = playlistDao.getAll()
        if (playlists.size < 2) return@withLock
        val favorites = favoriteDao.allWithChannel().map { it.toSource() }
        if (favorites.isEmpty()) return@withLock
        for (target in playlists) {
            val foreign = favorites.filter { !sameScope(target, playlists.byId(it.playlistId)) }
            if (foreign.isEmpty()) continue
            val own = favorites.filter { it.playlistId == target.id }.map { it.variantKey }
            addTo(target.id, own, foreign)
        }
    }

    /**
     * Kanal [channelKey] liste [playlistId] je upravo postao omiljen (ili promenio sekciju): isti kanal
     * u ostalim listama postaje omiljen u istoj sekciji ([sectionId], null = bez sekcije). Gde je već
     * omiljen, premešta se u tu sekciju samo kad je [moveExisting] (korisnik je birao sekciju).
     */
    suspend fun spread(playlistId: Long, channelKey: String, sectionId: Long?, moveExisting: Boolean) = lock.withLock {
        val playlists = playlistDao.getAll()
        val source = playlists.byId(playlistId) ?: return@withLock
        val favorites = favoriteDao.allWithChannel().map { it.toSource() }
        val added = favorites.firstOrNull { it.playlistId == playlistId && it.channelKey == channelKey } ?: return@withLock
        val now = System.currentTimeMillis()
        for (target in playlists) {
            if (sameScope(target, source)) continue
            val own = favorites.filter { it.playlistId == target.id }
            val existing = own.filter { sameLiveChannel(it.variantKey, added.variantKey) }
            if (existing.isEmpty()) {
                addTo(target.id, own.map { it.variantKey }, listOf(added.copy(sectionId = sectionId)))
            } else if (moveExisting) {
                db.withTransaction {
                    for (favorite in existing) {
                        if (favorite.sectionId == sectionId) continue
                        listDao.deleteItems(target.id, favorite.channelKey)
                        if (sectionId != null) {
                            listDao.insertItem(FavoriteListItemEntity(sectionId, target.id, favorite.channelKey, now))
                        }
                    }
                }
            }
        }
    }

    /** Isti kanal kao kanal [name] liste [playlistId] prestaje da bude omiljen u ostalim listama. */
    suspend fun removeEverywhere(playlistId: Long, name: String, variantKey: String?) = lock.withLock {
        val key = variantKeyOf(name, variantKey)
        db.withTransaction {
            for (favorite in favoriteDao.allWithChannel()) {
                if (favorite.playlistId == playlistId) continue
                if (!sameLiveChannel(variantKeyOf(favorite.name, favorite.variantKey), key)) continue
                favoriteDao.delete(favorite.playlistId, favorite.channelKey)
                listDao.deleteItems(favorite.playlistId, favorite.channelKey)
            }
        }
    }

    private suspend fun addTo(playlistId: Long, ownKeys: List<String>, foreign: List<LiveFavoriteSource>) {
        val bases = foreign.map { variantBase(it.variantKey) }.filter { it.isNotEmpty() }.distinct()
        if (bases.isEmpty()) return
        val candidates = bases.chunked(QUERY_CHUNK).flatMap { channelDao.favoriteCandidates(playlistId, it) }
            .map { LiveFavoriteCandidate(it.stableKey, it.name, it.variantKey, it.sortOrder) }
        val adds = liveFavoritesToAdd(ownKeys, foreign, candidates)
        if (adds.isEmpty()) return
        val sections = listDao.all().mapTo(HashSet()) { it.id }
        db.withTransaction {
            for ((favorite, channel) in adds) {
                favoriteDao.insert(FavoriteEntity(playlistId, channel.stableKey, favorite.addedAt))
                val section = favorite.sectionId?.takeIf { it in sections } ?: continue
                listDao.insertItem(FavoriteListItemEntity(section, playlistId, channel.stableKey, favorite.addedAt))
            }
        }
    }

    private fun List<PlaylistEntity>.byId(id: Long): PlaylistEntity? = firstOrNull { it.id == id }

    /** Liste koje se prikazuju zajedno (obe spojene) ili ista lista. */
    private fun sameScope(a: PlaylistEntity, b: PlaylistEntity?): Boolean =
        b == null || a.id == b.id || (a.merged && b.merged)

    private fun LiveFavoriteRow.toSource() = LiveFavoriteSource(
        playlistId = playlistId,
        channelKey = channelKey,
        addedAt = addedAt,
        sectionId = sectionId,
        name = name,
        variantKey = variantKeyOf(name, variantKey),
    )

    private companion object {
        const val QUERY_CHUNK = 500
    }
}
