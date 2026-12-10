package com.bane23.iptvplayer.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.data.repo.ContinueItem
import com.bane23.iptvplayer.data.repo.HomeChannels
import com.bane23.iptvplayer.data.repo.VodDiskCache
import com.bane23.iptvplayer.data.repo.VodItem
import com.bane23.iptvplayer.data.repo.VodKind
import com.bane23.iptvplayer.data.repo.VodRepository
import com.bane23.iptvplayer.data.repo.mergeContinue
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.ChannelGroups
import com.bane23.iptvplayer.domain.FavoriteList
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.ui.common.vod.vodFavoriteIds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Red „Nastavi gledanje” na „Početnoj”; [waiting] dok se jezičke verzije još spajaju. */
data class StartContinue(val items: List<ContinueItem> = emptyList(), val waiting: Boolean = false)

/**
 * Kanali za red na „Početnoj”: [group] je grupa iz [ChannelGroups] (omiljeni ili nedavno gledani).
 * [stored]: red sačuvan pri prošlom prikazu, dok pravi još stiže; ID-jevi kanala su tada možda stari
 * (lista osvežena u međuvremenu), pa se kanal pre puštanja traži po stalnom ključu.
 */
data class StartChannels(
    val group: Long = ChannelGroups.FAVORITES,
    val channels: List<Channel> = emptyList(),
    val stored: Boolean = false,
)

/**
 * Nedavno dodati filmovi i serije. [loaded] je false dok se spisak još čita; [loading] je vrsta koja
 * se upravo preuzima prvi put (na uređaju još nema sačuvanog reda), za poruku na ekranu.
 */
data class StartAdded(
    val movies: List<VodItem> = emptyList(),
    val series: List<VodItem> = emptyList(),
    val loaded: Boolean = false,
    val loading: VodKind? = null,
)

/**
 * Stavka u fokusu na „Početnoj”, za veliki prikaz na vrhu ekrana. Za film i seriju [text] je opis, a
 * [image] široka slika (ili poster dok ona ne stigne); za kanal je [text] emisija koja traje, sa
 * vremenom od [startMs] do [stopMs].
 */
data class StartPreview(
    val key: String,
    val title: String,
    val image: String? = null,
    val wide: Boolean = false,
    val channel: Boolean = false,
    val year: Int = 0,
    val rating: String? = null,
    val genre: String? = null,
    val text: String? = null,
    val startMs: Long? = null,
    val stopMs: Long? = null,
    /** Emisija posle tekuće (kanal). */
    val next: String? = null,
    /** Koliko je odgledano (0 do 1) i koliko je ostalo, za stavku iz „Nastavi gledanje”. */
    val progress: Float? = null,
    val leftMs: Long? = null,
)

/** Godina iz datuma izlaska kakav šalje panel („2021-05-14”, „2021”); 0 kad je nema. */
internal fun releaseYear(date: String?): Int =
    date?.let { Regex("(19|20)\\d{2}").find(it) }?.value?.toIntOrNull() ?: 0

/** Ocena za prikaz; null za praznu i nulu, koje paneli šalju kad ocene nema. */
internal fun shownRating(rating: String?): String? =
    rating?.trim()?.takeIf { text -> (text.replace(',', '.').toDoubleOrNull() ?: 0.0) > 0.0 }

/** Dopunjava osnovni prikaz podacima iz detalja; ono što spisak već ima ostaje. */
internal fun StartPreview.withDetails(plot: String?, genre: String?, releaseDate: String?, rating: String?, backdrop: String?): StartPreview =
    copy(
        text = plot?.trim()?.takeIf { it.isNotEmpty() },
        genre = genre?.trim()?.takeIf { it.isNotEmpty() },
        year = if (year > 0) year else releaseYear(releaseDate),
        rating = this.rating ?: shownRating(rating),
        image = backdrop?.takeIf { it.isNotBlank() } ?: image,
        wide = !backdrop.isNullOrBlank(),
    )

