package com.bane23.iptvplayer.ui.common.multiview

import androidx.lifecycle.ViewModel
import com.bane23.iptvplayer.domain.Channel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kanali u prikazu više kanala, zapamćeni dok je aplikacija otvorena: multi se posle izlaska otvara
 * sa istim kanalima, a „Dodaj u multi” iz menija kanala u Uživo stavlja kanal u slobodno polje.
 */
@Singleton
class MultiViewSession @Inject constructor() {
    /** Kanal po polju; dužina je uvek [MultiViewViewModel.MAX_TILES]. */
    var channels: List<Channel?> = List(MultiViewViewModel.MAX_TILES) { null }
        private set
    var count: Int = 2
        private set
    var active: Int = 0
        private set

    @Synchronized
    fun save(channels: List<Channel?>, count: Int, active: Int) {
        this.channels = channels
        this.count = count
        this.active = active
    }

    /**
     * Stavlja [channel] u prvo prazno polje. Kad su oba od dva polja puna, prelazi na četiri; kad su
     * sva četiri puna, kanal ide u polje koje ima zvuk. Kanal koji je već u multiju samo dobija zvuk.
     */
    @Synchronized
    fun add(channel: Channel) {
        val shown = channels.take(count)
        val existing = shown.indexOfFirst { it != null && it.sameAs(channel) }
        if (existing >= 0) {
            active = existing
            return
        }
        var slot = shown.indexOfFirst { it == null }
        if (slot < 0 && count < MultiViewViewModel.MAX_TILES) {
            // Polja iza vidljivih su uvek prazna (multi ih briše kad se smanji broj polja).
            slot = count
            count = MultiViewViewModel.MAX_TILES
        }
        if (slot < 0) slot = active
        channels = channels.mapIndexed { index, tile -> if (index == slot) channel else tile }
        active = slot
    }
}

/** Isti kanal i posle osvežavanja liste (kada se ID promeni). */
private fun Channel.sameAs(other: Channel): Boolean =
    if (stableKey.isNotEmpty() && other.stableKey.isNotEmpty()) {
        playlistId == other.playlistId && stableKey == other.stableKey
    } else {
        id == other.id
    }

/** Pristup zapamćenim kanalima multija iz ekrana Uživo. */
@HiltViewModel
class MultiViewAddViewModel @Inject constructor(private val session: MultiViewSession) : ViewModel() {
    fun add(channel: Channel) = session.add(channel)
}
