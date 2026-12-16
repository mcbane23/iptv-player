package com.bane23.iptvplayer.ui.common.multiview

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.data.repo.LockRepository
import com.bane23.iptvplayer.data.repo.PlaylistRepository
import com.bane23.iptvplayer.domain.Category
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.FavoriteList
import com.bane23.iptvplayer.player.PlaybackStatus
import com.bane23.iptvplayer.player.PlayerEngine
import com.bane23.iptvplayer.player.PlayerSettings
import com.bane23.iptvplayer.player.VideoInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Jedno polje u prikazu više kanala. [player] postoji tek kad je u polje stavljen kanal. */
data class MultiTile(
    val channel: Channel? = null,
    val player: Player? = null,
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val video: VideoInfo = VideoInfo(),
)

/** Izbor kanala za polje [slot]: prvo kategorija, pa kanal. */
data class MultiPicker(val slot: Int, val categoryId: Long? = null, val categoryName: String? = null)

data class MultiViewUiState(
    /** Broj polja na ekranu: 2 ili 4. */
    val count: Int = 2,
    val tiles: List<MultiTile> = List(MultiViewViewModel.MAX_TILES) { MultiTile() },
    /** Polje čiji se zvuk čuje. */
    val active: Int = 0,
    val picker: MultiPicker? = null,
    /** Na poljima se ispisuju dekoder, rezolucija i ispuštene slike (podešavanje). */
    val showInfo: Boolean = false,
    /** Koliko strimova nalog sme da gleda istovremeno, ili null kad se ne zna. */
    val connectionLimit: Int? = null,
) {
    /** Broj polja u kojima je kanal. */
    val channelCount: Int get() = tiles.count { it.channel != null }

    /** Pušteno je više kanala nego što nalog dozvoljava. */
    val overLimit: Boolean get() = connectionLimit != null && channelCount > connectionLimit
}

/**
 * Prikaz više kanala odjednom. Svako polje ima svoj plejer; zvuk ide samo sa aktivnog polja.
 */
