package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.player.PlaybackStatus
import com.bane23.iptvplayer.ui.common.ChannelLogo
import com.bane23.iptvplayer.ui.common.RadioViewModel
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass

/**
 * Radio na telefonu (sekcija u glavnom meniju): spisak stanica i traka dole dok stanica svira. Dodir pušta
 * stanicu bez ekrana plejera, dodir na istu je zaustavlja; svira i sa ugašenim ekranom.
 */
@Composable
fun MobileRadioList(viewModel: RadioViewModel, modifier: Modifier = Modifier) {
    val stations by viewModel.stations.collectAsStateWithLifecycle()
    val playing by viewModel.station.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    Column(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(stations, key = { it.channel.id }) { station ->
                val active = playing?.id == station.channel.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Glass.RowShape)
                        .glass(Glass.RowShape)
                        .clickable { viewModel.toggle(station.channel) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChannelLogo(url = station.channel.logo, name = station.channel.name, size = 36.dp)
                    Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(
                            text = station.channel.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = if (active) stringResource(R.string.radio_playing) else station.category.orEmpty()
                        if (subtitle.isNotEmpty()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        playing?.let { channel ->
            RadioBar(
                channel = channel,
                status = playback.status,
                paused = playback.showsPaused,
                onPause = viewModel::togglePause,
                onStop = viewModel::stop,
            )
        }
    }
}

@Composable
private fun RadioBar(channel: Channel, status: PlaybackStatus, paused: Boolean, onPause: () -> Unit, onStop: () -> Unit) {
    val state = when {
        status == PlaybackStatus.FAILED -> stringResource(R.string.radio_failed)
        paused -> stringResource(R.string.radio_paused)
        status == PlaybackStatus.LOADING || status == PlaybackStatus.RETRYING -> stringResource(R.string.radio_loading)
        else -> stringResource(R.string.radio_playing)
    }
    Row(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .glass(Glass.RowShape, strong = true)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(url = channel.logo, name = channel.name, size = 32.dp)
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state,
                style = MaterialTheme.typography.bodySmall,
                color = if (status == PlaybackStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        IconButton(onClick = onPause) {
            val play = paused || status == PlaybackStatus.FAILED
            Icon(
                imageVector = if (play) AppIcons.Play else AppIcons.Pause,
                contentDescription = stringResource(if (play) R.string.radio_resume else R.string.radio_pause),
            )
        }
        IconButton(onClick = onStop) {
            Icon(AppIcons.Close, contentDescription = stringResource(R.string.radio_stop))
        }
    }
}
