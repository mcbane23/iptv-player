package com.bane23.iptvplayer.data.epg

import java.util.Locale

/** Vrsta sporta za čipove u odeljku Sport. */
enum class SportKind { FOOTBALL, BASKETBALL, TENNIS, VOLLEYBALL, HANDBALL, WATER_POLO, HOCKEY, OTHER }

/** Utakmica prepoznata u emisiji iz vodiča. */
data class SportInfo(
    /** „Tim A – Tim B”, bez oznaka kao što su „(U)” i „UŽIVO”. */
    val match: String,
    /** Takmičenje ili kolo, kad ga vodič navodi (npr. „Liga šampiona”). */
    val competition: String?,
    val kind: SportKind,
)

/**
 * Prepoznaje utakmice u TV vodiču liste, bez spoljnog servisa. Utakmica je emisija sa nazivom oblika
 * „Tim A – Tim B” (ili „A vs B”) na sportskom kanalu, ili na bilo kom kanalu kad vodič, odnosno sam naziv,
 * kaže da je sport. Reprize, najave, studiji i sažeci se preskaču.
 */
object SportMatch {

    /** Kanal (po nazivu ili kategoriji liste) je sportski: „Arena Sport 1”, „Sport Klub”, „Eurosport”, „Gama Tenis”... */
    fun isSportChannel(channelName: String, categoryName: String?): Boolean =
        isSportName(channelName.lower()) || (categoryName != null && isSportName(categoryName.lower()))

    /** „Gama Sport”, „Arena 2”, a i kanal nazvan po sportu („Gama Tenis”). */
    private fun isSportName(text: String): Boolean = SPORT_CHANNEL.containsMatchIn(text) || kindIn(text) != null

    /** Oznaka vrste emisije iz vodiča govori da je sport („Sport”, „Sports”, „Fudbal”...). */
    fun isSportCategory(category: String?): Boolean {
        if (category.isNullOrBlank()) return false
        val text = category.lower()
        return SPORT_WORD.containsMatchIn(text) || kindIn(text) != null
    }

