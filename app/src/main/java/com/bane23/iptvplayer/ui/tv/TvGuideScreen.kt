package com.bane23.iptvplayer.ui.tv

import androidx.paging.LoadState
import com.bane23.iptvplayer.ui.common.LoadingMessage
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.bane23.iptvplayer.ui.common.guide.GuideLinkFlowState
import com.bane23.iptvplayer.ui.common.AppMessages
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalContext
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.tv.material3.Icon
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import com.bane23.iptvplayer.ui.common.ChannelLogo
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import com.bane23.iptvplayer.domain.Program
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.ui.tv.text.Text
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.ui.common.guide.GuideCell
import com.bane23.iptvplayer.ui.common.guide.GuideSelection
import com.bane23.iptvplayer.ui.common.guide.GuideRecordings
import com.bane23.iptvplayer.ui.common.guide.GuideViewModel
import com.bane23.iptvplayer.ui.common.recording.RecordingNotices
import com.bane23.iptvplayer.ui.common.rememberNow
import com.bane23.iptvplayer.ui.common.guide.formatDayTime
import com.bane23.iptvplayer.ui.common.guide.formatTime
import com.bane23.iptvplayer.ui.common.guide.message
import com.bane23.iptvplayer.ui.common.guide.timeRange
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.snapshotFlow
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.ui.common.theme.glassSelected
import com.bane23.iptvplayer.ui.common.theme.glassFocused
import com.bane23.iptvplayer.ui.common.theme.glassState
import com.bane23.iptvplayer.ui.common.theme.focusHalo

/** Na TV-u se odjednom vide dva i po sata programa. */
private const val WINDOW_MS = 150 * 60_000L

/**
 * TV vodič na TV-u: levo kanal, desno njegove emisije na zajedničkoj vremenskoj osi.
 * Fokus na emisiji prikazuje njene detalje dole, OK pušta kanal. Levo sa naziva kanala
 * pomera vodič unazad do sadašnjeg vremena (pa u bočni meni), desno sa poslednje emisije unapred.
 * Kod kanala sa arhivom OK na nazivu kanala ili na emisiji koja je završena otvara arhivu tog kanala.
 */
