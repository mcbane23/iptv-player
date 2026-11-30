package com.bane23.iptvplayer.cast

import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.data.repo.VodRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * Sastavlja ono što se šalje na TV za kanal, film ili epizodu izabranu u spisku, bez otvaranja
 * plejera na telefonu (veza sa TV-om je napravljena pre izbora sadržaja). Strim tada otvara samo TV.
 */
@Singleton
class CastMediaSource @Inject constructor(
    private val channels: ChannelRepository,
    private val vod: VodRepository,
) {
    suspend fun channel(channelId: Long, categoryId: Long?): CastMedia? = guarded {
        val channel = channels.getChannel(channelId) ?: return@guarded null
        val source = channels.streamSource(channelId) ?: return@guarded null
        channels.markWatched(channelId)
        CastMedia(
            title = channel.name,
            urls = source.urls,
            live = true,
            channelId = channelId,
            categoryId = categoryId,
            userAgent = source.userAgent,
            referrer = source.referrer,
        )
    }

    /** [startOver] zanemaruje zapamćenu poziciju, kao u plejeru. */
    suspend fun movie(movieId: Long, name: String, extension: String, poster: String?, startOver: Boolean): CastMedia? =
        guarded {
            val source = vod.movieSource(movieId, extension)
            val position = if (startOver) null else vod.movieProgress(movieId)?.takeIf { it.resumable }?.positionMs
            CastMedia(
                title = name,
                urls = source.urls,
                live = false,
                positionMs = position ?: 0,
                vod = CastVodItem(movieId, seriesId = null, title = name, poster = poster, extension = extension),
                userAgent = source.userAgent,
                referrer = source.referrer,
            )
        }

    suspend fun episode(seriesId: Long, episodeId: Long, startOver: Boolean): CastMedia? = guarded {
        val details = vod.series(seriesId)
        val episode = details.episodes.firstOrNull { it.id == episodeId } ?: return@guarded null
        val source = vod.episodeSource(episode.id, episode.extension)
        val position = if (startOver) null else vod.episodeProgress(episode.id)?.takeIf { it.resumable }?.positionMs
        CastMedia(
            title = listOfNotNull(details.name, episode.title).joinToString(" · "),
            urls = source.urls,
            live = false,
            positionMs = position ?: 0,
            vod = CastVodItem(episode.id, seriesId, title = details.name, poster = details.poster, extension = null),
            userAgent = source.userAgent,
            referrer = source.referrer,
        )
    }

    /** Greška mreže ili liste znači da nema šta da se pošalje. */
    private suspend fun guarded(block: suspend () -> CastMedia?): CastMedia? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
