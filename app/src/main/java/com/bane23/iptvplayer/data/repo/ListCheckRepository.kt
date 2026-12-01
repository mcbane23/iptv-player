package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.data.crypto.PasswordCipher
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.db.PlaylistEntity
import com.bane23.iptvplayer.data.xtream.XtreamApi
import com.bane23.iptvplayer.data.xtream.XtreamUrls
import com.bane23.iptvplayer.domain.PlaylistType
import com.bane23.iptvplayer.domain.StreamSource
import com.bane23.iptvplayer.player.PlaybackActivity
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Brojevi za karticu liste: kanali, filmovi, serije i koliko vodič pokriva. */
data class ListStats(
    /** Različiti kanali (isti kanal u više kategorija se broji jednom). */
    val channels: Int,
    val movies: Int?,
    val series: Int?,
    /** Kraj poslednje emisije u vodiču; null kad vodiča nema. */
    val guideUntil: Long?,
    /** Koliko kanala ima program u vodiču (emisiju koja se još nije završila). */
    val guideChannels: Int,
    /** Radio stanice (vidi `RadioMatch`); 0 kad ih lista nema. */
    val radio: Int = 0,
) {
    /** Udeo kanala sa programom, 0 do 100. */
    val guidePercent: Int get() = if (channels <= 0) 0 else (guideChannels * 100 / channels)

    /** Kanali bez programa u vodiču. */
    val withoutGuide: Int get() = (channels - guideChannels).coerceAtLeast(0)
}

/** Rezultat merenja brzine veze do servera liste. */
sealed interface SpeedResult {
    /**
     * Izmerena brzina u Mb/s: prosek i najmanja i najveća u pojedinačnim sekundama, i odziv (ms do
     * prvih podataka). [live] kad se merilo preko kanala uživo (lista bez filmova): tada je rezultat
     * najviše brzina samog kanala, a ne cele veze.
     */
    data class Measured(val averageMbps: Double, val minMbps: Double, val maxMbps: Double, val latencyMs: Long, val live: Boolean) : SpeedResult
    /** Nešto se gleda; merenje bi zauzelo vezu koju lista možda dozvoljava samo jednu. */
    data object Busy : SpeedResult
    /** Nema aktivne liste ili server nije poslao podatke. */
    data object Failed : SpeedResult
}

/** Ishod jednog koraka provere liste. */
enum class CheckLevel { OK, WARN, FAIL, SKIPPED }

/** Rezultat provere liste, korak po korak; tekst za prikaz pravi ekran. */
data class ListCheck(
    /** Odziv servera u ms; null kad nije odgovorio ([serverLevel] FAIL) ili lista nema server (fajl). */
    val serverMs: Long?,
    val serverLevel: CheckLevel,
    /** Xtream nalog; [accountLevel] je SKIPPED za M3U liste. */
    val accountLevel: CheckLevel,
    val accountStatus: String?,
    val accountExpiresAt: Long?,
    val activeConnections: Int?,
    val maxConnections: Int?,
    val stats: ListStats,
    val contentsLevel: CheckLevel,
    val guideLevel: CheckLevel,
    /** Probno puštanje: kanal i koliko je trebalo do prvih podataka; SKIPPED dok nešto drugo gleda. */
    val streamLevel: CheckLevel,
    val streamChannel: String?,
    val streamMs: Long?,
)

/**
 * Stanje liste i provera „Proveri listu”: server, nalog, spisak, vodič i probno puštanje jednog kanala.
 * Provera ne menja ništa u listi. Probno puštanje drži jednu vezu par sekundi, pa se preskače dok
 * nešto drugo u aplikaciji gleda (mnogi nalozi dozvoljavaju samo jednu vezu).
 */
