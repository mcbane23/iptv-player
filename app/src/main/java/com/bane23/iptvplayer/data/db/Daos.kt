package com.bane23.iptvplayer.data.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Kolona koja kaže da li je kanal u „Omiljenima” ili u bar jednoj imenovanoj listi omiljenih. */
private const val FAVORITE_COLUMN =
    "(EXISTS(SELECT 1 FROM favorites f WHERE f.playlistId = ch.playlistId AND f.channelKey = ch.stableKey) " +
        "OR EXISTS(SELECT 1 FROM favorite_list_items fli WHERE fli.playlistId = ch.playlistId " +
        "AND fli.channelKey = ch.stableKey)) AS favorite"

/** Emisija koja je u trenutku `:now` na programu kanala (uslov za podupit). */
private const val NOW_PROGRAM =
    "FROM epg_programs e WHERE e.playlistId = ch.playlistId AND e.channelKey = ch.epgKey " +
        "AND e.startMs <= :now AND e.stopMs > :now ORDER BY e.startMs DESC LIMIT 1"

/** Naslov, početak i kraj emisije koja je u trenutku `:now` na programu kanala. */
private const val NOW_COLUMN =
    "(SELECT e.title $NOW_PROGRAM) AS nowTitle, " +
        "(SELECT e.startMs $NOW_PROGRAM) AS nowStartMs, " +
        "(SELECT e.stopMs $NOW_PROGRAM) AS nowStopMs"

/**
 * Korisnik nije sakrio kanal (vidi [HiddenChannelEntity]), nisu ga sklonila pravila za kanale
 * (vidi [ChannelEntity.ruleHidden]) i kanal nije pojedinačno zaključan roditeljskom zaštitom (vidi
 * [LockedItemEntity]; takav kanal se ne vidi dok se ne unese PIN).
 */
private const val NOT_HIDDEN_CHANNEL = "ch.ruleHidden = 0 AND ch.filterHidden = 0 AND ch.userHidden = 0"

/**
 * Kanal sme da se vidi u spiskovima: korisnik ga nije sakrio i nije u kategoriji koja je sada zaključana
 * roditeljskom zaštitom (vidi [CategoryEntity.locked]; takvi kanali se ne vide dok se ne unese PIN).
 */
private const val SHOWN = "(ch.categoryFlags & 2) = 0 AND $NOT_HIDDEN_CHANNEL"

/** Radio stanica sme da se vidi: korisnik je nije sakrio i nije zaključana (filter kanala ne važi za radio). */
private const val RADIO_SHOWN = "(ch.categoryFlags & 2) = 0 AND ch.userHidden = 0"

/**
 * Liste čiji se sadržaj prikazuje zajedno sa listom `:playlistId`: ona sama, a ako je označena kao
 * spojena (`merged`), i sve ostale spojene liste. Za bilo koju listu iz grupe daje isti skup.
 */
private const val SCOPE_IDS =
    "(SELECT sp.id FROM playlists sp WHERE sp.id = :playlistId OR (sp.merged = 1 " +
        "AND EXISTS(SELECT 1 FROM playlists sm WHERE sm.id = :playlistId AND sm.merged = 1)))"

/** Kanal pripada listi `:playlistId` ili listi spojenoj sa njom. */
private const val IN_SCOPE = "ch.playlistId IN $SCOPE_IDS"

/**
 * Kanal je u spisku ispred kanala sa mestom `:sortOrder` u listi `:ownPlaylistId`. Spojene liste se
 * ređaju jedna za drugom, pa se prvo poredi lista, a tek onda mesto u njoj.
 */
private const val BEFORE_CHANNEL =
    "(ch.playlistId < :ownPlaylistId OR (ch.playlistId = :ownPlaylistId AND ch.sortOrder < :sortOrder))"

private const val AFTER_CHANNEL =
    "(ch.playlistId > :ownPlaylistId OR (ch.playlistId = :ownPlaylistId AND ch.sortOrder > :sortOrder))"

/**
 * Kanali koji su u favoritima. Isti strim u više kategorija se računa jednom. Prvo idu kanali bez
 * sekcije, pa sekcije redom kojim ih je korisnik poređao; unutar sekcije redom dodavanja. Sekcija
 * kanala je `li.listId` (kanal je u najviše jednoj).
 */
private const val FAVORITE_CHANNELS =
    "FROM channels ch JOIN favorites fav ON fav.playlistId = ch.playlistId AND fav.channelKey = ch.stableKey " +
        "LEFT JOIN favorite_list_items li ON li.playlistId = fav.playlistId AND li.channelKey = fav.channelKey " +
        "LEFT JOIN favorite_lists fl ON fl.id = li.listId " +
        "WHERE $IN_SCOPE AND $SHOWN GROUP BY ch.playlistId, ch.stableKey " +
        "ORDER BY fl.id IS NOT NULL, fl.position, fl.id, fav.addedAt, ch.playlistId, ch.sortOrder"

/** Kanali jedne imenovane liste omiljenih (`:listId`), redom kojim su dodati. */
private const val LISTED_CHANNELS =
    "FROM channels ch JOIN favorite_list_items li ON li.playlistId = ch.playlistId AND li.channelKey = ch.stableKey " +
        "WHERE li.listId = :listId AND $IN_SCOPE AND $SHOWN GROUP BY ch.playlistId, ch.stableKey " +
        "ORDER BY li.addedAt, ch.playlistId, ch.sortOrder"

/** Nedavno gledani kanali, najskoriji prvi. */
private const val RECENT_CHANNELS =
    "FROM channels ch JOIN history h ON h.playlistId = ch.playlistId AND h.channelKey = ch.stableKey " +
        "WHERE $IN_SCOPE AND $SHOWN GROUP BY ch.playlistId, ch.stableKey ORDER BY h.watchedAt DESC, ch.playlistId, ch.sortOrder"

/** Redosled kategorija: prvo ručno raspoređene, pa ostale po redosledu iz liste. */
private const val CATEGORY_ORDER = "ORDER BY cat.userOrder IS NULL, cat.userOrder, cat.playlistId, cat.sortOrder"

/**
 * Isti kanal postoji i u nekoj spojenoj listi koja je u spisku ispred ove: kanal sa potpuno istim
 * nazivom, u kategoriji koja nije sakrivena. U zajedničkim spiskovima se takav kanal prikazuje jednom
 * (iz prve liste), a ostali su mu rezervni izvori, vidi [ChannelDao.sources]. Poređenje je tačno po
 * nazivu, da može da koristi indeks.
 */
private const val DUPLICATE =
    "EXISTS(SELECT 1 FROM channels d WHERE d.playlistId IN $SCOPE_IDS AND d.playlistId < ch.playlistId " +
        "AND d.name = ch.name AND d.ruleHidden = 0 AND d.filterHidden = 0 AND d.categoryFlags = 0 AND d.userHidden = 0)"

/**
 * Uslov koji iz spiska „svi kanali” (`:categoryId` je null) izbacuje kanale sakrivenih kategorija.
 * Kanale zaključanih kategorija izbacuje uvek, i kad je kategorija zadata.
 */
private const val VISIBLE_IN_ALL =
    "AND $SHOWN AND (:categoryId IS NOT NULL OR ((ch.categoryFlags & 1) = 0 AND NOT $DUPLICATE))"

/** Kanal nije sakriven i nije u sakrivenoj ni u zaključanoj kategoriji. */
private const val NOT_HIDDEN =
    "AND ch.categoryFlags = 0 AND $NOT_HIDDEN_CHANNEL"

private const val CATEGORY_COUNT =
    "(SELECT COUNT(*) FROM channels ch WHERE ch.playlistId = cat.playlistId AND ch.categoryId = cat.id " +
        "AND $NOT_HIDDEN_CHANNEL) AS channelCount"

/** Kanal u imenovanoj listi omiljenih, sa nazivom te liste. */
data class FavoriteListNamedItem(val listName: String, val channelKey: String)

/** Kanal u rezultatima zajedničke pretrage. */
data class ChannelHit(
    val id: Long,
    val name: String,
    val logo: String?,
    /** Kanal je među omiljenima; u rezultatima pretrage omiljeni idu prvi. */
    val favorite: Boolean = false,
)

/** Kanal koji možda odgovara pretrazi uz promašeno slovo, sa sređenim nazivom (vidi ChannelDao.nearCandidates). */
data class ChannelNearHit(
    val id: Long,
    val name: String,
    val logo: String?,
    val searchName: String,
    val favorite: Boolean = false,
)

data class ChannelIdName(val id: Long, val name: String)

/** Stavka spiska filmova ili serija samo sa onim što pretraga proverava (vidi [VodItemDao.searchRows]). */
data class VodSearchRow(val itemId: Long, val categoryId: String?, val searchName: String)

/** Emisija u rezultatima zajedničke pretrage, sa kanalom na kom je. */
data class ProgramHit(
    val channelId: Long,
    val channelName: String,
    val playlistId: Long,
    val stableKey: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
) {
    /** Isti oblik kao ključ emisije u vodiču i ključ podsetnika. */
    val key: String get() = "$playlistId|$stableKey|$startMs"
}

@Dao
interface PlaylistDao {
    @Query(
        "SELECT p.*, (SELECT COUNT(*) FROM channels c WHERE c.playlistId = p.id) AS channelCount " +
            "FROM playlists p ORDER BY p.name COLLATE NOCASE",
    )
    fun observeAllWithCount(): Flow<List<PlaylistWithCount>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getById(id: Long): PlaylistEntity?

