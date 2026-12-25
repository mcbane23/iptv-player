package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.data.diag.BackgroundLog
import androidx.room.withTransaction
import com.bane23.iptvplayer.data.crypto.PasswordCipher
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.db.EpgChannelEntity
import com.bane23.iptvplayer.data.db.EpgLinkEntity
import com.bane23.iptvplayer.data.db.EpgImportEntity
import com.bane23.iptvplayer.data.db.EpgProgramEntity
import com.bane23.iptvplayer.data.db.PlaylistEntity
import com.bane23.iptvplayer.work.EpgScheduler
import com.bane23.iptvplayer.data.epg.GuideChannel
import com.bane23.iptvplayer.data.epg.XmltvItem
import com.bane23.iptvplayer.data.epg.XmltvParser
import com.bane23.iptvplayer.data.text.TextCharset
import com.bane23.iptvplayer.data.xtream.XtreamUrls
import com.bane23.iptvplayer.domain.NowNext
import com.bane23.iptvplayer.domain.nowNextOf
import com.bane23.iptvplayer.domain.PlaylistType
import com.bane23.iptvplayer.domain.Program
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.ConnectException
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Stanje vodiča jedne liste, za prikaz na ekranu vodiča. */
data class EpgStatus(
    val loading: Boolean = false,
    /** Kratak tehnički opis poslednje greške, ili null ako je poslednje učitavanje uspelo. */
    val error: String? = null,
    /** Lista nema nijedan izvor vodiča. */
    val noSource: Boolean = false,
    val hasPrograms: Boolean = false,
    val refreshedAt: Long? = null,
)

