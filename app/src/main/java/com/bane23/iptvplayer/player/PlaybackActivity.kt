package com.bane23.iptvplayer.player

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * Da li neki plejer u aplikaciji upravo drži vezu sa provajderom. Po ovome preuzimanje zna kad da
 * stane: mnogi nalozi dozvoljavaju samo jednu vezu, pa bi preuzimanje prekinulo gledanje.
 */
object PlaybackActivity {
    private val owners = MutableStateFlow<Set<Any>>(emptySet())

    val playing: Flow<Boolean> = owners.map { it.isNotEmpty() }.distinctUntilChanged()

    /** Da li pušta neko drugi osim [owner] (npr. plejer, dok [owner] u pozadini meri kvalitet kanala). */
    fun others(owner: Any): Flow<Boolean> = owners.map { set -> set.any { it !== owner } }.distinctUntilChanged()

    fun set(owner: Any, active: Boolean) {
        owners.update { if (active) it + owner else it - owner }
    }

    private val watchers = MutableStateFlow<Set<Any>>(emptySet())

    /**
     * Da li se upravo gleda u punom plejeru (film, epizoda, kanal; ne mali pregled kanala). Teški poslovi
     * u pozadini (osvežavanje vodiča i lista) za to vreme čekaju: na slabom TV-u su punili memoriju, pa je
     * gledanje seckalo (projektor, Bane, 10. 12. 2026).
     */
    val watching: Flow<Boolean> = watchers.map { it.isNotEmpty() }.distinctUntilChanged()

    fun setWatching(owner: Any, active: Boolean) {
        watchers.update { if (active) it + owner else it - owner }
    }
}
