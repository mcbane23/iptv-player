package com.bane23.iptvplayer.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migracije baze. Liste, favoriti i istorija moraju da prežive svaku nadogradnju aplikacije.
 *
 * Kad god se promeni šema (nova tabela, kolona ili indeks):
 *  1. povećati `version` u [AppDatabase],
 *  2. ovde dodati `Migration(stara, nova)` sa SQL naredbama koje staru šemu prevode u novu
 *     (`CREATE TABLE`, `ALTER TABLE ... ADD COLUMN`, `CREATE INDEX`), tačno kako ih Room očekuje,
 *  3. dodati je u [ALL].
 *
 * Verzije 1 do 4 su postojale samo tokom ranog razvoja i za njih migracija nema; sa njih se baza
 * pravi iznova (vidi `AppModule`).
 */
object Migrations {
    /** Prva verzija od koje se podaci čuvaju pri nadogradnji. */
    const val FIRST_KEPT_VERSION = 5

    /** 5 → 6: naziv, poster i nastavak fajla uz poziciju gledanja, za red „Nastavi gledanje”. */
    private val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE watch_progress ADD COLUMN title TEXT")
            db.execSQL("ALTER TABLE watch_progress ADD COLUMN poster TEXT")
            db.execSQL("ALTER TABLE watch_progress ADD COLUMN extension TEXT")
        }
    }

    /** Verzija 7: omiljeni filmovi i serije. */
    private val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `vod_favorites` (`playlistId` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                    "`itemId` INTEGER NOT NULL, `name` TEXT NOT NULL, `poster` TEXT, `extension` TEXT, " +
                    "`addedAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `kind`, `itemId`), " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_vod_favorites_playlistId_kind_addedAt` " +
                    "ON `vod_favorites` (`playlistId`, `kind`, `addedAt`)",
            )
        }
    }

    /**
     * 7 → 8: oznaka „odgledano”. Ono što je već pogledano do kraja (95%) dobija oznaku odmah,
     * sa vremenom poslednjeg gledanja.
     */
    private val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE watch_progress ADD COLUMN watchedAt INTEGER")
            db.execSQL(
                "UPDATE watch_progress SET watchedAt = updatedAt " +
                    "WHERE durationMs > 0 AND positionMs * 100 >= durationMs * 95",
            )
        }
    }

    /** 8 → 9: Trakt (odgledano na nalogu i promene koje čekaju slanje). */
    private val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `trakt_watched` (`kind` TEXT NOT NULL, `tmdbId` INTEGER NOT NULL, " +
                    "`season` INTEGER NOT NULL, `episode` INTEGER NOT NULL, `watchedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`kind`, `tmdbId`, `season`, `episode`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `trakt_pending` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`playlistId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `itemId` INTEGER NOT NULL, " +
                    "`seriesId` INTEGER NOT NULL, `watched` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
            )
        }
    }

    /** 9 → 10: pozicije gledanja koje čekaju slanje na Trakt. */
    private val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `trakt_playback_pending` (`playlistId` INTEGER NOT NULL, " +
                    "`kind` TEXT NOT NULL, `itemId` INTEGER NOT NULL, `seriesId` INTEGER NOT NULL, " +
                    "`progress` REAL NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `kind`, `itemId`))",
            )
        }
    }

    /** 10 → 11: snimci kanala. */
    private val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `recordings` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`playlistId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, " +
                    "`channelName` TEXT NOT NULL, `title` TEXT NOT NULL, `path` TEXT NOT NULL, " +
                    "`startedAt` INTEGER NOT NULL, `endedAt` INTEGER, `stopAtMs` INTEGER, " +
                    "`sizeBytes` INTEGER NOT NULL, `status` TEXT NOT NULL, `error` TEXT)",
            )
        }
    }

    /** 11 → 12: oznaka da je film ili serija sklonjena iz reda „Nastavi gledanje”. */
    private val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE watch_progress ADD COLUMN dismissedAt INTEGER")
        }
    }

    /** 12 → 13: podaci o Xtream nalogu uz listu (istek i broj veza). */
    private val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE playlists ADD COLUMN accountExpiresAt INTEGER")
            db.execSQL("ALTER TABLE playlists ADD COLUMN maxConnections INTEGER")
        }
    }

    /** 13 → 14: oznaka da se kanali liste prikazuju zajedno sa drugim spojenim listama. */
    private val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE playlists ADD COLUMN merged INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** 14 → 15: spisak kanala iz vodiča i ručne veze kanala liste sa njima. */
    private val MIGRATION_14_15 = object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `epg_channels` (`playlistId` INTEGER NOT NULL, `epgKey` TEXT NOT NULL, " +
                    "`name` TEXT NOT NULL, PRIMARY KEY(`playlistId`, `epgKey`), " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `epg_links` (`playlistId` INTEGER NOT NULL, `stableKey` TEXT NOT NULL, " +
                    "`epgKey` TEXT NOT NULL, PRIMARY KEY(`playlistId`, `stableKey`), " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
        }
    }

    /** 15 → 16: liste omiljenih kanala sa imenom i kanali u njima. */
    private val MIGRATION_15_16 = object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `favorite_lists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `position` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `favorite_list_items` (`listId` INTEGER NOT NULL, " +
                    "`playlistId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`listId`, `playlistId`, `channelKey`), " +
                    "FOREIGN KEY(`listId`) REFERENCES `favorite_lists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_favorite_list_items_playlistId_channelKey` " +
                    "ON `favorite_list_items` (`playlistId`, `channelKey`)",
            )
        }
    }

    /** 16 → 17: filmovi i epizode preuzeti na telefon. */
    private val MIGRATION_16_17 = object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `downloads` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`playlistId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `itemId` INTEGER NOT NULL, `seriesId` INTEGER, " +
                    "`title` TEXT NOT NULL, `subtitle` TEXT, `poster` TEXT, `extension` TEXT NOT NULL, `path` TEXT NOT NULL, " +
                    "`sizeBytes` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL, `status` TEXT NOT NULL, `error` TEXT, " +
                    "`createdAt` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_downloads_playlistId_kind_itemId` " +
                    "ON `downloads` (`playlistId`, `kind`, `itemId`)",
            )
        }
    }

    /** 17 → 18: oznaka da je kategorija sada zaključana, da se njeni kanali ne vide bez PIN-a. */
    private val MIGRATION_17_18 = object : Migration(17, 18) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `categories` ADD COLUMN `locked` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** 18 → 19: kanali koje je korisnik sakrio. */
    private val MIGRATION_18_19 = object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `hidden_channels` (`playlistId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, " +
                    "`name` TEXT NOT NULL, `hiddenAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `channelKey`), " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
        }
    }

    /**
     * 19 → 20: spajanje lista je jedan prekidač za sve liste. Ko je do sada imao spojene bar dve
     * liste, dobija sve liste spojene; inače nijedna nije spojena. Šema se ne menja.
     */
    private val MIGRATION_19_20 = object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("UPDATE playlists SET merged = (SELECT COUNT(*) FROM playlists WHERE merged = 1) >= 2")
        }
    }

    /** 20 → 21: pojedinačno zaključani kanali, filmovi i serije (roditeljska zaštita). */
    private val MIGRATION_20_21 = object : Migration(20, 21) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `locked_items` (`playlistId` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                    "`itemKey` TEXT NOT NULL, `name` TEXT NOT NULL, `lockedAt` INTEGER NOT NULL, `active` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`playlistId`, `kind`, `itemKey`), " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
        }
    }

    /** 21 → 22: pravila za kanale (SD kad postoji HD, kanali +1, istoimeni) sklanjaju kanal iz spiskova. */
    private val MIGRATION_21_22 = object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `ruleHidden` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * 22 → 23: kvalitet i zemlja kanala se čuvaju u bazi, a filter kanala ima svoju kolonu, da se
     * primenjuje jednom naredbom umesto čitanjem svih naziva.
     */
    private val MIGRATION_22_23 = object : Migration(22, 23) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `quality` INTEGER NOT NULL DEFAULT -1")
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `country` TEXT")
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `filterHidden` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * 23 → 24: štednja mobilnih podataka. Kanal dobija ključ po kome se nalazi isti kanal u drugom
     * kvalitetu, a izmerena rezolucija i protok kanala se čuvaju u posebnoj tabeli.
     */
    private val MIGRATION_23_24 = object : Migration(23, 24) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `variantKey` TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_variantKey` ON `channels` (`variantKey`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `channel_quality` (`playlistId` INTEGER NOT NULL, `stableKey` TEXT NOT NULL, " +
                    "`width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `bitrate` INTEGER NOT NULL, " +
                    "`measuredAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `stableKey`), " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
        }
    }

    /**
     * 24 → 25: imenovane liste omiljenih postaju sekcije jedne liste „Omiljeni”. Kanal koji je bio samo u
     * imenovanoj listi upisuje se i u omiljene, a kanal koji je bio u više lista ostaje samo u prvoj od
     * njih (po redosledu lista). Ništa drugo se ne briše.
     */
    private val MIGRATION_24_25 = object : Migration(24, 25) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(SECTIONS_ADD_FAVORITES)
            db.execSQL(SECTIONS_KEEP_FIRST)
        }
    }

    /** Svaki kanal iz neke sekcije je i među omiljenima. */
    internal const val SECTIONS_ADD_FAVORITES =
        "INSERT OR IGNORE INTO `favorites` (`playlistId`, `channelKey`, `addedAt`) " +
            "SELECT `playlistId`, `channelKey`, MIN(`addedAt`) FROM `favorite_list_items` GROUP BY `playlistId`, `channelKey`"

    /** Kanal ostaje samo u prvoj sekciji u kojoj je (najmanji `position`, pa najmanji ID). */
    internal const val SECTIONS_KEEP_FIRST =
        "DELETE FROM `favorite_list_items` WHERE EXISTS (SELECT 1 FROM `favorite_list_items` o " +
            "JOIN `favorite_lists` ol ON ol.`id` = o.`listId` JOIN `favorite_lists` fl ON fl.`id` = `favorite_list_items`.`listId` " +
            "WHERE o.`playlistId` = `favorite_list_items`.`playlistId` AND o.`channelKey` = `favorite_list_items`.`channelKey` " +
            "AND (ol.`position` < fl.`position` OR (ol.`position` = fl.`position` AND ol.`id` < fl.`id`)))"

    /** 25 → 26: kad je film, odnosno epizoda, puštan na ovom uređaju (za izbor jezičke verzije u „Nastavi gledanje”). */
    private val MIGRATION_25_26 = object : Migration(25, 26) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `watch_progress` ADD COLUMN `playedHereAt` INTEGER")
        }
    }

    /** 26 → 27: broj filmova i serija liste, za karticu liste (stanje liste). */
    private val MIGRATION_26_27 = object : Migration(26, 27) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `playlists` ADD COLUMN `movieCount` INTEGER")
            db.execSQL("ALTER TABLE `playlists` ADD COLUMN `seriesCount` INTEGER")
        }
    }

    /**
     * Radio stanice (DB v28). Postojeći kanali iz kategorija „Radio” se označe odmah; Xtream oznaka za radio
     * stiže pri sledećem osvežavanju liste.
     */
    private val MIGRATION_27_28 = object : Migration(27, 28) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `radio` INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                "UPDATE `channels` SET `radio` = 1 WHERE `categoryId` IN (SELECT `id` FROM `categories` " +
                    "WHERE lower(`name`) LIKE '%radio%' OR `name` LIKE '%радио%' OR `name` LIKE '%Радио%' OR `name` LIKE '%РАДИО%')",
            )
        }
    }

    /** 28 → 29: oznake vrste emisije iz vodiča (za odeljak Sport, koji je posle uklonjen; kolona ostaje prazna). */
    private val MIGRATION_28_29 = object : Migration(28, 29) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `epg_programs` ADD COLUMN `category` TEXT")
        }
    }

    /**
     * 29 → 30: TMDB ID i godina uz omiljeni film ili seriju, da bi omiljeni važili u svim listama. Postojeći
     * omiljeni ostaju; podaci se dopune kad se njihova lista sledeći put otvori.
     */
    private val MIGRATION_29_30 = object : Migration(29, 30) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `vod_favorites` ADD COLUMN `tmdbId` INTEGER")
            db.execSQL("ALTER TABLE `vod_favorites` ADD COLUMN `year` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * 30 → 31: spiskovi filmova i serija u bazi (ranije u fajlovima i u memoriji). Tabela je na početku
     * prazna; puni se kad spisak sledeći put stigne sa servera ili iz sačuvanog fajla. Kanali dobijaju
     * naziv sređen za pretragu.
     */
    private val MIGRATION_30_31 = object : Migration(30, 31) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(VodItemsSql.CREATE_TABLE)
            VodItemsSql.CREATE_INDICES.forEach(db::execSQL)
            // Naziv kanala za pretragu; postojeće kanale popuni ChannelSearchBackfill posle pokretanja.
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `searchName` TEXT NOT NULL DEFAULT ''")
            // Vidljivost kanala u kolonama, sa okidačima koji je održavaju (vidi ChannelVisibilitySql).
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `userHidden` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `channels` ADD COLUMN `categoryFlags` INTEGER NOT NULL DEFAULT 0")
            ChannelVisibilitySql.TRIGGERS.forEach(db::execSQL)
            db.execSQL(ChannelVisibilitySql.FILL_ALL)
        }
    }

    /** Pomoćna tabela za preuzimanje vodiča bez dugih transakcija (vidi EpgImportEntity). */
    private val MIGRATION_31_32 = object : Migration(31, 32) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(EpgImportSql.CREATE_TABLE)
        }
    }

    /**
     * Širi indeksi za pretragu: pretraga filmova i serija čita samo indeks (ID, kategorija, sređen naziv), a
     * pretraga emisija samo indeks sa naslovom i krajem, umesto celih redova sa posterima i opisima. Na
     * projektoru je pretraga trajala 7-12 s (11. 12. 2026). Indeksi se prave jednom, pri prvom pokretanju.
     */
    private val MIGRATION_32_33 = object : Migration(32, 33) {
        override fun migrate(db: SupportSQLiteDatabase) {
            SearchIndexSql.DROP.forEach(db::execSQL)
            SearchIndexSql.CREATE.forEach(db::execSQL)
        }
    }

    /**
     * Indeks reči za pretragu filmova i serija (vidi VodSearchFtsEntity). Pravi se prazan, a postojeće redove
     * upiše VodSearchIndex u pozadini, da prvo pokretanje posle ažuriranja ne čeka.
     */
    private val MIGRATION_33_34 = object : Migration(33, 34) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(VodSearchSql.CREATE_TABLE)
            VodSearchSql.TRIGGERS.forEach(db::execSQL)
        }
    }

    /** Kratki upisi velikih spiskova: dva skupa filmova/serija i pomoćne tabele za učitavanje kanala. */
    private val MIGRATION_34_35 = object : Migration(34, 35) {
        override fun migrate(db: SupportSQLiteDatabase) {
            ShortWritesSql.CREATE.forEach(db::execSQL)
        }
    }

    val ALL: Array<Migration> = arrayOf(
        MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
        MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17,
        MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22,
        MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26,
        MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32,
        MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35,
    )
}

