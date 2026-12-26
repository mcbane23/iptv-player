package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.domain.ChannelRules
import com.bane23.iptvplayer.domain.ChannelFilter
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.room.withTransaction
import com.bane23.iptvplayer.data.crypto.PasswordCipher
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.db.CategoryEntity
import com.bane23.iptvplayer.data.db.ChannelEntity
import com.bane23.iptvplayer.data.db.ChannelImportCategoryEntity
import com.bane23.iptvplayer.data.db.ChannelImportEntity
import com.bane23.iptvplayer.data.db.DbTiming
import com.bane23.iptvplayer.data.db.PlaylistEntity
import com.bane23.iptvplayer.data.m3u.M3uItem
import com.bane23.iptvplayer.data.m3u.M3uParser
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.text.TextCharset
import com.bane23.iptvplayer.data.xtream.XtreamApi
import com.bane23.iptvplayer.work.EpgScheduler
import com.bane23.iptvplayer.data.xtream.XtreamJson
import com.bane23.iptvplayer.data.xtream.XtreamLiveStream
import com.bane23.iptvplayer.data.xtream.XtreamUrls
import com.bane23.iptvplayer.domain.CategoryType
import com.bane23.iptvplayer.domain.Playlist
import com.bane23.iptvplayer.domain.PlaylistDraft
import com.bane23.iptvplayer.domain.PlaylistError
import com.bane23.iptvplayer.domain.PlaylistError.Kind
import com.bane23.iptvplayer.domain.PlaylistException
import com.bane23.iptvplayer.domain.PlaylistType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.decodeToSequence
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException

