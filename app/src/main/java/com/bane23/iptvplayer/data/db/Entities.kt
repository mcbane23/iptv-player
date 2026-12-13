package com.bane23.iptvplayer.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bane23.iptvplayer.data.text.SearchText
import com.bane23.iptvplayer.domain.CategoryType
import com.bane23.iptvplayer.domain.PlaylistType

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: PlaylistType,
    /** M3U link, URI fajla ili adresa Xtream servera. */
    val source: String,
    val username: String? = null,
    /** Xtream lozinka, šifrovana preko Android Keystore-a. Nikad običan tekst. */
    val passwordEncrypted: String? = null,
    val epgUrl: String? = null,
    val lastRefreshedAt: Long? = null,
    /** User-Agent koji se šalje serveru ove liste; null = podrazumevani. */
    val userAgent: String? = null,
    /** EPG link koji je uneo korisnik; ima prednost nad [epgUrl] iz same liste. */
    val epgUrlOverride: String? = null,
    /** Pomak vodiča u satima (kad provajder šalje vremena u pogrešnoj zoni). */
    val epgShiftHours: Int = 0,
    val epgRefreshedAt: Long? = null,
    /** Xtream nalog: kad ističe (ms), po poslednjem osvežavanju liste; null = ne ističe ili se ne zna. */
    val accountExpiresAt: Long? = null,
    /** Xtream nalog: koliko strimova sme da gleda istovremeno; null = panel to ne navodi. */
    val maxConnections: Int? = null,
    /**
     * Spojena lista: kad je aktivna lista spojena, kanali svih spojenih lista se prikazuju zajedno.
     * Podrazumevano nije, pa se vidi samo aktivna lista.
     */
    @ColumnInfo(defaultValue = "0") val merged: Boolean = false,
    /** Xtream: broj filmova i serija po poslednjem učitanom spisku; null dok spisak nije učitan. */
    val movieCount: Int? = null,
    val seriesCount: Int? = null,
)

@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId")],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val name: String,
    val type: CategoryType,
    val sortOrder: Int,
    /** Korisnik je sakrio kategoriju; čuva se i posle osvežavanja liste (po nazivu). */
    val hidden: Boolean = false,
    /** Redosled koji je zadao korisnik; null = kategorija još nije ručno raspoređena. */
    val userOrder: Int? = null,
    /**
     * Kategorija je sada zaključana roditeljskom zaštitom: PIN postoji, kategorija je izabrana za
     * zaključavanje i PIN nije unet u ovom pokretanju. Izvor istine su podešavanja; ovu kolonu
     * održava `LockRepository`, da upiti mogu da izostave kanale zaključanih kategorija.
     */
    val locked: Boolean = false,
)

