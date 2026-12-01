package com.bane23.iptvplayer.ui.tv

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.RadioStation
import com.bane23.iptvplayer.player.PlaybackStatus
import com.bane23.iptvplayer.ui.common.ChannelLogo
import com.bane23.iptvplayer.ui.common.RadioViewModel
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.focusHalo
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.ui.common.theme.glassState
import com.bane23.iptvplayer.ui.tv.text.Text

/**
 * Odeljak Radio na TV-u: stanice liste kao pločice, čipovi po kategorijama i traka „svira” dole.
 * OK na stanici je pušta bez ekrana plejera (OK na istoj je zaustavlja), pa se lista dalje dok svira.
 */
@Composable
fun TvRadioScreen(viewModel: RadioViewModel = hiltViewModel()) {
    val stations by viewModel.stations.collectAsStateWithLifecycle()
    val playing by viewModel.station.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    // Izabrana kategorija po nazivu (null = sve), da ostane i posle osvežavanja liste.
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val categories = remember(stations) { stations.mapNotNull { it.category }.distinct() }
    val shown = remember(stations, category) { if (category == null) stations else stations.filter { it.category == category } }
    val firstFocus = remember { FocusRequester() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Pozadinu crta početni ekran; margine zbog overscan-a.
            .padding(horizontal = 48.dp, vertical = 27.dp),
    ) {
        TvHeader(title = stringResource(R.string.radio_title), modifier = Modifier.padding(bottom = 12.dp))
        if (categories.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                item {
                    RadioChip(
                        text = stringResource(R.string.radio_all, stations.size),
                        selected = category == null,
                        onClick = { category = null },
                    )
                }
                items(categories) { name ->
                    RadioChip(text = name, selected = category == name, onClick = { category = name })
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(4.dp),
            modifier = Modifier
                .weight(1f)
                .focusGroup(),
        ) {
            items(shown, key = { it.channel.id }) { station ->
                StationTile(
                    station = station,
                    playing = playing?.id == station.channel.id,
                    onClick = { viewModel.toggle(station.channel) },
                    modifier = if (station == shown.firstOrNull()) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
        playing?.let { channel ->
            NowPlayingBar(
                channel = channel,
                status = playback.status,
                paused = playback.showsPaused,
                onPause = viewModel::togglePause,
                onStop = viewModel::stop,
            )
        }
    }
    // Ulazak u odeljak: fokus ide na prvu stanicu.
    LaunchedEffect(shown.isNotEmpty()) { if (shown.isNotEmpty()) firstFocus.tryRequestFocus() }
}

@Composable
private fun RadioChip(text: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .glassState(colors.primary, focused, selected = selected, shape = shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .tvItemSemantics(text)
            .padding(horizontal = 14.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                focused -> colors.onPrimary
                selected -> colors.primary
                else -> colors.onSurface
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun StationTile(station: RadioStation, playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = Glass.RowShape
    val content = if (focused) colors.onPrimary else colors.onSurface
    val subtitle = if (playing) stringResource(R.string.radio_playing) else station.category.orEmpty()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .focusHalo(focused, colors.primary)
            .clip(shape)
            .glassState(colors.primary, focused, selected = playing, shape = shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .tvItemSemantics(listOf(station.channel.name, subtitle).filter { it.isNotEmpty() }.joinToString(", "))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(url = station.channel.logo, name = station.channel.name, size = 40.dp)
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(
                text = station.channel.name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (playing && !focused) colors.primary else content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = content.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Traka dole dok radio svira: stanica, stanje i dugmad za pauzu i zaustavljanje. */
@Composable
private fun NowPlayingBar(channel: Channel, status: PlaybackStatus, paused: Boolean, onPause: () -> Unit, onStop: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val state = when {
        status == PlaybackStatus.FAILED -> stringResource(R.string.radio_failed)
        paused -> stringResource(R.string.radio_paused)
        status == PlaybackStatus.LOADING || status == PlaybackStatus.RETRYING -> stringResource(R.string.radio_loading)
        else -> stringResource(R.string.radio_playing_hint)
    }
    Row(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .glass(Glass.RowShape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChannelLogo(url = channel.logo, name = channel.name, size = 36.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state,
                style = MaterialTheme.typography.bodySmall,
                color = if (status == PlaybackStatus.FAILED) colors.error else colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
        TvOutlinedButton(onClick = onPause) {
            Text(stringResource(if (paused || status == PlaybackStatus.FAILED) R.string.radio_resume else R.string.radio_pause))
        }
        TvOutlinedButton(onClick = onStop) { Text(stringResource(R.string.radio_stop)) }
    }
}
