package com.bane23.iptvplayer.ui.mobile

import androidx.paging.LoadState
import com.bane23.iptvplayer.ui.common.LoadingMessage
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.bane23.iptvplayer.ui.common.guide.GuideLinkFlowState
import com.bane23.iptvplayer.ui.common.AppMessages
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalContext
import com.bane23.iptvplayer.ui.common.ChannelLogo
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.Program
import com.bane23.iptvplayer.ui.common.guide.GuideCell
import com.bane23.iptvplayer.ui.common.guide.GuideSelection
import com.bane23.iptvplayer.ui.common.guide.GuideRecordings
import com.bane23.iptvplayer.ui.common.guide.GuideViewModel
import com.bane23.iptvplayer.ui.common.recording.RecordingNotices
import com.bane23.iptvplayer.ui.common.recording.rememberRecordingToggle
import com.bane23.iptvplayer.ui.common.guide.formatDayTime
import com.bane23.iptvplayer.ui.common.guide.formatTime
import com.bane23.iptvplayer.ui.common.guide.message
import com.bane23.iptvplayer.ui.common.guide.timeRange
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.ui.common.theme.glassSelected

/** Na telefonu se odjednom vidi sat i po programa. */
private const val WINDOW_MS = 90 * 60_000L

/**
 * TV vodič na telefonu. Položeno: za svaki kanal red emisija na zajedničkoj vremenskoj osi.
 * Uspravno, gde za vremensku osu nema širine: spisak kanala sa emisijom koja traje i onom koja sledi.
 * Oba prikaza dele isto izabrano vreme, pa okretanje telefona ne menja gde je korisnik stao.
 */
