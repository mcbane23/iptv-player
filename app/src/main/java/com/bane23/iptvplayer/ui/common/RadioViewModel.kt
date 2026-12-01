package com.bane23.iptvplayer.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.RadioStation
import com.bane23.iptvplayer.player.PlaybackState
import com.bane23.iptvplayer.player.radio.RadioPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Radio stanice aktivne liste i stanica koja svira (TV odeljak Radio, čip Radio u Uživo na telefonu). */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RadioViewModel @Inject constructor(
    channels: ChannelRepository,
    private val radio: RadioPlayer,
) : ViewModel() {

    /** Prazno kad lista nema radio: tada se odeljak ne prikazuje. */
    val stations: StateFlow<List<RadioStation>> = channels.activePlaylistId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else channels.radioStations(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val station: StateFlow<Channel?> = radio.station
    val playback: StateFlow<PlaybackState> = radio.playback

    fun toggle(channel: Channel) = radio.toggleStation(channel)

    fun togglePause() = radio.togglePause()

    fun stop() = radio.stop()
}
