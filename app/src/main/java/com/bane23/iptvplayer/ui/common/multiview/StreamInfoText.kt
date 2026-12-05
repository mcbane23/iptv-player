package com.bane23.iptvplayer.ui.common.multiview

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.player.SeekKind
import com.bane23.iptvplayer.player.VideoInfo

/** Tehnički podaci polja kao jedan red teksta, ili null dok slika nije krenula. */
@Composable
fun VideoInfo.label(): String? {
    if (decoder == null && width == 0) return null
    val kind = when {
        decoder == null -> null
        software -> stringResource(R.string.stream_info_software)
        else -> stringResource(R.string.stream_info_hardware)
    }
    val size = if (width > 0) "$width×$height" else null
    val counters = listOf(
        stringResource(R.string.stream_info_dropped, droppedFrames),
        stringResource(R.string.stream_info_keyframe_skips, keyframeSkips),
        stringResource(R.string.stream_info_audio_underruns, audioUnderruns),
        stringResource(R.string.stream_info_rebuffers, rebuffers),
    ) + listOfNotNull(stallRecoveries.takeIf { it > 0 }?.let { stringResource(R.string.stream_info_stall_recoveries, it) })
    val tunnel = if (tunneled) stringResource(R.string.stream_info_tunnel) else null
    val seeking = when (seek) {
        SeekKind.NORMAL -> null
        SeekKind.APPROXIMATE -> stringResource(R.string.stream_info_seek_approximate)
        SeekKind.MEASURING -> stringResource(R.string.stream_info_seek_measuring)
        SeekKind.NO_SIZE -> stringResource(R.string.stream_info_seek_no_size)
        SeekKind.NO_RANGE -> stringResource(R.string.stream_info_seek_no_range)
    }
    return (listOfNotNull(kind, tunnel, size, container, seeking) + counters + listOfNotNull(decoder)).joinToString(" · ")
}

/** Brzina mreže, protok strima i bafer kao jedan red teksta, ili null dok ništa nije izmereno. */
@Composable
fun VideoInfo.networkLabel(): String? {
    if (networkKbps == 0 && streamKbps == 0 && bufferedMs == 0L) return null
    return listOfNotNull(
        networkKbps.takeIf { it > 0 }?.let { stringResource(R.string.stream_info_network_speed, it / 1_000f) },
        streamKbps.takeIf { it > 0 }?.let { stringResource(R.string.stream_info_stream_bitrate, it / 1_000f) },
        stringResource(R.string.stream_info_buffered, bufferedMs / 1_000),
        if (slowNetwork) stringResource(R.string.stream_info_slow_network) else null,
    ).joinToString(" · ")
}
