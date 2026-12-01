package com.bane23.iptvplayer.ui.common.cast

import androidx.lifecycle.ViewModel
import androidx.navigation3.runtime.NavKey
import com.bane23.iptvplayer.cast.CastMatcher
import com.bane23.iptvplayer.cast.CastReceiver
import com.bane23.iptvplayer.cast.CastSession
import com.bane23.iptvplayer.cast.CastTarget
import com.bane23.iptvplayer.cast.IncomingTransfer
import com.bane23.iptvplayer.data.backup.IncomingBackup
import com.bane23.iptvplayer.ui.common.navigation.CastPlayback
import com.bane23.iptvplayer.ui.common.navigation.PlayEpisode
import com.bane23.iptvplayer.ui.common.navigation.PlayMovie
import com.bane23.iptvplayer.ui.common.navigation.Player
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Prijem na TV-u: stanje koje treba celoj aplikaciji (kod za povezivanje, novi zahtev za puštanje). */
@HiltViewModel
class CastHostViewModel @Inject constructor(
    private val receiver: CastReceiver,
    private val matcher: CastMatcher,
    received: IncomingBackup,
) : ViewModel() {
    val session: StateFlow<CastSession?> = receiver.session
    val pairingCode: StateFlow<String?> = receiver.pairingCode

    fun start() = receiver.start()

    fun stop() = receiver.stop()

    val transfer: StateFlow<IncomingTransfer?> = receiver.transfer

    /** Fajl izvoza podešavanja stigao sa telefona i čeka ekran za uvoz. */
    val incomingBackup: StateFlow<String?> = received.text

    fun dismissPairing() = receiver.dismissPairing()

    fun dismissTransfer() = receiver.dismissTransfer()

    /**
     * Ekran za ono što je stiglo sa telefona: isti kanal, film ili epizoda iz liste ovog TV-a, sa svim
     * mogućnostima pravog plejera. Kad TV nema istu listu, filmski plejer pušta poslate adrese.
     */
    suspend fun screenFor(session: CastSession): NavKey {
        val request = session.request
        val startAt = request.positionMs.takeIf { !request.live && it > 0 }
        return when (val target = matcher.find(request.match)) {
            is CastTarget.Channel -> Player(target.channelId, target.categoryId, castId = session.id)
            is CastTarget.Movie -> PlayMovie(
                movieId = target.movieId,
                name = request.title,
                extension = target.extension,
                startOver = false,
                castId = session.id,
                startAtMs = startAt,
            )
            is CastTarget.Episode -> PlayEpisode(target.seriesId, target.episodeId, startOver = false, castId = session.id, startAtMs = startAt)
            null -> CastPlayback(session.id)
        }
    }
}