@Singleton
class ListCheckRepository @Inject constructor(
    private val db: AppDatabase,
    private val api: XtreamApi,
    private val cipher: PasswordCipher,
    private val channels: ChannelRepository,
    private val vod: VodRepository,
    private val settings: com.bane23.iptvplayer.data.prefs.SettingsStore,
    private val client: OkHttpClient,
) {
    // Provera ne sme da visi: cela veza (i čitanje prvih podataka) ima rok.
    private val checkClient: OkHttpClient = client.newBuilder()
        .callTimeout(TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        .build()
    private val playlistDao = db.playlistDao()
    private val channelDao = db.channelDao()
    private val epgDao = db.epgDao()

    suspend fun stats(playlistId: Long): ListStats = withContext(Dispatchers.IO) {
        val playlist = playlistDao.getById(playlistId)
        val now = System.currentTimeMillis()
        ListStats(
            channels = channelDao.distinctCount(playlistId),
            movies = playlist?.movieCount,
            series = playlist?.seriesCount,
            guideUntil = epgDao.guideUntil(playlistId)?.takeIf { it > now },
            guideChannels = channelDao.withGuideCount(playlistId, now),
            radio = channelDao.radioCount(playlistId),
        )
    }

    suspend fun check(playlistId: Long): ListCheck? = withContext(Dispatchers.IO) {
        val playlist = playlistDao.getById(playlistId) ?: return@withContext null
        val stats = stats(playlistId)
        var serverMs: Long? = null
        var serverLevel = CheckLevel.SKIPPED
        var accountLevel = CheckLevel.SKIPPED
        var status: String? = null
        var expiresAt: Long? = null
        var active: Int? = null
        var max: Int? = null
        if (playlist.type == PlaylistType.XTREAM) {
            val start = System.nanoTime()
            val user = try {
                xtreamUser(playlist)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (user == null) {
                serverLevel = CheckLevel.FAIL
                accountLevel = CheckLevel.FAIL
            } else {
                serverMs = (System.nanoTime() - start) / 1_000_000
                serverLevel = serverLevel(serverMs)
                status = user.status
                expiresAt = user.expiresAtSeconds?.let { it * 1000 }
                active = user.activeConnections
                max = user.maxConnections
                accountLevel = accountLevel(user.isAuthenticated, user.status, expiresAt, System.currentTimeMillis())
            }
        } else if (playlist.type == PlaylistType.M3U_URL) {
            val ms = timeToHeaders(playlist.source, playlist.userAgent)
            serverMs = ms
            serverLevel = if (ms == null) CheckLevel.FAIL else serverLevel(ms)
        }
        val probe = probe(playlistId)
        ListCheck(
            serverMs = serverMs,
            serverLevel = serverLevel,
            accountLevel = accountLevel,
            accountStatus = status,
            accountExpiresAt = expiresAt,
            activeConnections = active,
            maxConnections = max,
            stats = stats,
            contentsLevel = if (stats.channels > 0) CheckLevel.OK else CheckLevel.FAIL,
            guideLevel = guideLevel(stats),
            streamLevel = probe.level,
            streamChannel = probe.channel,
            streamMs = probe.ms,
        )
    }

    /**
     * Meri brzinu veze do servera aktivne liste: kratko preuzimanje filma (server ga šalje punom
     * brzinom), a za listu bez filmova preko kanala uživo. Traje najviše [SPEED_MS].
     */
    suspend fun speedTest(): SpeedResult = withContext(Dispatchers.IO) {
        if (PlaybackActivity.playing.first()) return@withContext SpeedResult.Busy
        val playlistId = settings.activePlaylistId.first() ?: return@withContext SpeedResult.Failed
        val playlist = playlistDao.getById(playlistId) ?: return@withContext SpeedResult.Failed
        val movie = if (playlist.type == PlaylistType.XTREAM) {
            try {
                vod.allItems(VodKind.MOVIES).firstOrNull { !it.extension.isNullOrBlank() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val source = if (movie != null) {
            vod.movieSource(movie.id, movie.extension!!)
        } else {
            val channel = channelDao.probeChannel(playlistId) ?: return@withContext SpeedResult.Failed
            channels.streamSource(channel.id) ?: return@withContext SpeedResult.Failed
        }
        for (url in source.urls) {
            val measured = try {
                measure(url, source)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (measured != null) {
                val (latency, perSecond) = measured
                return@withContext speedOf(latency, perSecond, live = movie == null) ?: continue
            }
        }
        SpeedResult.Failed
    }

    /** Odziv i broj bajtova u svakoj celoj sekundi preuzimanja; null kad server ne pošalje ništa. */
    private fun measure(url: String, source: StreamSource): Pair<Long, List<Long>>? {
        val request = Request.Builder().url(url).apply {
            source.userAgent?.let { header("User-Agent", it) }
            source.referrer?.let { header("Referer", it) }
        }.build()
        val speedClient = client.newBuilder().callTimeout(SPEED_MS + TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS).build()
        speedClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val input = response.body.byteStream()
            val buffer = ByteArray(SPEED_BUFFER)
            val start = System.nanoTime()
            var first = -1L
            var windowStart = 0L
            var windowBytes = 0L
            val windows = ArrayList<Long>()
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                val now = System.nanoTime()
                if (first < 0) {
                    first = now
                    windowStart = now
                }
                windowBytes += read
                if (now - windowStart >= 1_000_000_000L) {
                    windows += windowBytes
                    windowBytes = 0
                    windowStart = now
                }
                if ((now - first) / 1_000_000 >= SPEED_MS) break
            }
            if (first < 0) return null
            if (windows.isEmpty() && windowBytes > 0) {
                // Sve je stiglo za manje od sekunde (mali fajl): računa se srazmerno.
                val seconds = ((System.nanoTime() - windowStart) / 1e9).coerceAtLeast(0.1)
                windows += (windowBytes / seconds).toLong()
            }
            return (first - start) / 1_000_000 to windows
        }
    }

    private class Probe(val level: CheckLevel, val channel: String?, val ms: Long?)

    /** Probno puštanje: koliko treba do prvih podataka sa kanala koji je poslednji gledan (ili prvog). */
    private suspend fun probe(playlistId: Long): Probe {
        if (PlaybackActivity.playing.first()) return Probe(CheckLevel.SKIPPED, null, null)
        val channel = channelDao.probeChannel(playlistId) ?: return Probe(CheckLevel.FAIL, null, null)
        val source = channels.streamSource(channel.id) ?: return Probe(CheckLevel.FAIL, channel.name, null)
        val ms = firstData(source)
        return Probe(streamLevel(ms), channel.name, ms)
    }

    private suspend fun xtreamUser(playlist: PlaylistEntity) = run {
        val server = XtreamUrls.normalizeServer(playlist.source) ?: return@run null
        val username = playlist.username ?: return@run null
        val password = cipher.decrypt(playlist.passwordEncrypted ?: return@run null)
        api.account(XtreamUrls.playerApi(server, username, password), playlist.userAgent).userInfo
    }

    /** Vreme do odgovora servera (zaglavlja), u ms; null kad ne odgovori. Telo se ne čita. */
    private suspend fun timeToHeaders(url: String, userAgent: String?): Long? = try {
        val request = Request.Builder().url(url).apply { userAgent?.let { header("User-Agent", it) } }.build()
        val start = System.nanoTime()
        checkClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else (System.nanoTime() - start) / 1_000_000
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Vreme do prvih podataka strima, u ms; null kad ne stignu (probaju se sve adrese redom). */
    private suspend fun firstData(source: StreamSource): Long? {
        for (url in source.urls) {
            val ms = try {
                val request = Request.Builder().url(url).apply {
                    source.userAgent?.let { header("User-Agent", it) }
                    source.referrer?.let { header("Referer", it) }
                }.build()
                val start = System.nanoTime()
                checkClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val buffer = ByteArray(PROBE_BYTES)
                    if (response.body.byteStream().read(buffer) <= 0) null else (System.nanoTime() - start) / 1_000_000
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (ms != null) return ms
        }
        return null
    }

    companion object {
        private const val TIMEOUT_MS = 10_000L
        private const val PROBE_BYTES = 16 * 1024

        /** Server koji odgovara sporije od ovoga je upozorenje. */
        const val SLOW_SERVER_MS = 1_500L

        /** Kanal kome prvi podaci stižu sporije od ovoga je upozorenje. */
        const val SLOW_STREAM_MS = 2_500L

        /** Vodič koji pokriva manje kanala od ovoga (%) je upozorenje. */
        const val GUIDE_WARN_PERCENT = 50

        /** Najduže merenje brzine. */
        const val SPEED_MS = 8_000L
        private const val SPEED_BUFFER = 64 * 1024

        /** Brzina iz broja bajtova po sekundama: prosek, najmanja i najveća, u Mb/s. */
        fun speedOf(latencyMs: Long, bytesPerSecond: List<Long>, live: Boolean): SpeedResult.Measured? {
            if (bytesPerSecond.isEmpty()) return null
            val mbps = bytesPerSecond.map { it * 8 / 1_000_000.0 }
            return SpeedResult.Measured(mbps.average(), mbps.min(), mbps.max(), latencyMs, live)
        }

        /** Okvirno potrebna brzina za 4K i za HD sliku, u Mb/s. */
        const val UHD_MBPS = 25.0
        const val HD_MBPS = 8.0

        fun serverLevel(ms: Long): CheckLevel = if (ms > SLOW_SERVER_MS) CheckLevel.WARN else CheckLevel.OK

        fun streamLevel(ms: Long?): CheckLevel = when {
            ms == null -> CheckLevel.FAIL
            ms > SLOW_STREAM_MS -> CheckLevel.WARN
            else -> CheckLevel.OK
        }

        fun guideLevel(stats: ListStats): CheckLevel = when {
            stats.guideUntil == null || stats.guideChannels == 0 -> CheckLevel.FAIL
            stats.guidePercent < GUIDE_WARN_PERCENT -> CheckLevel.WARN
            else -> CheckLevel.OK
        }

        fun accountLevel(authenticated: Boolean, status: String?, expiresAt: Long?, now: Long): CheckLevel {
            val state = status?.lowercase()
            return when {
                !authenticated -> CheckLevel.FAIL
                state == "expired" || state == "banned" || state == "disabled" -> CheckLevel.FAIL
                expiresAt != null && expiresAt <= now -> CheckLevel.FAIL
                expiresAt != null && expiresAt - now < WEEK_MS -> CheckLevel.WARN
                else -> CheckLevel.OK
            }
        }

        private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
    }
}
