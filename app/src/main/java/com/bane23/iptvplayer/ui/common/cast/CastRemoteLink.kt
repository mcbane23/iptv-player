package com.bane23.iptvplayer.ui.common.cast

import android.content.Context
import android.media.AudioManager
import com.bane23.iptvplayer.cast.CastReceiver
import com.bane23.iptvplayer.data.cast.CastCommand
import com.bane23.iptvplayer.data.cast.CastPlayRequest
import com.bane23.iptvplayer.player.PlaybackStatus
import com.bane23.iptvplayer.player.PlayerEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * TV: plejer otvoren zbog slanja sa telefona. Dok traje to slanje (isti [castId]), telefon je
 * daljinski: dobija stanje i poziciju, a njegove komande (pauza, premotavanje, jačina) idu u plejer.
 * Plejer otvoren na drugi način ovo ne koristi.
 */
class CastRemoteLink @Inject constructor(
    @ApplicationContext private val context: Context,
    private val receiverLazy: dagger.Lazy<CastReceiver>,
) {
    private var castId: Int? = null
    private var job: Job? = null

    /** Povezuje [engine] sa slanjem [castId]; [togglePlayPause] je pauza/nastavak samog plejera. */
    fun attach(scope: CoroutineScope, castId: Int?, engine: PlayerEngine, togglePlayPause: () -> Unit) {
        if (castId == null || job != null) return
        val receiver = receiverLazy.get()
        if (receiver.session.value?.id != castId) return
        this.castId = castId
        job = scope.launch {
            launch {
                receiver.commands.collect { command ->
                    if (receiver.session.value?.id != castId) return@collect
                    val status = engine.state.value.status
                    when (command.action) {
                        CastCommand.TOGGLE -> togglePlayPause()
                        CastCommand.PLAY -> if (status == PlaybackStatus.PAUSED || status == PlaybackStatus.FAILED) togglePlayPause()
                        CastCommand.PAUSE -> if (status == PlaybackStatus.PLAYING) togglePlayPause()
                        CastCommand.SEEK_BY -> engine.seekBy(command.valueMs)
                        CastCommand.SEEK_TO -> engine.seekTo(command.valueMs)
                        CastCommand.VOLUME_UP -> changeVolume(AudioManager.ADJUST_RAISE)
                        CastCommand.VOLUME_DOWN -> changeVolume(AudioManager.ADJUST_LOWER)
                    }
                    publish(receiver, engine)
                }
            }
            launch {
                while (isActive && receiver.session.value?.id == castId) {
                    publish(receiver, engine)
                    delay(STATUS_TICK_MS)
                }
            }
            // Slanje je završeno (telefon je zaustavio ili je stiglo novo): veza se prekida.
            val next = receiver.session.first { it?.id != castId }
            // Telefon je zaustavio: plejer odmah pušta vezu sa serverom (provajder često dozvoljava samo
            // jednu), i kad je aplikacija u pozadini pa se ekran zatvara tek kad se vrati.
            if (next == null) engine.stop()
            job?.cancel()
        }
    }

    /** Zahtev sa telefona za slanje [castId], ako još traje. */
    fun request(castId: Int): CastPlayRequest? =
        receiverLazy.get().session.value?.takeIf { it.id == castId }?.request

    /** Plejer se zatvara: ako je još vezan za slanje, ono se završava i telefon to vidi. */
    fun detach() {
        job?.cancel()
        job = null
        val id = castId ?: return
        castId = null
        val receiver = receiverLazy.get()
        if (receiver.session.value?.id == id) receiver.closeSession()
    }

    private fun publish(receiver: CastReceiver, engine: PlayerEngine) {
        val status = engine.state.value.status
        receiver.status.update {
            if (!it.active) {
                it
            } else {
                it.copy(
                    playing = status == PlaybackStatus.PLAYING,
                    buffering = status == PlaybackStatus.LOADING || status == PlaybackStatus.RETRYING,
                    failed = status == PlaybackStatus.FAILED,
                    positionMs = engine.positionMs,
                    durationMs = engine.durationMs,
                )
            }
        }
    }

    private fun changeVolume(direction: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        } catch (_: RuntimeException) {
            // uređaj sa fiksnom jačinom zvuka
        }
    }

    private companion object {
        const val STATUS_TICK_MS = 500L
    }
}