/**
 * Kolone `channels.userHidden` i `channels.categoryFlags` prate sakrivene kanale, zaključavanje i stanje
 * kategorija kroz okidače u bazi. Spiskovi kanala su ranije za svaki kanal proveravali još četiri tabele;
 * sa 300.000 kanala samo brojanje za „Sve kanale” trajalo je više od sekunde i na brzom uređaju.
 * Okidači se prave u migraciji i pri svakom otvaranju baze (`IF NOT EXISTS`), pa postoje i u novoj bazi.
 */
internal object ChannelVisibilitySql {
    private const val USER_HIDDEN =
        "(EXISTS(SELECT 1 FROM hidden_channels h WHERE h.playlistId = channels.playlistId AND h.channelKey = channels.stableKey) " +
            "OR EXISTS(SELECT 1 FROM locked_items l WHERE l.playlistId = channels.playlistId AND l.kind = 'channel' " +
            "AND l.itemKey = channels.stableKey AND l.active = 1))"

    private const val CATEGORY_FLAGS =
        "COALESCE((SELECT k.hidden + 2 * k.locked FROM categories k WHERE k.id = channels.categoryId), 0)"

    private fun userHiddenOf(playlistId: String, key: String) =
        "UPDATE channels SET userHidden = $USER_HIDDEN WHERE playlistId = $playlistId AND stableKey = $key;"