    /**
     * Utakmica iz emisije, ili null kad emisija nije utakmica. [epgCategory] su oznake vrste emisije iz
     * vodiča, a [categoryName] kategorija kanala u listi.
     */
    fun parse(
        title: String,
        description: String?,
        epgCategory: String?,
        channelName: String,
        categoryName: String?,
    ): SportInfo? {
        val lowerTitle = title.lower()
        if (SKIP.containsMatchIn(lowerTitle)) return null
        val clean = MARKERS.replace(title, " ").replace(SPACES, " ").trim().trim(':', '|', '-', '–', '—', ' ')
        // „Fudbal: Liga šampiona: Real – Bayern” → oznake „Fudbal”, „Liga šampiona” i sama utakmica.
        val segments = clean.split(LABEL_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
        val matchIndex = segments.indexOfLast { SEPARATOR.containsMatchIn(it) }
        if (matchIndex < 0) return null
        val labels = segments.filterIndexed { index, _ -> index != matchIndex }
        var matchText = segments[matchIndex]
        // Dodatak u zagradi ili posle zareza („(1. kolo)”, „, polufinale”) ide uz takmičenje.
        var extra: String? = null
        PAREN_TAIL.find(matchText)?.let { found ->
            extra = found.groupValues[1].trim()
            matchText = matchText.substring(0, found.range.first).trim()
        }
        val sides = matchText.split(SEPARATOR)
        if (sides.size != 2) return null
        val home = sides[0].trim()
        var away = sides[1].trim()
        val comma = away.indexOf(", ")
        if (comma > 0) {
            extra = listOfNotNull(away.substring(comma + 2).trim().takeIf { it.isNotEmpty() }, extra).joinToString(", ")
            away = away.substring(0, comma).trim()
        }
        if (!isTeam(home) || !isTeam(away)) return null

        val labelText = labels.joinToString(" ").lower()
        val sportChannel = isSportChannel(channelName, categoryName)
        val sportCategory = isSportCategory(epgCategory)
        val ownKind = kindIn(labelText) ?: kindIn(epgCategory?.lower().orEmpty())
        if (!sportChannel && !sportCategory && ownKind == null) return null
        val kind = ownKind
            ?: kindIn(channelName.lower())
            ?: kindIn(description?.take(DESCRIPTION_SCAN)?.lower().orEmpty())
            ?: categoryName?.let { kindIn(it.lower()) }
            ?: SportKind.OTHER
        // Oznaka koja je samo naziv sporta („Fudbal”) nije takmičenje.
        val competition = labels.firstOrNull { !isOnlySport(it) } ?: extra?.takeIf { it.isNotEmpty() }
        return SportInfo(match = "$home – $away", competition = competition, kind = kind)
    }

    /** Ključ za spajanje iste utakmice sa više kanala (HD, SD, druga lista). */
    fun sameMatchKey(info: SportInfo, startMs: Long): String =
        info.match.lower().filter { it.isLetterOrDigit() } + "|" + startMs

    private fun isTeam(side: String): Boolean {
        if (side.length < 2 || side.length > MAX_TEAM) return false
        if (side.split(' ').size > MAX_TEAM_WORDS) return false
        if (side.none { it.isLetter() }) return false
        val lower = side.lower()
        return !NOT_TEAM.containsMatchIn(lower) && !isOnlySport(side)
    }

    private fun isOnlySport(label: String): Boolean {
        val lower = label.lower().trim()
        return SPORT_ONLY.matches(lower)
    }

    private fun kindIn(text: String): SportKind? {
        if (text.isEmpty()) return null
        return KINDS.firstOrNull { (_, pattern) -> pattern.containsMatchIn(text) }?.first
    }

    private fun String.lower() = lowercase(Locale.ROOT)

    private const val MAX_TEAM = 40
    private const val MAX_TEAM_WORDS = 6
    private const val DESCRIPTION_SCAN = 300

    private val SPACES = Regex("\\s+")

    /** Razdvaja dve ekipe: „ - ”, „ – ”, „ — ”, „ vs ”, „ vs. ”, „ v ”. */
    private val SEPARATOR = Regex("\\s+(?:-|–|—|vs\\.?|v)\\s+", RegexOption.IGNORE_CASE)

    /** Razdvaja oznake od utakmice: „Fudbal: ...”, „Liga | ...”. */
    private val LABEL_SPLIT = Regex(":\\s+|\\s+\\|\\s+")

    private val PAREN_TAIL = Regex("\\(([^()]*)\\)\\s*$")

    /** Oznake uživo prenosa koje se brišu iz naziva. */
    private val MARKERS = Regex(
        "\\((?:u|uživo|uzivo|live|direkt|direct|у|уживо)\\)|\\b(?:uživo|uzivo|live)\\b|уживо",
        RegexOption.IGNORE_CASE,
    )

    /** Emisije koje nisu prenos utakmice: reprize, snimci, najave, studiji, sažeci. */
    private val SKIP = Regex(
        "\\((?:r|rpt|rep|snimak|реприза)\\)|repriza|reprise|snimak|replay|re-run|rerun|highlights|" +
            "sažetak|sazetak|pregled|najava|preview|studio|magazin|magazine|intervju|interview|" +
            "pre utakmice|posle utakmice|pre meča|posle meča|реприза|снимак|сажетак|преглед|најава|студио|магазин",
    )

    /** Strana „utakmice” koja nije ekipa: epizode, sezone, takmičenja, emisije. */
    private val NOT_TEAM = Regex(
        "\\bepizoda\\b|\\bepisode\\b|\\bep\\.|\\bdeo\\b|\\bdio\\b|\\bpart\\b|\\bsezona\\b|\\bseason\\b|\\bserija\\b|" +
            "\\bs\\d+\\s*e\\d+\\b|^\\d+\\s*[:.]\\s*\\d+$|\\bliga\\b|\\bleague\\b|\\bkup\\b|\\bcup\\b|\\bturnir\\b|" +
            "\\btournament\\b|\\bprvenstvo\\b|\\bchampionship\\b|\\bvesti\\b|\\bnews\\b|\\bdnevnik\\b|епизода|сезона|лига|куп",
    )

    private val SPORT_WORD = Regex("sport|спорт|deporte|esporte")

    private val SPORT_CHANNEL = Regex(
        "sport|спорт|\\barena\\b|арена|\\bespn|\\bdazn\\b|\\bbein\\b|\\bsk\\s?\\d|\\bnba\\b|\\bnfl\\b|\\bnhl\\b|\\bmlb\\b|setanta",
    )

    private val KINDS: List<Pair<SportKind, Regex>> = listOf(
        SportKind.WATER_POLO to Regex("vaterpolo|water ?polo|ватерполо"),
        SportKind.BASKETBALL to Regex(
            "košark|kosark|basket|кошарк|\\bnba\\b|euroleague|evroliga|eurocup|\\baba\\b|евролига",
        ),
        SportKind.TENNIS to Regex("\\btenis|\\btennis|тенис|\\batp\\b|\\bwta\\b|wimbledon|roland garros|davis cup|dejvis kup"),
        SportKind.VOLLEYBALL to Regex("odbojk|volleyball|volley|одбојк"),
        SportKind.HANDBALL to Regex("rukomet|handball|\\behf\\b|рукомет"),
        SportKind.HOCKEY to Regex("hokej|hockey|\\bnhl\\b|хокеј"),
        SportKind.FOOTBALL to Regex(
            "fudbal|football|soccer|nogomet|futbol|fussball|fußball|calcio|фудбал|premier league|premijer liga|" +
                "\\bla liga\\b|\\bserie a\\b|bundesliga|ligue 1|champions league|liga šampiona|liga sampiona|europa league|" +
                "liga evrope|conference league|liga konferencija|лига шампиона",
        ),
    )

    /** Oznaka koja je samo naziv sporta ili reč „sport”. */
    private val SPORT_ONLY = Regex(
        "(?:sport|sports|спорт|fudbal|football|soccer|nogomet|фудбал|košarka|kosarka|basketball|кошарка|tenis|tennis|тенис|" +
            "odbojka|volleyball|одбојка|rukomet|handball|рукомет|vaterpolo|water polo|ватерполо|hokej|hockey|хокеј)",
    )
}