@Composable
fun TvGuideScreen(
    playlistId: Long,
    categoryId: Long?,
    onPlay: (Long) -> Unit,
    onArchive: (Long) -> Unit,
    onPlayArchive: (Long, Program) -> Unit,
    viewModel: GuideViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId, categoryId) { viewModel.open(playlistId, categoryId) }
    // Izabrana emisija se menja na svaki korak D-pada; čita je samo donji panel, pa se mreža ne crta iznova.
    val uiState = viewModel.ui.collectAsStateWithLifecycle()
    val windowStart by remember { derivedStateOf { uiState.value.windowStart } }
    val status by viewModel.status.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    // Buduća emisija na kojoj je pritisnut OK: nudi se snimanje i podsetnik.
    var futureMenu by remember { mutableStateOf<GuideSelection?>(null) }
    futureMenu?.let { picked ->
        val program = picked.program
        if (program != null) {
            val recorded = recordings.marks(picked.channel, program, System.currentTimeMillis())
            val reminded = GuideRecordings.key(picked.channel, program.startMs) in reminders
            TvActionDialog(
                title = program.title,
                options = listOf(
                    stringResource(if (reminded) R.string.reminder_remove else R.string.reminder_add),
                    stringResource(if (recorded) R.string.recording_schedule_cancel else R.string.recording_schedule),
                ),
                onSelect = { option ->
                    if (option == 0) viewModel.toggleReminder(picked.channel, program) else viewModel.toggleRecording(picked.channel, program)
                },
                onClose = { futureMenu = null },
            )
        }
    }
    // Završena emisija kanala sa arhivom na kojoj je pritisnut OK: pušta se ona, kanal uživo ili spisak arhive.
    var pastMenu by remember { mutableStateOf<GuideSelection?>(null) }
    pastMenu?.let { picked ->
        val program = picked.program
        if (program != null) {
            TvActionDialog(
                title = program.title,
                options = listOf(
                    stringResource(R.string.archive_play_program),
                    stringResource(R.string.archive_watch_live),
                    stringResource(R.string.archive_title),
                ),
                onSelect = { option ->
                    when (option) {
                        0 -> onPlayArchive(picked.channel.id, program)
                        1 -> onPlay(picked.channel.id)
                        else -> onArchive(picked.channel.id)
                    }
                },
                onClose = { pastMenu = null },
            )
        }
    }
    // Kanal na čijem je nazivu dugo držan OK: ručno povezivanje sa programom iz vodiča.
    var linkChannel by remember { mutableStateOf<Channel?>(null) }
    linkChannel?.let { channel -> TvEpgLinkDialog(channel = channel, onClose = { linkChannel = null }) }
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
        TvEpgLinkDialog(channel = channel, onClose = linkFlow::finish, flow = linkFlow.flow(viewModel::markNoGuide))
    }
    RecordingNotices(viewModel.recordingNotice)
    val channels = viewModel.channelList.collectAsLazyPagingItems()
    val firstFocus = remember { FocusRequester() }
    // Kanal na kome je fokus bio poslednji put, da se posle povratka iz plejera nastavi odatle.
    var lastChannelId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Početak emisije na kojoj je fokus bio (null na nazivu kanala), da se vrati baš na nju.
    var lastProgramStart by rememberSaveable { mutableStateOf<Long?>(null) }
    var restoreChannelId by remember { mutableStateOf(lastChannelId) }
    var restoreProgramStart by remember { mutableStateOf(lastProgramStart) }
    // Desno iz bočnog menija vraća fokus na kanal i emisiju gde je bio, a ne na red u visini stavke menija
    // (Bane, test 8. 12. 2026: sa RTS 3 se vraćalo na red ispod).
    val railReturn = LocalTvRailReturn.current
    DisposableEffect(railReturn) {
        val restore = {
            val channelId = lastChannelId
            if (channelId != null) {
                restoreProgramStart = lastProgramStart
                restoreChannelId = channelId
            }
            channelId != null
        }
        railReturn.restore = restore
        onDispose { if (railReturn.restore === restore) railReturn.restore = null }
    }
    // Prvi ulazak u vodič: fokus ide na emisiju koja traje na prvom kanalu, ne na dugmad gore.
    var focusFirstRow by remember { mutableStateOf(lastChannelId == null) }
    // Vreme se osvežava povremeno, ne pri svakom crtanju: inače svaki korak iznova crta sve redove vodiča.
    val now by rememberNow()

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Pozadinu (i svetlo) crta početni ekran; Vodič je njegova kartica.
            // Margine zbog overscan-a na televizorima.
            .padding(horizontal = 48.dp, vertical = 27.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.guide_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = status.message(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Početni fokus mora biti na nekom elementu, inače daljinski ne radi ništa.
            TvOutlinedButton(onClick = { viewModel.shift(-1) }, modifier = Modifier.focusRequester(firstFocus)) {
                Text(stringResource(R.string.guide_earlier))
            }
            TvOutlinedButton(onClick = viewModel::jumpToNow) { Text(stringResource(R.string.guide_now)) }
            TvOutlinedButton(onClick = { viewModel.shift(1) }) { Text(stringResource(R.string.guide_later)) }
            // Dok traje osvežavanje dugme samo ne radi ništa: isključeno dugme bi izgubilo fokus.
            TvOutlinedButton(onClick = { if (!status.loading) viewModel.refresh() }) {
                Text(stringResource(R.string.action_refresh))
            }
            if (missing > 0) {
                TvOutlinedButton(onClick = { linkScope.launch { linkFlow.start(viewModel.missingChannels()) } }) {
                    Text("⚠ " + pluralStringResource(R.plurals.guide_missing, missing, missing))
                }
            }
            TvClock(modifier = Modifier.padding(start = 12.dp))
        }
        Text(
            text = "${formatDayTime(windowStart)} – ${formatTime(windowStart + WINDOW_MS)}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = CHANNEL_WIDTH + 8.dp, top = 12.dp, bottom = 4.dp),
        )
        TimeRuler(windowStart = windowStart, now = now)

        Box(modifier = Modifier.weight(1f)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(count = channels.itemCount, key = channels.itemKey { it.id }) { index ->
                    val channel = channels[index]
                    if (channel != null) {
                        GuideRow(
                            channel = channel,
                            windowStart = windowStart,
                            reloadKey = status.refreshedAt,
                            now = now,
                            recordings = recordings,
                            reminders = reminders,
                            onFuture = { program -> futureMenu = GuideSelection(channel, program) },
                            onPast = { program -> pastMenu = GuideSelection(channel, program) },
                            viewModel = viewModel,
                            onPlay = { onPlay(channel.id) },
                            onArchive = { onArchive(channel.id) },
                            onLink = { linkChannel = channel },
                            onFocused = { programStart ->
                                lastChannelId = channel.id
                                lastProgramStart = programStart
                            },
                            restoreFocus = channel.id == restoreChannelId || (focusFirstRow && index == 0),
                            restoreProgramStart = if (focusFirstRow) NOW_PROGRAM else restoreProgramStart,
                            onFocusRestored = {
                                restoreChannelId = null
                                focusFirstRow = false
                            },
                        )
                    } else {
                        Box(modifier = Modifier.height(ROW_HEIGHT))
                    }
                }
            }
            // Kanali se čitaju duže od trena: poruka da aplikacija nije stala.
            if (channels.itemCount == 0 && channels.loadState.refresh is LoadState.Loading) {
                LoadingMessage(Modifier.align(Alignment.Center))
            }
            NowLine(windowStart = windowStart, now = now)
        }

        SelectionPanel(selected = { uiState.value.selection })
    }
    LaunchedEffect(Unit) {
        // Fokus ide na zapamćen kanal (pri prvom ulasku na prvi kanal) čim njegov red stigne. Ako red
        // ne stigne na ekran, od toga se odustaje i fokus ide na dugmad gore, da daljinski ne ostane bez fokusa.
        // Kod velikih lista prvi kanali stižu tek posle sekundu-dve: odbrojavanje kreće kad spisak stigne
        // (najduže se čeka [LIST_WAIT_MS]), inače bi fokus otišao na „Ranije” pre nego što redovi postoje.
        withTimeoutOrNull(LIST_WAIT_MS) {
            snapshotFlow { channels.itemCount > 0 && channels.peek(0) != null }.first { it }
        }
        delay(FOCUS_RESTORE_TIMEOUT_MS)
        if (restoreChannelId != null || focusFirstRow) {
            restoreChannelId = null
            focusFirstRow = false
            firstFocus.tryRequestFocus()
        }
    }
}

