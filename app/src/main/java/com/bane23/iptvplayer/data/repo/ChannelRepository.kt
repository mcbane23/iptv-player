package com.bane23.iptvplayer.data.repo

import com.bane23.iptvplayer.data.db.ProgramHit
import com.bane23.iptvplayer.data.db.ChannelHit
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.filter
import androidx.paging.map
import com.bane23.iptvplayer.data.crypto.PasswordCipher
import com.bane23.iptvplayer.data.db.AppDatabase
import androidx.room.withTransaction
import com.bane23.iptvplayer.data.db.ChannelEntity
import com.bane23.iptvplayer.data.db.ChannelQualityEntity
import com.bane23.iptvplayer.data.db.HiddenChannelEntity
import com.bane23.iptvplayer.data.db.ChannelWithFavorite
import com.bane23.iptvplayer.data.db.FavoriteEntity
import com.bane23.iptvplayer.data.db.FavoriteListEntity
import com.bane23.iptvplayer.data.db.FavoriteListItemEntity
import com.bane23.iptvplayer.domain.FavoriteList
import com.bane23.iptvplayer.domain.FavoriteSections
import com.bane23.iptvplayer.data.db.HistoryEntity
import com.bane23.iptvplayer.domain.ChannelGroups
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.text.SearchText
import com.bane23.iptvplayer.data.xtream.XtreamUrls
import com.bane23.iptvplayer.domain.Category
import com.bane23.iptvplayer.domain.CategoryArrange
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.RadioStation
import com.bane23.iptvplayer.domain.ChannelFilter
import com.bane23.iptvplayer.domain.ChannelRules
import com.bane23.iptvplayer.domain.PlaylistType
import com.bane23.iptvplayer.domain.StreamSource
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Jedan izvor kanala: kanal [channelId] iz liste [playlistName], vidi [ChannelRepository.sources]. */
data class ChannelSource(
    val channelId: Long,
    val playlistId: Long,
    val playlistName: String,
    /** Naziv kanala ovog izvora; razlikuje se od naziva kanala koji se gleda kad je izvor druga verzija (kvalitet). */
    val name: String = "",
    /** Izmerena visina slike (npr. 720); 0 dok izvor nijednom nije pušten ni izmeren. */
    val height: Int = 0,
    /** Izmeren protok u bitovima u sekundi; 0 dok nije izmeren. */
    val bitrate: Int = 0,
)