    @Query("SELECT id FROM playlists ORDER BY name COLLATE NOCASE LIMIT 1")
    suspend fun firstId(): Long?

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Update
    suspend fun update(playlist: PlaylistEntity)

    /** Adresa na kojoj server stvarno radi (npr. http umesto https). */
    @Query("UPDATE playlists SET source = :source WHERE id = :id")
    suspend fun setSource(id: Long, source: String)

    @Query("UPDATE playlists SET lastRefreshedAt = :time, epgUrl = :epgUrl WHERE id = :id")
    suspend fun markRefreshed(id: Long, time: Long, epgUrl: String?)

    @Query("SELECT * FROM playlists")
    suspend fun getAll(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun observeById(id: Long): Flow<PlaylistEntity?>

    @Query("UPDATE playlists SET epgRefreshedAt = :time WHERE id = :id")
    suspend fun markEpgRefreshed(id: Long, time: Long)

    @Query("UPDATE playlists SET accountExpiresAt = :expiresAt, maxConnections = :maxConnections WHERE id = :id")
    suspend fun setAccountInfo(id: Long, expiresAt: Long?, maxConnections: Int?)

    @Query("UPDATE playlists SET movieCount = :count WHERE id = :id")
    suspend fun setMovieCount(id: Long, count: Int)

    @Query("UPDATE playlists SET seriesCount = :count WHERE id = :id")
    suspend fun setSeriesCount(id: Long, count: Int)

    /** Spajanje lista je jedno za sve: kanali svih lista se prikazuju zajedno ili se vidi samo aktivna. */
    @Query("UPDATE playlists SET merged = :merged")
    suspend fun setAllMerged(merged: Boolean)

    /** Da li su liste spojene. */
    @Query("SELECT EXISTS(SELECT 1 FROM playlists WHERE merged = 1)")
    suspend fun anyMerged(): Boolean

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CategoryDao {
    @Insert
    suspend fun insert(category: CategoryEntity): Long

    /** Vidljive kategorije, redom kojim ih korisnik vidi. */
    @Query(
        "SELECT cat.*, $CATEGORY_COUNT FROM categories cat " +
            "WHERE cat.playlistId IN $SCOPE_IDS AND cat.type = 'LIVE' AND cat.hidden = 0 $CATEGORY_ORDER",
    )
    fun observeLiveWithCount(playlistId: Long): Flow<List<CategoryWithCount>>

    /** Sve kategorije, i sakrivene (za ekran uređivanja). */
    @Query(
        "SELECT cat.*, $CATEGORY_COUNT FROM categories cat " +
            "WHERE cat.playlistId IN $SCOPE_IDS AND cat.type = 'LIVE' $CATEGORY_ORDER",
    )
    fun observeAllLiveWithCount(playlistId: Long): Flow<List<CategoryWithCount>>

    @Query("SELECT cat.* FROM categories cat WHERE cat.playlistId IN $SCOPE_IDS AND cat.type = 'LIVE' $CATEGORY_ORDER")
    suspend fun getLive(playlistId: Long): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE playlistId = :playlistId")
    suspend fun getByPlaylist(playlistId: Long): List<CategoryEntity>

    @Query("UPDATE categories SET hidden = :hidden WHERE id = :id")
    suspend fun setHidden(id: Long, hidden: Boolean)

    @Query("UPDATE categories SET hidden = :hidden WHERE playlistId IN $SCOPE_IDS AND type = 'LIVE'")
    suspend fun setAllLiveHidden(playlistId: Long, hidden: Boolean)

    /** Kategorije uživo svih lista, za usklađivanje oznake [CategoryEntity.locked]. */
    @Query("SELECT * FROM categories WHERE type = 'LIVE'")
    fun observeAllLive(): Flow<List<CategoryEntity>>

    @Query("UPDATE categories SET locked = :locked WHERE id IN (:ids)")
    suspend fun setLocked(ids: List<Long>, locked: Boolean)

    @Query("UPDATE categories SET userOrder = :order WHERE id = :id")
    suspend fun setUserOrder(id: Long, order: Int)

    /** Vraća sve kategorije liste na vidljive i u redosled provajdera. */
    @Query("UPDATE categories SET hidden = 0, userOrder = NULL WHERE playlistId = :playlistId")
    suspend fun resetUserChanges(playlistId: Long)

    @Query("DELETE FROM categories WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)
}

@Dao
interface ChannelDao {
    @Insert
    suspend fun insertAll(channels: List<ChannelEntity>)

    /** Svi kanali svih lista redom kojim su u listi, za računanje pravila za kanale. */
    @Query(
        "SELECT ch.id AS id, ch.playlistId AS playlistId, ch.name AS name, ch.ruleHidden AS hidden, " +
            "(EXISTS(SELECT 1 FROM favorites f WHERE f.playlistId = ch.playlistId AND f.channelKey = ch.stableKey) " +
            "OR EXISTS(SELECT 1 FROM favorite_list_items li WHERE li.playlistId = ch.playlistId " +
            "AND li.channelKey = ch.stableKey)) AS kept, " +
            "(SELECT c.name FROM categories c WHERE c.id = ch.categoryId) AS category FROM channels ch ORDER BY ch.playlistId, ch.sortOrder",
    )
    suspend fun ruleRows(): List<ChannelRuleRow>

    @Query("UPDATE channels SET ruleHidden = :hidden WHERE id IN (:ids)")
    suspend fun setRuleHidden(ids: List<Long>, hidden: Boolean)

    @Query("UPDATE channels SET ruleHidden = 0 WHERE ruleHidden = 1")
    suspend fun clearRuleHidden()

    /**
     * Svi omiljeni kanali (i oni u imenovanim listama omiljenih) kao „lista|ključ”, sortirano. Mali spisak:
     * po njemu se pri pokretanju vidi da li su se omiljeni menjali od poslednjeg računanja pravila.
     */
    @Query(
        "SELECT k FROM (SELECT playlistId || '|' || channelKey AS k FROM favorites " +
            "UNION ALL SELECT listId || '|' || playlistId || '|' || channelKey AS k FROM favorite_list_items) ORDER BY k",
    )
    suspend fun favoriteKeys(): List<String>

    /** Kanali kojima kvalitet i zemlja još nisu izračunati (posle uvoza ili osvežavanja liste). */
    @Query(
        "SELECT ch.id AS id, ch.name AS name, (SELECT c.name FROM categories c WHERE c.id = ch.categoryId) AS category " +
            "FROM channels ch WHERE ch.quality < 0 OR ch.variantKey IS NULL",
    )
    suspend fun unclassified(): List<ChannelUnclassifiedRow>

    @Query("UPDATE channels SET quality = :quality, country = :country WHERE id IN (:ids)")
    suspend fun classify(ids: List<Long>, quality: Int, country: String?)

    @Query("UPDATE channels SET variantKey = :variantKey WHERE id IN (:ids)")
    suspend fun setVariantKey(ids: List<Long>, variantKey: String)

    /** Svi kanali liste `:playlistId`, za traženje istih kanala kao omiljeni iz drugih lista. */
    @Query("SELECT stableKey, name, country, sortOrder FROM channels WHERE playlistId = :playlistId ORDER BY sortOrder")
    suspend fun favoriteCandidates(playlistId: Long): List<LiveFavoriteCandidateRow>

    /**
     * Primenjuje filter kanala jednom naredbom: sklanja kanale ispod [minQuality] i one koji nisu iz
     * [country] (null = sve zemlje). Menja samo redove kojima se stanje zaista menja.
     */
    @Query(
        "UPDATE channels SET filterHidden = 1 - filterHidden WHERE filterHidden != (CASE WHEN " +
            "(:minQuality > 0 AND quality < :minQuality) OR " +
            "(:country IS NOT NULL AND (country IS NULL OR country != :country)) THEN 1 ELSE 0 END)",
    )
    suspend fun applyFilter(minQuality: Int, country: String?)

    /** Zemlje sa bar [min] kanala, po oznaci. */
    @Query("SELECT country FROM channels WHERE country IS NOT NULL GROUP BY country HAVING COUNT(*) >= :min ORDER BY country")
    suspend fun countries(min: Int): List<String>

    @Query("SELECT COUNT(*) FROM channels WHERE playlistId = :playlistId")
    suspend fun countByPlaylist(playlistId: Long): Int

    /** Broj kanala u spisku „svi kanali”: bez kanala sakrivenih kategorija. */
    @Query("SELECT COUNT(*) FROM channels ch WHERE $IN_SCOPE $NOT_HIDDEN AND NOT $DUPLICATE")
    fun observeVisibleCount(playlistId: Long): Flow<Int>

    @Query("SELECT * FROM channels WHERE id = :id")
    suspend fun getById(id: Long): ChannelEntity?

    /** Nazivi svih kategorija u kojima je strim [stableKey] (isti strim može biti u više njih). */
    @Query(
        "SELECT cat.name FROM channels ch JOIN categories cat ON cat.id = ch.categoryId " +
            "WHERE ch.playlistId = :playlistId AND ch.stableKey = :stableKey",
    )
    suspend fun categoryNamesOf(playlistId: Long, stableKey: String): List<String>

    @Query("SELECT * FROM channels WHERE playlistId = :playlistId AND stableKey = :stableKey LIMIT 1")
    suspend fun byStableKey(playlistId: Long, stableKey: String): ChannelEntity?

    /** Isti strim može biti u više kategorija; vraća onaj čije je mesto u listi najbliže [sortOrder]. */
    @Query(
        "SELECT * FROM channels WHERE playlistId = :playlistId AND stableKey = :stableKey " +
            "ORDER BY ABS(sortOrder - :sortOrder) LIMIT 1",
    )
    suspend fun nearestByStableKey(playlistId: Long, stableKey: String, sortOrder: Int): ChannelEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM channels WHERE id = :id)")
    fun observeExists(id: Long): Flow<Boolean>

    /** Kanali jedne kategorije, ili svi kanali liste kad je [categoryId] null. */
    @Query(
        "SELECT ch.*, $FAVORITE_COLUMN, $NOW_COLUMN FROM channels ch WHERE $IN_SCOPE " +
            "AND (:categoryId IS NULL OR ch.categoryId = :categoryId) $VISIBLE_IN_ALL ORDER BY ch.playlistId, ch.sortOrder",
    )
    fun pagingSource(playlistId: Long, categoryId: Long?, now: Long): PagingSource<Int, ChannelWithFavorite>

    /** Omiljeni kanali sa sekcijom u kojoj je svaki, redom kojim se prikazuju. */
    @Query("SELECT ch.*, 1 AS favorite, $NOW_COLUMN, fl.id AS sectionId $FAVORITE_CHANNELS")
    fun favoritesPagingSource(playlistId: Long, now: Long): PagingSource<Int, FavoriteChannelRow>

    /**
     * Broj omiljenih kanala po sekciji (null = bez sekcije), prebrojan istim upitom kao spisak, da skok
     * na sekciju pogodi njen prvi kanal.
     */
    @Query(
        "SELECT sectionId, COUNT(*) AS channelCount FROM (SELECT fl.id AS sectionId $FAVORITE_CHANNELS) GROUP BY sectionId",
    )
    fun observeFavoriteSectionCounts(playlistId: Long): Flow<List<FavoriteSectionCount>>

    /**
     * Omiljeni kanali sa kategorijom i sekcijom, istim upitom kao spisak: iz ovoga se broje omiljeni bez
     * kanala zaključanih kategorija, kojih u spisku „Omiljeni” nema.
     */
    @Query(
        "SELECT ch.playlistId AS playlistId, ch.categoryId AS categoryId, ch.stableKey AS stableKey, " +
            "fl.id AS sectionId $FAVORITE_CHANNELS",
    )
    fun observeFavoriteKeys(playlistId: Long): Flow<List<FavoriteKeyRow>>

    /** Kanali imenovane liste omiljenih [listId]. */
    @Query("SELECT ch.*, 1 AS favorite, $NOW_COLUMN $LISTED_CHANNELS")
    fun favoriteListPagingSource(playlistId: Long, listId: Long, now: Long): PagingSource<Int, ChannelWithFavorite>

    @Query("SELECT ch.id $LISTED_CHANNELS")
    suspend fun favoriteListIds(playlistId: Long, listId: Long): List<Long>

    @Query("SELECT ch.*, $FAVORITE_COLUMN, $NOW_COLUMN $RECENT_CHANNELS")
    fun recentPagingSource(playlistId: Long, now: Long): PagingSource<Int, ChannelWithFavorite>

    /** Prvih [limit] omiljenih kanala sa emisijom koja je sada na programu, za „Početnu” na TV-u. */
    @Query("SELECT ch.*, 1 AS favorite, $NOW_COLUMN $FAVORITE_CHANNELS LIMIT :limit")
    suspend fun favoritesTop(playlistId: Long, now: Long, limit: Int): List<ChannelWithFavorite>

    /** Broj različitih kanala liste (isti kanal u više kategorija se broji jednom). */
    @Query("SELECT COUNT(DISTINCT stableKey) FROM channels WHERE playlistId = :playlistId")
    suspend fun distinctCount(playlistId: Long): Int

    /** Koliko različitih kanala liste ima bar jednu emisiju u vodiču koja se još nije završila. */
    @Query(
        "SELECT COUNT(DISTINCT ch.stableKey) FROM channels ch WHERE ch.playlistId = :playlistId AND ch.epgKey IS NOT NULL " +
            "AND EXISTS(SELECT 1 FROM epg_programs e WHERE e.playlistId = ch.playlistId AND e.channelKey = ch.epgKey AND e.stopMs > :now)",
    )
    suspend fun withGuideCount(playlistId: Long, now: Long): Int

    /**
     * Kanali liste (svaki jednom, redom iz liste) koji u vodiču nemaju nijednu emisiju koja se još nije
     * završila; bez kanala koje su sakrila pravila ili filter.
     */
    @Query(
        "SELECT ch.* FROM channels ch WHERE ch.playlistId = :playlistId AND ch.ruleHidden = 0 AND ch.filterHidden = 0 " +
            "AND ch.id = (SELECT MIN(c2.id) FROM channels c2 WHERE c2.playlistId = ch.playlistId AND c2.stableKey = ch.stableKey) " +
            "AND NOT (ch.epgKey IS NOT NULL AND EXISTS(SELECT 1 FROM epg_programs e WHERE e.playlistId = ch.playlistId " +
            "AND e.channelKey = ch.epgKey AND e.stopMs > :now)) ORDER BY ch.sortOrder",
    )
    suspend fun withoutGuide(playlistId: Long, now: Long): List<ChannelEntity>

    /** Broj kanala iz [withoutGuide], bez čitanja samih kanala (na velikim listama desetine hiljada). */
    @Query(
        "SELECT COUNT(*) FROM channels ch WHERE ch.playlistId = :playlistId AND ch.ruleHidden = 0 AND ch.filterHidden = 0 " +
            "AND ch.id = (SELECT MIN(c2.id) FROM channels c2 WHERE c2.playlistId = ch.playlistId AND c2.stableKey = ch.stableKey) " +
            "AND NOT (ch.epgKey IS NOT NULL AND EXISTS(SELECT 1 FROM epg_programs e WHERE e.playlistId = ch.playlistId " +
            "AND e.channelKey = ch.epgKey AND e.stopMs > :now))",
    )
    suspend fun countWithoutGuide(playlistId: Long, now: Long): Int

    /** Koliko od kanala [keys] (stalni ključevi) je među kanalima iz [withoutGuide]. */
    @Query(
        "SELECT COUNT(*) FROM channels ch WHERE ch.playlistId = :playlistId AND ch.stableKey IN (:keys) " +
            "AND ch.ruleHidden = 0 AND ch.filterHidden = 0 " +
            "AND ch.id = (SELECT MIN(c2.id) FROM channels c2 WHERE c2.playlistId = ch.playlistId AND c2.stableKey = ch.stableKey) " +
            "AND NOT (ch.epgKey IS NOT NULL AND EXISTS(SELECT 1 FROM epg_programs e WHERE e.playlistId = ch.playlistId " +
            "AND e.channelKey = ch.epgKey AND e.stopMs > :now))",
    )
    suspend fun countWithoutGuideAmong(playlistId: Long, now: Long, keys: List<String>): Int

    /**
     * Radio stanice liste (svaka jednom, redom iz liste), bez onih koje je korisnik sakrio i zaključanih.
     * Filter kanala iz Uživo (kvalitet, zemlja) i pravila za kanale ne važe za radio: stanice nemaju HD
     * ni oznaku zemlje, pa bi ih filter sve sklonio.
     */
    @Query(
        "SELECT ch.* FROM channels ch WHERE ch.playlistId = :playlistId AND ch.radio = 1 AND $RADIO_SHOWN " +
            "AND ch.id = (SELECT MIN(c2.id) FROM channels c2 WHERE c2.playlistId = ch.playlistId AND c2.stableKey = ch.stableKey) " +
            "ORDER BY ch.sortOrder",
    )
    fun observeRadio(playlistId: Long): Flow<List<ChannelEntity>>

    /** Broj različitih radio stanica liste, istih koje prikazuje odeljak Radio. */
    @Query("SELECT COUNT(DISTINCT ch.stableKey) FROM channels ch WHERE ch.playlistId = :playlistId AND ch.radio = 1 AND $RADIO_SHOWN")
    suspend fun radioCount(playlistId: Long): Int

    /** Poslednji gledan kanal liste, a kad ga nema, prvi kanal; za probno puštanje pri proveri liste. */
    @Query(
        "SELECT ch.* FROM channels ch LEFT JOIN history h ON h.playlistId = ch.playlistId AND h.channelKey = ch.stableKey " +
            "WHERE ch.playlistId = :playlistId ORDER BY h.watchedAt IS NULL, h.watchedAt DESC, ch.sortOrder LIMIT 1",
    )
    suspend fun probeChannel(playlistId: Long): ChannelEntity?

    /** Prvih [limit] kanala imenovane liste omiljenih [listId], za red „Šta je sada na TV-u”. */
    @Query("SELECT ch.*, 1 AS favorite, $NOW_COLUMN $LISTED_CHANNELS LIMIT :limit")
    suspend fun favoriteListTop(playlistId: Long, listId: Long, now: Long, limit: Int): List<ChannelWithFavorite>

    /** Prvih [limit] nedavno gledanih kanala, za „Početnu” kad omiljenih nema. */
    @Query("SELECT ch.*, $FAVORITE_COLUMN, $NOW_COLUMN $RECENT_CHANNELS LIMIT :limit")
    suspend fun recentTop(playlistId: Long, now: Long, limit: Int): List<ChannelWithFavorite>

    /**
     * Pretraga po nazivu kroz sve kategorije. U [pattern] su `%`, `_` i `\` već zaštićeni. [nearIds]
     * su kanali čiji naziv odgovara uz promašeno slovo ili kvačicu; idu iza tačnih pogodaka. Omiljeni
     * kanali idu pre svih ostalih.
     */
    @Query(
        "SELECT ch.*, $FAVORITE_COLUMN, $NOW_COLUMN FROM channels ch WHERE $IN_SCOPE " +
            "AND (ch.name LIKE :pattern ESCAPE '\\' OR ch.id IN (:nearIds)) $NOT_HIDDEN AND NOT $DUPLICATE " +
            "ORDER BY favorite DESC, (ch.name LIKE :pattern ESCAPE '\\') DESC, ch.name COLLATE NOCASE, ch.playlistId, ch.sortOrder",
    )
    fun searchPagingSource(
        playlistId: Long,
        pattern: String,
        nearIds: List<Long>,
        now: Long,
    ): PagingSource<Int, ChannelWithFavorite>

    /**
     * Kanali koji smeju da se vide u pretrazi i čiji sređen naziv sadrži [first] ili [second] (polovine
     * traženog teksta, `%` sa obe strane): samo oni mogu da odgovaraju uz jedno promašeno slovo. Omiljeni
     * prvi, najviše [limit].
     */
    @Query(
        "SELECT ch.id AS id, ch.name AS name, ch.logo AS logo, ch.searchName AS searchName, $FAVORITE_COLUMN FROM channels ch " +
            "WHERE (ch.searchName LIKE :first ESCAPE '\\' OR ch.searchName LIKE :second ESCAPE '\\') AND $IN_SCOPE " +
            "$NOT_HIDDEN AND NOT $DUPLICATE ORDER BY favorite DESC, ch.name COLLATE NOCASE, ch.playlistId, ch.sortOrder LIMIT :limit",
    )
    suspend fun nearCandidates(playlistId: Long, first: String, second: String, limit: Int): List<ChannelNearHit>

    /** Kanali upisani pre kolone `searchName`, redom po ID-ju, posle [afterId]. */
    @Query("SELECT id, name FROM channels WHERE searchName = '' AND id > :afterId ORDER BY id LIMIT :limit")
    suspend fun withoutSearchName(afterId: Long, limit: Int): List<ChannelIdName>

    @Query("UPDATE channels SET searchName = :searchName WHERE id = :id")
    suspend fun setSearchName(id: Long, searchName: String)

    /** Svi kanali koji smeju da se vide u pretrazi, za traženje uz promašeno slovo. */
    @Query(
        "SELECT ch.id AS id, ch.name AS name, ch.logo AS logo, $FAVORITE_COLUMN FROM channels ch WHERE $IN_SCOPE " +
            "$NOT_HIDDEN AND NOT $DUPLICATE ORDER BY ch.name COLLATE NOCASE, ch.playlistId, ch.sortOrder",
    )
    suspend fun searchNames(playlistId: Long): List<ChannelHit>

    /** Prvih [limit] kanala čiji naziv odgovara, omiljeni prvi, za zajedničku pretragu. Isti strim se računa jednom. */
    @Query(
        "SELECT ch.id AS id, ch.name AS name, ch.logo AS logo, $FAVORITE_COLUMN FROM channels ch WHERE $IN_SCOPE " +
            "AND ch.name LIKE :pattern ESCAPE '\\' $NOT_HIDDEN GROUP BY ch.playlistId, ch.stableKey " +
            "ORDER BY favorite DESC, ch.name COLLATE NOCASE, ch.playlistId, ch.sortOrder LIMIT :limit",
    )
    suspend fun searchTop(playlistId: Long, pattern: String, limit: Int): List<ChannelHit>

    /** Emisije iz vodiča čiji naslov odgovara, a još nisu završene; najskorije prve. */
    @Query(
        "SELECT ch.id AS channelId, ch.name AS channelName, ch.playlistId AS playlistId, ch.stableKey AS stableKey, " +
            "e.startMs AS startMs, e.stopMs AS stopMs, e.title AS title " +
            "FROM epg_programs e JOIN channels ch ON ch.playlistId = e.playlistId AND ch.epgKey = e.channelKey " +
            "WHERE $IN_SCOPE AND e.stopMs > :now AND e.title LIKE :pattern ESCAPE '\\' $NOT_HIDDEN " +
            "GROUP BY ch.playlistId, ch.stableKey, e.startMs ORDER BY e.startMs, ch.playlistId, ch.sortOrder LIMIT :limit",
    )
    suspend fun searchPrograms(playlistId: Long, pattern: String, now: Long, limit: Int): List<ProgramHit>

    @Query("SELECT ch.id $FAVORITE_CHANNELS")
    suspend fun favoriteIds(playlistId: Long): List<Long>

    @Query("SELECT ch.id $RECENT_CHANNELS")
    suspend fun recentIds(playlistId: Long): List<Long>

    @Query(
        "SELECT COUNT(DISTINCT ch.playlistId || '|' || ch.stableKey) FROM channels ch JOIN favorites fav " +
            "ON fav.playlistId = ch.playlistId AND fav.channelKey = ch.stableKey WHERE $IN_SCOPE AND $SHOWN",
    )
    fun observeFavoriteCount(playlistId: Long): Flow<Int>

    @Query(
        "SELECT COUNT(DISTINCT ch.playlistId || '|' || ch.stableKey) FROM channels ch JOIN history h " +
            "ON h.playlistId = ch.playlistId AND h.channelKey = ch.stableKey WHERE $IN_SCOPE AND $SHOWN",
    )
    fun observeRecentCount(playlistId: Long): Flow<Int>

    /** Redni broj kanala (od nule) unutar kategorije, odnosno cele liste. */
    @Query(
        "SELECT COUNT(*) FROM channels ch WHERE $IN_SCOPE " +
            "AND (:categoryId IS NULL OR ch.categoryId = :categoryId) $VISIBLE_IN_ALL AND $BEFORE_CHANNEL",
    )
    suspend fun positionOf(playlistId: Long, categoryId: Long?, ownPlaylistId: Long, sortOrder: Int): Int

    @Query(
        "SELECT ch.* FROM channels ch WHERE $IN_SCOPE " +
            "AND (:categoryId IS NULL OR ch.categoryId = :categoryId) $VISIBLE_IN_ALL AND $AFTER_CHANNEL " +
            "ORDER BY ch.playlistId, ch.sortOrder LIMIT 1",
    )
    suspend fun next(playlistId: Long, categoryId: Long?, ownPlaylistId: Long, sortOrder: Int): ChannelEntity?

    @Query(
        "SELECT ch.* FROM channels ch WHERE $IN_SCOPE " +
            "AND (:categoryId IS NULL OR ch.categoryId = :categoryId) $VISIBLE_IN_ALL AND $BEFORE_CHANNEL " +
            "ORDER BY ch.playlistId DESC, ch.sortOrder DESC LIMIT 1",
    )
    suspend fun previous(playlistId: Long, categoryId: Long?, ownPlaylistId: Long, sortOrder: Int): ChannelEntity?

    @Query(
        "SELECT ch.* FROM channels ch WHERE $IN_SCOPE " +
            "AND (:categoryId IS NULL OR ch.categoryId = :categoryId) $VISIBLE_IN_ALL ORDER BY ch.playlistId, ch.sortOrder LIMIT 1",
    )
    suspend fun first(playlistId: Long, categoryId: Long?): ChannelEntity?

    @Query(
        "SELECT ch.* FROM channels ch WHERE $IN_SCOPE " +
            "AND (:categoryId IS NULL OR ch.categoryId = :categoryId) $VISIBLE_IN_ALL " +
            "ORDER BY ch.playlistId DESC, ch.sortOrder DESC LIMIT 1",
    )
    suspend fun last(playlistId: Long, categoryId: Long?): ChannelEntity?

    @Query("SELECT ch.* FROM channels ch WHERE $IN_SCOPE AND ch.number = :number AND $SHOWN ORDER BY ch.playlistId, ch.sortOrder LIMIT 1")
    suspend fun byNumber(playlistId: Long, number: Int): ChannelEntity?

    @Query("SELECT id, name, tvgId, catchupType, stableKey FROM channels WHERE playlistId = :playlistId")
    suspend fun epgRows(playlistId: Long): List<ChannelEpgRow>

    @Query("UPDATE channels SET epgKey = :epgKey WHERE id IN (:ids)")
    suspend fun setEpgKey(ids: List<Long>, epgKey: String)

    /**
     * Isti kanal (potpuno isti naziv) u listi `:playlistId` i u listama spojenim sa njom, po jedan iz
     * svake liste: prvo iz same liste, pa iz ostalih. Kad liste nisu spojene, vraća samo jedan red.
     */
    @Query(
        "SELECT ch.id AS id, ch.playlistId AS playlistId, p.name AS playlistName, MIN(ch.sortOrder) AS firstOrder " +
            "FROM channels ch JOIN playlists p ON p.id = ch.playlistId WHERE $IN_SCOPE AND ch.name = :name " +
            "GROUP BY ch.playlistId ORDER BY ch.playlistId != :playlistId, ch.playlistId",
    )
    suspend fun sources(playlistId: Long, name: String): List<ChannelSourceRow>

    /**
     * Verzije kanala `:channelId`: kanali sa istim ključem (isti kanal u drugom kvalitetu, vidi
     * `ChannelRules.variantKey`) u listi `:playlistId` i listama spojenim sa njom, sa izmerenim
     * kvalitetom. Prvo iz same liste, redom iz liste.
     */
    @Query(
        "SELECT ch.id AS id, ch.playlistId AS playlistId, p.name AS playlistName, ch.name AS name, " +
            "ch.stableKey AS stableKey, COALESCE(q.height, 0) AS height, COALESCE(q.bitrate, 0) AS bitrate " +
            "FROM channels ch JOIN playlists p ON p.id = ch.playlistId " +
            "LEFT JOIN channel_quality q ON q.playlistId = ch.playlistId AND q.stableKey = ch.stableKey " +
            "WHERE ch.variantKey = (SELECT v.variantKey FROM channels v WHERE v.id = :channelId) AND $IN_SCOPE " +
            "ORDER BY ch.playlistId != :playlistId, ch.playlistId, ch.sortOrder LIMIT :limit",
    )
    suspend fun variants(playlistId: Long, channelId: Long, limit: Int): List<ChannelVariantRow>

    @Query("UPDATE channels SET epgKey = :epgKey WHERE id = :id")
    suspend fun setEpgKeyOf(id: Long, epgKey: String?)

    /** Posle osvežavanja liste vraća kanalima ručno izabran kanal iz vodiča (vidi [EpgLinkEntity]). */
    @Query(
        "UPDATE channels SET epgKey = (SELECT l.epgKey FROM epg_links l WHERE l.playlistId = channels.playlistId " +
            "AND l.stableKey = channels.stableKey) WHERE playlistId = :playlistId AND EXISTS (" +
            "SELECT 1 FROM epg_links l WHERE l.playlistId = channels.playlistId AND l.stableKey = channels.stableKey)",
    )
    suspend fun applyEpgLinks(playlistId: Long)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)

    /** Deo kanala liste koja se učitava (vidi ChannelImportEntity). */
    @Insert
    suspend fun insertImport(channels: List<ChannelImportEntity>)

    @Insert
    suspend fun insertImportCategories(categories: List<ChannelImportCategoryEntity>)

    /** Prebacuje kanale učitavanja [importId] u listu [playlistId], redom kojim su pročitani. */
    @Query(
        "INSERT INTO channels (playlistId, categoryId, name, logo, streamUrl, xtreamStreamId, tvgId, tvgName, " +
            "number, catchupType, catchupSource, catchupDays, userAgent, referrer, sortOrder, stableKey, epgKey, " +
            "ruleHidden, quality, country, filterHidden, variantKey, radio, searchName) " +
            "SELECT :playlistId, m.categoryId, i.name, i.logo, i.streamUrl, i.xtreamStreamId, i.tvgId, i.tvgName, " +
            "i.number, i.catchupType, i.catchupSource, i.catchupDays, i.userAgent, i.referrer, i.sortOrder, " +
            "i.stableKey, i.epgKey, 0, i.quality, i.country, i.filterHidden, i.variantKey, i.radio, i.searchName " +
            "FROM channel_import i LEFT JOIN channel_import_categories m ON m.importId = i.importId " +
            "AND m.ordinal = i.categoryOrdinal WHERE i.importId = :importId ORDER BY i.id",
    )
    suspend fun moveImport(playlistId: Long, importId: Long)

    /** Briše najviše [limit] kanala učitavanja [importId]; vraća broj obrisanih. */
    @Query(
        "DELETE FROM channel_import WHERE id IN (SELECT id FROM channel_import WHERE importId = :importId " +
            "LIMIT :limit)",
    )
    suspend fun clearImportPart(importId: Long, limit: Int): Int

    @Query("DELETE FROM channel_import_categories WHERE importId = :importId")
    suspend fun clearImportCategories(importId: Long)
}

/** Izmerena rezolucija i protok kanala (vidi [ChannelQualityEntity]). */
@Dao
interface ChannelQualityDao {
    @Query("SELECT * FROM channel_quality WHERE playlistId = :playlistId AND stableKey = :stableKey")
    suspend fun get(playlistId: Long, stableKey: String): ChannelQualityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(quality: ChannelQualityEntity)