/** Mesto vremena [time] u mreži emisija, od 0 (početak prozora) do 1 (kraj); null kad je van prozora. */
private fun windowFraction(windowStart: Long, time: Long): Float? =
    ((time - windowStart).toFloat() / WINDOW_MS).takeIf { it in 0f..1f }

/**
 * Red sa satima iznad mreže, na svakih pola sata, poravnat sa emisijama ispod (počinje posle kolone
 * kanala). Trenutno vreme ima akcentnu oznaku na mestu linije „sada”.
 */
@Composable
private fun TimeRuler(windowStart: Long, now: Long) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(RULER_HEIGHT)
            .padding(start = CHANNEL_WIDTH + GRID_GAP),
    ) {
        val width = maxWidth
        var tick = windowStart - windowStart % TICK_MS + if (windowStart % TICK_MS == 0L) 0 else TICK_MS
        while (tick < windowStart + WINDOW_MS) {
            val fraction = windowFraction(windowStart, tick) ?: break
            Row(
                modifier = Modifier
                    .offset(x = width * fraction)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(colors.onSurfaceVariant.copy(alpha = 0.35f)),
                )
                Text(
                    text = formatTime(tick),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            tick += TICK_MS
        }
        windowFraction(windowStart, now)?.let { fraction ->
            Text(
                text = formatTime(now),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onPrimary,
                maxLines = 1,
                modifier = Modifier
                    .offset(x = width * fraction - NOW_LABEL_SHIFT)
                    .align(Alignment.CenterStart)
                    .background(colors.primary, Glass.SmallShape)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}

/** Tanka akcentna linija trenutnog vremena preko svih redova vodiča; ne prima fokus ni dodir. */
@Composable
private fun NowLine(windowStart: Long, now: Long) {
    val fraction = windowFraction(windowStart, now) ?: return
    val color = MaterialTheme.colorScheme.primary
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = CHANNEL_WIDTH + GRID_GAP),
    ) {
        Box(
            modifier = Modifier
                .offset(x = maxWidth * fraction - 1.dp)
                .width(2.dp)
                .fillMaxHeight()
                .background(color),
        )
    }
}

@Composable
private fun GuideRow(
    channel: Channel,
    windowStart: Long,
    reloadKey: Long?,
    now: Long,
    recordings: GuideRecordings,
    reminders: Set<String>,
    onFuture: (Program) -> Unit,
    onPast: (Program) -> Unit,
    viewModel: GuideViewModel,
    onPlay: () -> Unit,
    onArchive: () -> Unit,
    onLink: () -> Unit,
    onFocused: (programStart: Long?) -> Unit,
    restoreFocus: Boolean,
    restoreProgramStart: Long?,
    onFocusRestored: () -> Unit,
) {
    val cells by produceState(emptyList<GuideCell>(), channel.id, windowStart, reloadKey) {
        value = viewModel.row(channel.id, windowStart, WINDOW_MS)
    }
    val channelFocus = remember { FocusRequester() }
    // Desno na poslednjoj emisiji pomera vreme; fokus ostaje desno, na istoj emisiji (ako se nastavlja)
    // ili na poslednjoj, umesto da skoči na naziv kanala.
    val shiftFocus = remember { FocusRequester() }
    var shiftTarget by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(cells) {
        if (shiftTarget != null) {
            shiftFocus.tryRequestFocus()
            shiftTarget = null
        }
    }
    // Povratak iz plejera: fokus ide na emisiju na kojoj je bio, a ako je više nema, na naziv kanala.
    val restoreCellFocus = remember { FocusRequester() }
    if (restoreFocus) {
        val waitForCells = restoreProgramStart != null && cells.isEmpty()
        LaunchedEffect(waitForCells) {
            if (waitForCells) return@LaunchedEffect
            if (restoreProgramStart != null) withFrameNanos { }
            if (restoreProgramStart == null || !restoreCellFocus.tryRequestFocus()) channelFocus.tryRequestFocus()
            onFocusRestored()
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val hasArchive = channel.archiveDays != null
        GuideBox(
            text = channel.name,
            highlighted = false,
            channelCell = true,
            channelLogo = channel.logo,
            archive = hasArchive,
            onFocused = {
                onFocused(null)
                viewModel.select(channel, null)
            },
            onClick = if (hasArchive) onArchive else onPlay,
            onLongClick = onLink,
            modifier = Modifier
                .width(CHANNEL_WIDTH)
                .focusRequester(channelFocus)
                .onPreviewKeyEvent { event ->
                    // Levo vraća vreme do sadašnjeg; odatle levo ide u bočni meni (ranije: dugme „Ranije”).
                    val left = event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT &&
                        !viewModel.atOrBeforeNow()
                    if (left && event.type == KeyEventType.KeyDown) viewModel.shift(-1)
                    left
                },
        )
        val lastIndex = cells.lastIndex
        val targetIndex = shiftTarget?.let { start ->
            cells.indexOfFirst { it.program?.startMs == start }.takeIf { it >= 0 }
        } ?: lastIndex
        // Kanal bez programa u ovom periodu: u praznoj pločici piše da programa nema, da vodič ne izgleda prazno.
        val noProgramme = cells.isNotEmpty() && cells.all { it.program == null }
        val noProgrammeText = stringResource(R.string.guide_no_programme)
        cells.forEachIndexed { index, cell ->
            val program = cell.program
            val marked = program != null && recordings.marks(channel, program, now)
            GuideBox(
                text = when {
                    marked -> "● ${program?.title.orEmpty()}"
                    program != null && GuideRecordings.key(channel, program.startMs) in reminders -> "🔔 ${program.title}"
                    noProgramme && index == 0 -> noProgrammeText
                    else -> program?.title.orEmpty()
                },
                muted = noProgramme,
                highlighted = program != null && program.startMs <= now && program.stopMs > now,
                onFocused = {
                    onFocused(program?.startMs)
                    viewModel.select(channel, program)
                },
                // Buduća emisija nudi podsetnik i snimanje, završena (uz arhivu) puštanje; ostalo pušta kanal.
                onClick = when {
                    program != null && program.startMs > now -> ({ onFuture(program) })
                    hasArchive && program != null && program.stopMs <= now -> ({ onPast(program) })
                    else -> onPlay
                },
                modifier = Modifier
                    .weight(cell.weight)
                    .then(if (index == targetIndex) Modifier.focusRequester(shiftFocus) else Modifier)
                    .then(
                        if (restoreFocus && program != null && program.isRestoreTarget(restoreProgramStart, now)) {
                            Modifier.focusRequester(restoreCellFocus)
                        } else {
                            Modifier
                        },
                    )
                    .onPreviewKeyEvent { event ->
                        val right = index == lastIndex &&
                            event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
                        if (right && event.type == KeyEventType.KeyDown) {
                            shiftTarget = program?.startMs ?: -1L
                            viewModel.shift(1)
                        }
                        right
                    },
            )
        }
    }
}

/** Jedno polje u mreži: fokusirano je obojeno akcentnom bojom, emisija koja je u toku blago istaknuta. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GuideBox(
    text: String,
    highlighted: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    // Prigušen tekst (natpis da kanal nema program); u fokusu je uobičajene boje.
    muted: Boolean = false,
    // Polje kanala: logo levo od imena (kao u Uživo) i ikonica arhive desno, umesto znaka „↺” u tekstu.
    channelCell: Boolean = false,
    channelLogo: String? = null,
    archive: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = Glass.SmallShape
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(shape)
            .then(
                when {
                    focused -> Modifier.glassFocused(colors.primary, shape)
                    // Emisija koja je u toku je svetlija pločica.
                    highlighted -> Modifier.glass(shape, strong = true)
                    else -> Modifier.glass(shape)
                },
            )
            .onFocusChanged {
                if (it.isFocused && !focused) onFocused()
                focused = it.isFocused
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val textColor = when {
            focused -> colors.onPrimary
            muted -> colors.onSurfaceVariant
            else -> colors.onSurface
        }
        if (!channelCell) {
            Text(
                text = text,
                color = textColor,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(url = channelLogo, name = text, size = 32.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = text,
                    color = textColor,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (archive) {
                    Icon(
                        imageVector = AppIcons.Archive,
                        contentDescription = stringResource(R.string.archive_title),
                        tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp).size(18.dp),
                    )
                }
            }
        }
    }
}

/** Detalji emisije koja ima fokus. Visina je stalna, da se mreža ne pomera dok se lista. */
@Composable
private fun SelectionPanel(selected: () -> GuideSelection?) {
    val selection = selected()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(PANEL_HEIGHT)
            .padding(top = 12.dp),
    ) {
        if (selection == null) return@Column
        val program = selection.program
        // Kod kanala sa arhivom piše šta OK radi na emisiji koja je završena.
        val now = System.currentTimeMillis()
        val archiveHint = stringResource(R.string.archive_hint_tv).takeIf {
            selection.hasArchive && program != null && program.stopMs <= now
        }
        // Kod buduće emisije piše šta OK radi: nudi podsetnik i snimanje.
        val recordHint = if (program != null && program.startMs > now) stringResource(R.string.guide_hint_future_tv) else null
        // Na nazivu kanala piše da dugi OK povezuje kanal sa programom iz vodiča.
        val linkHint = if (program == null) stringResource(R.string.epg_link_hint_tv) else null
        Text(
            text = listOfNotNull(selection.channel.name, program?.timeRange(), archiveHint, recordHint, linkHint).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = program?.title ?: stringResource(R.string.guide_no_data),
            style = MaterialTheme.typography.titleMedium,
            color = if (program != null) MaterialTheme.colorScheme.onBackground else Color.Gray,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        program?.description?.let { description ->
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val FOCUS_RESTORE_TIMEOUT_MS = 1_500L
private const val LIST_WAIT_MS = 6_000L

/** Umesto početka emisije: fokus ide na emisiju koja upravo traje. */
private const val NOW_PROGRAM = Long.MIN_VALUE

private fun Program.isRestoreTarget(start: Long?, now: Long): Boolean =
    if (start == NOW_PROGRAM) startMs <= now && stopMs > now else startMs == start
private val CHANNEL_WIDTH = 220.dp
private val ROW_HEIGHT = 56.dp
private val RULER_HEIGHT = 26.dp

// Razmak između kolone kanala i prve emisije (isti kao razmak između polja u redu).
private val GRID_GAP = 4.dp
private const val TICK_MS = 30 * 60_000L

// Oznaka trenutnog vremena stoji levo od linije, otprilike centrirana na njoj.
private val NOW_LABEL_SHIFT = 24.dp
private val PANEL_HEIGHT = 112.dp