/** Jedini ulaz UI sloja za rad sa listama: dodavanje, izmena, osvežavanje, brisanje, aktivna lista. */
@Singleton
class PlaylistRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val httpClient: OkHttpClient,
    private val xtreamApi: XtreamApi,
    private val cipher: PasswordCipher,
    private val epgScheduler: EpgScheduler,
    private val vodDiskCache: VodDiskCache,
) {
    private val playlistDao = db.playlistDao()
    private val categoryDao = db.categoryDao()
    private val channelDao = db.channelDao()

    /**
     * Liste čije je brisanje u toku ili završeno. Brisanje velike liste traje, pa se ona odmah sklanja
     * iz prikaza i više se u njega ne vraća.
     */
    private val deleting = MutableStateFlow<Set<Long>>(emptySet())

    /** Brisanje ne sme da stane na pola kad korisnik napusti ekran, pa ne zavisi od ekrana. */
    private val deleteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun observePlaylists(): Flow<List<Playlist>> =
        combine(playlistDao.observeAllWithCount(), settings.activePlaylistId, deleting) { rows, activeId, gone ->
            rows.filter { it.playlist.id !in gone }.map { row ->
                val p = row.playlist
                Playlist(
                    id = p.id,
                    name = p.name,
                    type = p.type,
                    source = p.source,
                    username = p.username,
                    userAgent = p.userAgent,
                    epgUrl = p.epgUrlOverride,
                    epgShiftHours = p.epgShiftHours,
                    channelCount = row.channelCount,
                    lastRefreshedAt = p.lastRefreshedAt,
                    isActive = p.id == activeId,
                    accountExpiresAt = p.accountExpiresAt,
                    maxConnections = p.maxConnections,
                    merged = p.merged,
                    movieCount = p.movieCount,
                    seriesCount = p.seriesCount,
                )
            }
        }

    /**
     * Koliko strimova Xtream nalog liste sme da gleda istovremeno. Pita server; vraća null kad lista
     * nije Xtream nalog, kad server ne odgovori ili kad taj podatak ne navodi.
     */
    suspend fun maxConnections(id: Long): Int? = withContext(Dispatchers.IO) {
        try {
            val playlist = playlistDao.getById(id) ?: return@withContext null
            val server = XtreamUrls.normalizeServer(playlist.source) ?: return@withContext null
            val username = playlist.username ?: return@withContext null
            val password = cipher.decrypt(playlist.passwordEncrypted ?: return@withContext null)
            xtreamApi.account(XtreamUrls.playerApi(server, username, password), playlist.userAgent)
                .userInfo?.maxConnections
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    suspend fun getPlaylist(id: Long): Playlist? = withContext(Dispatchers.IO) {
        val p = playlistDao.getById(id) ?: return@withContext null
        Playlist(
            id = p.id,
            name = p.name,
            type = p.type,
            source = p.source,
            username = p.username,
            userAgent = p.userAgent,
            epgUrl = p.epgUrlOverride,
            epgShiftHours = p.epgShiftHours,
            channelCount = channelDao.countByPlaylist(id),
            lastRefreshedAt = p.lastRefreshedAt,
            isActive = settings.activePlaylistId.first() == id,
            accountExpiresAt = p.accountExpiresAt,
            maxConnections = p.maxConnections,
        )
    }

    /** Dodaje listu i odmah učitava njen sadržaj. Ako učitavanje ne uspe, lista se ne upisuje. */
    suspend fun addPlaylist(draft: PlaylistDraft): Long = guarded {
        val entity = draft.toNewEntity()
        val id = fetchContent(entity).use { fetched ->
            withStaged(entity, fetched) { staged ->
                db.withTransaction {
                    // Nova lista se pridružuje spoju ako su liste spojene.
                    val joined = entity.copy(merged = playlistDao.anyMerged())
                    val newId = playlistDao.insert(joined)
                    writeContent(joined.copy(id = newId), fetched, staged)
                    newId
                }
            }
        }
        if (settings.activePlaylistId.first() == null) settings.setActivePlaylistId(id)
        epgScheduler.refreshNow(id)
        id
    }

    /** Menja podatke liste i ponovo učitava sadržaj. Ako učitavanje ne uspe, ostaje staro stanje. */
    suspend fun updatePlaylist(id: Long, draft: PlaylistDraft) = guarded {
        val existing = playlistDao.getById(id) ?: throw PlaylistException(Kind.UNKNOWN)
        val fresh = draft.toNewEntity(existingPassword = existing.passwordEncrypted)
        fetchContent(fresh.copy(id = id)).use { fetched ->
            withStaged(fresh.copy(id = id), fetched) { staged -> db.withTransaction {
                // Čita se iznova: dok je sadržaj stizao sa servera, lista je mogla da se promeni (npr. vodič).
                val current = playlistDao.getById(id) ?: throw PlaylistException(Kind.UNKNOWN)
                val updated = fresh.copy(
                    id = id,
                    epgUrl = current.epgUrl,
                    lastRefreshedAt = current.lastRefreshedAt,
                    epgRefreshedAt = current.epgRefreshedAt,
                    merged = current.merged,
                )
                playlistDao.update(updated)
                writeContent(updated, fetched, staged)
            } }
        }
        // Drugi server ili nalog: filmovi i serije sačuvani na uređaju više ne važe.
        if (fresh.source != existing.source || fresh.username != existing.username ||
            fresh.passwordEncrypted != existing.passwordEncrypted
        ) {
            vodDiskCache.clear(id)
        }
        epgScheduler.refreshNow(id)
    }

    /**
     * Ponovo preuzima sadržaj liste. Ako preuzimanje ne uspe, stari sadržaj ostaje netaknut. [background]:
     * automatsko osvežavanje, pa i vodič posle njega čeka mrežu za pozadinu ([EpgScheduler.refreshNow]). Bez
     * [refreshGuide] vodič se ne zakazuje (osvežavanje pri otvaranju ga skida samo, odmah posle).
     */
    suspend fun refreshPlaylist(id: Long, background: Boolean = false, refreshGuide: Boolean = true) = guarded {
        val entity = playlistDao.getById(id) ?: throw PlaylistException(Kind.UNKNOWN)
        val startMs = android.os.SystemClock.elapsedRealtime()
        fun seconds() = (android.os.SystemClock.elapsedRealtime() - startMs) / 1000
        fetchContent(entity).use { fetched ->
            com.bane23.iptvplayer.data.diag.BackgroundLog.add(context, "LISTA $id skinuta: ${seconds()}s")
            withStaged(entity, fetched) { staged ->
                db.withTransaction {
                    // Lista je mogla da bude obrisana dok je sadržaj stizao sa servera.
                    val current = playlistDao.getById(id) ?: throw PlaylistException(Kind.UNKNOWN)
                    writeContent(current, fetched, staged)
                }
            }
        }
        com.bane23.iptvplayer.data.diag.BackgroundLog.add(context, "LISTA $id upisana: ${seconds()}s od početka")
        if (refreshGuide) epgScheduler.refreshNow(id, background)
    }

    /** Liste koje se trenutno koriste: aktivna i, kad su liste spojene, sve spojene. */
    suspend fun inUse(): Set<Long> = withContext(Dispatchers.IO) {
        val active = settings.activePlaylistId.first()
        val merged = playlistDao.getAll().filter { it.merged }.map { it.id }
        (merged + listOfNotNull(active)).toSet()
    }

    /** Liste (osim onih iz fajla) koje nisu osvežene duže od [olderThanMs]. */
    suspend fun staleLists(olderThanMs: Long): List<Long> = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - olderThanMs
        playlistDao.getAll()
            .filter { it.type != PlaylistType.M3U_FILE && (it.lastRefreshedAt ?: 0L) < cutoff && it.id !in deleting.value }
            .map { it.id }
    }

    /**
     * Automatsko osvežavanje: ponovo preuzima liste koje nisu osvežene duže od [olderThanMs]. Liste
     * iz fajla se preskaču (fajl se ne menja sam). Neuspeh jedne liste ne zaustavlja ostale; njen
     * stari sadržaj ostaje, a greška se vidi tek pri ručnom osvežavanju.
     */
    suspend fun refreshStale(olderThanMs: Long, skip: (Long) -> Boolean = { false }, onStart: (Long) -> Unit = {}) {
        val cutoff = System.currentTimeMillis() - olderThanMs
        val stale = withContext(Dispatchers.IO) { playlistDao.getAll() }
            .filter { it.type != PlaylistType.M3U_FILE && (it.lastRefreshedAt ?: 0L) < cutoff }
        for (playlist in stale) {
            if (playlist.id in deleting.value) continue
            // Posao u pozadini je ovu listu nedavno već pokušao (vidi BackgroundGuard).
            if (skip(playlist.id)) continue
            onStart(playlist.id)
            try {
                refreshPlaylist(playlist.id, background = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // sledeći pokušaj je pri narednom redovnom osvežavanju
            }
        }
    }

    /**
     * Lista nestaje iz prikaza odmah, a podaci (kanali, vodič, filmovi) se brišu u pozadini. Drugi
     * poziv za istu listu dok brisanje traje ne radi ništa.
     */
    suspend fun deletePlaylist(id: Long) {
        val started = deleting.getAndUpdate { it + id }
        if (id in started) return
        deleteScope.launch {
            try {
                val entity = playlistDao.getById(id)
                // Aktivna lista se menja pre brisanja, da ostatak aplikacije ne čeka na obrisanu.
                if (settings.activePlaylistId.first() == id) {
                    val next = playlistDao.getAll()
                        .filter { it.id !in deleting.value }
                        .minByOrNull { it.name.lowercase() }
                    settings.setActivePlaylistId(next?.id)
                }
                playlistDao.deleteById(id)
                settings.clearPlaylistCategoryPrefs(id)
                vodDiskCache.clear(id)
                if (entity?.type == PlaylistType.M3U_FILE) {
                    val stored = importedFile(entity.source)
                    if (stored != null) stored.delete() else releaseFilePermission(entity.source)
                }
                // Posle uspešnog brisanja lista ostaje u `deleting`: baza javlja novi spisak sa malim
                // zakašnjenjem, pa bi se obrisana lista inače na tren vratila u prikaz. Id se ne
                // dodeljuje ponovo (AUTOINCREMENT), pa ne može da sakrije neku novu listu.
            } catch (e: Throwable) {
                // Brisanje nije uspelo: lista i dalje postoji, pa se vraća u prikaz.
                deleting.update { it - id }
                throw e
            }
        }.join()
    }

    suspend fun setActivePlaylist(id: Long) = settings.setActivePlaylistId(id)

    /**
     * Spaja sve liste, odnosno razdvaja ih. Kad su spojene, kanali svih lista se u Uživo, vodiču i
     * pretrazi prikazuju zajedno; inače se vidi samo aktivna lista.
     */
    suspend fun setAllMerged(merged: Boolean) = withContext(Dispatchers.IO) { playlistDao.setAllMerged(merged) }

    // ---------------------------------------------------------------------------------------

    private fun PlaylistDraft.toNewEntity(existingPassword: String? = null): PlaylistEntity {
        val cleanName = name.trim()
        val cleanSource = source.trim()
        if (cleanName.isEmpty() || cleanSource.isEmpty()) throw PlaylistException(Kind.MISSING_FIELDS)
        val entity = when (type) {
            PlaylistType.M3U_URL -> {
                val url = cleanSource.toHttpUrlOrNull() ?: throw PlaylistException(Kind.INVALID_URL)
                val xtream = XtreamUrls.parseGetPhpLink(cleanSource)
                if (xtream != null) {
                    // Link je u stvari Xtream nalog: dodaje se kao Xtream lista.
                    PlaylistEntity(
                        name = cleanName,
                        type = PlaylistType.XTREAM,
                        source = xtream.server.toString(),
                        username = xtream.username,
                        passwordEncrypted = cipher.encrypt(xtream.password),
                    )
                } else {
                    PlaylistEntity(name = cleanName, type = type, source = url.toString())
                }
            }

            PlaylistType.M3U_FILE -> PlaylistEntity(name = cleanName, type = type, source = cleanSource)

            PlaylistType.XTREAM -> {
                val server = XtreamUrls.normalizeServer(cleanSource) ?: throw PlaylistException(Kind.INVALID_URL)
                val user = username.trim()
                val encrypted = when {
                    password.isNotEmpty() -> cipher.encrypt(password)
                    else -> existingPassword
                }
                if (user.isEmpty() || encrypted == null) throw PlaylistException(Kind.MISSING_FIELDS)
                PlaylistEntity(
                    name = cleanName,
                    type = type,
                    source = server.toString(),
                    username = user,
                    passwordEncrypted = encrypted,
                )
            }
        }
        val epg = epgUrl.trim()
        if (epg.isNotEmpty() && epg.toHttpUrlOrNull() == null) throw PlaylistException(Kind.INVALID_URL)
        return entity.copy(
            userAgent = userAgent.trim().takeIf { it.isNotEmpty() },
            epgUrlOverride = epg.takeIf { it.isNotEmpty() },
            epgShiftHours = epgShiftHours.coerceIn(-MAX_EPG_SHIFT_HOURS, MAX_EPG_SHIFT_HOURS),
        )
    }

    /**
     * Sadržaj liste preuzet sa servera u privremeni fajl, spreman za upis u bazu. Preuzimanje ide pre
     * transakcije: dok ono traje (kod sporog servera i minut), baza ostaje slobodna za sve ostalo.
     */
    private class Fetched(
        /** Adresa koja je radila (može biti http umesto https); ista kao u listi ako nije menjana. */
        val source: String,
        /** Preuzet sadržaj, ili null za listu iz fajla sa uređaja (ona se čita pravo iz fajla). */
        val file: File?,
        /** Samo za Xtream: podaci o nalogu i kategorije kanala (ključ, naziv). */
        val account: XtreamAccount? = null,
        val categories: List<Pair<String, String>> = emptyList(),
    ) : java.io.Closeable {
        override fun close() {
            file?.delete()
        }
    }

    private class XtreamAccount(val expiresAtMs: Long?, val maxConnections: Int?)

    /** Preuzima sadržaj liste sa servera. Ništa ne upisuje u bazu. */
    private suspend fun fetchContent(playlist: PlaylistEntity): Fetched = when (playlist.type) {
        PlaylistType.M3U_URL -> {
            val (workingUrl, stream) = openUrlWithHttpFallback(playlist.source, playlist.userAgent)
            Fetched(workingUrl, saveToFile(stream, tolerateCutOff = true))
        }
        PlaylistType.M3U_FILE -> Fetched(playlist.source, file = null)
        PlaylistType.XTREAM -> fetchXtream(playlist)
    }

    /**
     * Upisuje odgovor servera u privremeni fajl. Sa [tolerateCutOff] se prihvata i odgovor koji je
     * server prekinuo bez urednog kraja, ako je nešto stiglo: neki serveri tako završe M3U listu.
     */
    private fun saveToFile(input: InputStream, tolerateCutOff: Boolean): File {
        val file = File.createTempFile("playlist", ".tmp", context.cacheDir)
        try {
            input.use { source ->
                file.outputStream().use { target ->
                    try {
                        source.copyTo(target, COPY_BUFFER)
                    } catch (e: IOException) {
                        val cutOff = e is ProtocolException || e is EOFException
                        if (!tolerateCutOff || !cutOff || file.length() == 0L) throw e
                    }
                }
            }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        return file
    }

    /** Kanali liste pročitani u pomoćnu tabelu (vidi ChannelImportEntity), spremni za prebacivanje. */
    private class Staged(val importId: Long, val categories: List<String>, val epgUrl: String?)

    private val importIds = AtomicLong(System.currentTimeMillis())

    /**
     * Čita preuzet sadržaj liste u pomoćnu tabelu, van transakcije i u kratkim upisima, pa poziva [block].
     * Pomoćni redovi se posle brišu, i kad učitavanje ne uspe.
     */
    private suspend fun <T> withStaged(playlist: PlaylistEntity, fetched: Fetched, block: suspend (Staged) -> T): T {
        val importId = importIds.incrementAndGet()
        try {
            val started = SystemClock.elapsedRealtime()
            val writer = ChannelWriter(importId)
            val epgUrl = when (playlist.type) {
                PlaylistType.M3U_URL -> fetched.file!!.inputStream().use { importM3u(playlist.id, it, writer) }
                PlaylistType.M3U_FILE -> openFile(playlist.source).use { importM3u(playlist.id, it, writer) }
                PlaylistType.XTREAM -> {
                    importXtream(playlist, fetched, writer)
                    null
                }
            }
            Log.i(DbTiming.TAG, "lista pročitana (${writer.total} kanala) za ${SystemClock.elapsedRealtime() - started} ms")
            return block(Staged(importId, writer.categoryNames, epgUrl))
        } finally {
            withContext(NonCancellable) { clearStaged(importId) }
        }
    }

    private suspend fun clearStaged(importId: Long) {
        try {
            while (channelDao.clearImportPart(importId, CLEAR_PART) > 0) delay(STAGE_PAUSE_MS)
            channelDao.clearImportCategories(importId)
        } catch (e: Exception) {
            // Ostatak se briše pri sledećem otvaranju baze.
            Log.w(DbTiming.TAG, "pomoćni kanali nisu obrisani", e)
        }
    }

    /**
     * Briše stari sadržaj liste i prebacuje pročitani ([staged]). Poziva se unutar transakcije; ne koristi
     * mrežu i ne čita fajl, pa traje kratko.
     */
    private suspend fun writeContent(playlist: PlaylistEntity, fetched: Fetched, staged: Staged) {
        val started = SystemClock.elapsedRealtime()
        if (fetched.source != playlist.source) playlistDao.setSource(playlist.id, fetched.source)
        // Posebnim upitom, da ga kasniji upisi cele liste (izmena, prelazak na http) ne pregaze starim.
        fetched.account?.let { playlistDao.setAccountInfo(playlist.id, it.expiresAtMs, it.maxConnections) }
        // Sakrivene i zaključane kategorije i njihov redosled se pamte po nazivu, da prežive osvežavanje.
        val prefs = categoryDao.getByPlaylist(playlist.id)
            .filter { it.hidden || it.userOrder != null || it.locked }
            .associateBy { it.name }
        channelDao.deleteByPlaylist(playlist.id)
        categoryDao.deleteByPlaylist(playlist.id)
        val ordinals = staged.categories.mapIndexed { ordinal, name ->
            val id = categoryDao.insert(
                CategoryEntity(
                    playlistId = playlist.id,
                    name = name,
                    type = CategoryType.LIVE,
                    sortOrder = ordinal,
                    hidden = prefs[name]?.hidden ?: false,
                    userOrder = prefs[name]?.userOrder,
                    // Zaključana kategorija ostaje zaključana i tokom osvežavanja; dalje je održava LockRepository.
                    locked = prefs[name]?.locked ?: false,
                ),
            )
            ChannelImportCategoryEntity(staged.importId, ordinal, id)
        }
        ordinals.chunked(BATCH_SIZE).forEach { channelDao.insertImportCategories(it) }
        channelDao.moveImport(playlist.id, staged.importId)
        // Ručno povezani kanali odmah dobijaju svoj kanal iz vodiča, ne tek posle učitavanja vodiča.
        channelDao.applyEpgLinks(playlist.id)
        playlistDao.markRefreshed(playlist.id, System.currentTimeMillis(), staged.epgUrl ?: playlist.epgUrl)
        Log.i(DbTiming.TAG, "lista ${playlist.id} upisana za ${SystemClock.elapsedRealtime() - started} ms")
    }

    /**
     * Mnogi IPTV serveri rade samo preko običnog HTTP-a, iako korisnik dobije link sa `https`.
     * Ako https veza ne može ni da se uspostavi (odbijena ili neuspeo TLS), vraća istu adresu
     * sa `http`; inače null. Port koji je izričito naveden se zadržava.
     */
    private fun httpFallback(url: HttpUrl, error: IOException): HttpUrl? {
        val connectionLevel = error is ConnectException || error is SSLException
        return if (url.isHttps && connectionLevel) url.newBuilder().scheme("http").build() else null
    }

    /** Otvara link; ako https ne radi, proba http. Vraća adresu koja je radila i sadržaj. */
    private fun openUrlWithHttpFallback(url: String, userAgent: String?): Pair<String, InputStream> {
        return try {
            url to openUrl(url, userAgent)
        } catch (e: IOException) {
            val http = url.toHttpUrlOrNull()?.let { httpFallback(it, e) } ?: throw e
            val stream = try {
                openUrl(http.toString(), userAgent)
            } catch (second: IOException) {
                e.addSuppressed(second)
                throw e
            }
            http.toString() to stream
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
            throw PlaylistException(PlaylistError(Kind.HTTP_ERROR, code))
        }
        return response.body.byteStream()
    }

    private fun openFile(uri: String): InputStream = try {
        context.contentResolver.openInputStream(Uri.parse(uri))
            ?: throw PlaylistException(Kind.FILE_UNREADABLE)
    } catch (e: FileNotFoundException) {
        throw PlaylistException(Kind.FILE_UNREADABLE, e)
    } catch (e: SecurityException) {
        throw PlaylistException(Kind.FILE_UNREADABLE, e)
    }

    /**
     * Sadržaj liste iz fajla, za izvoz. Null kad fajl više ne može da se pročita ili je veći od
     * [maxBytes].
     */
    suspend fun readFileContent(id: Long, maxBytes: Int): ByteArray? = withContext(Dispatchers.IO) {
        val entity = playlistDao.getById(id)?.takeIf { it.type == PlaylistType.M3U_FILE } ?: return@withContext null
        try {
            openFile(entity.source).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > maxBytes) return@withContext null
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } catch (_: PlaylistException) {
            null
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    /**
     * Čuva sadržaj liste iz izvoza u folder aplikacije i vraća adresu tog fajla, kojom se lista
     * zatim dodaje kao lista iz fajla. Fajl se briše kad se lista obriše.
     */
    suspend fun storeImportedFile(content: ByteArray): String = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, IMPORTED_DIR).apply { mkdirs() }
        val file = File(dir, "${java.util.UUID.randomUUID()}.m3u")
        file.writeBytes(content)
        Uri.fromFile(file).toString()
    }

    /** Briše fajl iz [storeImportedFile] kad lista sa njim na kraju nije dodata. */
    suspend fun discardImportedFile(uri: String) = withContext(Dispatchers.IO) {
        importedFile(uri)?.delete()
        Unit
    }

    /** Fajl u folderu aplikacije na koji pokazuje [uri], ili null kad je to fajl koji je izabrao korisnik. */
    private fun importedFile(uri: String): File? {
        val parsed = Uri.parse(uri)
        if (parsed.scheme != "file") return null
        val file = File(parsed.path ?: return null)
        val dir = File(context.filesDir, IMPORTED_DIR)
        return file.takeIf { it.parentFile?.canonicalPath == dir.canonicalPath }
    }

    private fun releaseFilePermission(uri: String) {
        try {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(uri),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // dozvola nije ni postojala
        }
    }

    /** Vraća EPG link iz zaglavlja liste, ako postoji. */
    private suspend fun importM3u(playlistId: Long, input: InputStream, writer: ChannelWriter): String? {
        var epgUrl: String? = null
        try {
            TextCharset.reader(input).buffered().useLines { lines ->
                for (item in M3uParser.parse(lines)) {
                    when (item) {
                        is M3uItem.Header -> epgUrl = item.epgUrl
                        is M3uItem.Entry -> writer.add(
                            categoryKey = item.group,
                            categoryName = item.group,
                        ) { categoryId, order ->
                            ChannelEntity(
                                playlistId = playlistId,
                                categoryId = categoryId,
                                name = item.name,
                                logo = item.logo,
                                streamUrl = item.url,
                                stableKey = item.url,
                                tvgId = item.tvgId,
                                epgKey = item.tvgId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
                                tvgName = item.tvgName,
                                number = item.number,
                                catchupType = item.catchupType,
                                catchupSource = item.catchupSource,
                                catchupDays = item.catchupDays,
                                userAgent = item.userAgent,
                                referrer = item.referrer,
                                sortOrder = order,
                                radio = RadioMatch.isRadioCategory(item.group),
                            )
                        }
                    }
                }
            }
        } catch (e: IOException) {
            // Neki serveri prekinu vezu bez urednog kraja odgovora. Ako su kanali već pročitani,
            // lista se prihvata; inače je to prava greška.
            val truncated = e is ProtocolException || e is EOFException
            if (!truncated || writer.total == 0) throw e
        }
        writer.flush()
        if (writer.total == 0) throw PlaylistException(Kind.EMPTY_PLAYLIST)
        return epgUrl
    }

    /** Proverava nalog i preuzima kategorije i spisak kanala Xtream liste. */
    private suspend fun fetchXtream(playlist: PlaylistEntity): Fetched {
        var server: HttpUrl = XtreamUrls.normalizeServer(playlist.source)
            ?: throw PlaylistException(Kind.INVALID_URL)
        val username = playlist.username ?: throw PlaylistException(Kind.MISSING_FIELDS)
        val password = try {
            cipher.decrypt(playlist.passwordEncrypted ?: throw PlaylistException(Kind.MISSING_FIELDS))
        } catch (e: PlaylistException) {
            throw e
        } catch (e: Exception) {
            throw PlaylistException(Kind.CREDENTIALS_UNREADABLE, e)
        }

        val account = try {
            fetchAccount(server, username, password, playlist.userAgent)
        } catch (e: IOException) {
            // https ne radi: probaj http i, ako uspe, zapamti tu adresu za ubuduće.
            val http = httpFallback(server, e) ?: throw e
            val result = try {
                fetchAccount(http, username, password, playlist.userAgent)
            } catch (second: IOException) {
                e.addSuppressed(second)
                throw e
            }
            server = http
            result
        }
        val user = account.userInfo
        if (user == null || !user.isAuthenticated) throw PlaylistException(Kind.AUTH_FAILED)
        val status = user.status?.lowercase()
        val expiresAt = user.expiresAtSeconds
        when {
            status == "expired" -> throw PlaylistException(Kind.ACCOUNT_EXPIRED)
            expiresAt != null && expiresAt * 1000 < System.currentTimeMillis() ->
                throw PlaylistException(Kind.ACCOUNT_EXPIRED)
            status == "banned" || status == "disabled" -> throw PlaylistException(Kind.ACCOUNT_DISABLED)
        }

        val categories = xtreamApi.liveCategories(
            XtreamUrls.playerApi(server, username, password, XtreamUrls.ACTION_LIVE_CATEGORIES),
            playlist.userAgent,
        ).mapNotNull { category ->
            val key = category.id ?: return@mapNotNull null
            key to (category.name?.takeIf { it.isNotBlank() } ?: key)
        }
        val body = xtreamApi.liveStreams(
            XtreamUrls.playerApi(server, username, password, XtreamUrls.ACTION_LIVE_STREAMS),
            playlist.userAgent,
        )
        val file = saveToFile(body.byteStream(), tolerateCutOff = false)
        return Fetched(
            // Adresa se menja samo kad je https zamenjen sa http; inače ostaje kako je upisana.
            source = if (server.toString() != XtreamUrls.normalizeServer(playlist.source).toString()) server.toString() else playlist.source,
            file = file,
            account = XtreamAccount(expiresAt?.let { it * 1000 }, user.maxConnections),
            categories = categories,
        )
    }

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun importXtream(playlist: PlaylistEntity, fetched: Fetched, writer: ChannelWriter) {
        for ((key, name) in fetched.categories) writer.ensureCategory(key, name)
        val radioCategories = fetched.categories.filter { (_, name) -> RadioMatch.isRadioCategory(name) }.map { it.first }.toHashSet()
        fetched.file!!.inputStream().buffered(COPY_BUFFER).use { input ->
            val streams = XtreamJson.decodeToSequence(
                input,
                XtreamLiveStream.serializer(),
                DecodeSequenceMode.ARRAY_WRAPPED,
            )
            for (stream in streams) {
                val streamId = stream.streamId?.toLongOrNull() ?: continue
                val archiveDays = stream.tvArchiveDuration?.toIntOrNull()
                val hasArchive = stream.tvArchive == "1" && archiveDays != null && archiveDays > 0
                writer.add(categoryKey = stream.categoryId, categoryName = stream.categoryId) { categoryId, order ->
                    ChannelEntity(
                        playlistId = playlist.id,
                        categoryId = categoryId,
                        name = stream.name?.takeIf { n -> n.isNotBlank() } ?: streamId.toString(),
                        logo = stream.icon?.takeIf { i -> i.isNotBlank() },
                        xtreamStreamId = streamId,
                        stableKey = "xtream:$streamId",
                        tvgId = stream.epgChannelId?.takeIf { e -> e.isNotBlank() },
                        epgKey = stream.epgChannelId?.trim()?.lowercase()?.takeIf { e -> e.isNotEmpty() },
                        number = stream.num?.toIntOrNull(),
                        catchupType = if (hasArchive) "xtream" else null,
                        catchupDays = if (hasArchive) archiveDays else null,
                        sortOrder = order,
                        radio = RadioMatch.isRadio(stream.streamType, null) || stream.categoryId in radioCategories,
                    )
                }
            }
        }
        writer.flush()
    }

    private suspend fun fetchAccount(
        server: HttpUrl,
        username: String,
        password: String,
        userAgent: String?,
    ) = try {
        xtreamApi.account(XtreamUrls.playerApi(server, username, password), userAgent)
    } catch (e: HttpException) {
        // Paneli za pogrešnu lozinku često vraćaju 401/403/404 umesto JSON odgovora.
        if (e.code() in setOf(401, 403, 404)) throw PlaylistException(Kind.AUTH_FAILED, e) else throw e
    }

    /** Upisuje kanale u paketima i usput pravi kategorije po redosledu pojavljivanja. */
    /** Upisuje pročitane kanale u pomoćnu tabelu učitavanja [importId], po [BATCH_SIZE] u kratkom upisu. */
    private inner class ChannelWriter(private val importId: Long) {
        /** Redni broj kategorije po ključu iz liste. */
        private val categoryOrdinals = HashMap<String, Int>()

        /** Nazivi kategorija redom kojim su se pojavile (indeks = redni broj). */
        val categoryNames = ArrayList<String>()

        // Filter kanala u trenutku uvoza: kanali se upisuju već filtrirani, da se pri osvežavanju
        // liste filter ne „ugasi” dok ga ChannelRulesSync ponovo ne primeni.
        private var filter: ChannelFilter? = null
        private val batch = ArrayList<ChannelImportEntity>(BATCH_SIZE)
        var total = 0
            private set

        fun ensureCategory(key: String, name: String): Int {
            categoryOrdinals[key]?.let { return it }
            val ordinal = categoryNames.size
            categoryNames.add(name)
            categoryOrdinals[key] = ordinal
            return ordinal
        }

        /** [build] dobija null za kategoriju: kanal se za kategoriju vezuje pri prebacivanju, po rednom broju. */
        suspend fun add(
            categoryKey: String?,
            categoryName: String?,
            build: (categoryId: Long?, order: Int) -> ChannelEntity,
        ) {
            val key = categoryKey?.takeIf { it.isNotBlank() }
            val ordinal = key?.let { ensureCategory(it, categoryName?.takeIf { n -> n.isNotBlank() } ?: it) }
            val channel = build(null, total)
            val current = filter ?: settings.liveFilter.first().also { filter = it }
            val quality = ChannelRules.quality(channel.name)
            val category = ordinal?.let { categoryNames[it] }
            val country = ChannelRules.country(channel.name, category)
            batch.add(
                ChannelImportEntity(
                    importId = importId,
                    categoryOrdinal = ordinal,
                    name = channel.name,
                    logo = channel.logo,
                    streamUrl = channel.streamUrl,
                    xtreamStreamId = channel.xtreamStreamId,
                    tvgId = channel.tvgId,
                    tvgName = channel.tvgName,
                    number = channel.number,
                    catchupType = channel.catchupType,
                    catchupSource = channel.catchupSource,
                    catchupDays = channel.catchupDays,
                    userAgent = channel.userAgent,
                    referrer = channel.referrer,
                    sortOrder = channel.sortOrder,
                    stableKey = channel.stableKey,
                    epgKey = channel.epgKey,
                    quality = quality,
                    country = country,
                    filterHidden = current.hides(quality, country),
                    variantKey = ChannelRules.variantKey(channel.name, category),
                    radio = channel.radio,
                    searchName = channel.searchName,
                ),
            )
            total++
            if (batch.size >= BATCH_SIZE) flush()
        }

        suspend fun flush() {
            if (batch.isEmpty()) return
            channelDao.insertImport(ArrayList(batch))
            batch.clear()
            // Predah između kratkih upisa, da ostali upiti dođu na red.
            delay(STAGE_PAUSE_MS)
        }
    }

    /** Izvršava posao na IO niti i svaku grešku prevodi u [PlaylistException]. */
    private suspend fun <T> guarded(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlaylistException) {
            throw e
        } catch (e: HttpException) {
            throw PlaylistException(PlaylistError(Kind.HTTP_ERROR, e.code()), e)
        } catch (e: SocketTimeoutException) {
            throw PlaylistException(Kind.TIMEOUT, e)
        } catch (e: UnknownHostException) {
            throw PlaylistException(Kind.HOST_NOT_FOUND, e)
        } catch (e: SSLException) {
            throw PlaylistException(Kind.SSL_ERROR, e)
        } catch (e: SerializationException) {
            throw PlaylistException(Kind.BAD_RESPONSE, e)
        } catch (e: IOException) {
            throw PlaylistException(Kind.NO_NETWORK, e)
        } catch (e: Exception) {
            throw PlaylistException(Kind.UNKNOWN, e)
        }
    }

    private companion object {
        const val BATCH_SIZE = 500

        /** Folder u memoriji aplikacije sa listama iz fajla koje su stigle uvozom. */
        const val IMPORTED_DIR = "imported-lists"
        const val COPY_BUFFER = 64 * 1024
        const val CLEAR_PART = 2_000
        const val STAGE_PAUSE_MS = 5L
        const val MAX_EPG_SHIFT_HOURS = 14
    }
}