    @Query("UPDATE channel_quality SET bitrate = :bitrate WHERE playlistId = :playlistId AND stableKey = :stableKey")
    suspend fun setBitrate(playlistId: Long, stableKey: String, bitrate: Int)
}

@Dao
interface LockedItemDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: LockedItemEntity)

    @Query("DELETE FROM locked_items WHERE playlistId = :playlistId AND kind = :kind AND itemKey = :itemKey")
    suspend fun delete(playlistId: Long, kind: String, itemKey: String)

    @Query("DELETE FROM locked_items")
    suspend fun deleteAll()

    @Query("SELECT * FROM locked_items WHERE playlistId = :playlistId ORDER BY lockedAt")
    suspend fun byPlaylist(playlistId: Long): List<LockedItemEntity>

    /** Sve pojedinačno zaključano, poslednje zaključano prvo. */
    @Query("SELECT * FROM locked_items ORDER BY lockedAt DESC")
    fun observeAll(): Flow<List<LockedItemEntity>>

    @Query("UPDATE locked_items SET active = :active WHERE active != :active")
    suspend fun setActive(active: Boolean)
}

@Dao
interface HiddenChannelDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(channel: HiddenChannelEntity)

    @Query("DELETE FROM hidden_channels WHERE playlistId = :playlistId AND channelKey = :channelKey")
    suspend fun delete(playlistId: Long, channelKey: String)

    /** Sakriveni kanali liste `:playlistId` i lista spojenih sa njom, poslednji sakriven prvi. */
    @Query("SELECT * FROM hidden_channels ch WHERE $IN_SCOPE ORDER BY ch.hiddenAt DESC")
    fun observe(playlistId: Long): Flow<List<HiddenChannelEntity>>

    @Query("SELECT * FROM hidden_channels WHERE playlistId = :playlistId")
    suspend fun byPlaylist(playlistId: Long): List<HiddenChannelEntity>

    @Query("DELETE FROM hidden_channels WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)
}