@Entity(
    tableName = "channels",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("playlistId", "categoryId", "sortOrder"),
        Index("playlistId", "sortOrder"),
        Index("playlistId", "name"),
        Index("playlistId", "number"),
        Index("playlistId", "stableKey"),
        Index("playlistId", "epgKey"),
        Index("variantKey"),
    ],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val categoryId: Long?,
    val name: String,
    val logo: String? = null,
    /** Pun link strima za M3U. Za Xtream je null: link se sastavlja pri puštanju iz [xtreamStreamId]. */
    val streamUrl: String? = null,
    val xtreamStreamId: Long? = null,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val number: Int? = null,
    val catchupType: String? = null,
    val catchupSource: String? = null,
    val catchupDays: Int? = null,
    val userAgent: String? = null,
    val referrer: String? = null,
    val sortOrder: Int,
    /**
     * Ključ kanala koji ostaje isti i posle osvežavanja liste (kad se menjaju [id]-jevi):
     * link strima za M3U, odnosno Xtream ID. Favoriti i istorija se vezuju za njega.
     */
    val stableKey: String,
    /**
     * ID kanala u vodiču (malim slovima). Pri uvozu liste to je [tvgId]; kanalima bez njega
     * se dodeljuje pri učitavanju vodiča, ako se naziv poklopi sa nazivom kanala u vodiču.
     */
    val epgKey: String? = null,
    /**
     * Kanal je sklonjen pravilima za kanale iz Podešavanja (SD kad postoji HD, kanali +1, istoimeni).
     * Izvor istine su podešavanja; kolonu održava `ChannelRulesSync`.
     */
    val ruleHidden: Boolean = false,
    /**
     * Kvalitet iz naziva (0 do 3, vidi `ChannelRules.quality`); -1 dok ga `ChannelRulesSync` ne izračuna
     * posle uvoza liste. Čuva se u bazi da filter kanala ne čita nazive svih kanala pri svakoj promeni.
     */
    val quality: Int = -1,
    /** ISO oznaka zemlje iz naziva kanala ili kategorije (vidi `ChannelRules.country`), ili null. */
    val country: String? = null,
    /** Kanal je sklonjen filterom kanala iz Uživo (kvalitet, zemlja). Kolonu održava `ChannelRulesSync`. */
    val filterHidden: Boolean = false,
    /**
     * Ključ istog kanala u drugom kvalitetu (vidi `ChannelRules.variantKey`); null dok ga
     * `ChannelRulesSync` ne izračuna. Po njemu plejer nalazi ostale verzije kanala.
     */
    val variantKey: String? = null,
    /** Radio stanica (vidi `RadioMatch`): Xtream oznaka za radio ili kategorija „Radio”. */
    val radio: Boolean = false,
    /**
     * Naziv sređen za pretragu (mala slova, bez kvačica, vidi SearchText.normalize), računa se pri upisu.
     * Pretraga tako ne čita nazive svih kanala u memoriju (sa 300.000 kanala to je trajalo pola minuta).
     * Prazno za kanale upisane pre ove kolone, dok ih ne popuni `ChannelSearchBackfill`.
     */
    @ColumnInfo(defaultValue = "") val searchName: String = SearchText.searchColumn(name),
    /**
     * Korisnik je sakrio kanal ili je kanal pojedinačno zaključan (i zaključavanje sada važi). Održavaju ga
     * okidači u bazi (vidi `ChannelVisibilitySql`), da spiskovi ne proveravaju druge tabele za svaki kanal.
     */
    @ColumnInfo(defaultValue = "0") val userHidden: Boolean = false,
    /** Stanje kategorije kanala: 1 sakrivena, 2 zaključana, 3 oba; održavaju ga okidači, kao [userHidden]. */
    @ColumnInfo(defaultValue = "0") val categoryFlags: Int = 0,
)

/**
 * Stvarna rezolucija i protok kanala, izmereni kad se kanal pusti ili pri merenju omiljenih. Vezano
 * za [stableKey], pa ostaje i posle osvežavanja liste. Po ovome štednja mobilnih podataka bira verziju.
 */