    /** Popunjava obe kolone za sve kanale (posle migracije). */
    const val FILL_ALL = "UPDATE channels SET userHidden = $USER_HIDDEN, categoryFlags = $CATEGORY_FLAGS"

    val TRIGGERS = listOf(
        // Kanal se pri uvozu upisuje sa nulama; menja se samo kad je zaista sakriven ili u takvoj kategoriji.
        "CREATE TRIGGER IF NOT EXISTS channels_visibility_insert AFTER INSERT ON channels " +
            "WHEN EXISTS(SELECT 1 FROM hidden_channels h WHERE h.playlistId = NEW.playlistId AND h.channelKey = NEW.stableKey) " +
            "OR EXISTS(SELECT 1 FROM locked_items l WHERE l.playlistId = NEW.playlistId AND l.kind = 'channel' " +
            "AND l.itemKey = NEW.stableKey AND l.active = 1) " +
            "OR EXISTS(SELECT 1 FROM categories k WHERE k.id = NEW.categoryId AND (k.hidden = 1 OR k.locked = 1)) BEGIN " +
            "UPDATE channels SET userHidden = $USER_HIDDEN, categoryFlags = $CATEGORY_FLAGS WHERE id = NEW.id; END",
        "CREATE TRIGGER IF NOT EXISTS hidden_channels_visibility_insert AFTER INSERT ON hidden_channels BEGIN " +
            userHiddenOf("NEW.playlistId", "NEW.channelKey") + " END",
        "CREATE TRIGGER IF NOT EXISTS hidden_channels_visibility_delete AFTER DELETE ON hidden_channels BEGIN " +
            userHiddenOf("OLD.playlistId", "OLD.channelKey") + " END",
        "CREATE TRIGGER IF NOT EXISTS locked_items_visibility_insert AFTER INSERT ON locked_items " +
            "WHEN NEW.kind = 'channel' BEGIN " + userHiddenOf("NEW.playlistId", "NEW.itemKey") + " END",
        "CREATE TRIGGER IF NOT EXISTS locked_items_visibility_update AFTER UPDATE ON locked_items " +
            "WHEN (NEW.kind = 'channel' OR OLD.kind = 'channel') AND (OLD.active != NEW.active OR OLD.itemKey != NEW.itemKey) BEGIN " + userHiddenOf("OLD.playlistId", "OLD.itemKey") +
            " " + userHiddenOf("NEW.playlistId", "NEW.itemKey") + " END",
        "CREATE TRIGGER IF NOT EXISTS locked_items_visibility_delete AFTER DELETE ON locked_items " +
            "WHEN OLD.kind = 'channel' BEGIN " + userHiddenOf("OLD.playlistId", "OLD.itemKey") + " END",
        "CREATE TRIGGER IF NOT EXISTS categories_visibility_insert AFTER INSERT ON categories BEGIN " +
            "UPDATE channels SET categoryFlags = NEW.hidden + 2 * NEW.locked WHERE playlistId = NEW.playlistId AND categoryId = NEW.id; END",
        // Samo kad se promeni ono od čega vidljivost zavisi (ne pri raspoređivanju kategorija).
        "CREATE TRIGGER IF NOT EXISTS categories_visibility_update AFTER UPDATE ON categories " +
            "WHEN OLD.hidden != NEW.hidden OR OLD.locked != NEW.locked OR OLD.id != NEW.id BEGIN " +
            "UPDATE channels SET categoryFlags = 0 WHERE playlistId = OLD.playlistId AND categoryId = OLD.id AND OLD.id != NEW.id; " +
            "UPDATE channels SET categoryFlags = NEW.hidden + 2 * NEW.locked WHERE playlistId = NEW.playlistId AND categoryId = NEW.id; END",
        "CREATE TRIGGER IF NOT EXISTS categories_visibility_delete AFTER DELETE ON categories BEGIN " +
            "UPDATE channels SET categoryFlags = 0 WHERE playlistId = OLD.playlistId AND categoryId = OLD.id; END",
    )
}