@Dao
interface EpgDao {
    @Insert
    suspend fun insertAll(programs: List<EpgProgramEntity>)

    /** Emisije vodiča koji se upravo preuzima, vidi [EpgImportEntity]. */
    @Insert
    suspend fun insertImport(programs: List<EpgImportEntity>)

    @Query("DELETE FROM epg_import WHERE playlistId = :playlistId")
    suspend fun clearImport(playlistId: Long)

    /** Najmanji ID u preuzetom vodiču liste (0 kad je prazan). */
    @Query("SELECT COALESCE(MIN(id), 0) FROM epg_import WHERE playlistId = :playlistId")
    suspend fun firstImportId(playlistId: Long): Long

    /** Najveći ID u preuzetom vodiču liste (0 kad je prazan). */
    @Query("SELECT COALESCE(MAX(id), 0) FROM epg_import WHERE playlistId = :playlistId")
    suspend fun lastImportId(playlistId: Long): Long

    /** Prebacuje deo preuzetog vodiča (ID-jevi posle [after], do [upTo]) u emisije. */
    @Query(
        "INSERT INTO epg_programs (playlistId, channelKey, startMs, stopMs, title, description, generation) " +
            "SELECT playlistId, channelKey, startMs, stopMs, title, description, generation FROM epg_import " +
            "WHERE playlistId = :playlistId AND id > :after AND id <= :upTo ORDER BY id",
    )
    suspend fun moveImport(playlistId: Long, after: Long, upTo: Long)

