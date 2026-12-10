package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.db.ProgramHit
import com.bane23.iptvplayer.data.repo.VodItem
import com.bane23.iptvplayer.ui.common.ChannelLogo
import com.bane23.iptvplayer.ui.common.SearchAllViewModel
import com.bane23.iptvplayer.ui.common.groupProgramHits
import com.bane23.iptvplayer.ui.common.guide.formatDayTime
import com.bane23.iptvplayer.ui.common.guide.formatTime
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.recording.RecordingNotices
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.ui.common.theme.glassSelected

/**
 * Jedna pretraga za sve na telefonu: kanali, emisije iz vodiča, filmovi i serije, po grupama.
 * Emisija koja traje pušta kanal; buduća dobija podsetnik.
 */
@Composable
fun MobileSearchAllScreen(
    onPlay: (Long) -> Unit,
    onOpenVod: (item: VodItem, series: Boolean) -> Unit,
    viewModel: SearchAllViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    RecordingNotices(viewModel.notice)
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val now = System.currentTimeMillis()
    val showRecent = state.query.isBlank() && recent.isNotEmpty()
    val play: (Long) -> Unit = { id ->
        viewModel.remember()
        onPlay(id)
    }
    val openVod: (VodItem, Boolean) -> Unit = { item, series ->
        viewModel.remember()
        onOpenVod(item, series)
    }

    // Providno: pozadinu sa sjajem crta početni ekran.
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                placeholder = { Text(stringResource(R.string.search_all_hint)) },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    viewModel.remember()
                    keyboard?.hide()
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (state.searching) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            when {
                state.nothingFound -> EmptyState(icon = AppIcons.Search, text = stringResource(R.string.search_empty_vod))
                state.searched.isEmpty() && !state.searching && !showRecent ->
                    EmptyState(icon = AppIcons.Search, text = stringResource(R.string.search_all_intro))
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                if (showRecent) {
                    item(key = "h-recent") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) { MobileSearchGroupTitle(stringResource(R.string.search_recent), recent.size) }
                            TextButton(onClick = viewModel::clearRecent, modifier = Modifier.padding(end = 8.dp)) {
                                Text(stringResource(R.string.search_recent_clear))
                            }
                        }
                    }
                    items(recent, key = { "q$it" }) { query ->
                        ResultRow(
                            title = query,
                            onClick = {
                                keyboard?.hide()
                                viewModel.submit(query)
                            },
                            onRemove = { viewModel.removeRecent(query) },
                        ) { GroupIcon(AppIcons.History) }
                    }
                }
                if (state.channels.isNotEmpty()) {
                    item(key = "h-channels") { MobileSearchGroupTitle(stringResource(R.string.search_group_channels), state.channels.size) }
                    items(state.channels, key = { "c${it.id}" }) { channel ->
                        ResultRow(title = channel.name, onClick = { play(channel.id) }) {
                            ChannelLogo(url = channel.logo, name = channel.name, size = 36.dp)
                        }
                    }
                }
                if (state.programs.isNotEmpty()) {
                    item(key = "h-programs") { MobileSearchGroupTitle(stringResource(R.string.search_group_programs), state.programs.size) }
                    groupProgramHits(state.programs, now).forEach { group ->
                        item(key = "t-${group.title}") { MobileProgramTitle(group.title, group.hits.size) }
                        items(group.hits, key = { "p${it.channelId}-${it.startMs}" }) { hit ->
                            MobileProgramHitRow(
                                hit = hit,
                                now = now,
                                reminded = hit.key in reminders,
                                onPlay = { play(hit.channelId) },
                                onToggleReminder = { viewModel.toggleReminder(hit) },
                            )
                        }
                    }
                }
                // Filmovi i serije kao red postera, kao u svojim karticama.
                if (state.movies.isNotEmpty()) {
                    item(key = "h-movies") { MobileSearchGroupTitle(stringResource(R.string.vod_movies), state.movies.size) }
                    item(key = "r-movies") { PosterRow(state.movies) { openVod(it, false) } }
                }
                if (state.series.isNotEmpty()) {
                    item(key = "h-series") { MobileSearchGroupTitle(stringResource(R.string.vod_series), state.series.size) }
                    item(key = "r-series") { PosterRow(state.series) { openVod(it, true) } }
                }
            }
        }
    }
}

/**
 * Emisija iz vodiča u rezultatima pretrage. Dodir na emisiju koja traje pušta kanal, a na buduću
 * uključuje ili uklanja podsetnik.
 */
@Composable
internal fun MobileProgramHitRow(
    hit: ProgramHit,
    now: Long,
    reminded: Boolean,
    onPlay: () -> Unit,
    onToggleReminder: () -> Unit,
    /** Bočni razmak reda; 0 kad ga spisak već ima. */
    sidePadding: Dp = 12.dp,
) {
    val onAir = hit.startMs <= now
    ResultRow(
        sidePadding = sidePadding,
        // Naslov emisije stoji jednom iznad termina ([MobileProgramTitle]); ovde su kanal i vreme.
        title = hit.channelName,
        subtitle = if (onAir) stringResource(R.string.search_on_air, formatTime(hit.stopMs)) else formatDayTime(hit.startMs),
        trailing = when {
            onAir -> stringResource(R.string.guide_watch)
            reminded -> stringResource(R.string.reminder_remove)
            else -> stringResource(R.string.reminder_add)
        },
        onClick = { if (onAir) onPlay() else onToggleReminder() },
    ) {
        GroupIcon(
            when {
                onAir -> AppIcons.Play
                reminded -> AppIcons.Bell
                else -> AppIcons.Guide
            },
        )
    }
}

/** Naslov emisije iznad njenih termina, da se ne ponavlja u svakom redu. */
@Composable
internal fun MobileProgramTitle(title: String, count: Int, sidePadding: Dp = 16.dp) {
    Text(
        text = if (count > 1) "$title  ·  $count" else title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = sidePadding, end = sidePadding, top = 10.dp, bottom = 2.dp),
    )
}

/** Naslov grupe sa brojem pogodaka, kao naslov nad kanalima u Uživo. */
@Composable
internal fun MobileSearchGroupTitle(text: String, count: Int) {
    Row(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier
                .padding(start = 10.dp)
                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

/** Red postera za filmove ili serije u rezultatima. */
@Composable
private fun PosterRow(list: List<VodItem>, onOpen: (VodItem) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(list, key = { it.id }) { item ->
            PosterTile(
                name = item.name,
                poster = item.poster,
                versions = item.versions.size,
                onClick = { onOpen(item) },
                modifier = Modifier.width(104.dp),
            )
        }
    }
}

@Composable
private fun GroupIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
}

@Composable
private fun ResultRow(
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    trailing: String? = null,
    sidePadding: Dp = 12.dp,
    onRemove: (() -> Unit)? = null,
    leading: @Composable () -> Unit,
) {
    // Pločica kao red kanala u Uživo.
    Row(
        modifier = Modifier
            .padding(horizontal = sidePadding, vertical = 2.dp)
            .fillMaxWidth()
            .clip(Glass.RowShape)
            .glass()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.padding(start = 4.dp).size(36.dp)) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = stringResource(R.string.search_recent_remove),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
