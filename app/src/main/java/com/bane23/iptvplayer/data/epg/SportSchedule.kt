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

/** Pravi spisak utakmica od emisija iz vodiča: prepoznaje utakmice i spaja istu utakmicu sa više kanala. */
object SportSchedule {

    /** [rows] su poređani po početku pa po redosledu kanala, kako ih daje baza; redosled se čuva. */
    fun events(rows: List<SportRow>): List<SportEvent> {
        val byKey = LinkedHashMap<String, Pair<SportInfo, MutableList<SportRow>>>()
        for (row in rows) {
            val info = SportMatch.parse(row.title, row.description, row.epgCategory, row.channelName, row.categoryName) ?: continue
            val key = SportMatch.sameMatchKey(info, row.startMs)
            val entry = byKey.getOrPut(key) { info to ArrayList(1) }
            // Isti kanal iz spojene liste (isti naziv) se ne ponavlja.
            if (entry.second.none { it.channelName == row.channelName }) entry.second.add(row)
        }
        return byKey.values.map { (info, sources) ->
            val first = sources.first()
            SportEvent(
                info = info,
                startMs = first.startMs,
                stopMs = sources.maxOf { it.stopMs },
                channels = sources.map { SportChannel(it.channelId, it.channelName, it.logo, it.playlistId, it.stableKey) },
            )
        }.sortedBy { it.startMs }
    }
}
