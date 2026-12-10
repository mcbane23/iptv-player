package com.bane23.iptvplayer.ui.common.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.player.PlaybackFailure
import com.bane23.iptvplayer.player.PlaybackState
import com.bane23.iptvplayer.player.PlaybackStatus

@Composable
fun AspectMode.label(): String = when (this) {
    AspectMode.FIT -> stringResource(R.string.aspect_fit)
    AspectMode.FILL -> stringResource(R.string.aspect_fill)
    AspectMode.ZOOM -> stringResource(R.string.aspect_zoom)
}

/** Poruka o grešci; [vod] za film ili epizodu, da ne piše „kanal” (Bane, test 8. 12. 2026). */
@Composable
fun PlaybackFailure.message(vod: Boolean = false): String = when (this) {
    PlaybackFailure.NETWORK -> stringResource(if (vod) R.string.vod_error_network else R.string.playback_error_network)
    PlaybackFailure.NOT_FOUND -> stringResource(if (vod) R.string.vod_error_not_found else R.string.playback_error_not_found)
    PlaybackFailure.FORBIDDEN -> stringResource(if (vod) R.string.vod_error_forbidden else R.string.playback_error_forbidden)
    PlaybackFailure.UNSUPPORTED -> stringResource(R.string.playback_error_unsupported)
    PlaybackFailure.UNKNOWN -> stringResource(if (vod) R.string.vod_error_unknown else R.string.playback_error_unknown)
}

/**
 * Tekst koji se prikazuje preko slike kad se ne gleda normalno (učitavanje, ponovni pokušaj, greška),
 * ili null kad nema šta da se prikaže.
 */
@Composable
fun statusMessage(ui: PlayerUiState, playback: PlaybackState): String? = statusMessage(ui.sourceMissing, playback)

/** Isto, kad se zna samo da li je strim uopšte mogao da se sastavi. */
@Composable
fun statusMessage(sourceMissing: Boolean, playback: PlaybackState, vod: Boolean = false): String? = when {
    sourceMissing -> stringResource(if (vod) R.string.vod_error_source else R.string.playback_error_source)
    playback.status == PlaybackStatus.FAILED -> {
        val text = (playback.failure ?: PlaybackFailure.UNKNOWN).message(vod)
        if (playback.failureDetail.isNullOrBlank()) text else "$text\n\n${playback.failureDetail}"
    }
    playback.status == PlaybackStatus.RETRYING -> stringResource(R.string.playback_retrying)
    playback.status == PlaybackStatus.LOADING -> stringResource(R.string.playback_loading)
    else -> null
}

/** Trajanje ili pozicija u obliku `m:ss`, odnosno `h:mm:ss` za sadržaj duži od sata. */
fun formatDuration(timeMs: Long): String {
    val totalSeconds = (timeMs / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(java.util.Locale.ROOT, hours, minutes, seconds)
    } else {
        "%d:%02d".format(java.util.Locale.ROOT, minutes, seconds)
    }
}

/**
 * Dužina filma, epizode ili snimka za čitanje, ne za sat u plejeru: „1 h 58 min”, „45 min”, a ispod
 * minuta „45 s”. Oznake h, min i s su iste na srpskom i engleskom. Minuti se zaokružuju naniže.
 */
fun formatLength(timeMs: Long): String {
    val totalSeconds = (timeMs / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    return when {
        hours > 0 && minutes > 0 -> "$hours h $minutes min"
        hours > 0 -> "$hours h"
        minutes > 0 -> "$minutes min"
        else -> "$totalSeconds s"
    }
}