    /** Briše najviše [limit] emisija starih učitavanja liste; vraća broj obrisanih. */
    @Query(
        "DELETE FROM epg_programs WHERE id IN (SELECT id FROM epg_programs WHERE playlistId = :playlistId " +
            "AND generation != :generation LIMIT :limit)",
    )
    suspend fun deleteOtherGenerationsPart(playlistId: Long, generation: Long, limit: Int): Int

    /** Emisija koja je u toku i one posle nje. */
    @Query(
        "SELECT * FROM epg_programs WHERE playlistId = :playlistId AND channelKey = :channelKey " +
            "AND stopMs > :now GROUP BY startMs ORDER BY startMs LIMIT :limit",
    )
    suspend fun upcoming(playlistId: Long, channelKey: String, now: Long, limit: Int): List<EpgProgramEntity>

    /** Kraj poslednje emisije u vodiču liste: dokle vodič ide; null kad vodiča nema. */
    @Query("SELECT MAX(stopMs) FROM epg_programs WHERE playlistId = :playlistId")
    suspend fun guideUntil(playlistId: Long): Long?

    /** Naslov prve emisije kanala koja počinje u [from] ili posle, za „zatim …” na „Početnoj”. */
    @Query(
        "SELECT title FROM epg_programs WHERE playlistId = :playlistId AND channelKey = :channelKey " +
            "AND startMs >= :from ORDER BY startMs LIMIT 1",
    )
    suspend fun nextTitle(playlistId: Long, channelKey: String, from: Long): String?