/** TV vodič: učitavanje XMLTV-a u bazu i čitanje emisija. */
@Singleton
class EpgRepository @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val db: AppDatabase,
    private val httpClient: OkHttpClient,
    private val cipher: PasswordCipher,
    private val scheduler: EpgScheduler,
) {
    private val playlistDao = db.playlistDao()
    private val channelDao = db.channelDao()
    private val epgDao = db.epgDao()

    private data class Progress(val loading: Boolean = false, val error: String? = null, val noSource: Boolean = false)

    private val progress = MutableStateFlow<Map<Long, Progress>>(emptyMap())

    /** Dva učitavanja ne idu u isto vreme: vodiči su veliki, a upis u bazu je ionako jedan po jedan. */
    private val refreshLock = Mutex()

    fun observeStatus(playlistId: Long): Flow<EpgStatus> = combine(
        progress,
        epgDao.observeHasPrograms(playlistId),
        playlistDao.observeById(playlistId),
    ) { all, hasPrograms, playlist ->
        val current = all[playlistId] ?: Progress()
        EpgStatus(
            loading = current.loading,
            error = current.error,
            noSource = current.noSource,
            hasPrograms = hasPrograms,
            refreshedAt = playlist?.epgRefreshedAt,
        )
    }

    /** Zakazuje učitavanje vodiča u pozadini; rezultat se vidi kroz [observeStatus]. */
    fun requestRefresh(playlistId: Long) {
        setProgress(playlistId, Progress(loading = true))
        scheduler.refreshNow(playlistId)
    }

    /**
     * Osvežava vodiče koji su stariji od nekoliko sati i briše emisije koje su odavno završene. Lista za koju
     * [skip] kaže da je preskoči ostaje za sledeći put; [onStart] se zove pre preuzimanja svake liste.
     */
    suspend fun refreshStale(skip: (Long) -> Boolean = { false }, onStart: (Long) -> Unit = {}) {
        val now = System.currentTimeMillis()
        prune(now)
        for (playlist in playlistDao.getAll()) {
            val refreshedAt = playlist.epgRefreshedAt
            if (refreshedAt != null && now - refreshedAt <= STALE_AFTER_MS) continue
            // [skip]: posao u pozadini je ovu listu nedavno već pokušao (vidi BackgroundGuard).
            if (skip(playlist.id)) continue
            onStart(playlist.id)
            refresh(playlist.id)
        }
    }

    /** Liste koje imaju izvor vodiča, a vodič im je stariji od [olderThanMs] (ili ga nema). */
    suspend fun staleGuides(olderThanMs: Long): List<Long> = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - olderThanMs
        playlistDao.getAll().filter { (it.epgRefreshedAt ?: 0L) < cutoff && sourceUrl(it) != null }.map { it.id }
    }

    /** Briše emisije koje su odavno završene (kao redovno osvežavanje, vidi [refreshStale]). */
    suspend fun pruneOld() = withContext(Dispatchers.IO) { prune(System.currentTimeMillis()) }

    /** Preuzima vodič liste i upisuje emisije za njene kanale. Vraća true ako je uspelo. */
    suspend fun refresh(playlistId: Long): Boolean = withContext(Dispatchers.IO) {
        refreshLock.withLock {
            val playlist = playlistDao.getById(playlistId) ?: return@withLock false
            val url = sourceUrl(playlist)
            if (url == null) {
                setProgress(playlistId, Progress(noSource = true))
                return@withLock false
            }
            setProgress(playlistId, Progress(loading = true))
            val generation = System.currentTimeMillis()
            try {
                import(playlist, url, generation)
                setProgress(playlistId, Progress())
                true
            } catch (e: CancellationException) {
                // Otkazana korutina ne može više ništa da upiše, pa se delimično učitan vodič briše ovako.
                withContext(NonCancellable) {
                    epgDao.deleteGeneration(playlistId, generation)
                    epgDao.clearImport(playlistId)
                }
                setProgress(playlistId, Progress())
                throw e
            } catch (e: Exception) {
                epgDao.deleteGeneration(playlistId, generation)
                epgDao.clearImport(playlistId)
                // Poruka izuzetka može da sadrži adresu sa lozinkom, zato se prikazuje samo vrsta greške.
                val detail = if (e is HttpStatusException) "HTTP ${e.code}" else e.javaClass.simpleName
                setProgress(playlistId, Progress(error = detail))
                false
            }
        }
    }

    /** Šta je na kanalu sada i šta sledi. */
    suspend fun nowNext(channelId: Long): NowNext {
        val channel = channelDao.getById(channelId) ?: return NowNext()
        val key = channel.epgKey ?: return NowNext()
        val now = System.currentTimeMillis()
        // Vodiči ponekad imaju emisije koje se preklapaju (npr. stara emisija sa predugim krajem): zato
        // se čita nekoliko redova, a „Sledeće” je prva emisija koja tek počinje, ne druga po redu.
        val upcoming = epgDao.upcoming(channel.playlistId, key, now, limit = NOW_NEXT_ROWS).map { it.toDomain() }
        return nowNextOf(upcoming, now)
    }

    /** Emisije kanala koje tek počinju, najviše [limit], po redu. */
    suspend fun later(channelId: Long, limit: Int): List<Program> {
        val channel = channelDao.getById(channelId) ?: return emptyList()
        val key = channel.epgKey ?: return emptyList()
        val now = System.currentTimeMillis()
        return epgDao.upcoming(channel.playlistId, key, now, limit = limit + 1)
            .map { it.toDomain() }
            .filter { it.startMs > now }
            .take(limit)
    }

    /** Emisije kanala koje se bar delom prikazuju u periodu od [from] do [to]. */
    suspend fun programs(channelId: Long, from: Long, to: Long): List<Program> {
        val channel = channelDao.getById(channelId) ?: return emptyList()
        val key = channel.epgKey ?: return emptyList()
        return epgDao.range(channel.playlistId, key, from, to).map { it.toDomain() }
    }

    /** Svi kanali koje vodič liste sadrži, za ručno povezivanje. Prazno dok se vodič bar jednom ne učita. */
    suspend fun guideChannels(playlistId: Long): List<GuideChannel> =
        epgDao.guideChannels(playlistId).map { GuideChannel(it.epgKey, it.name) }

    /** Emisija koja je sada na kanalu vodiča [key], ako je vodič ima. */
    suspend fun nowOn(playlistId: Long, key: String): Program? {
        val now = System.currentTimeMillis()
        return epgDao.upcoming(playlistId, key, now, limit = 1).firstOrNull()?.takeIf { it.startMs <= now }?.toDomain()
    }

    /** Kanal vodiča koji je korisnik ručno izabrao za kanal liste, ili null ako nije birao. */
    suspend fun linkedKey(channelId: Long): String? {
        val channel = channelDao.getById(channelId) ?: return null
        return epgDao.linkedKey(channel.playlistId, channel.stableKey)
    }

    /**
     * Ručno vezuje kanal liste za kanal vodiča [key]; null briše vezu i vraća kanal na oznaku iz liste.
     * Program se vidi odmah koliko ga ima sačuvanog, a ceo se učitava u pozadini.
     */
    suspend fun linkGuide(channelId: Long, key: String?) {
        val channel = channelDao.getById(channelId) ?: return
        db.withTransaction {
            if (key == null) {
                epgDao.deleteLink(channel.playlistId, channel.stableKey)
                channelDao.setEpgKeyOf(channel.id, channel.tvgId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() })
            } else {
                epgDao.upsertLink(EpgLinkEntity(channel.playlistId, channel.stableKey, key))
                channelDao.setEpgKeyOf(channel.id, key)
            }
        }
        requestRefresh(channel.playlistId)
    }

    /** Izvor vodiča: link koji je uneo korisnik, pa link iz M3U zaglavlja, pa Xtream nalog. */
    private fun sourceUrl(playlist: PlaylistEntity): String? {
        playlist.epgUrlOverride?.takeIf { it.isNotBlank() }?.let { return it }
        playlist.epgUrl?.takeIf { it.isNotBlank() }?.let { return it }
        if (playlist.type != PlaylistType.XTREAM) return null
        val server = XtreamUrls.normalizeServer(playlist.source) ?: return null
        val username = playlist.username ?: return null
        val password = try {
            cipher.decrypt(playlist.passwordEncrypted ?: return null)
        } catch (_: Exception) {
            return null
        }
        return XtreamUrls.xmltv(server, username, password)
    }

    private suspend fun import(playlist: PlaylistEntity, url: String, generation: Long) {
        val channels = channelDao.epgRows(playlist.id)
        // Ručno povezani kanali imaju prednost; ostali sa tvg-id se vezuju preko njega, a preostali
        // preko naziva kanala iz vodiča.
        val links = epgDao.links(playlist.id).associate { it.stableKey to it.epgKey }
        val linkedIds = HashMap<String, MutableList<Long>>()
        val wanted = HashSet<String>()
        val idsByName = HashMap<String, MutableList<Long>>()
        for (channel in channels) {
            val linked = links[channel.stableKey]
            if (linked != null) {
                wanted.add(linked)
                linkedIds.getOrPut(linked) { ArrayList(1) }.add(channel.id)
                continue
            }
            val tvgId = channel.tvgId?.trim()?.lowercase()
            if (!tvgId.isNullOrEmpty()) {
                wanted.add(tvgId)
            } else {
                idsByName.getOrPut(channel.name.trim().lowercase()) { ArrayList(1) }.add(channel.id)
            }
        }
        val matchedByName = HashMap<String, MutableList<Long>>()
        // Za kanale sa arhivom iz M3U liste vodič se čuva danima unazad (vidi ArchiveRepository).
        val archiveIds = HashSet<Long>()
        val archiveKeys = HashSet<String>()
        for (channel in channels) {
            val type = channel.catchupType
            if (type == null || type == ArchiveRepository.TYPE_XTREAM) continue
            archiveIds.add(channel.id)
            val key = links[channel.stableKey] ?: channel.tvgId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            key?.let(archiveKeys::add)
        }
        val guideChannels = ArrayList<EpgChannelEntity>()

        val shiftMs = playlist.epgShiftHours * HOUR_MS
        val now = System.currentTimeMillis()
        val from = now - KEEP_PAST_MS
        val archiveFrom = now - KEEP_ARCHIVE_MS
        val to = now + KEEP_FUTURE_MS
        val previewTo = now + KEEP_PREVIEW_MS
        val batch = ArrayList<EpgImportEntity>(BATCH_SIZE)
        epgDao.clearImport(playlist.id)

        suspend fun take(item: XmltvItem) {
            when (item) {
                is XmltvItem.Channel -> {
                    val key = item.id.lowercase()
                    guideChannels.add(EpgChannelEntity(playlist.id, key, item.displayNames.firstOrNull() ?: item.id))
                    if (key in wanted) return
                    for (name in item.displayNames) {
                        val ids = idsByName[name.lowercase()] ?: continue
                        matchedByName.getOrPut(key) { ArrayList() }.addAll(ids)
                        if (ids.any { it in archiveIds }) archiveKeys.add(key)
                    }
                }

                is XmltvItem.Program -> {
                    val key = item.channelId.lowercase()
                    val start = item.startMs + shiftMs
                    val stop = item.stopMs + shiftMs
                    // Za kanale vodiča koje nijedan kanal liste ne koristi čuva se samo ono što ide
                    // narednih sati i bez opisa: dovoljno da se pri ručnom povezivanju vidi šta je na
                    // kom kanalu, a da baza ne naraste.
                    val preview = key !in wanted && key !in matchedByName
                    if (preview) {
                        if (stop <= now || start >= previewTo) return
                    } else if (stop <= (if (key in archiveKeys) archiveFrom else from) || start >= to) {
                        return
                    }
                    batch.add(
                        EpgImportEntity(
                            playlistId = playlist.id,
                            channelKey = key,
                            startMs = start,
                            stopMs = stop,
                            title = item.title,
                            description = if (preview) null else item.description?.take(MAX_DESCRIPTION),
                            generation = generation,
                        ),
                    )
                    if (batch.size >= BATCH_SIZE) {
                        epgDao.insertImport(ArrayList(batch))
                        batch.clear()
                    }
                }
            }
        }

        // Vodič se prvo ceo skine u fajl, pa se tek onda čita (Bane, 25. 12.): čitanje i upis u bazu su sporiji od
        // mreže, pa je veza sa provajderom ostajala otvorena dugo (i desetinama minuta), a mnogi nalozi
        // dozvoljavaju samo jednu: za to vreme nisu stizali ni posteri ni kanali.
        val file = java.io.File(context.cacheDir, "epg-${playlist.id}.download")
        val startMs = android.os.SystemClock.elapsedRealtime()
        try {
            downloadGuide(url, playlist.userAgent, file)
            BackgroundLog.add(
                context,
                "VODIČ liste ${playlist.id} skinut: ${file.length() / (1024 * 1024)} MB za " +
                    "${(android.os.SystemClock.elapsedRealtime() - startMs) / 1000}s",
            )
            // Emisije idu prvo u pomoćnu tabelu (vidi EpgImportEntity), po 1.000 u kratkom upisu: nijedan
            // ekran je ne čita, pa se spiskovi ne čitaju iznova, a baza nije zauzeta duže od trena.
            readGuide(file, take = { take(it) }, flush = {
                if (batch.isNotEmpty()) {
                    epgDao.insertImport(ArrayList(batch))
                    batch.clear()
                }
            })
        } finally {
            file.delete()
        }
        BackgroundLog.add(
            context,
            "VODIČ liste ${playlist.id} pročitan: ${(android.os.SystemClock.elapsedRealtime() - startMs) / 1000}s od početka",
        )
        // Prebacivanje u emisije ide u kratkim delovima sa predahom, da ostali upiti (listanje kanala,
        // filmovi) ne čekaju. Dok traje, vodič ima i stare i nove emisije, kao i ranije tokom učitavanja.
        // Kreće od prvog ID-ja ovog učitavanja, ne od nule: ID-jevi pomoćne tabele rastu sa svakim učitavanjem
        // (i prekinutim), pa se ranije prolazilo kroz milione praznih koraka po 2 s i upis je trajao satima.
        val lastId = epgDao.lastImportId(playlist.id)
        var after = (epgDao.firstImportId(playlist.id) - 1).coerceAtLeast(0)
        BackgroundLog.add(context, "VODIČ liste ${playlist.id} upis: ${(lastId - after + MOVE_CHUNK - 1) / MOVE_CHUNK} koraka")
        while (after < lastId) {
            val upTo = minOf(after + MOVE_CHUNK, lastId)
            epgDao.moveImport(playlist.id, after, upTo)
            after = upTo
            delay(MOVE_PAUSE_MS)
        }
        epgDao.clearImport(playlist.id)

        db.withTransaction {
            for ((key, ids) in matchedByName) {
                ids.distinct().chunked(ID_CHUNK).forEach { channelDao.setEpgKey(it, key) }
            }
            for ((key, ids) in linkedIds) {
                ids.chunked(ID_CHUNK).forEach { channelDao.setEpgKey(it, key) }
            }
            epgDao.deleteChannels(playlist.id)
            guideChannels.chunked(ID_CHUNK).forEach { epgDao.insertChannels(it) }
            for (key in archiveKeys) {
                val before = epgDao.firstStart(playlist.id, key, generation) ?: Long.MAX_VALUE
                epgDao.adoptEarlier(playlist.id, key, generation, before)
            }
            playlistDao.markEpgRefreshed(playlist.id, System.currentTimeMillis())
        }
        // Stare emisije se brišu u delovima, iz istog razloga.
        while (epgDao.deleteOtherGenerationsPart(playlist.id, generation, MOVE_CHUNK.toInt()) > 0) delay(MOVE_PAUSE_MS)
        BackgroundLog.add(
            context,
            "VODIČ liste ${playlist.id} upisan: ${(android.os.SystemClock.elapsedRealtime() - startMs) / 1000}s od početka",
        )
    }

    private suspend fun prune(now: Long) = epgDao.deleteEndedBefore(now - KEEP_PAST_MS, now - KEEP_ARCHIVE_MS)

    /** Skida vodič u [file] onakav kakav stiže (i `.gz`); ako https veza ne može da se uspostavi proba http. */
    private fun downloadGuide(url: String, userAgent: String?, file: java.io.File) {
        val raw = try {
            openUrl(url, userAgent)
        } catch (e: IOException) {
            val parsed = url.toHttpUrlOrNull()
            val connectionLevel = e is ConnectException || e is SSLException
            if (parsed == null || !parsed.isHttps || !connectionLevel) throw e
            openUrl(parsed.newBuilder().scheme("http").build().toString(), userAgent)
        }
        raw.use { input -> file.outputStream().use { output -> input.copyTo(output, IO_BUFFER) } }
    }

    /** Čita skinut vodič iz [file] (`.gz` raspakuje u hodu) i svaku stavku daje [take]; na kraju [flush]. */
    private suspend fun readGuide(file: java.io.File, take: suspend (XmltvItem) -> Unit, flush: suspend () -> Unit) {
        val buffered = BufferedInputStream(file.inputStream(), IO_BUFFER)
        val stream = try {
            buffered.mark(2)
            val first = buffered.read()
            val second = buffered.read()
            buffered.reset()
            if (first == GZIP_MAGIC_1 && second == GZIP_MAGIC_2) GZIPInputStream(buffered, IO_BUFFER) else buffered
        } catch (e: IOException) {
            buffered.close()
            throw e
        }
        stream.use {
            val items = XmltvParser.parse(TextCharset.reader(it)).iterator()
            while (items.hasNext()) take(items.next())
            flush()
        }
    }

    private fun openUrl(url: String, userAgent: String?): InputStream {
        val request = Request.Builder().url(url)
            .apply { if (userAgent != null) header("User-Agent", userAgent) }
            .build()
        val response = httpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw HttpStatusException(code)
        }
        return response.body.byteStream()
    }

    private fun setProgress(playlistId: Long, value: Progress) {
        progress.update { it + (playlistId to value) }
    }

    private fun EpgProgramEntity.toDomain() = Program(startMs, stopMs, title, description)

    private class HttpStatusException(val code: Int) : IOException("HTTP $code")

    private companion object {
        const val HOUR_MS = 3_600_000L
        /** Redova za „sada i sledeće”: dovoljno i kad se nekoliko emisija preklapa. */
        const val NOW_NEXT_ROWS = 8
        const val KEEP_PAST_MS = 6 * HOUR_MS
        const val KEEP_ARCHIVE_MS = ArchiveRepository.MAX_DAYS * ArchiveRepository.DAY_MS
        const val KEEP_FUTURE_MS = 48 * HOUR_MS
        const val KEEP_PREVIEW_MS = 8 * HOUR_MS
        const val STALE_AFTER_MS = 6 * HOUR_MS
        const val BATCH_SIZE = 1_000
        /**
         * Emisija po jednom koraku prebacivanja i brisanja (kratka transakcija, vidi [import]). Svaki korak
         * natera otvorene spiskove kanala (kolona „sada”) da se učitaju iznova, pa koraka ne sme biti mnogo:
         * po 2.000 sa 150 ms predaha spiskovi su se učitavali nekoliko puta u sekundi i na projektoru
         * (192 MB) napunili memoriju do pada (1000404).
         */
        const val MOVE_CHUNK = 10_000L

        /** Predah između koraka, da drugi upiti dođu na red i spiskovi se ne učitavaju stalno. */
        const val MOVE_PAUSE_MS = 2_000L
        const val ID_CHUNK = 500
        const val MAX_DESCRIPTION = 1_000
        const val IO_BUFFER = 64 * 1024
        const val GZIP_MAGIC_1 = 0x1f
        const val GZIP_MAGIC_2 = 0x8b
    }
}
