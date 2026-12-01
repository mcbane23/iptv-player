package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.epg.SportEvent
import com.bane23.iptvplayer.data.epg.SportKind
import com.bane23.iptvplayer.ui.common.SportViewModel
import com.bane23.iptvplayer.ui.common.guide.formatTime
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.label
import com.bane23.iptvplayer.ui.common.recording.RecordingNotices
import com.bane23.iptvplayer.ui.common.recording.rememberRecordingToggle
import com.bane23.iptvplayer.ui.common.rememberNow
import com.bane23.iptvplayer.ui.common.sportDayLabel
import com.bane23.iptvplayer.ui.common.sportView
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass

/**
 * Sport u Uživo na telefonu (čip „Sport”): utakmice iz vodiča liste, gore dani i sportovi. Dodir na utakmicu
 * pušta kanal (kad je prenosi više kanala, prvo se bira kanal), a zvonce uključuje podsetnik.
 */
@Composable
fun MobileSportList(viewModel: SportViewModel, onPlay: (channelId: Long) -> Unit, modifier: Modifier = Modifier) {
    val events by viewModel.events.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val now by rememberNow()
    var day by rememberSaveable { mutableStateOf<Long?>(null) }
    var kind by rememberSaveable { mutableStateOf<SportKind?>(null) }
    val view = remember(events, now, day, kind) { sportView(events.orEmpty(), now, day, kind) }
    var picking by remember { mutableStateOf<SportEvent?>(null) }
    RecordingNotices(viewModel.notice)

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            view.days.forEach { item ->
                GroupChip(label = sportDayLabel(item, now), selected = item == view.day, onClick = { day = item })
            }
        }
        if (view.kinds.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GroupChip(label = stringResource(R.string.sport_all), selected = view.kind == null, onClick = { kind = null })
                view.kinds.forEach { item ->
                    GroupChip(label = item.label(), selected = view.kind == item, onClick = { kind = item })
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(view.shown, key = { it.startMs.toString() + it.info.match + it.channel.channelId }) { event ->
                MatchCard(
                    event = event,
                    now = now,
                    showKind = view.kind == null,
                    reminded = viewModel.hasReminder(event, reminders),
                    onClick = {
                        if (event.channels.size > 1) picking = event else onPlay(event.channel.channelId)
                    },
                    onRemind = { viewModel.toggleReminder(event) },
                )
            }
        }
    }

    picking?.let { event ->
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text(text = event.info.match, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.sport_pick_channel),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    event.channels.forEach { channel ->
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    picking = null
                                    onPlay(channel.channelId)
                                }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun MatchCard(
    event: SportEvent,
    now: Long,
    showKind: Boolean,
    reminded: Boolean,
    onClick: () -> Unit,
    onRemind: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val live = event.isLive(now)
    val more = event.channels.size - 1
    val channelText = if (more > 0) {
        "${event.channel.name} · ${stringResource(R.string.sport_more_channels, more)}"
    } else {
        event.channel.name
    }
    val detail = listOfNotNull(event.info.kind.label().takeIf { showKind }, event.info.competition).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Glass.RowShape)
            .glass(Glass.RowShape)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatTime(event.startMs),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(56.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.info.match,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (live) {
                Text(
                    text = stringResource(R.string.sport_live),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.error,
                    modifier = Modifier
                        .padding(vertical = 2.dp)
                        .background(colors.error.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = channelText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Podsetnik se nudi dok utakmica nije počela; uključen ostaje vidljiv da može da se ukloni.
        if (reminded || event.startMs > now) {
            // Podsetnik traži istu dozvolu za obaveštenja kao snimanje.
            val toggle = rememberRecordingToggle(isRecording = reminded, toggle = onRemind)
            IconButton(onClick = toggle) {
                Icon(
                    imageVector = AppIcons.Bell,
                    contentDescription = stringResource(if (reminded) R.string.reminder_remove else R.string.reminder_add),
                    tint = if (reminded) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
        }
    }
}