/** SQL za tabelu `epg_import` tačno kakvu je Room pravi za [EpgImportEntity]. */
internal object EpgImportSql {
    const val CREATE_TABLE =
        "CREATE TABLE IF NOT EXISTS `epg_import` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`playlistId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, `startMs` INTEGER NOT NULL, " +
            "`stopMs` INTEGER NOT NULL, `title` TEXT NOT NULL, `description` TEXT, `generation` INTEGER NOT NULL)"
}

/** SQL za tabelu `vod_items` tačno kakvu je Room pravi za [VodItemEntity] (proverava se pri otvaranju baze). */
internal object VodItemsSql {
    const val CREATE_TABLE =
        "CREATE TABLE IF NOT EXISTS `vod_items` (`playlistId` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
            "`itemId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `name` TEXT NOT NULL, `poster` TEXT, " +
            "`rating` TEXT, `ratingValue` REAL NOT NULL, `extension` TEXT, `tmdbId` INTEGER, `added` INTEGER NOT NULL, " +
            "`year` INTEGER NOT NULL, `categoryId` TEXT, `searchName` TEXT NOT NULL, `nameKey` TEXT NOT NULL, " +
            "`ultraHd` INTEGER NOT NULL, `language` TEXT, `groupKey` TEXT NOT NULL, " +
            "PRIMARY KEY(`playlistId`, `kind`, `itemId`), " +
            "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"

