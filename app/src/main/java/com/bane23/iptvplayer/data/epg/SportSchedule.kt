package com.bane23.iptvplayer.data.epg

import com.bane23.iptvplayer.data.db.SportRow

/** Kanal liste na kom se utakmica prenosi. */
data class SportChannel(
    val channelId: Long,
    val name: String,
    val logo: String?,
    val playlistId: Long,
    val stableKey: String,
)

/** Utakmica iz vodiča sa svim kanalima liste koji je prenose (prvi je onaj koji se pušta). */
data class SportEvent(
    val info: SportInfo,
    val startMs: Long,
    val stopMs: Long,
    val channels: List<SportChannel>,
) {
    val channel: SportChannel get() = channels.first()

    /** Ključ podsetnika za ovu utakmicu na kanalu [on] (isti oblik kao u vodiču). */
    fun reminderKey(on: SportChannel = channel): String = "${on.playlistId}|${on.stableKey}|$startMs"

    fun isLive(now: Long): Boolean = now in startMs until stopMs
}

/**
 * Pravi spisak utakmica od emisija iz vodiča: prepoznaje utakmice, spaja istu utakmicu sa više kanala i
 * preskače reprize.
 *
 * Ista utakmica (isti par ekipa) čija se emitovanja preklapaju je jedan prenos, i kad kanali počinju
 * nekoliko minuta jedan posle drugog (20:25 i 20:30). Kasnije emitovanje koje počinje posle kraja prvog je
 * repriza i ne prikazuje se. Zato [rows] treba da obuhvate i emisije koje su se nedavno završile, da se
 * repriza prepozna i kad je prenos uživo već prošao.
 */
object SportSchedule {

    /** [rows] su poređani po početku pa po redosledu kanala; vraća utakmice koje se završavaju posle [now]. */
    fun events(rows: List<SportRow>, now: Long): List<SportEvent> {
        val byMatch = LinkedHashMap<String, MutableList<Pair<SportInfo, SportRow>>>()
        for (row in rows) {
            val info = SportMatch.parse(row.title, row.description, row.epgCategory, row.channelName, row.categoryName) ?: continue
            byMatch.getOrPut(SportMatch.sameMatchKey(info)) { ArrayList(1) }.add(info to row)
        }
        val events = ArrayList<SportEvent>()
        for (airings in byMatch.values) {
            val sorted = airings.sortedBy { it.second.startMs }
            // Prvi prenos: sva emitovanja koja počinju pre nego što se prethodna završe.
            val first = ArrayList<Pair<SportInfo, SportRow>>()
            var end = Long.MIN_VALUE
            for (airing in sorted) {
                if (first.isNotEmpty() && airing.second.startMs >= end) break
                first.add(airing)
                end = maxOf(end, airing.second.stopMs)
            }
            if (end <= now) continue
            val sources = ArrayList<SportRow>()
            for ((_, row) in first) {
                // Isti kanal (isti naziv, npr. iz spojene liste ili dupli red u vodiču) se ne ponavlja.
                if (sources.none { it.channelName == row.channelName }) sources.add(row)
            }
            // Najpotpuniji opis (sa takmičenjem i pravim sportom) ima prednost.
            val info = first.map { it.first }.maxByOrNull { score(it) } ?: continue
            events.add(
                SportEvent(
                    info = info,
                    startMs = sources.first().startMs,
                    // Kraj prvog kanala, ne najdužeg bloka, da oznaka UŽIVO ne ostane predugo.
                    stopMs = sources.first().stopMs,
                    channels = sources.map { SportChannel(it.channelId, it.channelName, it.logo, it.playlistId, it.stableKey) },
                ),
            )
        }
        return events.sortedBy { it.startMs }
    }

    private fun score(info: SportInfo): Int =
        (if (info.kind != SportKind.OTHER) 2 else 0) + (if (info.competition != null) 1 else 0)
}
