package com.bane23.iptvplayer.ui.common

import com.bane23.iptvplayer.ui.common.theme.AccentColor
import com.bane23.iptvplayer.ui.common.theme.AppTheme
import com.bane23.iptvplayer.ui.common.theme.UiScale
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import androidx.paging.cachedIn
import com.bane23.iptvplayer.data.prefs.ScreenDim
import com.bane23.iptvplayer.data.prefs.ScreenMargin
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.domain.Category
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.ChannelGroups
import com.bane23.iptvplayer.domain.FavoriteList
import com.bane23.iptvplayer.domain.FavoriteSections
import com.bane23.iptvplayer.data.repo.LockRepository
import com.bane23.iptvplayer.player.BufferSize
import com.bane23.iptvplayer.player.DecoderMode
import com.bane23.iptvplayer.player.PlayerSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import com.bane23.iptvplayer.R
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import androidx.paging.LoadState
import androidx.paging.LoadStates
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LiveTvUiState(
    val loading: Boolean = true,
    /** Aktivna lista, ili null ako nijedna nije izabrana. */
    val playlistId: Long? = null,
    val categories: List<Category> = emptyList(),
    val totalChannels: Int = 0,
    val favoriteCount: Int = 0,
    val recentCount: Int = 0,
    /** Sekcije omiljenih i broj omiljenih bez sekcije. */
    val favoriteSections: FavoriteSections = FavoriteSections(),
    /** Lista je Xtream nalog, pa ima i filmove i serije. */
    val hasVod: Boolean = false,
    /**
     * Grupa koja je bila otvorena poslednji put (ID kategorije ili vrednost iz [ChannelGroups]),
     * ili null ako se ne zna ili te kategorije više nema.
     */
    val lastCategoryId: Long? = null,
) {
    /** Da li grupa [groupId] (kategorija ili vrednost iz [ChannelGroups]) trenutno postoji. */
    fun hasGroup(groupId: Long): Boolean = when (groupId) {
        ChannelGroups.FAVORITES, ChannelGroups.ALL -> true
        ChannelGroups.RECENT -> recentCount > 0
        else -> categories.any { it.id == groupId }
    }

    /** Sekcije omiljenih, redom. */
    val favoriteLists: List<FavoriteList> get() = favoriteSections.sections
}