    val CREATE_INDICES = listOf(
        "CREATE INDEX IF NOT EXISTS `index_vod_items_playlistId_kind_categoryId_position` ON `vod_items` (`playlistId`, `kind`, `categoryId`, `position`)",
        // Bila je na (`playlistId`, `kind`, `position`); od verzije 33 je šira, vidi SearchIndexSql.
        SearchIndexSql.VOD_POSITION,
        "CREATE INDEX IF NOT EXISTS `index_vod_items_playlistId_kind_added` ON `vod_items` (`playlistId`, `kind`, `added`)",
        "CREATE INDEX IF NOT EXISTS `index_vod_items_playlistId_kind_groupKey` ON `vod_items` (`playlistId`, `kind`, `groupKey`)",
        "CREATE INDEX IF NOT EXISTS `index_vod_items_playlistId_kind_tmdbId` ON `vod_items` (`playlistId`, `kind`, `tmdbId`)",
        "CREATE INDEX IF NOT EXISTS `index_vod_items_playlistId_kind_nameKey` ON `vod_items` (`playlistId`, `kind`, `nameKey`)",
    )
}

/** Indeksi za pretragu iz verzije baze 33 (vidi MIGRATION_32_33); moraju da budu isti kao oni koje pravi Room. */
internal object SearchIndexSql {
    const val VOD_POSITION =
        "CREATE INDEX IF NOT EXISTS `index_vod_items_playlistId_kind_position_itemId_categoryId_searchName` " +
            "ON `vod_items` (`playlistId`, `kind`, `position`, `itemId`, `categoryId`, `searchName`)"