@Composable
fun MobileGuideScreen(
    playlistId: Long,
    categoryId: Long?,
    onPlay: (Long) -> Unit,
    onArchive: (Long) -> Unit,
    onPlayArchive: (Long, Program) -> Unit,
    onBack: () -> Unit,
    viewModel: GuideViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId, categoryId) { viewModel.open(playlistId, categoryId) }
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    RecordingNotices(viewModel.recordingNotice)
    var linkChannel by remember { mutableStateOf<Channel?>(null) }
    linkChannel?.let { channel -> MobileEpgLinkDialog(channel = channel, onClose = { linkChannel = null }) }
    // Kanali bez programa: znak sa brojem u zaglavlju pokreće povezivanje jedan po jedan.
    val missing by viewModel.missingCount.collectAsStateWithLifecycle()
    val linkScope = rememberCoroutineScope()
    val linkContext = LocalContext.current
    val linkFlow = remember {
        GuideLinkFlowState(
            onFinish = viewModel::reloadMissing,
            onDone = { AppMessages.show(linkContext, R.string.epg_flow_done) },
        )
    }
    LaunchedEffect(status.refreshedAt) { viewModel.reloadMissing() }
    linkFlow.current?.let { channel ->
        MobileEpgLinkDialog(channel = channel, onClose = linkFlow::finish, flow = linkFlow.flow(viewModel::markNoGuide))
    }
    val channels = viewModel.channelList.collectAsLazyPagingItems()
    val now = System.currentTimeMillis()
    val portrait = !isLandscape()
    // Uspravno: kanal čiji je ceo program otvoren preko spiska.
    var scheduleChannel by remember { mutableStateOf<Channel?>(null) }
    BackHandler(enabled = scheduleChannel != null) { scheduleChannel = null }
    // Trenutak koji spisak prikazuje: sada, ili početak izabranog vremena kad se ide ranije ili kasnije.
    val listAt = if (now >= ui.windowStart && now < ui.windowStart + LIST_SLOT_MS) now else ui.windowStart

    Box {
    AppScaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            SectionTopBar(title = stringResource(R.string.guide_title), onBack = onBack) {
                if (!status.loading) {
                    ToolbarIcon(AppIcons.Refresh, stringResource(R.string.action_refresh), viewModel::refresh)
                }
            }
            Text(
                text = status.message(),
                style = MaterialTheme.typography.bodySmall,
                color = if (status.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (missing > 0) {
                TextButton(
                    onClick = { linkScope.launch { linkFlow.start(viewModel.missingChannels()) } },
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = "⚠ " + pluralStringResource(R.plurals.guide_missing, missing, missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { viewModel.shift(-1) }) { Text(stringResource(R.string.guide_earlier)) }
                Text(
                    text = if (portrait) {
                        formatDayTime(listAt)
                    } else {
                        "${formatDayTime(ui.windowStart)} – ${formatTime(ui.windowStart + WINDOW_MS)}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                TextButton(onClick = viewModel::jumpToNow) { Text(stringResource(R.string.guide_now)) }
                TextButton(onClick = { viewModel.shift(1) }) { Text(stringResource(R.string.guide_later)) }
            }

            Box(modifier = Modifier.weight(1f)) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (portrait) 4.dp else 0.dp),
                ) {
                    items(count = channels.itemCount, key = channels.itemKey { it.id }) { index ->
                        val channel = channels[index]
                        if (channel != null && portrait) {
                            GuideListRow(
                                channel = channel,
                                at = listAt,
                                windowStart = ui.windowStart,
                                reloadKey = status.refreshedAt,
                                viewModel = viewModel,
                                onPlay = { onPlay(channel.id) },
                                onSchedule = { scheduleChannel = channel },
                            )
                        } else if (channel != null) {
                            GuideRow(
                                channel = channel,
                                windowStart = ui.windowStart,
                                reloadKey = status.refreshedAt,
                                now = now,
                                selection = ui.selection,
                                recordings = recordings,
                                reminders = reminders,
                                viewModel = viewModel,
                            )
                        } else {
                            Box(modifier = Modifier.height(ROW_HEIGHT + 28.dp))
                        }
                    }
                }
                // Kanali se čitaju duže od trena: poruka da aplikacija nije stala.
                if (channels.itemCount == 0 && channels.loadState.refresh is LoadState.Loading) {
                    LoadingMessage(Modifier.align(Alignment.Center))
                }
            }

            ui.selection?.let { selection ->
                val program = selection.program
                val marked = program != null && recordings.marks(selection.channel, program, now)
                val record = rememberRecordingToggle(isRecording = marked) {
                    if (program != null) viewModel.toggleRecording(selection.channel, program)
                }
                val hasReminder = program != null && GuideRecordings.key(selection.channel, program.startMs) in reminders
                // Podsetnik traži istu dozvolu za obaveštenja kao snimanje.
                val remind = rememberRecordingToggle(isRecording = hasReminder) {
                    if (program != null) viewModel.toggleReminder(selection.channel, program)
                }
                SelectionPanel(
                    selection = selection,
                    // Kanal bez programa u vodiču može ručno da se poveže sa kanalom iz vodiča.
                    onLink = if (program == null) ({ linkChannel = selection.channel }) else null,
                    remindLabel = when {
                        program == null || program.startMs <= now -> null
                        hasReminder -> stringResource(R.string.reminder_remove)
                        else -> stringResource(R.string.reminder_add)
                    },
                    onRemind = remind,
                    // Snimanje se nudi za emisiju koja još nije završena.
                    recordLabel = when {
                        program == null || program.stopMs <= now -> null
                        marked && program.startMs > now -> stringResource(R.string.recording_schedule_cancel)
                        marked -> stringResource(R.string.recording_stop)
                        program.startMs > now -> stringResource(R.string.recording_schedule)
                        else -> stringResource(R.string.recording_chip)
                    },
                    onRecord = record,
                    onPlay = { onPlay(selection.channel.id) },
                    onArchive = { onArchive(selection.channel.id) },
                    // Završena emisija kanala sa arhivom može da se pusti pravo odavde.
                    onPlayProgram = program?.takeIf { selection.hasArchive && it.stopMs <= now }
                        ?.let { past -> { onPlayArchive(selection.channel.id, past) } },
                    onClose = viewModel::clearSelection,
                )
            }
        }
    }
    // Ceo program kanala, isti panel kao „Program” u plejeru; dodir van njega ga zatvara.
    val opened = scheduleChannel
    if (portrait && opened != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .pointerInput(Unit) { detectTapGestures { scheduleChannel = null } },
        ) {
            MobileChannelSchedulePanel(channel = opened, onArchive = { onArchive(opened.id) }, guide = viewModel)
        }
    }
    }
}

/**
 * Red kanala u uspravnom vodiču: logo, emisija koja traje u trenutku [at] sa trakom koliko je
 * prošlo, i emisija koja sledi. Dodir pušta kanal, strelica otvara ceo program kanala.
 */