/** Kategorije aktivne liste. */
@HiltViewModel
class LiveTvViewModel @Inject constructor(
    private val repository: ChannelRepository,
) : ViewModel() {

    /** Filter kanala (kvalitet, zemlja); važi u svim grupama dok se ne poništi. */
    val liveFilter: StateFlow<com.bane23.iptvplayer.domain.ChannelFilter> = repository.liveFilter
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.bane23.iptvplayer.domain.ChannelFilter())

    private val _filterCountries = MutableStateFlow<List<String>>(emptyList())

    /** Oznake zemalja koje se nude u filteru; učitavaju se kad se filter otvori. */
    val filterCountries: StateFlow<List<String>> = _filterCountries

    fun loadFilterCountries() {
        viewModelScope.launch {
            _filterCountries.value = try {
                repository.filterCountries()
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun setLiveFilter(filter: com.bane23.iptvplayer.domain.ChannelFilter) {
        viewModelScope.launch { repository.setLiveFilter(filter) }
    }

    /** Grupa koju je korisnik poslednju otvorio u ovom pokretanju aplikacije, po listi. */
    private val picked = MutableStateFlow<Map<Long, Long>>(emptyMap())

    /** Grupa sa kojom je Uživo krenulo, po listi, dok korisnik ne izabere drugu. */
    private val startGroups = HashMap<Long, Long>()


    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<LiveTvUiState> = repository.activePlaylistId
        .flatMapLatest { playlistId ->
            if (playlistId == null) {
                flowOf(LiveTvUiState(loading = false))
            } else {
                flow<LiveTvUiState> {
                    // Čita se jednom po listi: dok je ekran otvoren, izbor vodi sam ekran.
                    val last = repository.lastCategory(playlistId)
                    val loaded = combine(
                        repository.observeCategories(playlistId),
                        repository.observeChannelCount(playlistId),
                        repository.observeFavoriteCount(playlistId),
                        repository.observeRecentCount(playlistId),
                        repository.observeIsXtream(playlistId),
                    ) { categories, total, favorites, recent, xtream ->
                        LiveTvUiState(
                            loading = false,
                            playlistId = playlistId,
                            categories = categories,
                            totalChannels = total,
                            favoriteCount = favorites,
                            recentCount = recent,
                            hasVod = xtream,
                        )
                    }.combine(repository.observeFavoriteSections(playlistId)) { ui, sections ->
                        ui.copy(
                            favoriteSections = sections,
                            // Uživo kreće od grupe otvorene prošli put, i posle gašenja aplikacije (Bane,
                            // 10. 12. 2026). Kad nijedna nije zapamćena, od nedavno gledanih ako ih ima.
                            lastCategoryId = LastLiveCategory.resolve(last, ui.categories, ui.recentCount > 0)
                                ?: ChannelGroups.RECENT.takeIf { last == null && ui.recentCount > 0 },
                        )
                    }
                    // Izbor napravljen dok je aplikacija otvorena ima prednost nad sačuvanim, da grupa
                    // ostane ista i kad se ekran iscrta iznova (npr. posle okretanja telefona).
                    emitAll(
                        combine(loaded, picked) { ui, pickedGroups ->
                            val group = pickedGroups[playlistId]?.takeIf { ui.hasGroup(it) }
                                // Grupa sa kojom je Uživo krenulo ostaje dok je korisnik ne promeni: prvi
                                // gledani kanal ne prebacuje spisak na „Nedavno” (Bane, test 8. 12. 2026).
                                ?: startGroups[playlistId]?.takeIf { ui.hasGroup(it) }
                            if (group == null) {
                                // Bez zapamćene grupe ekran prikazuje „Sve kanale”: i to se pamti kao početna.
                                // Dok se kategorije učitavaju, sačuvana kategorija još ne može da se nađe.
                                val start = ui.lastCategoryId
                                    ?: ChannelGroups.ALL.takeIf { last == null || ui.categories.isNotEmpty() }
                                start?.let { startGroups[playlistId] = it }
                                ui
                            } else {
                                ui.copy(lastCategoryId = group)
                            }
                        },
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveTvUiState())

    /** Kanal koji treba pustiti odmah pri startu aplikacije, ili null. */
    suspend fun channelToResume(): Long? = repository.channelToResume()

    /** Kanal koji je gledan poslednji; posle izlaska iz plejera fokus u spisku ide na njega. */
    suspend fun lastWatchedChannelId(): Long? = repository.lastWatchedChannelId()

    /**
     * Mesto kanala u kategoriji ili u „Svi kanali” ([groupId] [ChannelGroups.ALL]), da spisak može da se
     * pomeri do njega i pre nego što se taj deo učita. Za posebne grupe (omiljeni, nedavno) null.
     */
    suspend fun positionInGroup(channelId: Long, groupId: Long): Int? {
        if (ChannelGroups.isVirtual(groupId)) return null
        val channel = repository.getChannel(channelId) ?: return null
        val categoryId = groupId.takeIf { it != ChannelGroups.ALL }
        if (categoryId != null && channel.categoryId != categoryId) return null
        return repository.positionOf(channel, categoryId)
    }

    /** Pamti grupu koju je korisnik otvorio; Uživo sledeći put kreće od nje. */
    fun rememberCategory(groupId: Long) {
        val current = state.value
        val playlistId = current.playlistId ?: return
        picked.update { it + (playlistId to groupId) }
        val token = LastLiveCategory.token(groupId, current.categories) ?: return
        viewModelScope.launch { repository.setLastCategory(playlistId, token) }
    }

    /** Sakriva kategoriju; vraća se na ekranu „Uredi kategorije”. */
    fun hideCategory(categoryId: Long) {
        viewModelScope.launch { repository.setCategoryHidden(categoryId, true) }
    }

    fun moveCategoryToTop(categoryId: Long) {
        val playlistId = state.value.playlistId ?: return
        viewModelScope.launch { repository.moveCategoryToTop(playlistId, categoryId) }
    }
}

/**
 * Zapis poslednje otvorene grupe kanala. Kategorija se pamti po nazivu, jer se njen ID menja
 * kad se lista osveži.
 */
object LastLiveCategory {
    private const val FAVORITES = "fav"
    private const val RECENT = "recent"
    private const val ALL = "all"
    private const val CATEGORY = "c:"
    private const val LIST = "l:"

    fun token(groupId: Long, categories: List<Category>): String? = when (groupId) {
        ChannelGroups.FAVORITES -> FAVORITES
        ChannelGroups.RECENT -> RECENT
        ChannelGroups.ALL -> ALL
        else -> categories.firstOrNull { it.id == groupId }?.let { CATEGORY + plainName(it.name) }
    }

    fun resolve(token: String?, categories: List<Category>, hasRecent: Boolean): Long? {
        if (token == null) return null
        return when {
            token == FAVORITES -> ChannelGroups.FAVORITES
            token == RECENT -> ChannelGroups.RECENT.takeIf { hasRecent }
            token == ALL -> ChannelGroups.ALL
            // Imenovane liste omiljenih su postale sekcije spiska „Omiljeni”.
            token.startsWith(LIST) -> ChannelGroups.FAVORITES
            token.startsWith(CATEGORY) -> {
                val name = token.removePrefix(CATEGORY)
                categories.firstOrNull { plainName(it.name) == name }?.id
            }
            else -> null
        }
    }

    /** Naziv bez katanca koji zaključana kategorija nosi ispred naziva. */
    private fun plainName(name: String): String = name.removePrefix(LockRepository.LOCK_MARK)
}

/** Kanali jedne kategorije (ili cele liste), učitavani stranu po stranu. */
@HiltViewModel
class ChannelListViewModel @Inject constructor(
    private val repository: ChannelRepository,
) : ViewModel() {

    private data class Selection(val playlistId: Long, val categoryId: Long?, val clearWhileLoading: Boolean)

    private val selection = MutableStateFlow<Selection?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val channels: Flow<PagingData<Channel>> = selection.filterNotNull()
        .flatMapLatest { picked ->
            val list = repository.channels(picked.playlistId, picked.categoryId)
            // Kanali prethodne grupe ne ostaju na ekranu dok se nova čita: prvo stiže prazan spisak u
            // stanju učitavanja, pa ekran umesto starih kanala crta obrise redova.
            if (picked.clearWhileLoading) list.onStart { emit(LoadingList) } else list
        }
        .cachedIn(viewModelScope)

    /**
     * Čita spisak i dok ekran nije na ekranu (npr. dok je otvoren plejer). Gledanje kanala menja
     * „Nedavno”, pa baza traži novo čitanje; bez čitaoca bi ono počelo tek po povratku iz plejera i
     * spisak bi na trenutak bio prazan. Ovako je novi spisak već učitan kad se ekran vrati.
     */
    private val warmList = object : PagingDataPresenter<Channel>() {
        override suspend fun presentPagingDataEvent(event: PagingDataEvent<Channel>) = Unit
    }

    init {
        viewModelScope.launch { channels.collectLatest { warmList.collectFrom(it) } }
    }

    /** Sa [clearWhileLoading] se pri promeni grupe stari kanali odmah sklanjaju (TV), umesto da ostanu dok novi ne stignu. */
    fun select(playlistId: Long, categoryId: Long?, clearWhileLoading: Boolean = false) {
        selection.value = Selection(playlistId, categoryId, clearWhileLoading)
    }

    private companion object {
        val LoadingList: PagingData<Channel> = PagingData.empty(
            sourceLoadStates = LoadStates(
                refresh = LoadState.Loading,
                prepend = LoadState.NotLoading(endOfPaginationReached = false),
                append = LoadState.NotLoading(endOfPaginationReached = false),
            ),
        )
    }
}

data class SearchUiState(val playlistId: Long? = null, val query: String = "")

/** Pretraga u Uživo kroz celu aktivnu listu: po nazivu kanala i po nazivu emisije u vodiču. */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: ChannelRepository,
    private val reminderRepository: com.bane23.iptvplayer.data.reminder.ReminderRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")

    val state: StateFlow<SearchUiState> = combine(repository.activePlaylistId, query) { playlistId, text ->
        SearchUiState(playlistId, text)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    /** Rezultati; upit se šalje tek kad korisnik na trenutak prestane da kuca. */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val results: Flow<PagingData<Channel>> = combine(
        repository.activePlaylistId,
        query.debounce(SEARCH_DELAY_MS),
    ) { playlistId, text -> playlistId to text }
        .flatMapLatest { (playlistId, text) ->
            if (playlistId == null) flowOf(PagingData.empty()) else repository.search(playlistId, text)
        }
        .cachedIn(viewModelScope)

    /**
     * Emisije iz vodiča (u toku ili buduće) čiji naslov sadrži upit, kao u zajedničkoj pretrazi;
     * najviše [PROGRAM_LIMIT], najskorije prve.
     */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val programs: StateFlow<List<com.bane23.iptvplayer.data.db.ProgramHit>> = combine(
        repository.activePlaylistId,
        query.debounce(SEARCH_DELAY_MS),
    ) { playlistId, text -> playlistId to text.trim() }
        .mapLatest { (playlistId, text) ->
            if (playlistId == null || text.length < MIN_PROGRAM_QUERY) {
                emptyList()
            } else {
                repository.searchPrograms(playlistId, text, PROGRAM_LIMIT)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Ključevi emisija koje imaju podsetnik, za zvonce pored rezultata. */
    val reminders: StateFlow<Set<String>> = reminderRepository.reminders
        .map { list -> list.mapTo(HashSet<String>()) { it.key } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _notice = kotlinx.coroutines.flow.MutableSharedFlow<Int>(extraBufferCapacity = 1)

    /** Kratka poruka (tekst iz `strings.xml`). */
    val notice: Flow<Int> = _notice

    /** Podsetnik za emisiju koja još nije počela: uključuje ga, odnosno uklanja. */
    fun toggleReminder(hit: com.bane23.iptvplayer.data.db.ProgramHit) {
        val reminder = com.bane23.iptvplayer.data.reminder.Reminder(
            hit.playlistId, hit.stableKey, hit.startMs, hit.channelName, hit.title,
        )
        val exists = reminder.key in reminders.value
        if (!exists && hit.startMs <= System.currentTimeMillis()) return
        viewModelScope.launch {
            if (exists) reminderRepository.remove(reminder) else reminderRepository.add(reminder)
            _notice.tryEmit(if (exists) R.string.reminder_removed else R.string.reminder_set)
        }
    }

    fun setQuery(text: String) {
        query.value = text
    }

    private companion object {
        const val SEARCH_DELAY_MS = 300L
        const val MIN_PROGRAM_QUERY = 2
        const val PROGRAM_LIMIT = 30
    }
}

/** Podešavanja aplikacije. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: ChannelRepository,
    private val settings: SettingsStore,
    private val sleepTimer: com.bane23.iptvplayer.player.SleepTimer,
    private val vodDiskCache: com.bane23.iptvplayer.data.repo.VodDiskCache,
    private val qualityScanner: com.bane23.iptvplayer.data.saver.QualityScanner,
) : ViewModel() {

    /** Štednja mobilnih podataka (telefon): na mobilnom internetu ide verzija kanala od 720p kad postoji. */
    val dataSaver: StateFlow<Boolean> = settings.dataSaver
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setDataSaver(enabled: Boolean) {
        viewModelScope.launch { settings.setDataSaver(enabled) }
    }

    /** Merenje kvaliteta omiljenih kanala; traje i kad se izađe iz Podešavanja. */
    val qualityScan: StateFlow<com.bane23.iptvplayer.data.saver.QualityScanState> = qualityScanner.state

    /** Dugme za merenje: pokreće ga, a dok traje, prekida ga. */
    fun toggleQualityScan() {
        if (qualityScanner.state.value.running) qualityScanner.cancel() else qualityScanner.start()
    }

    /** Tajmer gašenja u minutima; 0 dok je isključen. */
    val sleepTimerMinutes: StateFlow<Int> = sleepTimer.minutes

    fun setSleepTimer(minutes: Int) = sleepTimer.set(minutes)

    val playerSettings: StateFlow<PlayerSettings> = settings.playerSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerSettings())

    fun setBuffer(buffer: BufferSize) {
        viewModelScope.launch { settings.setPlayerBuffer(buffer) }
    }

    fun setSubtitleBackground(enabled: Boolean) {
        viewModelScope.launch { settings.setSubtitleBackground(enabled) }
    }

    fun setSubtitleSize(size: com.bane23.iptvplayer.player.SubtitleSize) {
        viewModelScope.launch { settings.setSubtitleSize(size) }
    }

    fun setSubtitlePosition(position: com.bane23.iptvplayer.player.SubtitlePosition) {
        viewModelScope.launch { settings.setSubtitlePosition(position) }
    }

    /** Važi odmah i za plejer koji je otvoren. */
    fun setLoudness(level: com.bane23.iptvplayer.player.LoudnessLevel) {
        com.bane23.iptvplayer.player.LoudnessNormalization.level = level
        viewModelScope.launch { settings.setLoudness(level) }
    }

    fun setSeekStep(seconds: Int) {
        viewModelScope.launch { settings.setSeekStep(seconds) }
    }

    fun setDecoder(decoder: DecoderMode) {
        viewModelScope.launch { settings.setPlayerDecoder(decoder) }
    }

    fun setAudioLanguage(slot: Int, language: String) {
        viewModelScope.launch { settings.setAudioLanguage(slot, language) }
    }

    fun setSubtitleLanguage(slot: Int, language: String) {
        viewModelScope.launch { settings.setSubtitleLanguage(slot, language) }
    }

    val resumeLastChannel: StateFlow<Boolean> = repository.resumeLastChannel
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Akcentna boja aplikacije; null dok se ne pročita, da se u podešavanjima ne trepne pogrešna. */
    val accentColor: StateFlow<AccentColor?> = settings.accentColor
        .map<String?, AccentColor?> { AccentColor.fromName(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setAccentColor(color: AccentColor) {
        viewModelScope.launch { settings.setAccentColor(color.name) }
    }

    /** Tema aplikacije (boje pozadine, neon); null dok se ne pročita, da se u podešavanjima ne trepne pogrešna. */
    val appTheme: StateFlow<AppTheme?> = settings.appTheme
        .map<String?, AppTheme?> { AppTheme.fromName(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setAppTheme(theme: AppTheme) {
        viewModelScope.launch { settings.setAppTheme(theme.name) }
    }

    /** Bočni meni na TV-u samo sa ikonicama; menja se strelicom na vrhu menija. */
    val tvRailIconsOnly: StateFlow<Boolean> = settings.tvRailIconsOnly
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setTvRailIconsOnly(enabled: Boolean) {
        viewModelScope.launch { settings.setTvRailIconsOnly(enabled) }
    }

    /** Sačuvano ime veličine prikaza (vidi `UiScale`); null dok korisnik ništa nije izabrao. */
    val uiScale: StateFlow<String?> = settings.uiScale
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setUiScale(scale: UiScale) {
        viewModelScope.launch { settings.setUiScale(scale.name) }
    }

    /** 0 dok se podešavanje ne učita, da se čuvar ekrana ne upali pre vremena. */
    val screensaverMinutes: StateFlow<Int> = settings.screensaverMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setScreensaverMinutes(minutes: Int) {
        viewModelScope.launch { settings.setScreensaverMinutes(minutes) }
    }

    val autoLockMinutes: StateFlow<Int> = settings.autoLockMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.bane23.iptvplayer.data.prefs.AutoLockTimeout.DEFAULT)

    fun setAutoLockMinutes(minutes: Int) {
        viewModelScope.launch { settings.setAutoLockMinutes(minutes) }
    }

    /** TV: zatamnjenje cele aplikacije u procentima. */
    val screenDim: StateFlow<Int> = settings.screenDim
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScreenDim.OFF)

    /** TV: margine ekrana u procentima (vidi `ScreenMargin`). */
    val screenMargin: StateFlow<Int> = settings.screenMargin
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScreenMargin.DEFAULT)

    fun setScreenMargin(percent: Int) {
        viewModelScope.launch { settings.setScreenMargin(percent) }
    }

    fun setScreenDim(percent: Int) {
        viewModelScope.launch { settings.setScreenDim(percent) }
    }

    val weatherCity: StateFlow<String> = settings.weatherCity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    fun setWeatherCity(city: String) {
        viewModelScope.launch { settings.setWeatherCity(city) }
    }

    val tvChannelPreview: StateFlow<Boolean> = settings.tvChannelPreview
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val autostart: StateFlow<Boolean> = settings.autostart
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setAutostart(enabled: Boolean) {
        viewModelScope.launch { settings.setAutostart(enabled) }
    }

    val reopenAfterUpdate: StateFlow<Boolean> = settings.reopenAfterUpdate
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setReopenAfterUpdate(enabled: Boolean) {
        viewModelScope.launch { settings.setReopenAfterUpdate(enabled) }
    }

    val drawUnderCutout: StateFlow<Boolean> = settings.drawUnderCutout
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setDrawUnderCutout(enabled: Boolean) {
        viewModelScope.launch { settings.setDrawUnderCutout(enabled) }
    }

    val appFullScreen: StateFlow<Boolean> = settings.appFullScreen
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setAppFullScreen(enabled: Boolean) {
        viewModelScope.launch { settings.setAppFullScreen(enabled) }
    }

    val screenPosition: StateFlow<String?> = settings.screenPosition
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setScreenPosition(position: ScreenPosition) {
        viewModelScope.launch { settings.setScreenPosition(position.name) }
    }

    /** null dok se ne pročita, da se poruka ne pojavi pa odmah nestane. */
    val rotateHintShown: StateFlow<Boolean?> = settings.rotateHintShown
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setRotateHintShown() {
        viewModelScope.launch { settings.setRotateHintShown() }
    }

    val playerBrightnessSwipe: StateFlow<Boolean> = settings.playerBrightnessSwipe
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setPlayerBrightnessSwipe(enabled: Boolean) {
        viewModelScope.launch { settings.setPlayerBrightnessSwipe(enabled) }
    }

    val playerVolumeSwipe: StateFlow<Boolean> = settings.playerVolumeSwipe
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setPlayerVolumeSwipe(enabled: Boolean) {
        viewModelScope.launch { settings.setPlayerVolumeSwipe(enabled) }
    }

    val backgroundPlay: StateFlow<Boolean> = settings.backgroundPlay
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setBackgroundPlay(enabled: Boolean) {
        viewModelScope.launch { settings.setBackgroundPlay(enabled) }
    }

    val matchFrameRate: StateFlow<Boolean> = settings.matchFrameRate
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setMatchFrameRate(enabled: Boolean) {
        viewModelScope.launch { settings.setMatchFrameRate(enabled) }
    }

    val downloadOnMobile: StateFlow<Boolean> = settings.downloadOnMobile
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setDownloadOnMobile(enabled: Boolean) {
        viewModelScope.launch { settings.setDownloadOnMobile(enabled) }
    }

    val channelRules: StateFlow<com.bane23.iptvplayer.domain.ChannelRuleSettings> = settings.channelRules
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.bane23.iptvplayer.domain.ChannelRuleSettings())

    fun setRuleHideSd(enabled: Boolean) {
        viewModelScope.launch { settings.setRuleHideSd(enabled) }
    }

    fun setRuleHidePlusOne(enabled: Boolean) {
        viewModelScope.launch { settings.setRuleHidePlusOne(enabled) }
    }

    fun setRuleMergeSameName(enabled: Boolean) {
        viewModelScope.launch { settings.setRuleMergeSameName(enabled) }
    }

    val autoNextEpisode: StateFlow<Boolean> = settings.autoNextEpisode
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setAutoNextEpisode(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoNextEpisode(enabled) }
    }

    val pauseInfo: StateFlow<Boolean> = settings.pauseInfo
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setPauseInfo(enabled: Boolean) {
        viewModelScope.launch { settings.setPauseInfo(enabled) }
    }

    val blackTheme: StateFlow<Boolean> = settings.blackTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setBlackTheme(enabled: Boolean) {
        viewModelScope.launch { settings.setBlackTheme(enabled) }
    }

    val classicLook: StateFlow<Boolean> = settings.classicLook
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setClassicLook(enabled: Boolean) {
        viewModelScope.launch { settings.setClassicLook(enabled) }
    }

    val watchNext: StateFlow<Boolean> = settings.watchNext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setWatchNext(enabled: Boolean) {
        viewModelScope.launch { settings.setWatchNext(enabled) }
    }

    val autoRefreshPlaylists: StateFlow<Boolean> = settings.autoRefreshPlaylists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setAutoRefreshPlaylists(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoRefreshPlaylists(enabled) }
    }

    val vodLocalCache: StateFlow<Boolean> = settings.vodLocalCache
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** Kad se čuvanje isključi, sačuvani spiskovi se brišu sa uređaja. */
    fun setVodLocalCache(enabled: Boolean) {
        viewModelScope.launch {
            settings.setVodLocalCache(enabled)
            if (!enabled) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vodDiskCache.clearAll() }
        }
    }

    val vodVersionLanguage: StateFlow<String> = settings.vodVersionLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.bane23.iptvplayer.data.repo.ENGLISH)

    fun setVodVersionLanguage(code: String) {
        viewModelScope.launch { settings.setVodVersionLanguage(code) }
    }

    val vodVersion4k: StateFlow<Boolean> = settings.vodVersion4k
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setVodVersion4k(enabled: Boolean) {
        viewModelScope.launch { settings.setVodVersion4k(enabled) }
    }

    val tvVodPreview: StateFlow<Boolean> = settings.tvVodPreview
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setTvVodPreview(enabled: Boolean) {
        viewModelScope.launch { settings.setTvVodPreview(enabled) }
    }

    fun setTvChannelPreview(enabled: Boolean) {
        viewModelScope.launch { settings.setTvChannelPreview(enabled) }
    }

    fun setResumeLastChannel(enabled: Boolean) {
        viewModelScope.launch { repository.setResumeLastChannel(enabled) }
    }
}