/** Ulaz UI sloja za kategorije, kanale i adrese strimova. */
@Singleton
class ChannelRepository @Inject constructor(
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val cipher: PasswordCipher,
    private val locks: LockRepository,
    private val favoriteSync: LiveFavoriteSync,
    private val searchBackfill: ChannelSearchBackfill,
) {
    private val playlistDao = db.playlistDao()
    private val categoryDao = db.categoryDao()
    private val channelDao = db.channelDao()
    private val favoriteDao = db.favoriteDao()
    private val hiddenChannelDao = db.hiddenChannelDao()
    private val favoriteListDao = db.favoriteListDao()
    private val historyDao = db.historyDao()
    private val qualityDao = db.channelQualityDao()
    private val epgDao = db.epgDao()

    val activePlaylistId: Flow<Long?> = settings.activePlaylistId

    suspend fun activePlaylistIdNow(): Long? = settings.activePlaylistId.first()

    suspend fun playlistName(playlistId: Long): String? = playlistDao.getById(playlistId)?.name

    /**
     * Vidljive kategorije. Kategorija koja je sada zaključana ima katanac ispred naziva. Dok je uključen
     * filter kanala ili neko pravilo za kanale, kategorije u kojima posle toga nema nijednog kanala se
     * ne prikazuju.
     */
    fun observeCategories(playlistId: Long): Flow<List<Category>> =
        combine(
            categoryDao.observeLiveWithCount(playlistId),
            locks.activeKeys,
            settings.liveFilter,
            settings.channelRules,
        ) { rows, lockedKeys, filter, rules ->
            val dropEmpty = filter.active || rules.any
            rows.filter { !dropEmpty || it.channelCount > 0 }.map {
                val name = it.category.name
                val locked = LockRepository.liveKey(it.category.playlistId, name) in lockedKeys
                Category(
                    id = it.category.id,
                    name = if (locked) LockRepository.LOCK_MARK + name else name,
                    channelCount = it.channelCount,
                    playlistId = it.category.playlistId,
                    locked = locked,
                )
            }
        }

    /** Sve kategorije, i sakrivene, za ekran uređivanja. */
    fun observeAllCategories(playlistId: Long): Flow<List<Category>> =
        categoryDao.observeAllLiveWithCount(playlistId).map { rows ->
            rows.map { Category(it.category.id, it.category.name, it.channelCount, it.category.hidden, it.category.playlistId) }
        }

    suspend fun setCategoryHidden(categoryId: Long, hidden: Boolean) = categoryDao.setHidden(categoryId, hidden)

    suspend fun setAllCategoriesHidden(playlistId: Long, hidden: Boolean) =
        categoryDao.setAllLiveHidden(playlistId, hidden)

    /** Sakriva ili prikazuje samo zadate kategorije (npr. one koje je pretraga našla). */
    suspend fun setCategoriesHidden(categoryIds: List<Long>, hidden: Boolean) = db.withTransaction {
        categoryIds.forEach { categoryDao.setHidden(it, hidden) }
    }

    /** Pamti ceo redosled kategorija; [orderedIds] su ID-jevi svih kategorija liste, redom prikaza. */
    suspend fun setCategoryOrder(playlistId: Long, orderedIds: List<Long>) = db.withTransaction {
        val current = categoryDao.getLive(playlistId).associate { it.id to it.userOrder }
        orderedIds.forEachIndexed { index, id ->
            if (id in current && current[id] != index) categoryDao.setUserOrder(id, index)
        }
    }

    /** Prebacuje kategoriju na vrh spiska. */
    suspend fun moveCategoryToTop(playlistId: Long, categoryId: Long) {
        val ids = categoryDao.getLive(playlistId).map { it.id }
        val index = ids.indexOf(categoryId)
        if (index > 0) setCategoryOrder(playlistId, CategoryArrange.movedToTop(ids, index))
    }

    /** Kategorija otvorena poslednji put u Uživo (vidi `LiveTvViewModel`), ili null. */
    /** Da li je lista Xtream nalog (takve liste imaju i filmove i serije). */
    fun observeIsXtream(playlistId: Long): Flow<Boolean> =
        playlistDao.observeById(playlistId).map { it?.type == PlaylistType.XTREAM }

    /** Kada je lista poslednji put osvežena (dnevno ili ručno); menja se samo pri osvežavanju. */
    fun observeRefreshedAt(playlistId: Long): Flow<Long?> =
        playlistDao.observeById(playlistId).map { it?.lastRefreshedAt }.distinctUntilChanged()

    fun observeChannelCount(playlistId: Long): Flow<Int> = channelDao.observeVisibleCount(playlistId)

    /**
     * Broj omiljenih kakav se vidi u spisku „Omiljeni”: bez kanala izabranih za zaključavanje, i dok je PIN
     * unet. Ranije je brojao i njih, pa je prazan spisak imao „Ukupno: 1”.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeFavoriteCount(playlistId: Long): Flow<Int> =
        locks.strictChannelLocks.flatMapLatest { locked ->
            if (locked.isEmpty) {
                channelDao.observeFavoriteCount(playlistId)
            } else {
                channelDao.observeFavoriteKeys(playlistId).map { rows ->
                    rows.count { !locked.hides(it.playlistId, it.categoryId, it.stableKey) }
                }
            }
        }

    fun observeRecentCount(playlistId: Long): Flow<Int> = channelDao.observeRecentCount(playlistId)

    /**
     * Kanali jedne kategorije (ili cele liste kad je [categoryId] null), učitavani stranu po stranu.
     * [categoryId] može biti i posebna grupa iz [ChannelGroups].
     * [startIndex] je redni broj kanala od kog lista treba da krene (npr. kanal koji se trenutno gleda).
     */
    fun channels(playlistId: Long, categoryId: Long?, startIndex: Int = 0): Flow<PagingData<Channel>> = when {
        categoryId == ChannelGroups.FAVORITES -> withoutStrictLocks { favoriteChannels(playlistId, startIndex) }
        ChannelGroups.favoriteListId(categoryId) != null -> withoutStrictLocks { groupChannels(playlistId, categoryId, startIndex) }
        else -> groupChannels(playlistId, categoryId, startIndex)
    }

    /**
     * Spisak bez kanala izabranih za zaključavanje, i dok je PIN unet: omiljeni i pretraga su mešoviti
     * spiskovi, a tamo se zaključano ne prikazuje nikad (Bane, 2026-12-08). Pri promeni zaključavanja
     * spisak se čita iznova.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun withoutStrictLocks(pages: () -> Flow<PagingData<Channel>>): Flow<PagingData<Channel>> =
        locks.strictChannelLocks.flatMapLatest { locked ->
            if (locked.isEmpty) pages() else pages().map { page -> page.filter { !locked.hides(it.playlistId, it.categoryId, it.stableKey) } }
        }

    /** Kanali koji se ne prikazuju u mešovitim spiskovima (Početna, pretraga, omiljeni). */
    private suspend fun strictlyLocked(locked: ChannelLocks, channelId: Long): Boolean {
        if (locked.isEmpty) return false
        val channel = channelDao.getById(channelId) ?: return false
        return locked.hides(channel.playlistId, channel.categoryId, channel.stableKey)
    }

    private fun groupChannels(playlistId: Long, categoryId: Long?, startIndex: Int): Flow<PagingData<Channel>> = Pager(
            config = PagingConfig(pageSize = PAGE_SIZE, enablePlaceholders = true, jumpThreshold = PAGE_SIZE * 3),
            initialKey = (startIndex - PAGE_SIZE / 2).coerceAtLeast(0),
            pagingSourceFactory = {
                val now = System.currentTimeMillis()
                val listId = ChannelGroups.favoriteListId(categoryId)
                when {
                    listId != null -> channelDao.favoriteListPagingSource(playlistId, listId, now)
                    categoryId == ChannelGroups.RECENT -> channelDao.recentPagingSource(playlistId, now)
                    else -> channelDao.pagingSource(playlistId, categoryId, now)
                }
            },
        ).flow.map { page -> page.map { it.toDomain() } }

    /** Omiljeni kanali, sa sekcijom u kojoj je svaki ([Channel.favoriteSection]). */
    private fun favoriteChannels(playlistId: Long, startIndex: Int): Flow<PagingData<Channel>> =
        Pager(
            config = PagingConfig(pageSize = PAGE_SIZE, enablePlaceholders = true, jumpThreshold = PAGE_SIZE * 3),
            initialKey = (startIndex - PAGE_SIZE / 2).coerceAtLeast(0),
            pagingSourceFactory = { channelDao.favoritesPagingSource(playlistId, System.currentTimeMillis()) },
        ).flow.map { page -> page.map { it.row.toDomain().copy(favoriteSection = it.sectionId) } }

    /** Kanali čiji naziv sadrži [query], kroz sve kategorije liste. */
    fun search(playlistId: Long, query: String): Flow<PagingData<Channel>> {
        val text = query.trim()
        if (text.isEmpty()) return flowOf(PagingData.empty())
        val pattern = likePattern(text)
        return withoutStrictLocks { searchPages(playlistId, text, pattern) }
    }

    private fun searchPages(playlistId: Long, text: String, pattern: String): Flow<PagingData<Channel>> {
        return flow {
            // Kanali koji odgovaraju uz promašeno slovo nalaze se jednom, pre listanja rezultata.
            val nearIds = nearChannels(playlistId, text, NEAR_LIMIT).map { it.id }
            emitAll(
                Pager(
                    config = PagingConfig(pageSize = PAGE_SIZE, enablePlaceholders = true),
                    pagingSourceFactory = {
                        channelDao.searchPagingSource(playlistId, pattern, nearIds, System.currentTimeMillis())
                    },
                ).flow.map { page -> page.map { it.toDomain() } },
            )
        }
    }

    /**
     * Kanali čiji naziv ne sadrži [query] slovo po slovo, ali ga sadrži kad se zanemare kvačice ili
     * jedno promašeno slovo; najviše [limit], omiljeni prvi. Tačne pogotke daje baza, pa se ovde
     * preskaču. Uz [favoritesOnly] traže se samo omiljeni.
     */
    private suspend fun nearChannels(
        playlistId: Long,
        query: String,
        limit: Int,
        favoritesOnly: Boolean = false,
    ): List<ChannelHit> {
        val text = query.trim()
        val needle = SearchText.normalize(text)
        if (needle.isEmpty() || limit <= 0) return emptyList()
        if (!searchBackfill.ready) return nearChannelsInMemory(playlistId, text, needle, limit, favoritesOnly)
        // Baza izdvaja samo nazive koji sadrže bar polovinu upita (vidi SearchText.nearParts), pa se u
        // memoriju ne učitavaju svi kanali: sa 300.000 kanala je to trajalo pola minuta.
        val (first, second) = SearchText.nearParts(needle)
        val candidates = channelDao.nearCandidates(playlistId, likePattern(first), likePattern(second), NEAR_CANDIDATES)
        return withContext(Dispatchers.Default) {
            // Bliži pogoci prvi (vidi SearchText.nearRank); među jednako bliskim ostaje redosled iz baze.
            candidates.asSequence()
                .filter { !favoritesOnly || it.favorite }
                .filter { !it.name.contains(text, ignoreCase = true) }
                .map { it to if (needle in it.searchName) -1 else SearchText.nearRank(it.searchName, needle) }
                .filter { it.second != SearchText.NO_MATCH }
                .sortedBy { it.second }
                .take(limit)
                .map { (hit, _) -> ChannelHit(hit.id, hit.name, hit.logo, hit.favorite) }
                .toList()
        }
    }

    /** Stari put, dok kolona `searchName` posle ažuriranja još nije popunjena (`ChannelSearchBackfill`). */
    private suspend fun nearChannelsInMemory(
        playlistId: Long,
        text: String,
        needle: String,
        limit: Int,
        favoritesOnly: Boolean,
    ): List<ChannelHit> {
        val names = channelDao.searchNames(playlistId)
        return withContext(Dispatchers.Default) {
            val (favorites, others) = names.partition { it.favorite }
            val candidates = if (favoritesOnly) favorites.asSequence() else favorites.asSequence() + others.asSequence()
            candidates
                .filter { !it.name.contains(text, ignoreCase = true) }
                .map { hit -> hit to SearchText.normalize(hit.name).let { if (needle in it) -1 else SearchText.nearRank(it, needle) } }
                .filter { it.second != SearchText.NO_MATCH }
                .sortedBy { it.second }
                .take(limit)
                .map { it.first }
                .toList()
        }
    }

    /** Filter kanala u Uživo (kvalitet, zemlja). Kanale koji mu ne odgovaraju sklanja `ChannelRulesSync`. */
    val liveFilter: Flow<ChannelFilter> get() = settings.liveFilter

    suspend fun setLiveFilter(filter: ChannelFilter) = settings.setLiveFilter(filter)

    /** Oznake zemalja koje liste zaista koriste ispred naziva kanala ili kategorije, najčešće prve. */
    suspend fun filterCountries(): List<String> {
        return channelDao.countries(ChannelRules.MIN_COUNTRY_CHANNELS)
    }

    private fun likePattern(query: String): String =
        "%" + query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

    /**
     * Prvih [limit] kanala čiji naziv sadrži [query], za zajedničku pretragu. Omiljeni idu prvi, i oni
     * koji odgovaraju tek uz promašeno slovo, pa se omiljeni ne gubi ni kad pogodaka ima mnogo.
     */
    suspend fun searchTop(playlistId: Long, query: String, limit: Int): List<ChannelHit> {
        val exact = channelDao.searchTop(playlistId, likePattern(query), limit)
        val known = exact.mapTo(HashSet()) { it.id }
        val near = nearChannels(playlistId, query, limit, favoritesOnly = exact.size >= limit)
            .filter { it.id !in known }
        // U pretrazi se zaključano vidi kad je PIN unet (Bane, 10. 12. 2026).
        val locked = locks.activeChannelLocksNow()
        return SearchText.favoritesFirst(exact, near) { it.favorite }.filter { !strictlyLocked(locked, it.id) }.take(limit)
    }

    /** Emisije iz vodiča (u toku ili buduće) čiji naslov sadrži [query]. */
    suspend fun searchPrograms(playlistId: Long, query: String, limit: Int): List<ProgramHit> {
        val locked = locks.activeChannelLocksNow()
        return channelDao.searchPrograms(playlistId, likePattern(query), System.currentTimeMillis(), limit)
            .filter { !strictlyLocked(locked, it.channelId) }
    }

    /**
     * Kanali za red „Šta je sada na TV-u” na „Početnoj”: izabrana lista omiljenih [group], ili omiljeni,
     * a kad ih nema, nedavno gledani. Prva vrednost je grupa iz [ChannelGroups] kojoj kanali stvarno
     * pripadaju, da plejer lista kroz istu grupu. Svaki kanal nosi i naslov sledeće emisije.
     */
    suspend fun homeChannels(playlistId: Long, limit: Int, group: Long = ChannelGroups.FAVORITES): Pair<Long, List<Channel>> {
        val now = System.currentTimeMillis()
        val listId = ChannelGroups.favoriteListId(group)
        // Zaključani kanali se na „Početnoj” ne vide ni dok je PIN unet (Bane, 2026-12-08).
        val locked = locks.strictChannelLocksNow()
        fun List<ChannelWithFavorite>.shown() =
            if (locked.isEmpty) this else filter { !locked.hides(it.channel.playlistId, it.channel.categoryId, it.channel.stableKey) }
        if (listId != null) {
            val listed = channelDao.favoriteListTop(playlistId, listId, now, limit).shown()
            if (listed.isNotEmpty()) return group to withNext(listed)
        }
        val favorites = channelDao.favoritesTop(playlistId, now, limit).shown()
        if (favorites.isNotEmpty()) return ChannelGroups.FAVORITES to withNext(favorites)
        return ChannelGroups.RECENT to withNext(channelDao.recentTop(playlistId, now, limit).shown())
    }

    /**
     * Kanali liste bez programa u vodiču, redom iz liste, bez onih za koje je korisnik rekao da
     * program nemaju; za povezivanje jedan po jedan. Za znak sa brojem je [countWithoutGuide]: velike liste
     * imaju desetine hiljada takvih kanala, a ceo spisak u memoriji je pred kraj memorije rušio aplikaciju.
     */
    suspend fun countWithoutGuide(playlistId: Long): Int {
        val now = System.currentTimeMillis()
        val prefix = "$playlistId|"
        val excluded = settings.noGuideChannels.first().filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
        // Broji baza; ključevi svih kanala bez programa (desetine hiljada) se više ne čitaju u memoriju.
        val total = channelDao.countWithoutGuide(playlistId, now)
        val skipped = excluded.chunked(KEY_CHUNK).sumOf { channelDao.countWithoutGuideAmong(playlistId, now, it) }
        return (total - skipped).coerceAtLeast(0)
    }

    suspend fun channelsWithoutGuide(playlistId: Long): List<Channel> {
        val excluded = settings.noGuideChannels.first()
        return channelDao.withoutGuide(playlistId, System.currentTimeMillis())
            .filter { "$playlistId|${it.stableKey}" !in excluded }
            .map { it.toDomain() }
    }

    /** Radio stanice liste sa nazivom kategorije; prazno kad lista nema radio. */
    fun radioStations(playlistId: Long): Flow<List<RadioStation>> = channelDao.observeRadio(playlistId).map { rows ->
        val names = if (rows.isEmpty()) emptyMap() else categoryDao.getByPlaylist(playlistId).associate { it.id to it.name }
        rows.map { RadioStation(it.toDomain(), it.categoryId?.let(names::get)) }
    }

    /** Kanal nema program (radio, lokalni kanal): više se ne broji među kanalima bez programa. */
    suspend fun markNoGuide(channel: Channel) = settings.addNoGuideChannel(channel.playlistId, channel.stableKey)

    /** Kanali sa naslovom emisije posle tekuće, kad vodič zna kada se tekuća završava. */
    private suspend fun withNext(rows: List<ChannelWithFavorite>): List<Channel> = rows.map { row ->
        val key = row.channel.epgKey
        val stop = row.nowStopMs
        val next = if (key != null && stop != null) epgDao.nextTitle(row.channel.playlistId, key, stop) else null
        row.toDomain().copy(nextTitle = next)
    }

    /** ID-jevi kanala posebne grupe (favoriti, nedavno gledano), redom kojim se prikazuju. */
    suspend fun groupChannelIds(playlistId: Long, groupId: Long): List<Long> {
        val ids = when (groupId) {
            ChannelGroups.FAVORITES -> channelDao.favoriteIds(playlistId)
            ChannelGroups.RECENT -> channelDao.recentIds(playlistId)
            else -> ChannelGroups.favoriteListId(groupId)?.let { channelDao.favoriteListIds(playlistId, it) }.orEmpty()
        }
        // Kroz omiljene se ni u plejeru ne stiže do zaključanog kanala.
        val locked = locks.strictChannelLocksNow()
        return if (locked.isEmpty) ids else ids.filter { !strictlyLocked(locked, it) }
    }

    fun observeFavorite(channel: Channel): Flow<Boolean> = flowOfKey(channel.id) { key ->
        favoriteDao.observeInAnyList(channel.playlistId, key)
    }

    /** Sekcije omiljenih, sa brojem kanala vidljivih iz liste [playlistId]. */
    fun observeFavoriteLists(playlistId: Long): Flow<List<FavoriteList>> = observeFavoriteSections(playlistId).map { it.sections }

    /** Sekcije omiljenih i broj omiljenih kanala bez sekcije, onako kako ih spisak „Omiljeni” prikazuje. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeFavoriteSections(playlistId: Long): Flow<FavoriteSections> =
        combine(favoriteListDao.observeAll(), favoriteSectionCounts(playlistId)) { lists, byId ->
            FavoriteSections(
                unsorted = byId[null] ?: 0,
                sections = lists.map { FavoriteList(it.id, it.name, byId[it.id] ?: 0) },
            )
        }

    /** Broj omiljenih po sekciji, bez zaključanih kanala, kao što ih spisak „Omiljeni” i prikazuje. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun favoriteSectionCounts(playlistId: Long): Flow<Map<Long?, Int>> =
        locks.strictChannelLocks.flatMapLatest { locked ->
            if (locked.isEmpty) {
                channelDao.observeFavoriteSectionCounts(playlistId).map { counts -> counts.associate { it.sectionId to it.channelCount } }
            } else {
                channelDao.observeFavoriteKeys(playlistId).map { rows ->
                    rows.filter { !locked.hides(it.playlistId, it.categoryId, it.stableKey) }.groupingBy { it.sectionId }.eachCount()
                }
            }
        }

    /** Kanal je među omiljenima (sa sekcijom ili bez nje). */
    suspend fun isFavorite(channelId: Long): Boolean {
        val channel = channelDao.getById(channelId) ?: return false
        return favoriteDao.exists(channel.playlistId, channel.stableKey) ||
            favoriteListDao.listsOf(channel.playlistId, channel.stableKey).isNotEmpty()
    }

    suspend fun hasFavoriteLists(): Boolean = favoriteListDao.count() > 0

    /** Sekcija u koju je poslednje dodat neki kanal, ili null kad nijedna sekcija nema kanala. */
    suspend fun lastUsedFavoriteSection(): Long? = favoriteListDao.lastUsedList()

    /** Sekcija u kojoj je kanal, ili null kad je bez sekcije (ili nije među omiljenima). */
    suspend fun favoriteSectionOf(channelId: Long): Long? {
        val channel = channelDao.getById(channelId) ?: return null
        return favoriteListDao.listsOf(channel.playlistId, channel.stableKey).firstOrNull()
    }

    /**
     * Pravi listu omiljenih sa imenom [name]. Vraća njen ID, ili null kad je ime prazno ili već
     * postoji lista sa tim imenom.
     */
    suspend fun createFavoriteList(name: String): Long? = db.withTransaction {
        val clean = name.trim()
        if (clean.isEmpty() || favoriteListDao.nameTaken(clean, 0)) return@withTransaction null
        favoriteListDao.insert(FavoriteListEntity(name = clean, position = favoriteListDao.nextPosition()))
    }

    /** Menja ime liste. Vraća false kad je ime prazno ili zauzeto. */
    suspend fun renameFavoriteList(listId: Long, name: String): Boolean = db.withTransaction {
        val clean = name.trim()
        if (clean.isEmpty() || favoriteListDao.nameTaken(clean, listId)) return@withTransaction false
        favoriteListDao.rename(listId, clean)
        true
    }

    /** Briše sekciju. Njeni kanali ostaju među omiljenima, bez sekcije. */
    suspend fun deleteFavoriteList(listId: Long) = favoriteListDao.delete(listId)

    /** Pomera sekciju za jedno mesto gore ([delta] = -1) ili dole (1). */
    suspend fun moveFavoriteList(listId: Long, delta: Int) = db.withTransaction {
        val lists = favoriteListDao.all().toMutableList()
        val index = lists.indexOfFirst { it.id == listId }
        val target = index + delta
        if (index < 0 || target !in lists.indices) return@withTransaction
        lists.add(target, lists.removeAt(index))
        lists.forEachIndexed { position, list -> favoriteListDao.setPosition(list.id, position) }
    }

    /**
     * Stavlja kanal među omiljene, u sekciju [sectionId] (null = bez sekcije). Kanal je u najviše jednoj
     * sekciji, pa izlazi iz one u kojoj je bio; mesto u spisku određuje trenutak premeštanja.
     */
    suspend fun setFavoriteSection(channelId: Long, sectionId: Long?) {
        val channel = db.withTransaction {
            val channel = channelDao.getById(channelId) ?: return@withTransaction null
            val now = System.currentTimeMillis()
            favoriteDao.insert(FavoriteEntity(channel.playlistId, channel.stableKey, now))
            val current = favoriteListDao.listsOf(channel.playlistId, channel.stableKey)
            if (current != listOfNotNull(sectionId)) {
                favoriteListDao.deleteItems(channel.playlistId, channel.stableKey)
                if (sectionId != null) {
                    favoriteListDao.insertItem(FavoriteListItemEntity(sectionId, channel.playlistId, channel.stableKey, now))
                }
            }
            channel
        } ?: return
        // Isti kanal u ostalim listama ide u istu sekciju.
        favoriteSync.spread(channel.playlistId, channel.stableKey, sectionId, moveExisting = true)
    }

    /**
     * Dodaje kanal u omiljene (bez sekcije) ili ga uklanja iz njih, zajedno sa sekcijom; isto važi i za
     * isti kanal u ostalim listama.
     */
    suspend fun toggleFavorite(channelId: Long) {
        val channel = channelDao.getById(channelId) ?: return
        val removed = db.withTransaction {
            if (isFavorite(channelId)) {
                favoriteDao.delete(channel.playlistId, channel.stableKey)
                favoriteListDao.deleteItems(channel.playlistId, channel.stableKey)
                true
            } else {
                favoriteDao.insert(FavoriteEntity(channel.playlistId, channel.stableKey, System.currentTimeMillis()))
                false
            }
        }
        // Omiljeni kanali važe u svim listama koje imaju isti kanal.
        if (removed) {
            favoriteSync.removeEverywhere(channel.playlistId, channel.name, channel.country)
        } else {
            favoriteSync.spread(channel.playlistId, channel.stableKey, null, moveExisting = false)
        }
    }

    /** Sakriva kanal iz svih spiskova; vraća se iz podešavanja ([showChannel]). */
    suspend fun hideChannel(channelId: Long) {
        val channel = channelDao.getById(channelId) ?: return
        hiddenChannelDao.insert(
            HiddenChannelEntity(channel.playlistId, channel.stableKey, channel.name, System.currentTimeMillis()),
        )
    }

    suspend fun showChannel(playlistId: Long, channelKey: String) = hiddenChannelDao.delete(playlistId, channelKey)

    /** Sakriveni kanali liste (i lista spojenih sa njom), za spisak u podešavanjima. */
    fun observeHiddenChannels(playlistId: Long): Flow<List<HiddenChannelEntity>> = hiddenChannelDao.observe(playlistId)

    /** Beleži da je kanal upravo gledan. */
    suspend fun markWatched(channelId: Long) = db.withTransaction {
        val channel = channelDao.getById(channelId) ?: return@withTransaction
        notePlaying(channel)
        // Kanal iz zaključane kategorije se ne pamti, ni kad se gleda posle unosa PIN-a.
        if (locks.isInLockedCategory(channel.playlistId, channel.stableKey)) return@withTransaction
        historyDao.upsert(HistoryEntity(channel.playlistId, channel.stableKey, System.currentTimeMillis()))
        historyDao.trim(channel.playlistId, HISTORY_SIZE)
    }

    /** Uklanja kanal iz nedavno gledanih. */
    suspend fun removeFromRecent(channelId: Long) {
        val channel = channelDao.getById(channelId) ?: return
        historyDao.delete(channel.playlistId, channel.stableKey)
    }

    /** Briše sve nedavno gledane kanale aktivne liste i lista spojenih sa njom. */
    suspend fun clearRecent() {
        val playlistId = settings.activePlaylistId.first() ?: return
        lastPlayed = null
        historyDao.clearScope(playlistId)
    }

    val resumeLastChannel: Flow<Boolean> = settings.resumeLastChannel

    suspend fun setResumeLastChannel(enabled: Boolean) = settings.setResumeLastChannel(enabled)

    /** Kanal koji treba pustiti pri startu aplikacije, ako je to uključeno u podešavanjima. */
    suspend fun channelToResume(): Long? {
        if (!settings.resumeLastChannel.first()) return null
        val playlistId = settings.activePlaylistId.first() ?: return null
        // Kanal iz zaključane kategorije se ne pušta sam pri startu.
        return channelDao.recentIds(playlistId).firstOrNull()?.takeUnless { locks.isChannelLocked(it) }
    }

    /**
     * Kanal koji je poslednji bio u glavnom plejeru, samo u memoriji: tu je i kanal iz zaključane kategorije
     * (on ne ulazi u „Nedavno”) i kanal na koji se tek prešlo. Mali pregled i spisak se posle povratka iz
     * plejera vraćaju na njega (Bane, 18. 12.). Pamti se stalni ključ, jer se ID menja kad se lista osveži.
     */
    private data class LastPlayed(val activePlaylistId: Long, val playlistId: Long, val stableKey: String)

    @Volatile private var lastPlayed: LastPlayed? = null

    /** Glavni plejer je prešao na kanal [channelId]. */
    suspend fun notePlaying(channelId: Long) {
        channelDao.getById(channelId)?.let { notePlaying(it) }
    }

    private suspend fun notePlaying(channel: ChannelEntity) {
        val active = settings.activePlaylistId.first() ?: return
        lastPlayed = LastPlayed(active, channel.playlistId, channel.stableKey)
    }

    /**
     * Kanal koji je poslednji bio u glavnom plejeru u ovoj sesiji, inače prvi iz „Nedavno”. Za kanal iz zaključane
     * kategorije pregled sam proverava zaključavanje (logo i naziv, bez slike).
     */
    suspend fun lastPlayedChannelId(): Long? {
        val active = settings.activePlaylistId.first() ?: return null
        lastPlayed?.takeIf { it.activePlaylistId == active }?.let { played ->
            channelDao.byStableKey(played.playlistId, played.stableKey)?.let { return it.id }
        }
        return lastWatchedChannelId()
    }

    /** Kanal koji je gledan poslednji u aktivnoj listi, ili null ako ništa nije gledano. */
    suspend fun lastWatchedChannelId(): Long? {
        val playlistId = settings.activePlaylistId.first() ?: return null
        return channelDao.recentIds(playlistId).firstOrNull()
    }

    private fun flowOfKey(channelId: Long, block: (String) -> Flow<Boolean>): Flow<Boolean> =
        flow {
            val key = channelDao.getById(channelId)?.stableKey
            if (key == null) emit(false) else emitAll(block(key))
        }

    /** ID kanala po stalnom ključu (ID se menja kad se lista osveži), ili null ako ga više nema. */
    suspend fun channelIdByKey(playlistId: Long, stableKey: String): Long? =
        channelDao.byStableKey(playlistId, stableKey)?.id

    suspend fun getChannel(id: Long): Channel? = channelDao.getById(id)?.toDomain()

    /**
     * Javlja se kad kanala sa ovim ID-jem više nema u bazi. Osvežavanje liste briše kanale i upisuje ih
     * iznova, pa svi dobiju nov ID; ko drži kanal duže (plejer), tada ga traži ponovo, vidi [refreshed].
     */
    fun observeGone(channelId: Long): Flow<Unit> =
        channelDao.observeExists(channelId).filter { exists -> !exists }.map { }

    /**
     * Isti kanal posle osvežavanja liste: nađen po stalnom ključu, na mestu najbližem starom. Vraća
     * [channel] ako je i dalje u bazi, a null ako ga na listi više nema.
     */
    suspend fun refreshed(channel: Channel): Channel? {
        channelDao.getById(channel.id)?.let { return it.toDomain() }
        if (channel.stableKey.isEmpty()) return null
        return channelDao.nearestByStableKey(channel.playlistId, channel.stableKey, channel.sortOrder)?.toDomain()
    }

    /** Redni broj kanala (od nule) u svojoj kategoriji, odnosno u celoj listi. */
    suspend fun positionOf(channel: Channel, categoryId: Long?): Int =
        channelDao.positionOf(channel.playlistId, categoryId, channel.playlistId, channel.sortOrder)

    /** Sledeći kanal u istoj kategoriji; posle poslednjeg ide prvi. */
    suspend fun next(channel: Channel, categoryId: Long?): Channel? =
        (channelDao.next(channel.playlistId, categoryId, channel.playlistId, channel.sortOrder)
            ?: channelDao.first(channel.playlistId, categoryId))?.toDomain()

    /** Prethodni kanal u istoj kategoriji; pre prvog ide poslednji. */
    suspend fun previous(channel: Channel, categoryId: Long?): Channel? =
        (channelDao.previous(channel.playlistId, categoryId, channel.playlistId, channel.sortOrder)
            ?: channelDao.last(channel.playlistId, categoryId))?.toDomain()

    /**
     * Izvori kanala. Prvi je uvek sam [channel]; slede kanali sa potpuno istim nazivom u listama
     * spojenim sa njegovom (po jedan iz svake liste), pa ostale verzije istog kanala: isti kanal u
     * drugom kvalitetu, u bilo kojoj kategoriji tih lista. Uz svaki izvor ide izmeren kvalitet, ako se zna.
     */
    suspend fun sources(channel: Channel): List<ChannelSource> {
        val variants = channelDao.variants(channel.playlistId, channel.id, MAX_VARIANTS)
        val known = variants.associateBy { it.id }
        val sameName = channelDao.sources(channel.playlistId, channel.name)
        val result = ArrayList<ChannelSource>()
        val seenIds = HashSet<Long>()
        // Isti strim u više kategorija (isti stableKey) je jedan izvor.
        val seenStreams = HashSet<Pair<Long, String>>()
        fun add(id: Long, playlistId: Long, playlistName: String, name: String) {
            if (result.size >= MAX_SOURCES || id in seenIds) return
            val row = known[id]
            if (row != null && !seenStreams.add(row.playlistId to row.stableKey)) return
            seenIds.add(id)
            result += ChannelSource(id, playlistId, playlistName, name, row?.height ?: 0, row?.bitrate ?: 0)
        }
        val own = known[channel.id]
        val ownPlaylist = sameName.firstOrNull { it.playlistId == channel.playlistId }?.playlistName ?: own?.playlistName.orEmpty()
        if (channel.stableKey.isNotEmpty()) seenStreams.add(channel.playlistId to channel.stableKey)
        seenIds.add(channel.id)
        result += ChannelSource(channel.id, channel.playlistId, ownPlaylist, channel.name, own?.height ?: 0, own?.bitrate ?: 0)
        sameName.filter { it.playlistId != channel.playlistId }.forEach { add(it.id, it.playlistId, it.playlistName, channel.name) }
        variants.forEach { add(it.id, it.playlistId, it.playlistName, it.name) }
        return result
    }

    /** Pamti stvarnu rezoluciju kanala (izmerenu dok se pušta). Protok ostaje samo ako se rezolucija nije promenila. */
    suspend fun saveQuality(channelId: Long, width: Int, height: Int) {
        if (height <= 0) return
        val channel = channelDao.getById(channelId) ?: return
        val old = qualityDao.get(channel.playlistId, channel.stableKey)
        qualityDao.put(
            ChannelQualityEntity(
                playlistId = channel.playlistId,
                stableKey = channel.stableKey,
                width = width,
                height = height,
                bitrate = old?.takeIf { it.height == height }?.bitrate ?: 0,
                measuredAt = System.currentTimeMillis(),
            ),
        )
    }

    /** Pamti izmeren protok kanala kome je rezolucija već upisana. */
    suspend fun saveBitrate(channelId: Long, bitrate: Int) {
        if (bitrate <= 0) return
        val channel = channelDao.getById(channelId) ?: return
        qualityDao.setBitrate(channel.playlistId, channel.stableKey, bitrate)
    }

    suspend fun byNumber(playlistId: Long, number: Int): Channel? =
        channelDao.byNumber(playlistId, number)?.toDomain()

    /** Sastavlja adrese strima. Za Xtream se link pravi tek ovde, iz šifrovane lozinke. */
    suspend fun streamSource(channelId: Long): StreamSource? = withContext(Dispatchers.IO) {
        val channel = channelDao.getById(channelId) ?: return@withContext null
        val playlist = playlistDao.getById(channel.playlistId) ?: return@withContext null
        val userAgent = channel.userAgent ?: playlist.userAgent
        val urls = if (playlist.type == PlaylistType.XTREAM && channel.xtreamStreamId != null) {
            val server = XtreamUrls.normalizeServer(playlist.source) ?: return@withContext null
            val username = playlist.username ?: return@withContext null
            val password = try {
                cipher.decrypt(playlist.passwordEncrypted ?: return@withContext null)
            } catch (_: Exception) {
                return@withContext null
            }
            // Većina servera daje MPEG-TS; ako to ne radi, proba se HLS.
            listOf("ts", "m3u8").map { ext ->
                XtreamUrls.liveStream(server, username, password, channel.xtreamStreamId, ext)
            }
        } else {
            listOfNotNull(channel.streamUrl)
        }
        if (urls.isEmpty()) null else StreamSource(urls, userAgent, channel.referrer)
    }

    private fun ChannelWithFavorite.toDomain() = channel.toDomain().copy(
        favorite = favorite,
        nowTitle = nowTitle,
        nowStartMs = nowStartMs,
        nowStopMs = nowStopMs,
    )

    private fun ChannelEntity.toDomain() = Channel(
        id = id,
        playlistId = playlistId,
        categoryId = categoryId,
        name = name,
        logo = logo,
        number = number,
        sortOrder = sortOrder,
        archiveDays = ArchiveRepository.archiveDays(this),
        stableKey = stableKey,
    )

    private companion object {
        const val PAGE_SIZE = 60
        const val KEY_CHUNK = 500

        /** Najviše kanala koji se u pretrazi nude uz promašeno slovo (ograničenje broja vrednosti u upitu). */
        const val NEAR_LIMIT = 200

        /** Najviše naziva koje baza daje za proveru uz promašeno slovo. */
        const val NEAR_CANDIDATES = 3_000
        const val HISTORY_SIZE = 50

        /** Najviše verzija istog kanala koje se čitaju iz baze, i najviše izvora koji se nude u plejeru. */
        const val MAX_VARIANTS = 40
        const val MAX_SOURCES = 12
        const val SECTION_LIVE = "live"
    }
}
