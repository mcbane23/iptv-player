package com.bane23.iptvplayer.domain

data class Category(
    val id: Long,
    val name: String,
    val channelCount: Int,
    val hidden: Boolean = false,
    /** Lista kojoj kategorija pripada (kod spojenih lista to ne mora biti aktivna). */
    val playlistId: Long = 0,
    /** Kategorija je sada zaključana: kanali joj se ne vide dok se ne unese PIN. */
    val locked: Boolean = false,
)

/**
 * Posebne grupe kanala koje nisu kategorije iz liste. Koriste se na mestu ID-ja kategorije
 * (pravi ID-jevi su uvek pozitivni).
 */
object ChannelGroups {
    const val FAVORITES = -1L
    const val RECENT = -2L

    /** „Svi kanali”: u upitima je to kategorija null, a u izboru na ekranu ova vrednost. */
    const val ALL = 0L

    /** Imenovane liste omiljenih zauzimaju vrednosti ispod ove: lista sa ID-jem 1 je grupa -101. */
    private const val LIST_BASE = -100L

    fun isVirtual(categoryId: Long?): Boolean = categoryId != null && categoryId < 0

    /** Grupa koja stoji za imenovanu listu omiljenih [listId]. */
    fun favoriteList(listId: Long): Long = LIST_BASE - listId

    /** ID imenovane liste omiljenih koju grupa [groupId] predstavlja, ili null ako nije takva grupa. */
    fun favoriteListId(groupId: Long?): Long? = groupId?.takeIf { it < LIST_BASE }?.let { LIST_BASE - it }
}

/** Sekcija omiljenih kanala kojoj je korisnik dao ime („Sport”, „Formula 1”). */
data class FavoriteList(val id: Long, val name: String, val channelCount: Int) {
    /** Vrednost kojom se samo ova sekcija bira na mestu kategorije (npr. u izboru za više kanala). */
    val groupId: Long get() = ChannelGroups.favoriteList(id)
}

/**
 * Raspored spiska „Omiljeni”: prvo [unsorted] kanala bez sekcije, pa sekcije redom, svaka sa svojim
 * brojem kanala.
 */
data class FavoriteSections(val unsorted: Int = 0, val sections: List<FavoriteList> = emptyList()) {
    /** Mesto prvog kanala sekcije [sectionId] u spisku „Omiljeni”, ili null kad je sekcija prazna. */
    fun start(sectionId: Long): Int? {
        var index = unsorted
        for (section in sections) {
            if (section.id == sectionId) return index.takeIf { section.channelCount > 0 }
            index += section.channelCount
        }
        return null
    }

    /** Sekcija kojoj pripada kanal na mestu [index] u spisku „Omiljeni”, ili null (bez sekcije). */
    fun sectionAt(index: Int): FavoriteList? {
        if (index < unsorted) return null
        var end = unsorted
        for (section in sections) {
            end += section.channelCount
            if (index < end) return section
        }
        return null
    }

    /** Mesta prvih kanala svih sekcija koje nisu prazne, redom (bez sekcije, ako takvih kanala ima, je 0). */
    fun starts(): List<Int> = buildList {
        if (unsorted > 0) add(0)
        var index = unsorted
        for (section in sections) {
            if (section.channelCount > 0) add(index)
            index += section.channelCount
        }
    }
}

data class Channel(
    val id: Long,
    val playlistId: Long,
    val categoryId: Long?,
    val name: String,
    val logo: String?,
    val number: Int?,
    /** Redosled u listi; služi za prelazak na sledeći i prethodni kanal. */
    val sortOrder: Int,
    val favorite: Boolean = false,
    /** Naslov emisije koja je trenutno na programu, ako vodič postoji. */
    val nowTitle: String? = null,
    /** Početak i kraj te emisije (ms), za traku koliko je odmakla. */
    val nowStartMs: Long? = null,
    val nowStopMs: Long? = null,
    /** Koliko dana unazad kanal ima arhivu (catch-up), ili null ako je nema. */
    val archiveDays: Int? = null,
    /** Ključ kanala koji ostaje isti i posle osvežavanja liste. */
    val stableKey: String = "",
    /** Sekcija omiljenih u kojoj je kanal; popunjena samo u spisku „Omiljeni”, inače null. */
    val favoriteSection: Long? = null,
    /** Naslov emisije posle tekuće; popunjen samo za red „Šta je sada na TV-u” na „Početnoj”. */
    val nextTitle: String? = null,
) {
    /** Koliki deo tekuće emisije je prošao u trenutku [nowMs] (0 do 1), ili null bez vodiča. */
    fun nowProgress(nowMs: Long): Float? {
        val start = nowStartMs ?: return null
        val stop = nowStopMs ?: return null
        if (stop <= start) return null
        return ((nowMs - start).toFloat() / (stop - start)).coerceIn(0f, 1f)
    }
}

/** Emisija iz TV vodiča. */
data class Program(
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String?,
)

/**
 * Emisija koja je prošla i može da se pogleda iz arhive. [startToken] je početak po satu Xtream
 * servera, potreban za link arhive; za M3U liste je null.
 */
data class ArchiveProgram(
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String?,
    val startToken: String? = null,
)

/** Šta je na kanalu sada i šta sledi. */
data class NowNext(val now: Program? = null, val next: Program? = null)

/**
 * Sada i sledeće iz emisija koje se još nisu završile ([upcoming], po početku). Kad se emisije u vodiču
 * preklapaju, „sada” je ona koja je poslednja počela, a „sledeće” prva koja počinje posle [nowMs]; nikad
 * emisija koja je već počela.
 */
fun nowNextOf(upcoming: List<Program>, nowMs: Long): NowNext = NowNext(
    now = upcoming.filter { it.startMs <= nowMs && it.stopMs > nowMs }.maxByOrNull { it.startMs },
    next = upcoming.filter { it.startMs > nowMs }.minByOrNull { it.startMs },
)

/** Sve što plejeru treba da pusti kanal. */
data class StreamSource(
    /** Adrese koje se probaju redom (npr. Xtream `.ts`, pa `.m3u8`). */
    val urls: List<String>,
    val userAgent: String?,
    val referrer: String?,
)