@Composable
private fun GuideListRow(
    channel: Channel,
    at: Long,
    windowStart: Long,
    reloadKey: Long?,
    viewModel: GuideViewModel,
    onPlay: () -> Unit,
    onSchedule: () -> Unit,
) {
    val programs by produceState(emptyList<Program>(), channel.id, windowStart, reloadKey) {
        value = viewModel.row(channel.id, windowStart, LIST_AHEAD_MS).mapNotNull { it.program }
    }
    val current = programs.firstOrNull { it.startMs <= at && it.stopMs > at }
    val next = programs.firstOrNull { it.startMs >= (current?.stopMs ?: at) }
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .height(LIST_ROW_HEIGHT)
            .clip(Glass.RowShape)
            .glass()
            .clickable(onClick = onPlay)
            .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(url = channel.logo, name = channel.name, size = 40.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Text(text = channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (current == null && next == null) {
                Text(
                    text = stringResource(R.string.guide_no_data),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.6f),
                    maxLines = 1,
                )
            }
            if (current != null) {
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val length = (current.stopMs - current.startMs).coerceAtLeast(1)
                Box(
                    modifier = Modifier
                        .padding(vertical = 3.dp)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(colors.onSurfaceVariant.copy(alpha = 0.15f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(((at - current.startMs).toFloat() / length).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(colors.primary.copy(alpha = 0.85f)),
                    )
                }
            }
            if (next != null) {
                Text(
                    text = "${formatTime(next.startMs)}  ${next.title}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onSchedule) {
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = stringResource(R.string.player_schedule),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

/** Koliko unapred uspravni spisak traži emisije, da nađe i onu koja sledi posle duge emisije. */
private const val LIST_AHEAD_MS = 4 * 60 * 60_000L
private val LIST_ROW_HEIGHT = 72.dp

/** Korak vremena u vodiču (dugmad „Ranije” i „Kasnije”). */
private const val LIST_SLOT_MS = 30 * 60_000L

@Composable
private fun GuideRow(
    channel: Channel,
    windowStart: Long,
    reloadKey: Long?,
    now: Long,
    selection: GuideSelection?,
    recordings: GuideRecordings,
    reminders: Set<String>,
    viewModel: GuideViewModel,
) {
    val cells by produceState(emptyList<GuideCell>(), channel.id, windowStart, reloadKey) {
        value = viewModel.row(channel.id, windowStart, WINDOW_MS)
    }
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(
            text = channel.name,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 2.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ROW_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (cells.isEmpty()) {
                EmptyCell(Modifier.weight(1f), onClick = { viewModel.select(channel, null) })
            }
            for (cell in cells) {
                val program = cell.program
                if (program == null) {
                    EmptyCell(Modifier.weight(cell.weight), onClick = { viewModel.select(channel, null) })
                } else {
                    val live = program.startMs <= now && program.stopMs > now
                    val selected = selection?.channel?.id == channel.id && selection.program == program
                    val cellShape = Glass.SmallShape
                    val accent = MaterialTheme.colorScheme.primary
                    val textColor = when {
                        selected -> accent
                        live -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Box(
                        modifier = Modifier
                            .weight(cell.weight)
                            .fillMaxHeight()
                            .clip(cellShape)
                            .then(
                                when {
                                    selected -> Modifier.glassSelected(accent, cellShape)
                                    // Emisija koja je u toku je svetlija pločica, bez boje.
                                    live -> Modifier.glass(cellShape, strong = true)
                                    else -> Modifier.glass(cellShape)
                                },
                            )
                            .clickable { viewModel.select(channel, program) }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = when {
                                recordings.marks(channel, program, now) -> "● ${program.title}"
                                GuideRecordings.key(channel, program.startMs) in reminders -> "🔔 ${program.title}"
                                else -> program.title
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCell(modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(Glass.SmallShape)
            .background(Glass.Fill.copy(alpha = 0.03f))
            .clickable(onClick = onClick),
    )
}

/** Detalji izabrane emisije, dugme za gledanje kanala i, ako kanal ima arhivu, ulaz u nju. */
@Composable
private fun SelectionPanel(
    selection: GuideSelection,
    onLink: (() -> Unit)?,
    remindLabel: String?,
    onRemind: () -> Unit,
    recordLabel: String?,
    onRecord: () -> Unit,
    onPlay: () -> Unit,
    onArchive: () -> Unit,
    onPlayProgram: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val program = selection.program
    Surface(tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = selection.channel.name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = program?.title ?: stringResource(R.string.guide_no_data),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (program != null) {
                Text(
                    text = program.timeRange(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                program.description?.let { description ->
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState(), reverseScrolling = true)
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
                if (onLink != null) {
                    TextButton(onClick = onLink) { Text(stringResource(R.string.epg_link_action), maxLines = 1) }
                }
                if (remindLabel != null) {
                    TextButton(onClick = onRemind) { Text(remindLabel, maxLines = 1) }
                }
                if (recordLabel != null) {
                    TextButton(onClick = onRecord) { Text(recordLabel, maxLines = 1) }
                }
                if (selection.hasArchive) {
                    TextButton(onClick = onArchive) { Text(stringResource(R.string.archive_title)) }
                }
                if (onPlayProgram != null) {
                    // Prvo dugme pušta baš tu emisiju, a kanal uživo je odmah pored.
                    TextButton(onClick = onPlay) { Text(stringResource(R.string.archive_watch_live), maxLines = 1) }
                    Button(onClick = onPlayProgram) { Text(stringResource(R.string.archive_play_program), maxLines = 1) }
                } else {
                    Button(onClick = onPlay) { Text(stringResource(R.string.guide_watch)) }
                }
            }
        }
    }
}

private val ROW_HEIGHT = 52.dp