/** Redovi „Početne” na TV-u za aktivnu listu: nastavak gledanja, kanali i nedavno dodato. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TvStartViewModel @Inject constructor(
    private val channels: ChannelRepository,
    private val vod: VodRepository,
    private val settings: SettingsStore,
    private val disk: VodDiskCache,
) : ViewModel() {

    /**
     * Imenovane liste omiljenih koje imaju bar jedan kanal u aktivnoj listi, za čipove iznad reda
     * „Šta je sada na TV-u”. Bez njih čipova nema.
     */
    val nowGroups: StateFlow<List<FavoriteList>> = vod.activePlaylistId
        .flatMapLatest { playlistId ->
            if (playlistId == null) flowOf(emptyList()) else channels.observeFavoriteLists(playlistId)
        }
        .map { lists -> lists.filter { it.channelCount > 0 } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Izabran čip: grupa iz `ChannelGroups` (omiljeni ili jedna lista omiljenih); pamti se. */
    fun selectNowGroup(group: Long) {
        viewModelScope.launch { settings.setHomeNowGroup(group) }
    }

    /**
     * Započeti filmovi i serije u jednom redu, poslednje gledano prvo; null dok se još čitaju.
     * [StartContinue.waiting] dok se jezičke verzije spajaju (red tada čeka sa krugom, Bane).
     */
    val continueRow: StateFlow<StartContinue?> = vod.activePlaylistId
        .flatMapLatest { playlistId ->
            if (playlistId == null) {
                flowOf(StartContinue())
            } else {
                combine(
                    vod.observeContinueOrWaiting(playlistId, VodKind.MOVIES),
                    vod.observeContinueOrWaiting(playlistId, VodKind.SERIES),
                ) { movies, series ->
                    if (movies == null || series == null) StartContinue(waiting = true)
                    else StartContinue(mergeContinue(movies, series, CONTINUE_LIMIT))
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Red „Šta je sada na TV-u”: kanali izabrane liste omiljenih, ili omiljeni (nedavno gledani kad
     * omiljenih nema), sa emisijom koja je sada na programu i onom posle nje. Čita se iznova svakog
     * minuta i kad se promene omiljeni, da „sada” ne zaostaje.
     */
    val channelRow: StateFlow<StartChannels?> = vod.activePlaylistId
        .flatMapLatest { playlistId ->
            if (playlistId == null) {
                flowOf(StartChannels())
            } else {
                flow {
                    // Red sačuvan pri prošlom prikazu stiže odmah; čitanje iz baze posle pokretanja ume da
                    // potraje i nekoliko sekundi, a Početna za to vreme ne sme da bude prazna (Bane).
                    val locks = vod.strictLockChanges.first().lockStamp()
                    val stored = storedChannels(playlistId, locks)
                    stored?.let { emit(it) }
                    var written: HomeChannels? = null
                    var writtenLocks = locks
                    emitAll(
                        combine(
                            channels.observeFavoriteCount(playlistId),
                            channels.observeRecentCount(playlistId),
                            // Promena sastava lista omiljenih (dodat ili uklonjen kanal iz liste).
                            channels.observeFavoriteLists(playlistId),
                            settings.homeNowGroup,
                            // Zaključan kanal nestaje iz reda odmah, pa i iz sačuvanog.
                            vod.strictLockChanges,
                            minuteTicks(),
                        ) { values ->
                            @Suppress("UNCHECKED_CAST")
                            ((values[3] as Long?) ?: ChannelGroups.FAVORITES) to (values[4] as Set<String>).lockStamp()
                        }
                            .mapLatest { (wanted, lockStamp) ->
                                val (group, list) = channels.homeChannels(playlistId, CHANNEL_LIMIT, wanted)
                                // Upisuje se samo kad se red promenio (čita se iznova svakog minuta).
                                val row = HomeChannels(group, list)
                                if (row != written || lockStamp != writtenLocks) {
                                    withContext(Dispatchers.IO) { disk.writeHomeChannels(playlistId, lockStamp, row) }
                                    written = row
                                    writtenLocks = lockStamp
                                }
                                StartChannels(group, list)
                            },
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Sačuvan red kanala, ako je upisan pod istim zaključavanjem. Emisija koja se u međuvremenu završila se
     * ne prikazuje (zna se samo kanal), dok ne stigne pravi red.
     */
    private suspend fun storedChannels(playlistId: Long, locks: Long): StartChannels? = withContext(Dispatchers.IO) {
        val stored = try {
            disk.readHomeChannels(playlistId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return@withContext null
        if (stored.stamp != locks) return@withContext null
        val now = System.currentTimeMillis()
        val channels = stored.value.channels.map { channel ->
            val stop = channel.nowStopMs
            if (stop != null && stop > now) channel else channel.copy(nowTitle = null, nowStartMs = null, nowStopMs = null, nextTitle = null)
        }
        StartChannels(stored.value.group, channels, stored = true)
    }

    private fun Set<String>.lockStamp(): Long = sorted().hashCode().toLong()

    /** ID kanala iz sačuvanog reda u listi kakva je sada (posle osvežavanja liste ID-jevi se menjaju). */
    suspend fun currentChannelId(channel: Channel): Long? =
        if (channel.stableKey.isEmpty()) channel.id else channels.channelIdByKey(channel.playlistId, channel.stableKey)

    /** Nedavno dodati filmovi i serije; samo za liste koje ih imaju (Xtream). */
    val added: StateFlow<StartAdded> = vod.activePlaylistId
        .flatMapLatest { playlistId ->
            if (playlistId == null) flowOf(false) else channels.observeIsXtream(playlistId)
        }
        .distinctUntilChanged()
        // Kad se promeni šta je zaključano, redovi se slažu iznova (zaključano se ovde ne vidi ni
        // dok je PIN unet, vidi `VodRepository.hideLocked`).
        .flatMapLatest { xtream -> vod.strictLockChanges.map { xtream } }
        .flatMapLatest { xtream ->
            if (!xtream) {
                flowOf(StartAdded(loaded = true))
            } else {
                channelFlow {
                    // Redovi sačuvani pri prošlom pokretanju se prikazuju odmah; ceo spisak liste se
                    // za to vreme čita u pozadini i redovi se tiho zamene ako ima novijeg sadržaja.
                    val storedMovies = stored(VodKind.MOVIES)
                    val storedSeries = stored(VodKind.SERIES)
                    var state = StartAdded(
                        movies = storedMovies.orEmpty(),
                        series = storedSeries.orEmpty(),
                        loaded = storedMovies != null && storedSeries != null,
                    )
                    val lock = Mutex()
                    suspend fun refresh(kind: VodKind, first: Boolean) = lock.withLock {
                        val had = if (kind == VodKind.MOVIES) storedMovies != null else storedSeries != null
                        if (first && !had) {
                            state = state.copy(loading = kind)
                            send(state)
                        }
                        // Bez mreže ostaje red koji je već prikazan.
                        val fresh = load(kind)
                        state = when {
                            fresh == null -> state
                            kind == VodKind.MOVIES -> state.copy(movies = fresh)
                            else -> state.copy(series = fresh)
                        }
                        if (first) state = state.copy(loading = null, loaded = state.loaded || kind == VodKind.SERIES)
                        send(state)
                    }
                    send(state)
                    // Lista je osvežena (dnevno ili ručno) i noviji spisak je stigao u pozadini.
                    launch { vod.updates.collect { kind -> refresh(kind, first = false) } }
                    // Provera da li ima novijeg sadržaja čita ceo spisak filmova i serija (desetine hiljada
                    // stavki), što je na slabom TV-u pri svakom pokretanju otimalo procesor i memoriju baš dok
                    // se Početna crta. Novi filmovi i serije stižu samo osvežavanjem liste (dnevno ili ručno),
                    // pa se sačuvani redovi proveravaju tek kad je lista osvežena posle poslednje provere (Bane).
                    val stored = storedMovies != null && storedSeries != null
                    val playlistId = vod.activePlaylistId.first()
                    if (stored && playlistId != null) {
                        channels.observeRefreshedAt(playlistId).collect { refreshedAt ->
                            val checked = withContext(Dispatchers.IO) { disk.readAddedCheckedAt(playlistId) }
                            if (refreshedAt == null || refreshedAt == checked) return@collect
                            refresh(VodKind.MOVIES, first = false)
                            refresh(VodKind.SERIES, first = false)
                            withContext(Dispatchers.IO) { disk.writeAddedCheckedAt(playlistId, refreshedAt) }
                        }
                    } else {
                        refresh(VodKind.MOVIES, first = true)
                        refresh(VodKind.SERIES, first = true)
                        if (playlistId != null) {
                            val refreshedAt = channels.observeRefreshedAt(playlistId).first()
                            withContext(Dispatchers.IO) { disk.writeAddedCheckedAt(playlistId, refreshedAt) }
                        }
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, StartAdded())

    private suspend fun stored(kind: VodKind): List<VodItem>? = try {
        vod.storedRecentlyAdded(kind, ADDED_LIMIT)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Null kad spisak nije stigao (bez mreže ili ga panel ne šalje); red tada ostaje kakav je bio. */
    private suspend fun load(kind: VodKind): List<VodItem>? = try {
        vod.recentlyAdded(kind, ADDED_LIMIT)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Omiljeni filmovi i serije, za zvezdicu na posteru. */
    val favoriteMovies: StateFlow<Set<Long>> = vodFavoriteIds(vod, VodKind.MOVIES)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val favoriteSeries: StateFlow<Set<Long>> = vodFavoriteIds(vod, VodKind.SERIES)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** Dodaje film ili seriju u omiljene, odnosno uklanja (dugi OK na posteru). */
    fun toggleFavorite(item: VodItem, series: Boolean) {
        val ids = (if (series) favoriteSeries else favoriteMovies).value
        val favorite = item.versionIds.any { it in ids }
        viewModelScope.launch { vod.toggleFavorite(if (series) VodKind.SERIES else VodKind.MOVIES, item, favorite) }
    }

    private class Focused(val preview: StartPreview, val vodId: Long? = null, val series: Boolean = false)

    private val focused = MutableStateFlow<Focused?>(null)

    /** Detalji već viđenih stavki, da se pri povratku fokusa ne čitaju ponovo sa servera. */
    private val details = LinkedHashMap<String, StartPreview>()

    /**
     * Veliki prikaz stavke u fokusu. Ono što spisak već zna (naziv, poster, godina, ocena) stiže odmah;
     * opis i široka slika se čitaju sa servera tek kad fokus kratko zastane, da brzo listanje reda
     * ne šalje zahtev za svaku stavku.
     */
    val preview: StateFlow<StartPreview?> = focused
        .transformLatest { target ->
            if (target == null) {
                emit(null)
                return@transformLatest
            }
            val known = synchronized(details) { details[target.preview.key] }
            emit(known?.copy(progress = target.preview.progress, leftMs = target.preview.leftMs) ?: target.preview)
            val vodId = target.vodId
            if (known != null || vodId == null) return@transformLatest
            delay(PREVIEW_DELAY_MS)
            val full = try {
                if (target.series) {
                    val info = vod.series(vodId)
                    target.preview.withDetails(info.plot, info.genre, info.releaseDate, info.rating, info.backdrop)
                } else {
                    val info = vod.movie(vodId)
                    target.preview.withDetails(info.plot, info.genre, info.releaseDate, info.rating, info.backdrop)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@transformLatest
            }
            synchronized(details) {
                if (details.size >= PREVIEW_CACHE) details.remove(details.keys.first())
                details[full.key] = full
            }
            emit(full)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Druga lista ima druge filmove pod istim brojevima.
        viewModelScope.launch {
            vod.activePlaylistId.collect {
                synchronized(details) { details.clear() }
                focused.value = null
            }
        }
    }

    /** Fokus je na filmu ili seriji. */
    fun focusVod(
        id: Long,
        name: String,
        poster: String?,
        series: Boolean,
        year: Int = 0,
        rating: String? = null,
        progress: Float? = null,
        leftMs: Long? = null,
    ) {
        val key = (if (series) "s" else "m") + id + (if (progress != null) "c" else "")
        if (focused.value?.preview?.key == key) return
        focused.value = Focused(
            StartPreview(
                key = key,
                title = name,
                image = poster,
                year = year,
                rating = shownRating(rating),
                progress = progress,
                leftMs = leftMs,
            ),
            vodId = id,
            series = series,
        )
    }

    /** Fokus je na kanalu. */
    fun focusChannel(channel: Channel) {
        focused.value = Focused(
            StartPreview(
                key = "c" + channel.id,
                title = channel.name,
                image = channel.logo,
                channel = true,
                text = channel.nowTitle,
                startMs = channel.nowStartMs,
                stopMs = channel.nowStopMs,
                next = channel.nextTitle,
            ),
        )
    }

    fun dismissContinue(item: ContinueItem) {
        viewModelScope.launch { vod.dismissContinue(item) }
    }

    private fun minuteTicks(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(REFRESH_MS)
        }
    }

    private companion object {
        const val CONTINUE_LIMIT = 20
        const val CHANNEL_LIMIT = 20
        const val ADDED_LIMIT = 20
        const val REFRESH_MS = 60_000L
        const val PREVIEW_DELAY_MS = 350L
        const val PREVIEW_CACHE = 60
    }
}