@HiltViewModel
class MultiViewViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: ChannelRepository,
    private val settings: SettingsStore,
    private val locks: LockRepository,
    private val playlists: PlaylistRepository,
    private val session: MultiViewSession,
) : ViewModel() {
    private val _state = MutableStateFlow(MultiViewUiState())
    val state: StateFlow<MultiViewUiState> = _state.asStateFlow()

    private val engines = arrayOfNulls<PlayerEngine>(MAX_TILES)
    private val statusJobs = arrayOfNulls<Job>(MAX_TILES)
    private var playerSettings: PlayerSettings? = null
    private var foreground = false

    init {
        viewModelScope.launch {
            repository.activePlaylistId.collectLatest { id ->
                val limit = id?.let { playlists.maxConnections(it) }
                _state.update { it.copy(connectionLimit = limit) }
            }
        }
        // Kanali od prošlog puta (i oni dodati iz Uživo) vraćaju se u svoja polja, pa se svaka promena pamti.
        viewModelScope.launch {
            restore()
            _state.collect { state -> session.save(state.tiles.map { it.channel }, state.count, state.active) }
        }
    }

    private suspend fun restore() {
        val saved = session.channels
        val count = session.count
        val active = session.active.coerceIn(0, count - 1)
        _state.update { it.copy(count = count, active = active) }
        saved.take(count).forEachIndexed { slot, old ->
            if (old == null) return@forEachIndexed
            // ID kanala se menja kad se lista osveži: kanal se traži po stalnom ključu.
            val id = if (old.stableKey.isEmpty()) old.id else repository.channelIdByKey(old.playlistId, old.stableKey)
            val channel = id?.let { repository.getChannel(it) } ?: return@forEachIndexed
            place(slot, channel, makeActive = false)
        }
        _state.update { it.copy(active = active) }
        applyVolume()
    }

    /** Kategorije aktivne liste za izbor kanala (zaključane nose katanac u nazivu). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val categories: StateFlow<List<Category>> = repository.activePlaylistId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.observeCategories(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Broj omiljenih kanala aktivne liste, za red „Omiljeni” na vrhu izbora. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val favoriteCount: StateFlow<Int> = repository.activePlaylistId
        .flatMapLatest { id -> if (id == null) flowOf(0) else repository.observeFavoriteCount(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Imenovane liste omiljenih; u izboru stoje odmah ispod reda „Omiljeni”. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val favoriteLists: StateFlow<List<FavoriteList>> = repository.activePlaylistId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.observeFavoriteLists(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val pickerCategory = MutableStateFlow<Long?>(null)

    private val _pickerQuery = MutableStateFlow("")

    /** Tekst iz polja za pretragu u izboru kanala. */
    val pickerQuery: StateFlow<String> = _pickerQuery.asStateFlow()

    /** Kanali iz cele liste čiji naziv sadrži tekst pretrage; zaključani se ne prikazuju. */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val pickerSearch: Flow<PagingData<Channel>> =
        combine(repository.activePlaylistId, _pickerQuery.debounce(SEARCH_DEBOUNCE_MS)) { playlistId, query -> playlistId to query.trim() }
            .distinctUntilChanged()
            .flatMapLatest { (playlistId, query) ->
                if (playlistId == null || query.isEmpty()) flowOf(PagingData.empty()) else repository.search(playlistId, query)
            }
            .cachedIn(viewModelScope)

    fun setPickerQuery(query: String) {
        _pickerQuery.value = query
    }

    /** Kanali kategorije izabrane u izboru kanala. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pickerChannels: Flow<PagingData<Channel>> =
        combine(repository.activePlaylistId, pickerCategory) { playlistId, categoryId -> playlistId to categoryId }
            .flatMapLatest { (playlistId, categoryId) ->
                if (playlistId == null || categoryId == null) {
                    flowOf(PagingData.empty())
                } else {
                    repository.channels(playlistId, categoryId)
                }
            }
            .cachedIn(viewModelScope)

    fun setCount(count: Int) {
        if (count != 2 && count != MAX_TILES) return
        for (index in count until MAX_TILES) clear(index)
        _state.update { it.copy(count = count, active = it.active.coerceAtMost(count - 1)) }
        applyVolume()
    }

    /** Uključuje ili isključuje tehničke podatke na poljima; važi dok je ekran otvoren. */
    fun toggleInfo() {
        _state.update { it.copy(showInfo = !it.showInfo) }
    }

    fun setActive(index: Int) {
        if (index !in 0 until _state.value.count || _state.value.active == index) return
        _state.update { it.copy(active = index) }
        applyVolume()
    }

    fun openPicker(slot: Int) {
        pickerCategory.value = null
        _pickerQuery.value = ""
        _state.update { it.copy(picker = MultiPicker(slot)) }
    }

    fun pickCategory(category: Category) = pickGroup(category.id, category.name)

    /** Otvara kanale grupe [groupId]: kategorije ili posebne grupe iz `ChannelGroups` (omiljeni, lista omiljenih). */
    fun pickGroup(groupId: Long, name: String) {
        pickerCategory.value = groupId
        _state.update { state -> state.copy(picker = state.picker?.copy(categoryId = groupId, categoryName = name)) }
    }

    /** Korak nazad u izboru: sa kanala na kategorije, sa kategorija na zatvaranje. Vraća false kad nema izbora. */
    fun pickerBack(): Boolean {
        val picker = _state.value.picker ?: return false
        if (picker.categoryId != null) {
            pickerCategory.value = null
            _state.update { it.copy(picker = MultiPicker(picker.slot)) }
        } else {
            _state.update { it.copy(picker = null) }
        }
        return true
    }

    /** Stavlja kanal u polje za koje je izbor otvoren. Zaključan kanal se ne može izabrati. */
    fun pickChannel(channel: Channel) {
        val slot = _state.value.picker?.slot ?: return
        viewModelScope.launch {
            if (place(slot, channel, makeActive = true)) _state.update { it.copy(picker = null) }
        }
    }

    /** Pušta [channel] u polju [slot]. Zaključan kanal se ne stavlja; tada vraća false. */
    private suspend fun place(slot: Int, channel: Channel, makeActive: Boolean): Boolean {
        if (locks.isChannelLocked(channel.id)) return false
        val source = repository.streamSource(channel.id) ?: return false
        val engine = engine(slot)
        _state.update { state ->
            state.copy(
                active = if (makeActive) slot else state.active,
                tiles = state.tiles.replace(slot) { MultiTile(channel, engine.player, PlaybackStatus.LOADING) },
            )
        }
        applyVolume()
        engine.play(source)
        if (!foreground) engine.stop()
        return true
    }

    fun retry(index: Int) {
        engines[index]?.retry()
    }

    fun onForeground() {
        foreground = true
        engines.forEach { it?.restore() }
    }

    fun onBackground() {
        foreground = false
        engines.forEach { it?.stop() }
    }

    private fun clear(index: Int) {
        statusJobs[index]?.cancel()
        statusJobs[index] = null
        engines[index]?.release()
        engines[index] = null
        _state.update { state -> state.copy(tiles = state.tiles.replace(index) { MultiTile() }) }
    }

    private suspend fun engine(index: Int): PlayerEngine {
        engines[index]?.let { return it }
        val playerSettings = playerSettings ?: settings.playerSettings.first().also { playerSettings = it }
        val engine = PlayerEngine(context, viewModelScope, playerSettings, shared = true)
        engines[index] = engine
        statusJobs[index] = viewModelScope.launch {
            engine.state.collect { playback ->
                // Polje je u međuvremenu ispražnjeno: stanje starog plejera se više ne prikazuje.
                if (engines[index] !== engine) return@collect
                _state.update { state -> state.copy(tiles = state.tiles.replace(index) { it.copy(status = playback.status, video = playback.video) }) }
            }
        }
        return engine
    }

    private fun applyVolume() {
        val active = _state.value.active
        engines.forEachIndexed { index, engine -> engine?.player?.volume = if (index == active) 1f else 0f }
    }

    private fun <T> List<T>.replace(index: Int, change: (T) -> T): List<T> =
        mapIndexed { i, item -> if (i == index) change(item) else item }

    override fun onCleared() {
        engines.forEach { it?.release() }
    }

    companion object {
        const val MAX_TILES = 4
        private const val SEARCH_DEBOUNCE_MS = 200L
    }
}
