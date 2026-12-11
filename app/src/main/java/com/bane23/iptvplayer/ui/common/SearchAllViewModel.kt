package com.bane23.iptvplayer.ui.common

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.db.ChannelHit
import com.bane23.iptvplayer.data.db.ProgramHit
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.reminder.Reminder
import com.bane23.iptvplayer.data.reminder.ReminderRepository
import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.data.repo.VodItem
import com.bane23.iptvplayer.data.repo.VodKind
import com.bane23.iptvplayer.data.repo.VodRepository
import com.bane23.iptvplayer.ui.common.vod.VodSearch
import com.bane23.iptvplayer.ui.common.vod.vodFavoriteIds
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchAllUiState(
    val query: String = "",
    val searching: Boolean = false,
    /** Upit za koji važe rezultati ispod; prazan dok se ništa nije tražilo. */
    val searched: String = "",
    val channels: List<ChannelHit> = emptyList(),
    val programs: List<ProgramHit> = emptyList(),
    val movies: List<VodItem> = emptyList(),
    val series: List<VodItem> = emptyList(),
) {
    val nothingFound: Boolean
        get() = searched.isNotEmpty() && !searching &&
            channels.isEmpty() && programs.isEmpty() && movies.isEmpty() && series.isEmpty()
}

/**
 * Jedna pretraga kroz kanale, emisije u vodiču (one koje traju ili tek počinju), filmove i serije
 * aktivne liste. Svaka grupa prikazuje najviše [GROUP_LIMIT] rezultata; omiljeni kanali, filmovi i
 * serije idu prvi.
 */
