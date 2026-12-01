package com.bane23.iptvplayer.player.radio

import android.content.Context
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.player.PlaybackActivity
import com.bane23.iptvplayer.player.PlaybackState
import com.bane23.iptvplayer.player.PlayerEngine
import com.bane23.iptvplayer.player.background.BackgroundPlayback
import com.bane23.iptvplayer.ui.common.DeviceType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Radio bez ekrana plejera: stanica svira dok korisnik lista dalje po aplikaciji. Jedan za celu
 * aplikaciju. Staje čim počne bilo koje drugo puštanje (kanal, film), jer mnogi nalozi dozvoljavaju
 * samo jednu vezu. Na telefonu svira i sa ugašenim ekranom, uz obaveštenje sa pauzom.
 */
@Singleton
class RadioPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val channels: ChannelRepository,
    private val settings: SettingsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var engine: PlayerEngine? = null
    private var stateJob: Job? = null
    private var othersJob: Job? = null
    private var playJob: Job? = null

    private val _station = MutableStateFlow<Channel?>(null)
    /** Stanica koja svira (ili je pauzirana); null kad radio ne radi. */
    val station: StateFlow<Channel?> = _station.asStateFlow()

    private val _playback = MutableStateFlow(PlaybackState())
    val playback: StateFlow<PlaybackState> = _playback.asStateFlow()

    /** Pušta [channel]; ista stanica koja već svira se zaustavlja (OK na njoj je prekidač). */
    fun toggleStation(channel: Channel) {
        if (_station.value?.id == channel.id) stop() else play(channel)
    }

    fun play(channel: Channel) {
        _station.value = channel
        playJob?.cancel()
        playJob = scope.launch {
            val source = channels.streamSource(channel.id) ?: run {
                stop()
                return@launch
            }
            val current = engine ?: create()
            current.play(source)
            if (!DeviceType.isTv(context)) {
                BackgroundPlayback.start(
                    context,
                    BackgroundPlayback.Target(
                        player = current.player,
                        title = channel.name,
                        toggle = ::togglePause,
                        stop = ::stop,
                    ),
                )
            }
        }
    }

    fun togglePause() {
        engine?.togglePlayPause()
    }

    fun stop() {
        playJob?.cancel()
        stateJob?.cancel()
        othersJob?.cancel()
        val current = engine
        engine = null
        if (current != null && BackgroundPlayback.target.value?.player === current.player) BackgroundPlayback.stop()
        current?.release()
        _station.value = null
        _playback.value = PlaybackState()
    }

    private suspend fun create(): PlayerEngine {
        val created = PlayerEngine(context, scope, settings.playerSettings.first())
        engine = created
        stateJob = scope.launch { created.state.collect { _playback.value = it } }
        // Drugo puštanje (kanal, film, pregled) ima prednost: radio oslobađa vezu.
        othersJob = scope.launch {
            PlaybackActivity.others(created).collect { busy -> if (busy && engine === created) stop() }
        }
        return created
    }
}