    const val EPG_CHANNEL =
        "CREATE INDEX IF NOT EXISTS `index_epg_programs_playlistId_channelKey_startMs_stopMs_title` " +
            "ON `epg_programs` (`playlistId`, `channelKey`, `startMs`, `stopMs`, `title`)"

    val DROP = listOf(
        "DROP INDEX IF EXISTS `index_vod_items_playlistId_kind_position`",
        "DROP INDEX IF EXISTS `index_epg_programs_playlistId_channelKey_startMs`",
    )

    val CREATE = listOf(VOD_POSITION, EPG_CHANNEL)
}

/** Indeks reči iz verzije baze 34 (vidi MIGRATION_33_34); mora da bude isti kao onaj koji pravi Room. */
internal object VodSearchSql {
    const val CREATE_TABLE =
        "CREATE VIRTUAL TABLE IF NOT EXISTS `vod_search` USING FTS4(`searchName` TEXT NOT NULL, content=`vod_items`)"

    val TRIGGERS = listOf(
        "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_vod_search_BEFORE_UPDATE BEFORE UPDATE ON `vod_items` " +
            "BEGIN DELETE FROM `vod_search` WHERE `docid`=OLD.`rowid`; END",
        "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_vod_search_BEFORE_DELETE BEFORE DELETE ON `vod_items` " +
            "BEGIN DELETE FROM `vod_search` WHERE `docid`=OLD.`rowid`; END",
        "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_vod_search_AFTER_UPDATE AFTER UPDATE ON `vod_items` " +
            "BEGIN INSERT INTO `vod_search`(`docid`, `searchName`) VALUES (NEW.`rowid`, NEW.`searchName`); END",
        "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_vod_search_AFTER_INSERT AFTER INSERT ON `vod_items` " +
            "BEGIN INSERT INTO `vod_search`(`docid`, `searchName`) VALUES (NEW.`rowid`, NEW.`searchName`); END",
    )
}