@Entity(
    tableName = "channel_quality",
    primaryKeys = ["playlistId", "stableKey"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ChannelQualityEntity(
    val playlistId: Long,
    val stableKey: String,
    val width: Int,
    val height: Int,
    /** Protok u bitovima u sekundi; 0 dok nije izmeren. */
    val bitrate: Int = 0,
    val measuredAt: Long,
)

/** Verzija kanala (isti kanal u drugom kvalitetu ili u spojenoj listi) sa izmerenim kvalitetom; 0 = nije izmeren. */
data class ChannelVariantRow(
    val id: Long,
    val playlistId: Long,
    val playlistName: String,
    val name: String,
    val stableKey: String,
    val height: Int,
    val bitrate: Int,
)

/** Kanal kome kvalitet i zemlja još nisu izračunati. */
data class ChannelUnclassifiedRow(val id: Long, val name: String, val category: String? = null)

/** Kanal za računanje pravila: [hidden] je sadašnje stanje kolone, [kept] znači da je među omiljenima. */
data class ChannelRuleRow(
    val id: Long,
    val playlistId: Long,
    val name: String,
    val hidden: Boolean,
    val kept: Boolean,
    /** Naziv kategorije kanala, za oznaku zemlje u filteru. */
    val category: String? = null,
)

/** Emisija iz TV vodiča. Vremena su u milisekundama (UTC), već sa pomakom liste. */
@Entity(
    tableName = "epg_programs",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    // Naslov i kraj su u indeksu, pa pretraga emisija i „sada na programu” ne čitaju opise (vidi Migrations 32 -> 33).
    indices = [Index("playlistId", "channelKey", "startMs", "stopMs", "title"), Index("stopMs")],
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val channelKey: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String? = null,
    /**
     * Kolona iz verzije baze 29 (za odeljak Sport, koji je uklonjen). Ostaje zbog šeme baze, ne popunjava se.
     */
    val category: String? = null,
    /** Oznaka učitavanja vodiča kojem red pripada; posle uspešnog učitavanja stari redovi se brišu. */
    val generation: Long,
)

/**
 * Emisije vodiča dok se vodič preuzima (vidi `EpgRepository.import`). Nijedan ekran ne čita ovu tabelu, pa
 * upis u nju ne tera spiskove da se ponovo čitaju; u `epg_programs` se emisije prebace na kraju, u kratkim
 * delovima. Ranije su emisije išle pravo u `epg_programs`, u transakcijama od po 8 s, a za to vreme su svi
 * ostali upiti čekali (zastajkivanje pri listanju, Bane 11. 12. 2026).
 */
@Entity(tableName = "epg_import")
data class EpgImportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val channelKey: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String?,
    val generation: Long,
)

/** Dokle je korisnik stigao sa filmom ili epizodom, za nastavak gledanja. */
@Entity(
    tableName = "watch_progress",
    primaryKeys = ["playlistId", "kind", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId", "seriesId", "updatedAt")],
)
data class WatchProgressEntity(
    val playlistId: Long,
    /** "movie" ili "episode". */
    val kind: String,
    /** Xtream ID filma, odnosno epizode. */
    val itemId: Long,
    /** Serija kojoj epizoda pripada; 0 za film. */
    val seriesId: Long,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    /** Naziv filma, odnosno serije, za red „Nastavi gledanje” (od verzije baze 6). */
    val title: String? = null,
    /** Poster filma, odnosno serije. */
    val poster: String? = null,
    /** Nastavak fajla filma (mp4, mkv...); za epizode null. */
    val extension: String? = null,
    /**
     * Kad je film, odnosno epizoda, označen kao odgledan: sam pri gledanju do kraja ili ručno.
     * null znači da nije odgledan (od verzije baze 8).
     */
    val watchedAt: Long? = null,
    /**
     * Kad je korisnik sklonio film, odnosno seriju (upisuje se u sve njene epizode), iz reda
     * „Nastavi gledanje”. Pozicija ostaje zapamćena. Novo gledanje briše oznaku, pa se stavka vraća
     * u red; null znači da nije sklonjeno (od verzije baze 12).
     */
    val dismissedAt: Long? = null,
    /**
     * Kad je film, odnosno epizoda, poslednji put puštan baš na ovom uređaju. Pozicija sa drugog uređaja ga
     * ne menja. Od više jezičkih verzija u redu „Nastavi gledanje” ostaje ona gledana ovde (od verzije baze 26).
     */
    val playedHereAt: Long? = null,
)

/** Ono što je o kanalu potrebno za povezivanje sa vodičem. */
data class ChannelEpgRow(
    val id: Long,
    val name: String,
    val tvgId: String?,
    val catchupType: String? = null,
    val stableKey: String = "",
)

/** Jedan izvor kanala: isti kanal u jednoj od spojenih lista. [firstOrder] samo bira prvi takav kanal u listi. */
data class ChannelSourceRow(val id: Long, val playlistId: Long, val playlistName: String, val firstOrder: Int)

/** Kanal koji postoji u vodiču liste (XMLTV `<channel>`), da korisnik može ručno da ga poveže sa kanalom liste. */
@Entity(
    tableName = "epg_channels",
    primaryKeys = ["playlistId", "epgKey"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class EpgChannelEntity(val playlistId: Long, val epgKey: String, val name: String)

/**
 * Ručna veza kanala liste sa kanalom iz vodiča. Vezuje se za `stableKey` kanala, da preživi
 * osvežavanje liste, i ima prednost nad `tvg-id` i nad poklapanjem po nazivu.
 */
@Entity(
    tableName = "epg_links",
    primaryKeys = ["playlistId", "stableKey"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class EpgLinkEntity(val playlistId: Long, val stableKey: String, val epgKey: String)

/** Kanal koji je korisnik označio kao omiljen. */
@Entity(
    tableName = "favorites",
    primaryKeys = ["playlistId", "channelKey"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class FavoriteEntity(
    val playlistId: Long,
    val channelKey: String,
    val addedAt: Long,
)

/**
 * Kanal koji je korisnik sakrio: ne vidi se ni u jednom spisku dok ga ne vrati iz podešavanja. Pamti
 * se po stalnom ključu, da preživi osvežavanje liste; [name] služi za spisak sakrivenih.
 */
@Entity(
    tableName = "hidden_channels",
    primaryKeys = ["playlistId", "channelKey"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class HiddenChannelEntity(
    val playlistId: Long,
    val channelKey: String,
    val name: String,
    val hiddenAt: Long,
)

/**
 * Pojedinačno zaključan kanal, film ili serija (roditeljska zaštita). [kind] je `channel`, `movie` ili
 * `series`; [itemKey] je stalni ključ kanala, odnosno ID filma ili serije sa servera. [active] kaže da
 * je sada zaključano (PIN postoji i nije unet), da upiti mogu da izostave takav kanal; [name] služi
 * za spisak na ekranu roditeljske zaštite.
 */
@Entity(
    tableName = "locked_items",
    primaryKeys = ["playlistId", "kind", "itemKey"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class LockedItemEntity(
    val playlistId: Long,
    val kind: String,
    val itemKey: String,
    val name: String,
    val lockedAt: Long,
    val active: Boolean,
)

/**
 * Sekcija omiljenih kanala kojoj je korisnik dao ime (na primer „Sport”). Važi za sve liste kanala.
 * Tabela je ostala od imenovanih lista omiljenih, pa se tako i zove.
 */
@Entity(tableName = "favorite_lists")
data class FavoriteListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
)

/**
 * Omiljeni kanal svrstan u sekciju. Kanal je u najviše jednoj sekciji i uvek je i u [FavoriteEntity];
 * to čuva [com.bane23.iptvplayer.data.repo.ChannelRepository].
 */
@Entity(
    tableName = "favorite_list_items",
    primaryKeys = ["listId", "playlistId", "channelKey"],
    foreignKeys = [
        ForeignKey(
            entity = FavoriteListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId", "channelKey")],
)
data class FavoriteListItemEntity(
    val listId: Long,
    val playlistId: Long,
    val channelKey: String,
    val addedAt: Long,
)

/** Kanal koji je gledan; čuva se samo vreme poslednjeg gledanja. */
@Entity(
    tableName = "history",
    primaryKeys = ["playlistId", "channelKey"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class HistoryEntity(
    val playlistId: Long,
    val channelKey: String,
    val watchedAt: Long,
)

data class ChannelWithFavorite(
    @Embedded val channel: ChannelEntity,
    @ColumnInfo(name = "favorite") val favorite: Boolean,
    /** Naslov emisije koja je trenutno na programu, ako vodič postoji. */
    @ColumnInfo(name = "nowTitle") val nowTitle: String? = null,
    @ColumnInfo(name = "nowStartMs") val nowStartMs: Long? = null,
    @ColumnInfo(name = "nowStopMs") val nowStopMs: Long? = null,
)

/** Omiljeni kanal sa sekcijom u kojoj je ([sectionId] je null za kanal bez sekcije). */
data class FavoriteChannelRow(
    @Embedded val row: ChannelWithFavorite,
    @ColumnInfo(name = "sectionId") val sectionId: Long?,
)

/** Broj omiljenih kanala sekcije [sectionId] (null = bez sekcije) u izabranoj listi kanala. */
data class FavoriteSectionCount(val sectionId: Long?, val channelCount: Int)

/** Omiljen kanal: lista, kategorija, ključ i sekcija (null = bez sekcije). */
data class FavoriteKeyRow(val playlistId: Long, val categoryId: Long?, val stableKey: String, val sectionId: Long?)

data class PlaylistWithCount(
    @Embedded val playlist: PlaylistEntity,
    @ColumnInfo(name = "channelCount") val channelCount: Int,
)

data class CategoryWithCount(
    @Embedded val category: CategoryEntity,
    @ColumnInfo(name = "channelCount") val channelCount: Int,
)

/**
 * Film ili serija iz spiska Xtream liste. Ceo spisak se upisuje u bazu kad stigne sa servera, pa ekrani
 * čitaju samo ono što prikazuju, a ne drže ceo katalog u memoriji (desetine hiljada naslova na TV-u sa
 * malo memorije). Kolone za pretragu, filter i verzije se računaju jednom, pri upisu.
 */
@Entity(
    tableName = "vod_items",
    primaryKeys = ["playlistId", "kind", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("playlistId", "kind", "categoryId", "position"),
        // ID, kategorija i sređen naziv su u indeksu, pa pretraga ne čita cele redove (vidi VodItemDao.searchRows).
        Index("playlistId", "kind", "position", "itemId", "categoryId", "searchName"),
        Index("playlistId", "kind", "added"),
        Index("playlistId", "kind", "groupKey"),
        Index("playlistId", "kind", "tmdbId"),
        Index("playlistId", "kind", "nameKey"),
    ],
)
data class VodItemEntity(
    val playlistId: Long,
    /** "movie" ili "series". */
    val kind: String,
    /** Xtream ID filma, odnosno serije. */
    val itemId: Long,
    /** Mesto u spisku kako ga šalje provajder. */
    val position: Int,
    val name: String,
    val poster: String?,
    /** Ocena kao tekst za prikaz („7.5”); null kad je nema. */
    val rating: String?,
    /** Ocena kao broj, za redosled i filter; 0 kad je nema. */
    val ratingValue: Double,
    /** Nastavak fajla filma; za serije null. */
    val extension: String?,
    val tmdbId: Long?,
    /** Kada je dodat na listu (sekunde od 1970); 0 kad panel to ne šalje. */
    val added: Long,
    /** Godina izlaska; 0 kad nije poznata. */
    val year: Int,
    val categoryId: String?,
    /** Naziv sređen za pretragu (mala slova, bez kvačica), vidi SearchText.normalize. */
    val searchName: String,
    /** Naziv bez oznake jezika, godine i kvaliteta, za prepoznavanje istog naslova. */
    val nameKey: String,
    /** Verzija u 4K (iz naziva ili naziva kategorije). */
    val ultraHd: Boolean,
    /** Jezik verzije (EN, EXYU, DE…), null kad se ne zna. */
    val language: String?,
    /** Ključ naslova: sve verzije istog filma ili serije imaju isti (TMDB ID, a bez njega naziv i godina). */
    val groupKey: String,
)

/**
 * Indeks reči sređenih naziva filmova i serija (FTS4 nad `vod_items.searchName`), za brzu pretragu: reč koja
 * počinje upisanim tekstom nalazi se bez prolaska kroz ceo spisak (Bane, 13. 12. 2026). Room ga održava
 * okidačima pri upisu u `vod_items`; postojeće redove posle ažuriranja upiše `VodSearchIndex`.
 */
@Fts4(contentEntity = VodItemEntity::class)
@Entity(tableName = "vod_search")
data class VodSearchFtsEntity(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val searchName: String,
)

/**
 * Koji od dva skupa redova u `vod_items` je važeći spisak filmova ([kind] "movie") ili serija ("series") liste.
 * Novi spisak se upisuje pod drugom oznakom (`active` je "movie" ili "movie:b"), u kratkim delovima, pa se
 * na kraju samo promeni ovaj red. Ekrani tako nikad ne vide pola spiska, a baza nije zauzeta dugo
 * (upis celog spiska u jednoj transakciji trajao je sekundama i za to vreme su ostali upisi čekali).
 */
@Entity(
    tableName = "vod_slots",
    primaryKeys = ["playlistId", "kind"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class VodSlotEntity(
    val playlistId: Long,
    val kind: String,
    val active: String,
)

/**
 * Kanali liste dok se lista učitava (vidi `PlaylistRepository`). Nijedan ekran ne čita ovu tabelu: lista se
 * prvo pročita i upiše ovde, u kratkim delovima, a u `channels` se prebaci na kraju jednom SQL naredbom.
 * Ranije se cela lista čitala i upisivala u jednoj transakciji, pa su ostali upisi i ekrani koji tek
 * počinju da prate kanale čekali sekundama. [importId] razlikuje istovremena učitavanja;
 * [categoryOrdinal] je redni broj kategorije u učitavanju (vidi [ChannelImportCategoryEntity]).
 */
@Entity(tableName = "channel_import", indices = [Index("importId")])
data class ChannelImportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val importId: Long,
    val categoryOrdinal: Int?,
    val name: String,
    val logo: String?,
    val streamUrl: String?,
    val xtreamStreamId: Long?,
    val tvgId: String?,
    val tvgName: String?,
    val number: Int?,
    val catchupType: String?,
    val catchupSource: String?,
    val catchupDays: Int?,
    val userAgent: String?,
    val referrer: String?,
    val sortOrder: Int,
    val stableKey: String,
    val epgKey: String?,
    val quality: Int,
    val country: String?,
    val filterHidden: Boolean,
    val variantKey: String?,
    val radio: Boolean,
    val searchName: String,
)

/** ID kategorije upisane na kraju učitavanja [importId], po njenom rednom broju (vidi [ChannelImportEntity]). */
@Entity(tableName = "channel_import_categories", primaryKeys = ["importId", "ordinal"])
data class ChannelImportCategoryEntity(
    val importId: Long,
    val ordinal: Int,
    val categoryId: Long,
)

/** Omiljeni film ili serija. Naziv i poster se čuvaju da bi se spisak prikazao bez servera. */
@Entity(
    tableName = "vod_favorites",
    primaryKeys = ["playlistId", "kind", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId", "kind", "addedAt")],
)
data class VodFavoriteEntity(
    val playlistId: Long,
    /** "movie" ili "series". */
    val kind: String,
    /** Xtream ID filma, odnosno serije. */
    val itemId: Long,
    val name: String,
    val poster: String?,
    /** Nastavak fajla filma; za serije null. */
    val extension: String?,
    val addedAt: Long,
    /**
     * ID na TMDB-u, ako ga panel šalje; po njemu (a bez njega po nazivu i godini) se isti film ili serija
     * prepoznaje u drugim listama, pa omiljeni važe u svim listama.
     */
    val tmdbId: Long? = null,
    /** Godina izlaska; 0 kad nije poznata. */
    @ColumnInfo(defaultValue = "0") val year: Int = 0,
)

/**
 * Ono što je na Trakt nalogu označeno kao odgledano, preuzeto pri poslednjoj sinhronizaciji.
 * Ključ je TMDB ID: filma, odnosno serije, uz broj sezone i epizode (0 i 0 za film).
 * Ne zavisi od liste, jer je Trakt nalog jedan za sve liste.
 */
@Entity(tableName = "trakt_watched", primaryKeys = ["kind", "tmdbId", "season", "episode"])
data class TraktWatchedEntity(
    /** "movie" ili "episode". */
    val kind: String,
    val tmdbId: Long,
    val season: Int,
    val episode: Int,
    val watchedAt: Long,
)

/**
 * Promena oznake „odgledano” koja još nije poslata na Trakt. Čuva se ID sa liste; TMDB ID se
 * pronalazi pri slanju.
 */
@Entity(tableName = "trakt_pending")
data class TraktPendingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    /** "movie" ili "episode". */
    val kind: String,
    val itemId: Long,
    /** Serija kojoj epizoda pripada; 0 za film. */
    val seriesId: Long,
    val watched: Boolean,
    val createdAt: Long,
)

/**
 * Pozicija gledanja koja još nije poslata na Trakt (za nastavak na drugom uređaju). Za svaku
 * stavku čuva se samo poslednja.
 */
@Entity(tableName = "trakt_playback_pending", primaryKeys = ["playlistId", "kind", "itemId"])
data class TraktPlaybackPendingEntity(
    val playlistId: Long,
    /** "movie" ili "episode". */
    val kind: String,
    val itemId: Long,
    /** Serija kojoj epizoda pripada; 0 za film. */
    val seriesId: Long,
    /** Odgledani deo u procentima (0 do 100). */
    val progress: Float,
    val createdAt: Long,
)

/** Snimak kanala: fajl na uređaju i podaci za ekran „Snimci”. Ne zavisi od liste, pa ostaje i kad se lista obriše. */
@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Lista i stalni ključ kanala (kao kod favorita): po njima se kanal nalazi kad zakazano snimanje krene. */
    val playlistId: Long,
    val channelKey: String,
    val channelName: String,
    /** Emisija koja je išla kad je snimanje krenulo, ili naziv kanala. */
    val title: String,
    /** Pun put fajla sa snimkom. */
    val path: String,
    val startedAt: Long,
    /** Kraj snimanja; null dok se snima. */
    val endedAt: Long? = null,
    /** Kad snimanje samo staje (zakazano); null = dok ga korisnik ne zaustavi. */
    val stopAtMs: Long? = null,
    val sizeBytes: Long = 0,
    /** [STATUS_SCHEDULED], [STATUS_RECORDING], [STATUS_DONE] ili [STATUS_FAILED]. */
    val status: String,
    /** Zašto je snimanje stalo pre vremena ili nije ni krenulo ([ERROR_STREAM], [ERROR_SPACE], ...), ili null. */
    val error: String? = null,
) {
    companion object {
        /** Zakazano: [startedAt] je vreme kad treba da krene, a [stopAtMs] kad staje. */
        const val STATUS_SCHEDULED = "scheduled"
        const val STATUS_RECORDING = "recording"
        const val STATUS_DONE = "done"
        const val STATUS_FAILED = "failed"
        const val ERROR_STREAM = "stream"
        const val ERROR_SPACE = "space"
        const val ERROR_UNSUPPORTED = "unsupported"

        /** Uređaj je bio ugašen ili aplikacija nije smela da se pokrene u zakazano vreme. */
        const val ERROR_MISSED = "missed"

        /** Kanala više nema u listi. */
        const val ERROR_NO_CHANNEL = "channel"
    }
}

/**
 * Film ili epizoda preuzeta na telefon, za gledanje bez interneta. Ne zavisi od liste (kao ni snimak),
 * pa fajl ostaje i kad se lista obriše.
 */
@Entity(tableName = "downloads", indices = [Index(value = ["playlistId", "kind", "itemId"], unique = true)])
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    /** [KIND_MOVIE] ili [KIND_EPISODE]. */
    val kind: String,
    /** ID filma, odnosno epizode, kod provajdera. */
    val itemId: Long,
    /** Serija kojoj epizoda pripada; null za film. */
    val seriesId: Long? = null,
    /** Naziv filma, odnosno serije. */
    val title: String,
    /** Za epizodu: sezona, broj i naziv epizode. */
    val subtitle: String? = null,
    val poster: String? = null,
    /** Nastavak fajla (mp4, mkv...), potreban za link i za naziv fajla. */
    val extension: String,
    /** Pun put fajla na uređaju. */
    val path: String,
    /** Koliko je do sada preuzeto. */
    val sizeBytes: Long = 0,
    /** Veličina celog fajla; 0 dok server ne javi. */
    val totalBytes: Long = 0,
    /** [STATUS_QUEUED], [STATUS_PAUSED], [STATUS_DONE] ili [STATUS_FAILED]. */
    val status: String,
    /** Zašto preuzimanje nije uspelo ([ERROR_SPACE] ili [ERROR_SOURCE]), ili null. */
    val error: String? = null,
    val createdAt: Long,
) {
    companion object {
        const val KIND_MOVIE = "movie"
        const val KIND_EPISODE = "episode"

        /** Čeka na red ili se upravo preuzima. */
        const val STATUS_QUEUED = "queued"

        /** Korisnik ga je pauzirao; ne kreće dok ga sam ne nastavi. */
        const val STATUS_PAUSED = "paused"
        const val STATUS_DONE = "done"
        const val STATUS_FAILED = "failed"
        const val ERROR_SPACE = "space"
        const val ERROR_SOURCE = "source"
    }
}

/** Omiljeni kanal neke liste sa nazivom kanala i sekcijom, za omiljene zajedničke svim listama. */
data class LiveFavoriteRow(
    val playlistId: Long,
    val channelKey: String,
    val addedAt: Long,
    val sectionId: Long?,
    val name: String,
    val country: String?,
)

/** Kanal liste koji je možda isti kao omiljeni kanal iz druge liste. */
data class LiveFavoriteCandidateRow(
    val stableKey: String,
    val name: String,
    val country: String?,
    val sortOrder: Int,
)
