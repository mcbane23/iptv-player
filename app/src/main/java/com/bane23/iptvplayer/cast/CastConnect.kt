package com.bane23.iptvplayer.cast

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import com.bane23.iptvplayer.data.cast.CastCommand
import com.bane23.iptvplayer.data.cast.CastStatus
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.tv.CastReceiverContext
import com.google.android.gms.cast.tv.CastReceiverOptions
import com.google.android.gms.cast.tv.ReceiverOptionsProvider
import com.google.android.gms.cast.tv.SenderDisconnectedEventInfo
import com.google.android.gms.cast.tv.media.MediaLoadCommandCallback
import com.google.android.gms.cast.tv.media.MediaManager
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Podešavanja prijema za Cast Connect (klasa je navedena u manifestu). */
class CastConnectOptionsProvider : ReceiverOptionsProvider {
    override fun getOptions(context: Context): CastReceiverOptions =
        CastReceiverOptions.Builder(context).setStatusText("Glowbox").build()
}

/**
 * Cast Connect na TV-u: kad telefon pošalje na Chromecast ovog TV-a, sistem sam otvori aplikaciju
 * (i kad nije bila pokrenuta) i preda zahtev. Puštanje ide istim putem kao slanje kroz kućnu mrežu
 * ([CastReceiver.play]), pa se koristi isti plejer. Telefon stanje čita iz medijske sesije, a njegove
 * komande (pauza, premotavanje, zaustavljanje) stižu kroz nju. U pozadini ne radi ništa.
 */
@Singleton
class CastConnect @Inject constructor(
    @ApplicationContext private val context: Context,
    private val receiver: CastReceiver,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var manager: MediaManager? = null
    private var session: MediaSessionCompat? = null
    private var reported: Reported? = null

    /** Stanje poslednje prijavljeno sesiji, da se ne javlja svakih pola sekunde. */
    private data class Reported(val state: Int, val positionMs: Long, val at: Long, val durationMs: Long, val title: String)

    /** Priprema prijem; zove se jednom, samo na TV-u. */
    fun init() {
        if (manager != null) return
        val media = try {
            CastReceiverContext.initInstance(context)
            CastReceiverContext.getInstance().mediaManager
        } catch (_: RuntimeException) {
            // Nema Google Play servisa ili Chromecast-a na uređaju.
            return
        }
        manager = media
        media.setMediaLoadCommandCallback(object : MediaLoadCommandCallback() {
            override fun onLoad(senderId: String?, loadRequestData: MediaLoadRequestData): Task<MediaLoadRequestData> {
                val request = CastConnectData.decode(loadRequestData)
                    ?: return Tasks.forException(IllegalArgumentException("no stream"))
                receiver.play(request)
                media.setDataFromLoad(loadRequestData)
                media.broadcastMediaStatus()
                return Tasks.forResult(loadRequestData)
            }
        })
        // Telefon je zaustavio slanje ili se odvezao: puštanje se završava i plejer se zatvara,
        // umesto da sesija ostane pauzirana u pozadini.
        CastReceiverContext.getInstance().registerEventCallback(object : CastReceiverContext.EventCallback() {
            override fun onStopApplication() {
                scope.launch { receiver.closeSession() }
            }

            override fun onSenderDisconnected(eventInfo: SenderDisconnectedEventInfo) {
                scope.launch {
                    if (CastReceiverContext.getInstance().senders.isEmpty()) receiver.closeSession()
                }
            }
        })
        scope.launch { receiver.status.collect { report(it) } }
    }

    /** Aplikacija je na ekranu. */
    fun onStart() {
        if (manager == null) return
        try {
            CastReceiverContext.getInstance().start()
        } catch (_: RuntimeException) {
            // prijem nije dostupan
        }
    }

    /** Aplikacija više nije na ekranu. */
    fun onStop() {
        if (manager == null) return
        try {
            CastReceiverContext.getInstance().stop()
        } catch (_: RuntimeException) {
            // prijem nije dostupan
        }
    }

    /** Predaje namenu (intent) prijemu; true ako je bila od Chromecast-a. */
    fun handle(intent: Intent?): Boolean {
        val media = manager ?: return false
        // Samo namene koje šalje Chromecast; obično otvaranje aplikacije ne ide u Cast SDK.
        if (intent?.action?.startsWith(CAST_ACTION_PREFIX) != true) return false
        return try {
            media.onNewIntent(intent)
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun report(status: CastStatus) {
        val media = manager ?: return
        if (!status.active) {
            if (session != null) {
                session?.setPlaybackState(state(PlaybackStateCompat.STATE_STOPPED, 0))
                session?.isActive = false
                session?.release()
                session = null
                reported = null
                media.setSessionCompatToken(null)
            }
            return
        }
        val current = session ?: newSession().also {
            session = it
            media.setSessionCompatToken(it.sessionToken)
        }
        val state = when {
            status.failed -> PlaybackStateCompat.STATE_ERROR
            status.buffering -> PlaybackStateCompat.STATE_BUFFERING
            status.playing -> PlaybackStateCompat.STATE_PLAYING
            else -> PlaybackStateCompat.STATE_PAUSED
        }
        val now = SystemClock.elapsedRealtime()
        val last = reported
        val expected = when {
            last == null -> 0
            last.state == PlaybackStateCompat.STATE_PLAYING -> last.positionMs + (now - last.at)
            else -> last.positionMs
        }
        val changed = last == null || last.state != state || last.durationMs != status.durationMs ||
            last.title != status.title || abs(status.positionMs - expected) > POSITION_SLACK_MS
        if (!changed) return
        if (last == null || last.title != status.title || last.durationMs != status.durationMs) {
            current.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, status.title)
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, if (status.live) -1 else status.durationMs)
                    .build(),
            )
        }
        current.setPlaybackState(state(state, status.positionMs))
        reported = Reported(state, status.positionMs, now, status.durationMs, status.title)
    }

    private fun state(state: Int, positionMs: Long): PlaybackStateCompat = PlaybackStateCompat.Builder()
        .setActions(ACTIONS)
        .setState(state, positionMs, if (state == PlaybackStateCompat.STATE_PLAYING) 1f else 0f)
        .build()

    private fun newSession(): MediaSessionCompat = MediaSessionCompat(context, "GlowboxCast").apply {
        setCallback(object : MediaSessionCompat.Callback() {
            override fun onPlay() = command(CastCommand.PLAY)

            override fun onPause() = command(CastCommand.PAUSE)

            override fun onSeekTo(pos: Long) {
                receiver.command(CastCommand(CastCommand.SEEK_TO, pos))
            }

            override fun onStop() = command(CastCommand.STOP)
        })
        isActive = true
    }

    private fun command(action: String) = receiver.command(CastCommand(action))

    private companion object {
        const val POSITION_SLACK_MS = 2_000L
        const val CAST_ACTION_PREFIX = "com.google.android.gms.cast.tv.action."
        const val ACTIONS = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SEEK_TO or PlaybackStateCompat.ACTION_STOP
    }
}