/** Tabele iz verzije baze 35 (vidi MIGRATION_34_35); moraju da budu iste kao one koje pravi Room. */
internal object ShortWritesSql {
    const val VOD_SLOTS =
        "CREATE TABLE IF NOT EXISTS `vod_slots` (`playlistId` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
            "`active` TEXT NOT NULL, PRIMARY KEY(`playlistId`, `kind`), " +
            "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"

    const val CHANNEL_IMPORT =
        "CREATE TABLE IF NOT EXISTS `channel_import` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`importId` INTEGER NOT NULL, `categoryOrdinal` INTEGER, `name` TEXT NOT NULL, `logo` TEXT, " +
            "`streamUrl` TEXT, `xtreamStreamId` INTEGER, `tvgId` TEXT, `tvgName` TEXT, `number` INTEGER, " +
            "`catchupType` TEXT, `catchupSource` TEXT, `catchupDays` INTEGER, `userAgent` TEXT, `referrer` TEXT, " +
            "`sortOrder` INTEGER NOT NULL, `stableKey` TEXT NOT NULL, `epgKey` TEXT, `quality` INTEGER NOT NULL, " +
            "`country` TEXT, `filterHidden` INTEGER NOT NULL, `variantKey` TEXT, `radio` INTEGER NOT NULL, " +
            "`searchName` TEXT NOT NULL)"

    const val CHANNEL_IMPORT_INDEX =
        "CREATE INDEX IF NOT EXISTS `index_channel_import_importId` ON `channel_import` (`importId`)"

    const val CHANNEL_IMPORT_CATEGORIES =
        "CREATE TABLE IF NOT EXISTS `channel_import_categories` (`importId` INTEGER NOT NULL, " +
            "`ordinal` INTEGER NOT NULL, `categoryId` INTEGER NOT NULL, PRIMARY KEY(`importId`, `ordinal`))"

    val CREATE = listOf(VOD_SLOTS, CHANNEL_IMPORT, CHANNEL_IMPORT_INDEX, CHANNEL_IMPORT_CATEGORIES)
}
