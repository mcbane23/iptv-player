package com.bane23.iptvplayer.cast

import com.bane23.iptvplayer.data.cast.CastMatch
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.db.PlaylistEntity
import com.bane23.iptvplayer.data.prefs.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Mesto u listi (kanal, film ili epizoda) koje TV prepoznaje u svojoj listi. */
sealed interface CastTarget {
    data class Channel(val channelId: Long, val categoryId: Long?) : CastTarget

    data class Movie(val movieId: Long, val extension: String) : CastTarget

    data class Episode(val seriesId: Long, val episodeId: Long) : CastTarget
}

/**
 * Prepoznavanje istog sadržaja na telefonu i TV-u. Telefon pri slanju dodaje [CastMatch], a TV po
 * njemu traži isti kanal ili film u svojoj aktivnoj listi. Kad liste nisu iste, nema poklapanja i TV
 * pušta same adrese strima.
 */
@Singleton
class CastMatcher @Inject constructor(
    private val db: AppDatabase,
    private val settings: SettingsStore,
) {
    /** Telefon: [media] sa dodatim podacima za prepoznavanje (ako ih ima). */
    suspend fun withMatch(media: CastMedia): CastMedia = withContext(Dispatchers.IO) {
        val match = try {
            matchOf(media)
        } catch (_: RuntimeException) {
            null
        }
        media.copy(match = match)
    }

    private suspend fun matchOf(media: CastMedia): CastMatch? {
        val channelId = media.channelId
        if (channelId != null) {
            val channel = db.channelDao().getById(channelId) ?: return null
            val playlist = db.playlistDao().getById(channel.playlistId) ?: return null
            return CastMatch(playlistKey = keyOf(playlist), channelKey = channel.stableKey)
        }
        val vod = media.vod ?: return null
        val active = settings.activePlaylistId.first() ?: return null
        val playlist = db.playlistDao().getById(active) ?: return null
        val seriesId = vod.seriesId
        return if (seriesId != null) {
            CastMatch(playlistKey = keyOf(playlist), seriesId = seriesId, episodeId = vod.id)
        } else {
            CastMatch(playlistKey = keyOf(playlist), movieId = vod.id, extension = vod.extension)
        }
    }

    /** TV: isti kanal ili film u aktivnoj listi ovog uređaja, ili null. */
    suspend fun find(match: CastMatch?): CastTarget? = withContext(Dispatchers.IO) {
        if (match == null || match.playlistKey.isBlank()) return@withContext null
        try {
            val active = settings.activePlaylistId.first() ?: return@withContext null
            val playlist = db.playlistDao().getById(active) ?: return@withContext null
            if (keyOf(playlist) != match.playlistKey) return@withContext null
            val channelKey = match.channelKey
            val movieId = match.movieId
            val seriesId = match.seriesId
            val episodeId = match.episodeId
            when {
                channelKey != null ->
                    db.channelDao().byStableKey(active, channelKey)?.let { CastTarget.Channel(it.id, it.categoryId) }
                movieId != null -> CastTarget.Movie(movieId, match.extension.orEmpty().ifBlank { DEFAULT_EXTENSION })
                seriesId != null && episodeId != null -> CastTarget.Episode(seriesId, episodeId)
                else -> null
            }
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun keyOf(playlist: PlaylistEntity) =
        CastMatch.playlistKey(playlist.type.name, playlist.source, playlist.username)

    private companion object {
        const val DEFAULT_EXTENSION = "mp4"
    }
}
