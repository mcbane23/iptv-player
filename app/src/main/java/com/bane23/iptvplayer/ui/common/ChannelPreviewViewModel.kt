package com.bane23.iptvplayer.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.repo.ChannelRepository
import com.bane23.iptvplayer.data.repo.EpgRepository
import com.bane23.iptvplayer.data.repo.LockRepository
import com.bane23.iptvplayer.domain.NowNext
import com.bane23.iptvplayer.domain.Program
import com.bane23.iptvplayer.player.PlaybackState
import com.bane23.iptvplayer.player.LiveEngineHandoff
import com.bane23.iptvplayer.player.PlayerEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Mali pregled kanala na TV-u (Uživo, desna kolona): pušta kanal izabran sa OK (ili, kad je slika isključena,
 * prati fokus samo sa programom), bez zvuka,
 * i daje šta je na njemu sada i sledeće. Plejer se pravi tek kad prvi put zatreba. Mnogi provajderi
 * dozvoljavaju samo jednu vezu, pa isti plejer prelazi u pravi plejer i nazad ([LiveEngineHandoff]).
 */
@HiltViewModel
class ChannelPreviewViewModel @Inject constructor(
    private val repository: ChannelRepository,
    private val epg: EpgRepository,
    private val settings: SettingsStore,
    private val locks: LockRepository,
    private val handoff: LiveEngineHandoff,
    dataSaver: com.bane23.iptvplayer.data.saver.DataSaver,
) : ViewModel() {

    /**
     * Da li pregled pušta sliku. Na telefonu je nema ni dok važi štednja mobilnih podataka: pregled
     * troši isto koliko i gledanje kanala. Program kanala se prikazuje i tada.
     */
    val enabled: StateFlow<Boolean> = combine(settings.tvChannelPreview, dataSaver.active) { preview, saving -> preview && !saving }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private var engine: PlayerEngine? = null

    /**
     * Plejer predat pravom plejeru ([handOff]). Pregled ga ne pušta i ne oslobađa, ali ga i dalje nudi
     * ekranu, da slika u malom pregledu bude tu od prvog trenutka povratka u spisak, bez logoa i crnog
     * ekrana (Bane, 18. 12.).
     */
    private var handed: PlayerEngine? = null

    private val _player = MutableStateFlow<Player?>(null)
    /** Plejer za površinu pregleda; null dok se ništa ne pušta. */
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _playback = MutableStateFlow(PlaybackState())
    val playback: StateFlow<PlaybackState> = _playback.asStateFlow()

    private val _nowNext = MutableStateFlow(NowNext())
    val nowNext: StateFlow<NowNext> = _nowNext.asStateFlow()

    private val _nowNextChannel = MutableStateFlow<Long?>(null)
    /** Kanal kome pripadaju [nowNext] i [later]; dok se ne poklopi sa fokusom, program je od prethodnog kanala. */
    val nowNextChannel: StateFlow<Long?> = _nowNextChannel.asStateFlow()

    private val _later = MutableStateFlow<List<Program>>(emptyList())
    /** Emisije koje slede na kanalu u fokusu, za kratak program ispod pregleda. */
    val later: StateFlow<List<Program>> = _later.asStateFlow()

    private var focusJob: Job? = null
    private var stateJob: Job? = null
    private var shownId: Long? = null
    /** Kanal u fokusu koji pregled ne pušta jer je zaključan; pušta se čim se otključa. */
    private var lockedId: Long? = null
    /** Da li je [shownId] izabran sa OK ([play]), pa se posle otključavanja pušta odmah, bez pauze. */
    private var shownImmediate = false

    init {
        viewModelScope.launch {
            handoff.released.collect { gone -> if (gone === handed) dropHanded() }
        }
        // Kategorija ili kanal se zaključa (ili otključa) dok je kanal u pregledu: slika staje (ili kreće) odmah,
        // ne tek kad fokus pređe na drugi kanal.
        viewModelScope.launch {
            locks.activeKeys.collect {
                val id = shownId ?: return@collect
                val locked = locks.isChannelLocked(id)
                if (locked && lockedId != id) {
                    focusJob?.cancel()
                    lockedId = id
                    releaseEngine()
                } else if (!locked && lockedId == id) {
                    lockedId = null
                    shownId = null
                    focus(id, immediate = shownImmediate)
                }
            }
        }
    }

    /**
     * Fokus je prešao na kanal [channelId]. Vodič se učitava posle vrlo kratke pauze, a slika tek posle kratke pauze,
     * da brzo listanje kroz kanale ne otvara strim za svaki. Sa [immediate] (kanal izabran sa OK) oba se rade odmah.
     */
    fun focus(channelId: Long, immediate: Boolean = false) {
        if (channelId == shownId) return
        shownId = channelId
        shownImmediate = immediate
        focusJob?.cancel()
        // Slika prethodnog kanala staje odmah: dok se lista, dekoder ne sme da se otima o snagu sa menijem.
        engine?.pause()
        focusJob = viewModelScope.launch {
            // Stari program ostaje dok ne stigne novi (ekran ga prigušuje), da pregled ne trepće pri svakom koraku.
            // Dok se taster drži i fokus brzo prelazi preko kanala, vodič se ne čita za svaki.
            if (!immediate) delay(NOW_NEXT_DELAY_MS)
            val nowNext = epg.nowNext(channelId)
            val later = epg.later(channelId, LATER_COUNT)
            _nowNext.value = nowNext
            _later.value = later
            _nowNextChannel.value = channelId
            if (!enabled.first()) {
                stop()
                dropHanded()
                return@launch
            }
            // Kanal iz zaključane kategorije se ne prikazuje ni u malom pregledu.
            if (locks.isChannelLocked(channelId)) {
                lockedId = channelId
                releaseEngine()
                return@launch
            }
            lockedId = null
            if (!immediate) delay(PREVIEW_DELAY_MS)
            val source = repository.streamSource(channelId) ?: return@launch
            // Strim koji je ostavio pravi plejer (povratak u spisak) nastavlja se bez nove veze.
            val current = engine ?: handoff.takeForPreview()?.also(::adopt) ?: createEngine()
            if (current.isPlaying(source)) {
                android.util.Log.d("LiveHandoff", "pregled nastavlja isti strim")
                if (!current.player.playWhenReady) current.resume()
            } else {
                android.util.Log.d("LiveHandoff", "pregled pušta strim iznova")
                current.play(source)
            }
        }
    }

    /**
     * Pušta kanal izabran sa OK (TV) odmah. Pregled ostaje na njemu dok se listaju drugi kanali (Bane, 13. 12.):
     * listanje tada ništa ne učitava.
     */
    fun play(channelId: Long) = focus(channelId, immediate = true)

    /**
     * Kanal iz pregleda se otvara preko celog ekrana: strim se ne zatvara, nego ga pravi plejer preuzima
     * (Bane, 18. 12.). Ako pregled ne pušta [channelId], veza se zatvara kao pri [stop].
     */
    fun handOff(channelId: Long) {
        val current = engine
        if (current == null || shownId != channelId || lockedId != null || current.player.playbackState == Player.STATE_IDLE) {
            stop()
            return
        }
        focusJob?.cancel()
        shownId = null
        engine = null
        // Slika i stanje ostaju vezani za predat plejer (vidi [handed]).
        handed = current
        handoff.park(current)
    }

    /** Zaustavlja pregled i oslobađa vezu (pre pravog plejera i kad aplikacija ode u pozadinu). */
    fun stop() {
        focusJob?.cancel()
        shownId = null
        lockedId = null
        releaseEngine(keepHanded = true)
    }

    /** Pregled više ne prikazuje plejer predat pravom plejeru (on ga i dalje drži ili oslobađa sam). */
    private fun dropHanded() {
        if (handed == null) return
        handed = null
        stateJob?.cancel()
        _player.value = null
        _playback.value = PlaybackState()
    }

    /**
     * Oslobađa plejer pregleda. Sa [keepHanded] (ekran Uživo se zatvara jer se otvara pravi plejer) slika
     * predatog plejera ostaje ponuđena za povratak; inače se i ona sklanja (npr. kanal se zaključao).
     */
    private fun releaseEngine(keepHanded: Boolean = false) {
        if (engine == null && handed != null) {
            if (!keepHanded) dropHanded()
            return
        }
        stateJob?.cancel()
        engine?.let(handoff::release)
        engine = null
        _player.value = null
        _playback.value = PlaybackState()
    }

    private suspend fun createEngine(): PlayerEngine {
        val created = handoff.create(settings.playerSettings.first(), preview = true)
        // Pregled je uvek bez zvuka.
        created.player.volume = 0f
        adopt(created)
        return created
    }

    private fun adopt(adopted: PlayerEngine) {
        stateJob?.cancel()
        handed = null
        engine = adopted
        _player.value = adopted.player
        stateJob = viewModelScope.launch { adopted.state.collect { _playback.value = it } }
    }

    override fun onCleared() {
        stop()
    }

    private companion object {
        // Dovoljno dugo da korak D-pada (oko 200 ms na TV-u) ne pokrene čitanje vodiča za svaki kanal: to
        // čitanje je na slabom TV-u zauzimalo petinu procesora baš dok se lista pomera.
        const val NOW_NEXT_DELAY_MS = 350L
        const val PREVIEW_DELAY_MS = 650L
        const val LATER_COUNT = 3
    }
}