    /** Emisije kanala koje se bar delom prikazuju u periodu od [from] do [to]. */
    @Query(
        "SELECT * FROM epg_programs WHERE playlistId = :playlistId AND channelKey = :channelKey " +
            "AND stopMs > :from AND startMs < :to GROUP BY startMs ORDER BY startMs",
    )
    suspend fun range(playlistId: Long, channelKey: String, from: Long, to: Long): List<EpgProgramEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<EpgChannelEntity>)

    @Query("DELETE FROM epg_channels WHERE playlistId = :playlistId")
    suspend fun deleteChannels(playlistId: Long)

    @Query("SELECT * FROM epg_channels WHERE playlistId = :playlistId")
    suspend fun guideChannels(playlistId: Long): List<EpgChannelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLink(link: EpgLinkEntity)

    @Query("DELETE FROM epg_links WHERE playlistId = :playlistId AND stableKey = :stableKey")
    suspend fun deleteLink(playlistId: Long, stableKey: String)

    @Query("SELECT * FROM epg_links WHERE playlistId = :playlistId")
    suspend fun links(playlistId: Long): List<EpgLinkEntity>

    @Query("SELECT epgKey FROM epg_links WHERE playlistId = :playlistId AND stableKey = :stableKey")
    suspend fun linkedKey(playlistId: Long, stableKey: String): String?

    @Query("SELECT EXISTS(SELECT 1 FROM epg_programs WHERE playlistId = :playlistId)")
    fun observeHasPrograms(playlistId: Long): Flow<Boolean>

    @Query("DELETE FROM epg_programs WHERE playlistId = :playlistId AND generation != :generation")
    suspend fun deleteOtherGenerations(playlistId: Long, generation: Long)

    @Query("DELETE FROM epg_programs WHERE playlistId = :playlistId AND generation = :generation")
    suspend fun deleteGeneration(playlistId: Long, generation: Long)

    /** Početak najranije emisije kanala u datom učitavanju, ili null ako ih nema. */
    @Query(
        "SELECT MIN(startMs) FROM epg_programs WHERE playlistId = :playlistId AND channelKey = :channelKey " +
            "AND generation = :generation",
    )
    suspend fun firstStart(playlistId: Long, channelKey: String, generation: Long): Long?

    /**
     * Stare emisije kanala koje su počele pre [before] prelaze u novo učitavanje, da ih ono ne
     * obriše. Tako se za kanale sa arhivom čuva i prošlost koje u novom vodiču više nema.
     */
    @Query(
        "UPDATE epg_programs SET generation = :generation WHERE playlistId = :playlistId " +
            "AND channelKey = :channelKey AND generation != :generation AND startMs < :before",
    )
    suspend fun adoptEarlier(playlistId: Long, channelKey: String, generation: Long, before: Long)

    /**
     * Briše emisije završene pre [cutoff]. Za kanale sa arhivom iz M3U liste emisije se čuvaju
     * duže, do [archiveCutoff], jer se spisak arhive pravi iz sačuvanog vodiča.
     */
    @Query(
        "DELETE FROM epg_programs WHERE stopMs < :cutoff AND (stopMs < :archiveCutoff OR NOT EXISTS (" +
            "SELECT 1 FROM channels c WHERE c.playlistId = epg_programs.playlistId " +
            "AND c.epgKey = epg_programs.channelKey AND c.catchupType IS NOT NULL AND c.catchupType != 'xtream'))",
    )
    suspend fun deleteEndedBefore(cutoff: Long, archiveCutoff: Long)
}

@Dao
interface FavoriteDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(favorite: FavoriteEntity)

    /** Ključevi omiljenih kanala liste, redom kojim su dodati. */
    @Query("SELECT channelKey FROM favorites WHERE playlistId = :playlistId ORDER BY addedAt")
    suspend fun keysByPlaylist(playlistId: Long): List<String>

    @Query("DELETE FROM favorites WHERE playlistId = :playlistId AND channelKey = :channelKey")
    suspend fun delete(playlistId: Long, channelKey: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE playlistId = :playlistId AND channelKey = :channelKey)")
    suspend fun exists(playlistId: Long, channelKey: String): Boolean

    @Query("DELETE FROM favorites WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)

    /** Kanal je u „Omiljenima” ili u bar jednoj imenovanoj listi (zvezdica u plejeru). */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM favorites WHERE playlistId = :playlistId AND channelKey = :channelKey) " +
            "OR EXISTS(SELECT 1 FROM favorite_list_items WHERE playlistId = :playlistId AND channelKey = :channelKey)",
    )
    fun observeInAnyList(playlistId: Long, channelKey: String): Flow<Boolean>

    /** Omiljeni kanali svih lista sa nazivom i sekcijom (za omiljene zajedničke svim listama). */
    @Query(
        "SELECT f.playlistId AS playlistId, f.channelKey AS channelKey, f.addedAt AS addedAt, " +
            "MIN(li.listId) AS sectionId, MIN(ch.name) AS name, MIN(ch.country) AS country FROM favorites f " +
            "JOIN channels ch ON ch.playlistId = f.playlistId AND ch.stableKey = f.channelKey " +
            "LEFT JOIN favorite_list_items li ON li.playlistId = f.playlistId AND li.channelKey = f.channelKey " +
            "GROUP BY f.playlistId, f.channelKey",
    )
    suspend fun allWithChannel(): List<LiveFavoriteRow>
}

/** Liste omiljenih kanala kojima je korisnik dao ime. */
@Dao
interface FavoriteListDao {
    @Insert
    suspend fun insert(list: FavoriteListEntity): Long

    @Query("UPDATE favorite_lists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM favorite_lists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM favorite_lists")
    suspend fun nextPosition(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_lists WHERE name = :name COLLATE NOCASE AND id != :exceptId)")
    suspend fun nameTaken(name: String, exceptId: Long): Boolean

    @Query("SELECT COUNT(*) FROM favorite_lists")
    suspend fun count(): Int

    @Query("SELECT * FROM favorite_lists ORDER BY position, id")
    suspend fun all(): List<FavoriteListEntity>

    @Query("SELECT * FROM favorite_lists ORDER BY position, id")
    fun observeAll(): Flow<List<FavoriteListEntity>>

    @Query("UPDATE favorite_lists SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    /** Briše sve imenovane liste omiljenih, sa svime što je u njima (zamena pri uvozu). */
    @Query("DELETE FROM favorite_lists")
    suspend fun deleteAll()

    @Query("SELECT * FROM favorite_lists WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun byName(name: String): FavoriteListEntity?

    /** Kanali liste kanala `:playlistId` u imenovanim listama, za prenos na drugi uređaj. */
    @Query(
        "SELECT fl.name AS listName, li.channelKey AS channelKey FROM favorite_list_items li " +
            "JOIN favorite_lists fl ON fl.id = li.listId WHERE li.playlistId = :playlistId " +
            "ORDER BY fl.position, fl.id, li.addedAt",
    )
    suspend fun namedItems(playlistId: Long): List<FavoriteListNamedItem>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItem(item: FavoriteListItemEntity)

    @Query("DELETE FROM favorite_list_items WHERE listId = :listId AND playlistId = :playlistId AND channelKey = :channelKey")
    suspend fun deleteItem(listId: Long, playlistId: Long, channelKey: String)

    @Query("DELETE FROM favorite_list_items WHERE playlistId = :playlistId")
    suspend fun deleteItemsByPlaylist(playlistId: Long)

    /** Uklanja kanal iz svih imenovanih lista (kad prestane da bude omiljen). */
    @Query("DELETE FROM favorite_list_items WHERE playlistId = :playlistId AND channelKey = :channelKey")
    suspend fun deleteItems(playlistId: Long, channelKey: String)

    /** Lista u koju je poslednje dodat neki kanal. */
    @Query("SELECT listId FROM favorite_list_items ORDER BY addedAt DESC LIMIT 1")
    suspend fun lastUsedList(): Long?

    /** Liste u kojima je kanal. */
    @Query("SELECT listId FROM favorite_list_items WHERE playlistId = :playlistId AND channelKey = :channelKey")
    suspend fun listsOf(playlistId: Long, channelKey: String): List<Long>

    /** Ključevi kanala liste [playlistId] u imenovanoj listi [listId], redom kojim su dodati (za prenos na TV). */
    @Query("SELECT channelKey FROM favorite_list_items WHERE listId = :listId AND playlistId = :playlistId ORDER BY addedAt")
    suspend fun keys(listId: Long, playlistId: Long): List<String>
}

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: HistoryEntity)

    /** Zadržava samo [keep] najskorije gledanih kanala liste. */
    @Query(
        "DELETE FROM history WHERE playlistId = :playlistId AND channelKey NOT IN " +
            "(SELECT channelKey FROM history WHERE playlistId = :playlistId ORDER BY watchedAt DESC LIMIT :keep)",
    )
    suspend fun trim(playlistId: Long, keep: Int)

    @Query("DELETE FROM history WHERE playlistId = :playlistId")
    suspend fun clear(playlistId: Long)

    @Query("SELECT * FROM history WHERE playlistId = :playlistId ORDER BY watchedAt DESC")
    suspend fun byPlaylist(playlistId: Long): List<HistoryEntity>

    /** Briše sve nedavno gledano liste [playlistId] i lista spojenih sa njom. */
    @Query("DELETE FROM history WHERE playlistId IN $SCOPE_IDS")
    suspend fun clearScope(playlistId: Long)

    @Query("DELETE FROM history WHERE playlistId = :playlistId AND channelKey = :channelKey")
    suspend fun delete(playlistId: Long, channelKey: String)

    /** Briše iz nedavno gledanih kanale koji su u nekoj od kategorija [categoryIds]. */
    @Query(
        "DELETE FROM history WHERE EXISTS(SELECT 1 FROM channels ch WHERE ch.playlistId = history.playlistId " +
            "AND ch.stableKey = history.channelKey AND ch.categoryId IN (:categoryIds))",
    )
    suspend fun deleteOfCategories(categoryIds: List<Long>)
}