@HiltViewModel
class SearchAllViewModel @Inject constructor(
    private val channels: ChannelRepository,
    private val vod: VodRepository,
    private val reminderRepository: ReminderRepository,
    private val settings: SettingsStore,
) : ViewModel() {

    /** Nedavni upiti, najnoviji prvi; prikazuju se dok je polje prazno. */
    val recent: StateFlow<List<String>> = settings.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _state = MutableStateFlow(SearchAllUiState())
    val state: StateFlow<SearchAllUiState> = _state.asStateFlow()

    /** Ključevi emisija koje imaju podsetnik, za zvonce pored rezultata. */
    val reminders: StateFlow<Set<String>> = reminderRepository.reminders
        .map { list -> list.mapTo(HashSet<String>()) { it.key } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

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

    private val _notice = MutableSharedFlow<Int>(extraBufferCapacity = 1)

    /** Kratka poruka (tekst iz `strings.xml`). */
    val notice: SharedFlow<Int> = _notice.asSharedFlow()

    private var searchJob: Job? = null

    init {
        // Promena zaključavanja menja šta sme da se nađe: prikazani rezultati se traže ponovo, da
        // zaključano ne ostane na ekranu.
        viewModelScope.launch {
            vod.activeLockChanges.drop(1).collect {
                val query = _state.value.query
                if (query.isNotBlank()) setQuery(query, wait = false)
            }
        }
    }

    /**
     * Pamti trenutni upit među nedavnim. Poziva se kad korisnik potvrdi pretragu (taster na
     * tastaturi, izgovoren upit) ili otvori neki rezultat, a ne pri svakom otkucanom slovu.
     */
    fun remember() {
        val query = _state.value.query.trim()
        if (query.length < MIN_QUERY) return
        viewModelScope.launch { settings.addRecentSearch(query) }
    }

    /** Briše jedan nedavni upit. */
    fun removeRecent(query: String) {
        viewModelScope.launch { settings.removeRecentSearch(query) }
    }

    fun clearRecent() {
        viewModelScope.launch { settings.clearRecentSearches() }
    }

    /** Gotov upit (izabran među nedavnim ili izgovoren): traži odmah, bez čekanja na kucanje. */
    fun submit(text: String) {
        setQuery(text, wait = false)
        remember()
    }

    fun setQuery(text: String) = setQuery(text, wait = true)

    private fun setQuery(text: String, wait: Boolean) {
        val query = text.trim()
        // Novi upit odmah znači „tražim”, i dok traje čekanje na kucanje: rezultat, odnosno „nema rezultata”,
        // prethodnog upita ne sme da se vidi kao da važi za novi (TV test 11. 12. 2026).
        _state.update {
            val pending = query.length >= MIN_QUERY && (query != it.searched || it.searching)
            it.copy(query = text, searching = pending)
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (wait) delay(SEARCH_DELAY_MS)
            if (query.length < MIN_QUERY) {
                _state.update { SearchAllUiState(query = it.query) }
                return@launch
            }
            _state.update { it.copy(searching = true) }
            val playlistId = channels.activePlaylistIdNow()
            if (playlistId != null) search(playlistId, query)
            _state.update { it.copy(searching = false, searched = query) }
        }
    }

    /**
     * Sve četiri grupe se traže istovremeno; kanali se prikažu prvi (tada se sklanjaju i ostali stari
     * rezultati), a ostale grupe čim koja stigne. Trajanje svake grupe ide u log (oznaka [LOG_TAG]).
     */
    private suspend fun search(playlistId: Long, query: String) = coroutineScope {
        val started = SystemClock.elapsedRealtime()
        val times = ConcurrentHashMap<String, Long>()
        fun <T> timed(name: String, block: suspend () -> T): Deferred<T> = async {
            val start = SystemClock.elapsedRealtime()
            block().also { times[name] = SystemClock.elapsedRealtime() - start }
        }
        val needle = VodSearch.normalize(query)
        val programs = timed("programs") { channels.searchPrograms(playlistId, query, GROUP_LIMIT) }
        val movies = timed("movies") { searchVod(VodKind.MOVIES, needle) }
        val series = timed("series") { searchVod(VodKind.SERIES, needle) }
        val channelHits = timed("channels") { channels.searchTop(playlistId, query, GROUP_LIMIT) }.await()
        _state.update { it.copy(searched = query, channels = channelHits, programs = emptyList(), movies = emptyList(), series = emptyList()) }
        coroutineScope {
            launch { programs.await().let { hits -> _state.update { it.copy(programs = hits) } } }
            launch { movies.await().let { hits -> _state.update { it.copy(movies = hits) } } }
            launch { series.await().let { hits -> _state.update { it.copy(series = hits) } } }
        }
        Log.i(
            LOG_TAG,
            "\"$query\" ${SystemClock.elapsedRealtime() - started} ms: " +
                listOf("channels", "programs", "movies", "series").joinToString { "$it ${times[it]} ms" },
        )
    }

    /** Liste bez filmova i serija (M3U) ovde samo ne daju rezultate. */
    private suspend fun searchVod(kind: VodKind, needle: String): List<VodItem> {
        val started = SystemClock.elapsedRealtime()
        // Omiljeni idu prvi; spisak se uzima u trenutku pretrage, pa se rezultati ne pomeraju pod prstom.
        val favorites = try {
            vod.searchFavorites(kind)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptySet()
        }
        // Zaključan sadržaj se u pretrazi nalazi samo dok je PIN unet (Bane, 10. 12. 2026).
        val hits = try {
            vod.search(kind, needle, GROUP_LIMIT, favorites)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return emptyList()
        }
        val found = SystemClock.elapsedRealtime()
        // Jedna kartica po naslovu; verzija se bira na ekranu detalja. Spisak je možda pročitan pre
        // poslednje promene zaključavanja, pa se zaključano sklanja još jednom.
        return vod.hideLockedInSearch(kind, vod.oneCardPerTitle(kind, hits)).also {
            Log.i(LOG_TAG, "$kind favorites ${favorites.size}, search ${found - started} ms, cards ${SystemClock.elapsedRealtime() - found} ms")
        }
    }

    /** Podsetnik za emisiju koja još nije počela: uključuje ga, odnosno uklanja. */
    fun toggleReminder(hit: ProgramHit) {
        val reminder = Reminder(hit.playlistId, hit.stableKey, hit.startMs, hit.channelName, hit.title)
        val exists = reminder.key in reminders.value
        if (!exists && hit.startMs <= System.currentTimeMillis()) return
        viewModelScope.launch {
            if (exists) reminderRepository.remove(reminder) else reminderRepository.add(reminder)
            _notice.tryEmit(if (exists) R.string.reminder_removed else R.string.reminder_set)
        }
    }

    companion object {
        /** Najkraći upit koji se traži. */
        const val MIN_QUERY = 2
        private const val SEARCH_DELAY_MS = 400L
        private const val GROUP_LIMIT = 30
        private const val LOG_TAG = "GlowboxSearch"
    }
}
