package com.bane23.iptvplayer.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.epg.SportEvent
import com.bane23.iptvplayer.data.epg.SportKind
import com.bane23.iptvplayer.ui.common.ChannelLogo
import com.bane23.iptvplayer.ui.common.SportViewModel
import com.bane23.iptvplayer.ui.common.guide.formatTime
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.label
import com.bane23.iptvplayer.ui.common.recording.RecordingNotices
import com.bane23.iptvplayer.ui.common.rememberNow
import com.bane23.iptvplayer.ui.common.sportDayLabel
import com.bane23.iptvplayer.ui.common.sportView
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.focusHalo
import com.bane23.iptvplayer.ui.common.theme.glassState
import com.bane23.iptvplayer.ui.tv.text.Text

/**
 * Odeljak Sport na TV-u: utakmice iz vodiča liste. Levo dani, gore sportovi, u redu vreme, utakmica i
 * kanal koji je prenosi. OK na utakmici nudi gledanje, podsetnik i druge kanale sa istom utakmicom.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvSportScreen(onPlay: (channelId: Long) -> Unit, viewModel: SportViewModel = hiltViewModel()) {
    val events by viewModel.events.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val now by rememberNow()
    var day by rememberSaveable { mutableStateOf<Long?>(null) }
    var kind by rememberSaveable { mutableStateOf<SportKind?>(null) }
    val view = remember(events, now, day, kind) { sportView(events.orEmpty(), now, day, kind) }
    val firstFocus = remember { FocusRequester() }
    // Ulazak u dane, odnosno čipove, ide na izabranu stavku, a ne na onu koja je slučajno u visini fokusa.
    val dayFocus = remember { FocusRequester() }
    val kindFocus = remember { FocusRequester() }
    var menu by remember { mutableStateOf<SportEvent?>(null) }
    var channelsOf by remember { mutableStateOf<SportEvent?>(null) }
    RecordingNotices(viewModel.notice)

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Pozadinu crta početni ekran; margine zbog overscan-a.
            .padding(horizontal = 48.dp, vertical = 27.dp),
    ) {
        TvHeader(title = stringResource(R.string.sport_title), modifier = Modifier.padding(bottom = 12.dp))
        Row(modifier = Modifier.weight(1f)) {
            // Najviše nedelju dana i nekoliko sportova: obični Column i Row, da izabrana stavka uvek postoji
            // (na nju vodi focusRestorer).
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .width(180.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp)
                    .focusRestorer(dayFocus)
                    .focusGroup(),
            ) {
                view.days.forEach { item ->
                    TvTextRow(
                        text = sportDayLabel(item, now),
                        selected = item == view.day,
                        onClick = { day = item },
                        modifier = if (item == view.day) Modifier.focusRequester(dayFocus) else Modifier,
                    )
                }
            }
            Column(modifier = Modifier.padding(start = 16.dp).weight(1f)) {
                if (view.kinds.size > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp)
                            .focusRestorer(kindFocus)
                            .focusGroup(),
                    ) {
                        run {
                            SportChip(
                                text = stringResource(R.string.sport_all),
                                selected = view.kind == null,
                                onClick = { kind = null },
                                modifier = if (view.kind == null) Modifier.focusRequester(kindFocus) else Modifier,
                            )
                        }
                        view.kinds.forEach { item ->
                            SportChip(
                                text = item.label(),
                                selected = view.kind == item,
                                onClick = { kind = item },
                                modifier = if (view.kind == item) Modifier.focusRequester(kindFocus) else Modifier,
                            )
                        }
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .focusGroup(),
                ) {
                    items(view.shown, key = { it.startMs.toString() + it.info.match + it.channel.channelId }) { event ->
                        MatchRow(
                            event = event,
                            now = now,
                            showKind = view.kind == null,
                            reminded = viewModel.hasReminder(event, reminders),
                            onClick = { menu = event },
                            modifier = if (event == view.shown.firstOrNull()) Modifier.focusRequester(firstFocus) else Modifier,
                        )
                    }
                }
            }
        }
    }
    // Ulazak u odeljak: fokus ide na prvu utakmicu.
    val hasRows = view.shown.isNotEmpty()
    LaunchedEffect(hasRows) { if (hasRows) firstFocus.tryRequestFocus() }

    menu?.let { event ->
        val reminded = viewModel.hasReminder(event, reminders)
        val canRemind = reminded || event.startMs > System.currentTimeMillis()
        val options = buildList {
            add(SportAction.WATCH to stringResource(R.string.sport_watch, event.channel.name))
            if (canRemind) add(SportAction.REMIND to stringResource(if (reminded) R.string.reminder_remove else R.string.reminder_add))
            if (event.channels.size > 1) add(SportAction.CHANNELS to stringResource(R.string.sport_other_channels, event.channels.size - 1))
        }
        TvActionDialog(
            title = event.info.match,
            options = options.map { it.second },
            onSelect = { index ->
                when (options[index].first) {
                    SportAction.WATCH -> onPlay(event.channel.channelId)
                    SportAction.REMIND -> viewModel.toggleReminder(event)
                    SportAction.CHANNELS -> channelsOf = event
                }
            },
            onClose = { menu = null },
        )
    }
    channelsOf?.let { event ->
        val others = event.channels.drop(1)
        TvActionDialog(
            title = stringResource(R.string.sport_pick_channel),
            options = others.map { it.name },
            onSelect = { index -> onPlay(others[index].channelId) },
            onClose = { channelsOf = null },
        )
    }
}

private enum class SportAction { WATCH, REMIND, CHANNELS }

@Composable
private fun SportChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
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
private fun MatchRow(
    event: SportEvent,
    now: Long,
    showKind: Boolean,
    reminded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = Glass.RowShape
    val content = if (focused) colors.onPrimary else colors.onSurface
    val muted = content.copy(alpha = 0.7f)
    val live = event.isLive(now)
    val kindLabel = event.info.kind.label()
    val liveLabel = stringResource(R.string.sport_live)
    val more = event.channels.size - 1
    val moreLabel = if (more > 0) stringResource(R.string.sport_more_channels, more) else null
    val reminderLabel = if (reminded) stringResource(R.string.sport_reminder_on) else null
    val time = formatTime(event.startMs)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .focusHalo(focused, colors.primary)
            .clip(shape)
            .glassState(colors.primary, focused, selected = false, shape = shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .tvItemSemantics(
                listOfNotNull(
                    time,
                    kindLabel,
                    event.info.match,
                    liveLabel.takeIf { live },
                    event.info.competition,
                    event.channel.name,
                    moreLabel,
                    reminderLabel,
                ).joinToString(", "),
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = time,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = content,
            modifier = Modifier.width(64.dp),
        )
        if (showKind) {
            Text(
                text = kindLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(96.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = event.info.match,
                    style = MaterialTheme.typography.bodyLarge,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (live) LiveBadge(liveLabel, focused)
            }
            event.info.competition?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.padding(start = 12.dp).width(240.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogo(url = event.channel.logo, name = event.channel.name, size = 32.dp)
            Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                Text(
                    text = event.channel.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                moreLabel?.let {
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1)
                }
            }
        }
        Box(modifier = Modifier.width(28.dp), contentAlignment = Alignment.CenterEnd) {
            if (reminded) {
                Icon(
                    imageVector = AppIcons.Bell,
                    contentDescription = null,
                    tint = if (focused) colors.onPrimary else colors.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Oznaka „UŽIVO” uz utakmicu koja je u toku. */
@Composable
private fun LiveBadge(text: String, focused: Boolean) {
    val colors = MaterialTheme.colorScheme
    val tint = if (focused) colors.onPrimary else colors.error
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = tint,
        maxLines = 1,
        modifier = Modifier
            .padding(start = 8.dp)
            .background(tint.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}