@Dao
interface WatchProgressDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: WatchProgressEntity)

    @Query("SELECT * FROM watch_progress WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun get(playlistId: Long, kind: String, itemId: Long): WatchProgressEntity?

    @Query("SELECT * FROM watch_progress WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    fun observe(playlistId: Long, kind: String, itemId: Long): Flow<WatchProgressEntity?>

    /** Napredak svih epizoda jedne serije, poslednje gledana prva. */
    @Query(
        "SELECT * FROM watch_progress WHERE playlistId = :playlistId AND seriesId = :seriesId " +
            "AND kind = 'episode' ORDER BY updatedAt DESC",
    )
    fun observeSeries(playlistId: Long, seriesId: Long): Flow<List<WatchProgressEntity>>

    /** Filmovi koji su započeti, a nisu odgledani do kraja ni sklonjeni iz reda; poslednje gledan prvi. */
    @Query(
        "SELECT * FROM watch_progress WHERE playlistId = :playlistId AND kind = 'movie' AND title IS NOT NULL " +
            "AND dismissedAt IS NULL AND positionMs >= :minPositionMs AND positionMs * 100 < durationMs * :finishedPercent " +
            "ORDER BY updatedAt DESC LIMIT :limit",
    )
    fun observeContinueMovies(
        playlistId: Long,
        minPositionMs: Long,
        finishedPercent: Int,
        limit: Int,
    ): Flow<List<WatchProgressEntity>>

    /**
     * Poslednje gledana epizoda svake serije; poslednje gledana serija prva. Serija sklonjena iz reda
     * se vraća tek kad se neka njena epizoda gleda posle sklanjanja.
     */
    @Query(
        "SELECT * FROM watch_progress w WHERE w.playlistId = :playlistId AND w.kind = 'episode' " +
            "AND w.title IS NOT NULL AND w.dismissedAt IS NULL AND w.updatedAt = (SELECT MAX(w2.updatedAt) FROM watch_progress w2 " +
            "WHERE w2.playlistId = w.playlistId AND w2.kind = 'episode' AND w2.seriesId = w.seriesId) " +
            "ORDER BY w.updatedAt DESC LIMIT :limit",
    )
    fun observeContinueSeries(playlistId: Long, limit: Int): Flow<List<WatchProgressEntity>>

    /** Filmovi koji su puštani na ovom uređaju. */
    @Query("SELECT itemId FROM watch_progress WHERE playlistId = :playlistId AND kind = 'movie' AND playedHereAt IS NOT NULL")
    suspend fun moviesPlayedHere(playlistId: Long): List<Long>

    /** Serije čija je bar jedna epizoda puštana na ovom uređaju. */
    @Query("SELECT DISTINCT seriesId FROM watch_progress WHERE playlistId = :playlistId AND kind = 'episode' AND playedHereAt IS NOT NULL")
    suspend fun seriesPlayedHere(playlistId: Long): List<Long>

    /** Serije liste čiju je bar jednu epizodu korisnik gledao ili označio u aplikaciji. */
    @Query("SELECT DISTINCT seriesId FROM watch_progress WHERE playlistId = :playlistId AND kind = 'episode'")
    suspend fun seriesWithProgress(playlistId: Long): List<Long>

    /** Serije sa gledanjem na ovom uređaju, od poslednje gledane. */
    @Query(
        "SELECT seriesId FROM watch_progress WHERE playlistId = :playlistId AND kind = 'episode' " +
            "GROUP BY seriesId ORDER BY MAX(updatedAt) DESC LIMIT :limit",
    )
    suspend fun recentSeries(playlistId: Long, limit: Int): List<Long>

    /** Filmovi sa gledanjem na ovom uređaju, od poslednje gledanog. */
    @Query("SELECT itemId FROM watch_progress WHERE playlistId = :playlistId AND kind = 'movie' ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recentMovies(playlistId: Long, limit: Int): List<Long>

    @Query("SELECT * FROM watch_progress WHERE playlistId = :playlistId AND kind = :kind AND itemId IN (:itemIds)")
    suspend fun getMany(playlistId: Long, kind: String, itemIds: List<Long>): List<WatchProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<WatchProgressEntity>)

    @Query("SELECT * FROM watch_progress WHERE playlistId = :playlistId")
    suspend fun byPlaylist(playlistId: Long): List<WatchProgressEntity>

    @Query("DELETE FROM watch_progress WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)

    @Query("DELETE FROM watch_progress WHERE playlistId = :playlistId AND kind = :kind AND itemId IN (:itemIds)")
    suspend fun deleteMany(playlistId: Long, kind: String, itemIds: List<Long>)

    /** Sklanja film iz reda „Nastavi gledanje”; pozicija ostaje. */
    @Query("UPDATE watch_progress SET dismissedAt = :at WHERE playlistId = :playlistId AND kind = 'movie' AND itemId = :movieId")
    suspend fun dismissMovie(playlistId: Long, movieId: Long, at: Long)

    /** Sklanja seriju iz reda „Nastavi gledanje”: oznaku dobijaju sve njene do sada gledane epizode. */
    @Query("UPDATE watch_progress SET dismissedAt = :at WHERE playlistId = :playlistId AND kind = 'episode' AND seriesId = :seriesId")
    suspend fun dismissSeries(playlistId: Long, seriesId: Long, at: Long)

    /** Kad je serija poslednji put sklonjena iz reda „Nastavi gledanje”; null ako nije. */
    @Query(
        "SELECT MAX(dismissedAt) FROM watch_progress WHERE playlistId = :playlistId AND kind = 'episode' " +
            "AND seriesId = :seriesId",
    )
    suspend fun seriesDismissedAt(playlistId: Long, seriesId: Long): Long?

    /** ID-jevi odgledanih filmova, odnosno epizoda, za kvačicu na posteru. */
    @Query("SELECT itemId FROM watch_progress WHERE playlistId = :playlistId AND kind = :kind AND watchedAt IS NOT NULL")
    fun observeWatchedIds(playlistId: Long, kind: String): Flow<List<Long>>
}

@Dao
interface VodFavoriteDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(favorite: VodFavoriteEntity)

    /** Dodaje samo ono što još nije u omiljenima; postojeće ostaje kako jeste. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(favorites: List<VodFavoriteEntity>)

    @Query("DELETE FROM vod_favorites WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)

    @Query("DELETE FROM vod_favorites WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun delete(playlistId: Long, kind: String, itemId: Long)

    /** Svi omiljeni filmovi i serije liste, redom kojim su dodati. */
    @Query("SELECT * FROM vod_favorites WHERE playlistId = :playlistId ORDER BY addedAt")
    suspend fun getByPlaylist(playlistId: Long): List<VodFavoriteEntity>

    /** Omiljeni filmovi, odnosno serije, liste; poslednje dodat prvi. */
    @Query("SELECT * FROM vod_favorites WHERE playlistId = :playlistId AND kind = :kind ORDER BY addedAt DESC")
    fun observe(playlistId: Long, kind: String): Flow<List<VodFavoriteEntity>>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM vod_favorites WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId)",
    )
    fun observeIsFavorite(playlistId: Long, kind: String, itemId: Long): Flow<Boolean>

    /** Omiljeni filmovi, odnosno serije, svih lista. */
    @Query("SELECT * FROM vod_favorites WHERE kind = :kind ORDER BY addedAt DESC")
    fun observeKind(kind: String): Flow<List<VodFavoriteEntity>>

    @Query("SELECT * FROM vod_favorites WHERE kind = :kind")
    suspend fun getKind(kind: String): List<VodFavoriteEntity>

    @Query("SELECT itemId FROM vod_favorites WHERE playlistId = :playlistId AND kind = :kind")
    suspend fun itemIds(playlistId: Long, kind: String): List<Long>

    @Query("SELECT * FROM vod_favorites WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun get(playlistId: Long, kind: String, itemId: Long): VodFavoriteEntity?

    @Query("UPDATE vod_favorites SET tmdbId = :tmdbId, year = :year WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun setIdentity(playlistId: Long, kind: String, itemId: Long, tmdbId: Long?, year: Int)
}

@Dao
interface TraktDao {
    @Insert
    suspend fun addPending(rows: List<TraktPendingEntity>)

    @Query("SELECT * FROM trakt_pending ORDER BY id")
    suspend fun pending(): List<TraktPendingEntity>

    @Query("DELETE FROM trakt_pending WHERE id IN (:ids)")
    suspend fun deletePending(ids: List<Long>)

    @Query("DELETE FROM trakt_pending")
    suspend fun clearPending()

    @Query("SELECT tmdbId FROM trakt_watched WHERE kind = 'movie'")
    fun observeWatchedMovies(): Flow<List<Long>>

    @Query("SELECT * FROM trakt_watched WHERE kind = 'episode' AND tmdbId = :showTmdbId")
    fun observeWatchedEpisodes(showTmdbId: Long): Flow<List<TraktWatchedEntity>>

    /** Kada je film, odnosno epizoda, odgledana na nalogu; null ako nije. */
    @Query("SELECT watchedAt FROM trakt_watched WHERE kind = :kind AND tmdbId = :tmdbId AND season = :season AND episode = :episode")
    suspend fun watchedAt(kind: String, tmdbId: Long, season: Int, episode: Int): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWatched(rows: List<TraktWatchedEntity>)

    @Query("DELETE FROM trakt_watched WHERE kind = :kind AND tmdbId = :tmdbId AND season = :season AND episode = :episode")
    suspend fun deleteWatched(kind: String, tmdbId: Long, season: Int, episode: Int)

    @Query("DELETE FROM trakt_watched")
    suspend fun clearWatched()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setPlayback(row: TraktPlaybackPendingEntity)

    @Query("SELECT * FROM trakt_playback_pending ORDER BY createdAt")
    suspend fun pendingPlayback(): List<TraktPlaybackPendingEntity>

    @Query("SELECT COUNT(*) FROM trakt_playback_pending WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun pendingPlaybackCount(playlistId: Long, kind: String, itemId: Long): Int

    @Query("DELETE FROM trakt_playback_pending WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun deletePlayback(playlistId: Long, kind: String, itemId: Long)

    @Query("DELETE FROM trakt_playback_pending WHERE playlistId = :playlistId AND kind = 'episode' AND seriesId = :seriesId")
    suspend fun deleteSeriesPlayback(playlistId: Long, seriesId: Long)

    @Query("DELETE FROM trakt_playback_pending")
    suspend fun clearPlayback()
}

@Dao
interface RecordingDao {
    @Query("SELECT * FROM recordings ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings WHERE id = :id")
    suspend fun getById(id: Long): RecordingEntity?

    @Query("SELECT * FROM recordings WHERE status = :status")
    suspend fun byStatus(status: String): List<RecordingEntity>

    @Insert
    suspend fun insert(recording: RecordingEntity): Long

    @Query("UPDATE recordings SET status = 'recording', path = :path, startedAt = :startedAt WHERE id = :id")
    suspend fun markRecording(id: Long, path: String, startedAt: Long)

    @Query("UPDATE recordings SET sizeBytes = :sizeBytes WHERE id = :id")
    suspend fun setSize(id: Long, sizeBytes: Long)

    @Query("UPDATE recordings SET status = :status, error = :error, endedAt = :endedAt, sizeBytes = :sizeBytes WHERE id = :id")
    suspend fun finish(id: Long, status: String, error: String?, endedAt: Long, sizeBytes: Long)

    /** Fajl snimka je premešten. */
    @Query("UPDATE recordings SET path = :path WHERE id = :id")
    suspend fun setPath(id: Long, path: String)

    @Query("DELETE FROM recordings WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt, id")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun find(playlistId: Long, kind: String, itemId: Long): DownloadEntity?

    /** Do kraja preuzete epizode jedne serije. */
    @Query("SELECT * FROM downloads WHERE playlistId = :playlistId AND kind = 'episode' AND seriesId = :seriesId AND status = 'done'")
    suspend fun doneEpisodes(playlistId: Long, seriesId: Long): List<DownloadEntity>

    /** Sledeće na redu: najstarije koje čeka. */
    @Query("SELECT * FROM downloads WHERE status = 'queued' ORDER BY createdAt, id LIMIT 1")
    suspend fun nextQueued(): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(download: DownloadEntity): Long

    @Query("UPDATE downloads SET sizeBytes = :sizeBytes, totalBytes = :totalBytes WHERE id = :id")
    suspend fun setProgress(id: Long, sizeBytes: Long, totalBytes: Long)

    @Query("UPDATE downloads SET status = :status, error = :error WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, error: String?)

    /** Fajl preuzimanja je premešten. */
    @Query("UPDATE downloads SET path = :path WHERE id = :id")
    suspend fun setPath(id: Long, path: String)

    @Query("SELECT * FROM downloads")
    suspend fun all(): List<DownloadEntity>

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)
}

/** Spiskovi filmova i serija Xtream lista (vidi [VodItemEntity]). */
@Dao
interface VodItemDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<VodItemEntity>)

    /** Briše najviše [limit] stavki skupa [kind] liste; vraća broj obrisanih (vidi VodSlotEntity). */
    @Query(
        "DELETE FROM vod_items WHERE rowid IN (SELECT rowid FROM vod_items WHERE playlistId = :playlistId " +
            "AND kind = :kind LIMIT :limit)",
    )
    suspend fun deleteKindPart(playlistId: Long, kind: String, limit: Int): Int

    @Query("SELECT active FROM vod_slots WHERE playlistId = :playlistId AND kind = :kind")
    suspend fun activeSlot(playlistId: Long, kind: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setSlot(slot: VodSlotEntity)

    @Query("SELECT COUNT(*) FROM vod_items WHERE playlistId = :playlistId AND kind = :kind")
    suspend fun count(playlistId: Long, kind: String): Int

    /** Sadržaj jedne kategorije, redom kojim ga šalje provajder. */
    @Query("SELECT * FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND categoryId = :categoryId ORDER BY position")
    suspend fun inCategory(playlistId: Long, kind: String, categoryId: String): List<VodItemEntity>

    /** Ceo spisak, redom kojim ga šalje provajder (kategorija „sve”). */
    @Query("SELECT * FROM vod_items WHERE playlistId = :playlistId AND kind = :kind ORDER BY position")
    suspend fun all(playlistId: Long, kind: String): List<VodItemEntity>

    /**
     * Stavke čiji sređen naziv sadrži [first] ili [second] (za tačno poklapanje oba su ceo traženi tekst, za
     * poklapanje uz grešku delovi teksta, vidi SearchText.nearParts), redom iz spiska, najviše [limit]. Čita
     * samo indeks `playlistId, kind, position, itemId, categoryId, searchName`, ne cele redove, pa i spisak
     * od stotine hiljada stavki prođe brzo i na slabom uređaju.
     */
    @Query(
        "SELECT itemId, categoryId, searchName FROM vod_items WHERE playlistId = :playlistId AND kind = :kind " +
            "AND (searchName LIKE :first ESCAPE '\\' OR searchName LIKE :second ESCAPE '\\') ORDER BY position LIMIT :limit",
    )
    suspend fun searchRows(playlistId: Long, kind: String, first: String, second: String, limit: Int): List<VodSearchRow>

    /**
     * Stavke čiji sređen naziv ima reči koje odgovaraju [match] (FTS4 upit, npr. `spider* man*`: svaka reč
     * upita je početak neke reči naziva), redom iz spiska, najviše [limit]. Ide preko indeksa reči
     * (`vod_search`), bez prolaska kroz ceo spisak.
     */
    @Query(
        // CROSS JOIN drži redosled: prvo indeks reči, pa samo nađeni redovi. Običan JOIN je SQLite okretao
        // (prolaz kroz ceo spisak po `position` uz proveru svake stavke), što je sekundama sporije.
        "SELECT v.itemId AS itemId, v.categoryId AS categoryId, v.searchName AS searchName FROM vod_search " +
            "CROSS JOIN vod_items v ON v.rowid = vod_search.docid WHERE vod_search MATCH :match " +
            "AND v.playlistId = :playlistId AND v.kind = :kind ORDER BY v.position LIMIT :limit",
    )
    suspend fun searchWords(playlistId: Long, kind: String, match: String, limit: Int): List<VodSearchRow>

    /** ID-jevi stavki u kategorijama [categoryIds] (zaključane kategorije), bez čitanja celih redova. */
    @Query("SELECT itemId FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND categoryId IN (:categoryIds)")
    suspend fun idsInCategories(playlistId: Long, kind: String, categoryIds: List<String>): List<Long>

    /** Isto što i [searchRows], za stavke [ids] (omiljene), bez obzira na naziv. */
    @Query("SELECT itemId, categoryId, searchName FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND itemId IN (:ids)")
    suspend fun searchRowsByIds(playlistId: Long, kind: String, ids: List<Long>): List<VodSearchRow>

    /** Sve verzije (stavke iste grupe, vidi VodItemEntity.groupKey) stavki [ids]. */
    @Query(
        "SELECT itemId FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND groupKey IN " +
            "(SELECT groupKey FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND itemId IN (:ids))",
    )
    suspend fun versionIdsOf(playlistId: Long, kind: String, ids: List<Long>): List<Long>

    /** Najskorije dodate stavke van kategorija [excluded], najnovije prve. */
    @Query(
        "SELECT * FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND added > 0 " +
            "AND (categoryId IS NULL OR categoryId NOT IN (:excluded)) ORDER BY added DESC, position LIMIT :limit",
    )
    suspend fun recent(playlistId: Long, kind: String, excluded: List<String>, limit: Int): List<VodItemEntity>

    @Query("SELECT * FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND itemId IN (:ids) ORDER BY position")
    suspend fun byIds(playlistId: Long, kind: String, ids: List<Long>): List<VodItemEntity>

    @Query("SELECT * FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND tmdbId IN (:tmdbIds) ORDER BY position")
    suspend fun byTmdb(playlistId: Long, kind: String, tmdbIds: List<Long>): List<VodItemEntity>

    /** Sve verzije naslova (grupe [groupKeys], vidi VodItemEntity.groupKey), redom iz spiska. */
    @Query("SELECT * FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND groupKey IN (:groupKeys) ORDER BY position")
    suspend fun inGroups(playlistId: Long, kind: String, groupKeys: List<String>): List<VodItemEntity>

    /** Prva stavka koja ima nastavak fajla (za proveru brzine). */
    @Query(
        "SELECT * FROM vod_items WHERE playlistId = :playlistId AND kind = :kind AND extension IS NOT NULL " +
            "AND extension != '' ORDER BY position LIMIT 1",
    )
    suspend fun firstWithExtension(playlistId: Long, kind: String): VodItemEntity?
}
