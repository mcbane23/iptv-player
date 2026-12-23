package com.bane23.iptvplayer.ui.tv

import com.bane23.iptvplayer.data.diag.BackgroundLog
import com.bane23.iptvplayer.ui.common.handOverBackgroundLog
import com.bane23.iptvplayer.ui.common.autoLockChoice
import androidx.activity.compose.BackHandler
import com.bane23.iptvplayer.ui.common.AppMessages
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.bane23.iptvplayer.ui.common.SettingsGroup
import com.bane23.iptvplayer.data.prefs.ScreensaverTimeout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.ui.tv.text.Text
import com.bane23.iptvplayer.ui.common.AppLanguage
import com.bane23.iptvplayer.ui.common.AppLocale
import com.bane23.iptvplayer.ui.common.label
import com.bane23.iptvplayer.ui.common.languageSummary
import com.bane23.iptvplayer.ui.common.theme.AccentColor
import com.bane23.iptvplayer.ui.common.theme.UiScale
import com.bane23.iptvplayer.data.prefs.ScreenMargin
import com.bane23.iptvplayer.ui.common.SpeedTestViewModel
import com.bane23.iptvplayer.ui.common.lines
import com.bane23.iptvplayer.ui.common.mark
import com.bane23.iptvplayer.ui.common.shortValue
import com.bane23.iptvplayer.ui.common.theme.label
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.SettingChoice
import com.bane23.iptvplayer.ui.common.SettingsViewModel
import com.bane23.iptvplayer.ui.common.UpdateViewModel
import com.bane23.iptvplayer.ui.common.HiddenChannelsViewModel
import com.bane23.iptvplayer.ui.common.crashReportValue
import com.bane23.iptvplayer.ui.common.handOverCrashReport
import com.bane23.iptvplayer.ui.common.player.SubtitlePreview
import com.bane23.iptvplayer.ui.common.player.screenDimChoice
import com.bane23.iptvplayer.ui.common.playerSettingChoices
import com.bane23.iptvplayer.ui.common.vodVersionChoices
import com.bane23.iptvplayer.ui.common.themeChoice
import com.bane23.iptvplayer.work.Autostart

/**
 * Podešavanja aplikacije na TV-u u tri kolone: levo jezik i grupe, u sredini stavke grupe na kojoj
 * je fokus, desno objašnjenje reda na kome je fokus i vrednosti podešavanja koje je izabrano.
 * Desno ili OK na grupi ulazi u njene stavke, levo ili Nazad vraća na grupe.
 * OK na podešavanju otvara njegove vrednosti, OK na vrednosti je bira i vraća fokus na podešavanje.
 */
@Composable
fun TvSettingsScreen(
    onCategories: (() -> Unit)? = null,
    onParental: (() -> Unit)? = null,
    onTrakt: (() -> Unit)? = null,
    onOpenSubtitles: (() -> Unit)? = null,
    onRecordings: (() -> Unit)? = null,
    onRemoteButtons: (() -> Unit)? = null,
    onBackup: (() -> Unit)? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
    updateViewModel: UpdateViewModel = hiltViewModel(),
    hiddenViewModel: HiddenChannelsViewModel = hiltViewModel(),
    speedViewModel: SpeedTestViewModel = hiltViewModel(),
) {
    val resumeLastChannel by viewModel.resumeLastChannel.collectAsStateWithLifecycle()
    val autoRefreshPlaylists by viewModel.autoRefreshPlaylists.collectAsStateWithLifecycle()
    val matchFrameRate by viewModel.matchFrameRate.collectAsStateWithLifecycle()
    val pauseInfo by viewModel.pauseInfo.collectAsStateWithLifecycle()
    val autoNextEpisode by viewModel.autoNextEpisode.collectAsStateWithLifecycle()
    val channelRules by viewModel.channelRules.collectAsStateWithLifecycle()
    val watchNext by viewModel.watchNext.collectAsStateWithLifecycle()
    val classicLook by viewModel.classicLook.collectAsStateWithLifecycle()
    val channelPreview by viewModel.tvChannelPreview.collectAsStateWithLifecycle()
    val vodPreview by viewModel.tvVodPreview.collectAsStateWithLifecycle()
    val autostart by viewModel.autostart.collectAsStateWithLifecycle()
    val reopenAfterUpdate by viewModel.reopenAfterUpdate.collectAsStateWithLifecycle()
    val accentColor by viewModel.accentColor.collectAsStateWithLifecycle()
    val appTheme by viewModel.appTheme.collectAsStateWithLifecycle()
    val uiScale = UiScale.fromName(viewModel.uiScale.collectAsStateWithLifecycle().value, isTv = true)
    val context = LocalContext.current
    // Dozvola se menja u sistemskim podešavanjima, pa se proverava pri svakom povratku na ekran.
    var autostartAllowed by remember { mutableStateOf(Autostart.isAllowed(context)) }
    // Uređaj nema sistemski ekran za dozvolu (neki TV-i), pa korisnik dobija uputstvo.
    var permissionScreenMissing by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { autostartAllowed = Autostart.isAllowed(context) }
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    // Boja i veličina prikaza se biraju sa spiska, kao i ostala podešavanja sa vrednostima (Bane).
    val accentChoice = SettingChoice(
        title = stringResource(R.string.settings_accent_color),
        summary = stringResource(R.string.settings_accent_color_tv_summary),
        options = AccentColor.entries.map { it.label() },
        selected = (accentColor ?: AccentColor.DEFAULT).ordinal,
        group = SettingsGroup.LOOK,
        swatches = AccentColor.entries.map { it.color },
        keepOpen = true,
        onSelect = { viewModel.setAccentColor(AccentColor.entries[it]) },
    )
    val scales = UiScale.choices(isTv = true)
    val scaleChoice = SettingChoice(
        title = stringResource(R.string.settings_ui_scale),
        summary = stringResource(R.string.settings_ui_scale_tv_summary),
        options = scales.map { it.label },
        selected = scales.indexOf(uiScale).coerceAtLeast(0),
        group = SettingsGroup.LOOK,
        onSelect = { index -> scales.getOrNull(index)?.let(viewModel::setUiScale) },
    )
    val screenMargin by viewModel.screenMargin.collectAsStateWithLifecycle()
    // Promena se vidi odmah, pa spisak ostaje otvoren dok se ne nađe vrednost na kojoj se vidi ceo okvir.
    val marginChoice = SettingChoice(
        title = stringResource(R.string.settings_screen_margin),
        summary = stringResource(R.string.settings_screen_margin_summary),
        options = ScreenMargin.choices.map { stringResource(R.string.screen_margin_percent, it) },
        selected = ScreenMargin.choices.indexOf(screenMargin).coerceAtLeast(0),
        group = SettingsGroup.LOOK,
        keepOpen = true,
        onSelect = { index -> ScreenMargin.choices.getOrNull(index)?.let(viewModel::setScreenMargin) },
    )
    val screensaverMinutes by viewModel.screensaverMinutes.collectAsStateWithLifecycle()
    val screensaverOff = stringResource(R.string.settings_screensaver_off)
    val screensaverChoice = SettingChoice(
        title = stringResource(R.string.settings_screensaver),
        summary = stringResource(R.string.settings_screensaver_summary),
        options = ScreensaverTimeout.choices.map { minutes ->
            if (minutes == ScreensaverTimeout.OFF) {
                screensaverOff
            } else {
                stringResource(R.string.settings_screensaver_minutes, minutes)
            }
        },
        selected = ScreensaverTimeout.choices.indexOf(screensaverMinutes).coerceAtLeast(0),
        group = SettingsGroup.LOOK,
        onSelect = { index -> ScreensaverTimeout.choices.getOrNull(index)?.let(viewModel::setScreensaverMinutes) },
    )
    val screenDim by viewModel.screenDim.collectAsStateWithLifecycle()
    val dimChoice = screenDimChoice(screenDim, viewModel::setScreenDim, SettingsGroup.LOOK)
    val weatherCity by viewModel.weatherCity.collectAsStateWithLifecycle()
    var weatherCityOpen by remember { mutableStateOf(false) }
    if (weatherCityOpen) {
        TvWeatherCityDialog(city = weatherCity, onSave = viewModel::setWeatherCity, onClose = { weatherCityOpen = false })
    }
    val vodVersionLanguage by viewModel.vodVersionLanguage.collectAsStateWithLifecycle()
    val vodVersion4k by viewModel.vodVersion4k.collectAsStateWithLifecycle()
    val autoLockMinutes by viewModel.autoLockMinutes.collectAsStateWithLifecycle()
    val choices = playerSettingChoices(playerSettings, viewModel) + themeChoice(appTheme, viewModel::setAppTheme) +
        accentChoice + scaleChoice + marginChoice + dimChoice + screensaverChoice +
        vodVersionChoices(vodVersionLanguage, vodVersion4k, viewModel) +
        autoLockChoice(autoLockMinutes, viewModel)
    // Jezik se bira sa spiska u bočnom prozoru; red jezika je u levoj koloni, van stavki grupa.
    var languageOpen by remember { mutableStateOf(false) }
    if (languageOpen) {
        val currentLanguage = AppLocale.get(context)
        TvActionDialog(
            title = stringResource(R.string.settings_language),
            options = AppLanguage.entries.map { if (it == currentLanguage) "✓ ${it.label()}" else it.label() },
            onSelect = { index -> AppLanguage.entries.getOrNull(index)?.let { AppLocale.change(context, it) } },
            onClose = { languageOpen = false },
        )
    }
    val groups = SettingsGroup.entries.filter { it != SettingsGroup.RECORDINGS || onRecordings != null }
    val groupFocus = remember { SettingsGroup.entries.map { FocusRequester() } }
    val languageFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val rowFocus = remember { List(choices.size) { FocusRequester() } }
    val optionFocus = remember { FocusRequester() }
    // Poslednja stavka na kojoj je bio fokus u svakoj grupi: desno iz grupe se vraća na nju, a ne na
    // prvu ili na stavku u istoj visini (Bane, 14. 12. 2026).
    val lastItem = remember { mutableStateMapOf<SettingsGroup, Int>() }
    val lastItemFocus = remember { FocusRequester() }
    fun enterItems() {
        if (!lastItemFocus.tryRequestFocus()) firstItemFocus.tryRequestFocus()
    }
    // Red na kome je poslednji put pritisnut OK. Posle povratka sa podekrana (Kategorije, Roditeljska
    // kontrola, Trakt…) fokus se vraća na njega, a ne na grupu.
    var returnItem by rememberSaveable { mutableStateOf<Int?>(null) }
    val returnFocus = remember { FocusRequester() }
    // Grupa čije se stavke vide u srednjoj koloni; null dok je fokus na jeziku.
    var currentGroup by rememberSaveable { mutableStateOf<SettingsGroup?>(SettingsGroup.CONTENT) }
    // Fokus je u srednjoj koloni, među stavkama grupe.
    var inItems by remember { mutableStateOf(false) }
    // Podešavanje čije se vrednosti trenutno biraju, ili null.
    var openChoice by remember { mutableStateOf<Int?>(null) }
    // Za podešavanje sa mestima (npr. jezici titlova): mesto čije se vrednosti biraju, ili null dok se vide mesta.
    var openSlot by remember(openChoice) { mutableStateOf<Int?>(null) }
    // Mesto na koje se fokus vraća posle izbora vrednosti.
    var lastSlot by remember(openChoice) { androidx.compose.runtime.mutableIntStateOf(0) }
    // Pritisci na napomenu o sadržaju; posle 10 se vidi autor. Ne pamti se: kad fokus napusti
    // stavke grupe „O aplikaciji” (ili se izađe iz podešavanja), autor se ponovo sakrije.
    var disclaimerPresses by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(inItems, currentGroup) {
        if (!inItems || currentGroup != SettingsGroup.ABOUT) disclaimerPresses = 0
    }
    // Red na kome je fokus, zbog objašnjenja desno; null dok fokus nije ni na jednom.
    var focusedChoice by remember { mutableStateOf<Int?>(null) }
    // Probni titl se vidi dok je fokus na podešavanju izgleda titlova ili se bira njegova vrednost.
    // Izvedeno stanje: ekran se ponovo iscrtava samo kad se ovo promeni, a ne na svaki pomeraj fokusa.
    val currentChoices by rememberUpdatedState(choices)
    val showPreview by remember {
        derivedStateOf { (openChoice ?: focusedChoice)?.let { currentChoices.getOrNull(it)?.subtitleLook } == true }
    }

    // Okvir margina se vidi dok je fokus na stavci „Margine ekrana” ili se bira njena vrednost.
    val marginTitle = marginChoice.title
    val marginPreview by remember {
        derivedStateOf { (openChoice ?: focusedChoice)?.let { currentChoices.getOrNull(it)?.title } == marginTitle }
    }
    LaunchedEffect(marginPreview) { ScreenMarginPreview.visible = marginPreview }
    DisposableEffect(Unit) { onDispose { ScreenMarginPreview.visible = false } }

    // Podešavanja plejera koja pripadaju grupi, kao redovi; redni broj u [choices] im je oznaka.
    fun choiceItems(group: SettingsGroup): List<TvItem> = choices.mapIndexedNotNull { index, choice ->
        if (choice.group != group) return@mapIndexedNotNull null
        TvItem(
            id = index,
            text = choice.title,
            trailing = choice.value.takeIf { !choice.toggle },
            checked = choice.checked.takeIf { choice.toggle },
            // Prekidač se menja odmah; ostala podešavanja otvaraju spisak vrednosti.
            onClick = { if (choice.toggle) choice.flip() else openChoice = index },
        )
    }
    // Uključeno je tek kad postoji i dozvola; bez nje sistem ne da aplikaciji da se sama otvori.
    val reopens = reopenAfterUpdate && autostartAllowed
    val crashReport = crashReportValue()
    val speedRunning by speedViewModel.running.collectAsStateWithLifecycle()
    val speedResult by speedViewModel.result.collectAsStateWithLifecycle()
    val speedShown by speedViewModel.shown.collectAsStateWithLifecycle()
    val speedValue = if (speedRunning) stringResource(R.string.speed_running) else speedResult.shortValue() ?: stringResource(R.string.speed_measure)
    if (speedShown) {
        speedResult?.let { result ->
            TvActionDialog(
                title = stringResource(R.string.speed_title),
                options = result.lines().map { (level, text) -> level.mark() + "  " + text } + stringResource(R.string.action_ok),
                onSelect = { speedViewModel.dismiss() },
                onClose = speedViewModel::dismiss,
            )
        }
    }
    val hiddenChannels by hiddenViewModel.hidden.collectAsStateWithLifecycle()
    var hiddenOpen by remember { mutableStateOf(false) }
    if (hiddenOpen) {
        // OK na kanalu ga vraća u spiskove.
        TvActionDialog(
            title = stringResource(R.string.hidden_channels_title),
            options = hiddenChannels.map { it.name },
            onSelect = { index -> hiddenChannels.getOrNull(index)?.let(hiddenViewModel::show) },
            onClose = { hiddenOpen = false },
        )
    }
    val autoLockTitle = stringResource(R.string.settings_auto_lock)
    val contentChoices = choiceItems(SettingsGroup.CONTENT).partition { it.text == autoLockTitle }
    val items: List<TvItem> = when (currentGroup) {
        null -> emptyList()

        SettingsGroup.CONTENT -> (listOfNotNull(
            onCategories?.let { TvItem(CATEGORIES_ROW, stringResource(R.string.categories_manage_title), "›", onClick = it) },
            TvItem(HIDDEN_CHANNELS_ROW, stringResource(R.string.hidden_channels_title), hiddenChannels.size.toString()) {
                if (hiddenChannels.isEmpty()) {
                    AppMessages.show(context, R.string.hidden_channels_empty)
                } else {
                    hiddenOpen = true
                }
            },
            onParental?.let { TvItem(PARENTAL_ROW, stringResource(R.string.parental_title), "›", onClick = it) },
        // Automatsko zaključavanje je u roditeljskoj zaštiti, iza PIN-a.
        ) + listOf(
            TvItem(AUTO_REFRESH_ROW, stringResource(R.string.settings_auto_refresh), checked = autoRefreshPlaylists) {
                viewModel.setAutoRefreshPlaylists(!autoRefreshPlaylists)
            },
        )) + contentChoices.second + listOf(
            TvItem(RULE_SD_ROW, stringResource(R.string.settings_rule_hide_sd), checked = channelRules.hideSd) {
                viewModel.setRuleHideSd(!channelRules.hideSd)
            },
            TvItem(RULE_PLUS_ONE_ROW, stringResource(R.string.settings_rule_plus_one), checked = channelRules.hidePlusOne) {
                viewModel.setRuleHidePlusOne(!channelRules.hidePlusOne)
            },
            TvItem(RULE_SAME_NAME_ROW, stringResource(R.string.settings_rule_same_name), checked = channelRules.mergeSameName) {
                viewModel.setRuleMergeSameName(!channelRules.mergeSameName)
            },
        )

        SettingsGroup.WATCHING -> listOf(
            TvItem(RESUME_ROW, stringResource(R.string.settings_resume_last), checked = resumeLastChannel) {
                viewModel.setResumeLastChannel(!resumeLastChannel)
            },
        ) + choiceItems(SettingsGroup.WATCHING) + listOfNotNull(
            TvItem(PAUSE_INFO_ROW, stringResource(R.string.settings_pause_info), checked = pauseInfo) {
                viewModel.setPauseInfo(!pauseInfo)
            },
            TvItem(AUTO_NEXT_ROW, stringResource(R.string.settings_auto_next), checked = autoNextEpisode) {
                viewModel.setAutoNextEpisode(!autoNextEpisode)
            },
            TvItem(TV_PREVIEW_ROW, stringResource(R.string.settings_tv_preview), checked = channelPreview) {
                viewModel.setTvChannelPreview(!channelPreview)
            },
            onRemoteButtons?.let { TvItem(REMOTE_BUTTONS_ROW, stringResource(R.string.remote_buttons_title), "›", onClick = it) },
        )

        SettingsGroup.SUBTITLES -> choiceItems(SettingsGroup.SUBTITLES) + listOfNotNull(
            onOpenSubtitles?.let { TvItem(OPENSUBTITLES_ROW, stringResource(R.string.opensubtitles_title), "›", onClick = it) },
        )

        // Tema se bira sa spiska, kao i ostala podešavanja sa vrednostima.
        SettingsGroup.LOOK -> choiceItems(SettingsGroup.LOOK) + listOf(
            TvItem(CLASSIC_LOOK_ROW, stringResource(R.string.settings_classic_look), checked = classicLook) {
                viewModel.setClassicLook(!classicLook)
            },
            TvItem(VOD_PREVIEW_ROW, stringResource(R.string.settings_tv_vod_preview), checked = vodPreview) {
                viewModel.setTvVodPreview(!vodPreview)
            },
            TvItem(
                WEATHER_CITY_ROW,
                stringResource(R.string.settings_weather_city),
                weatherCity.ifEmpty { stringResource(R.string.settings_weather_city_auto) },
            ) { weatherCityOpen = true },
        )

        SettingsGroup.RECORDINGS -> listOfNotNull(
            onRecordings?.let { TvItem(RECORDINGS_ROW, stringResource(R.string.recordings_title), "›", onClick = it) },
        )

        SettingsGroup.ACCOUNTS -> listOfNotNull(
            onTrakt?.let { TvItem(TRAKT_ROW, stringResource(R.string.trakt_title), "›", onClick = it) },
            onBackup?.let { TvItem(BACKUP_ROW, stringResource(R.string.backup_title), "›", onClick = it) },
            TvItem(WATCH_NEXT_ROW, stringResource(R.string.settings_watch_next), checked = watchNext) {
                viewModel.setWatchNext(!watchNext)
            },
            TvItem(AUTOSTART_ROW, stringResource(R.string.settings_autostart), checked = autostart) {
                val enable = !autostart
                viewModel.setAutostart(enable)
                if (enable && !autostartAllowed) {
                    permissionScreenMissing = !Autostart.openPermissionScreen(context)
                }
            },
        )

        SettingsGroup.PICTURE -> choiceItems(SettingsGroup.PICTURE) + listOf(
            TvItem(MATCH_FRAME_RATE_ROW, stringResource(R.string.settings_match_frame_rate), checked = matchFrameRate) {
                viewModel.setMatchFrameRate(!matchFrameRate)
            },
            TvItem(SPEED_TEST_ROW, stringResource(R.string.settings_speed_test), speedValue) { speedViewModel.start() },
        )

        SettingsGroup.ABOUT -> buildList {
            if (updateViewModel.updatesEnabled) {
                add(
                    TvItem(UPDATE_CHECK_ROW, stringResource(R.string.update_check), updateViewModel.installedVersion) {
                        updateViewModel.check()
                    },
                )
            } else {
                // Verzija sa Play-a: samo broj verzije, ažurira je Play.
                add(TvItem(VERSION_ROW, stringResource(R.string.settings_version), updateViewModel.installedVersion) {})
            }
            add(
                TvItem(CRASH_REPORT_ROW, stringResource(R.string.crash_report_title), crashReport) {
                    handOverCrashReport(context)
                },
            )
            if (BackgroundLog.enabled(context)) {
                add(TvItem(BACKGROUND_LOG_ROW, stringResource(R.string.background_log_title)) { handOverBackgroundLog(context) })
            }
            if (updateViewModel.updatesEnabled) {
                add(
                    TvItem(REOPEN_ROW, stringResource(R.string.settings_reopen_after_update), checked = reopens) {
                        viewModel.setReopenAfterUpdate(!reopens)
                        if (!reopens && !autostartAllowed) {
                            permissionScreenMissing = !Autostart.openPermissionScreen(context)
                        }
                    },
                )
            }
        } + listOf(
            // Samo za čitanje: ceo tekst je u objašnjenju desno.
            TvItem(DISCLAIMER_ROW, stringResource(R.string.settings_disclaimer)) {
                if (disclaimerPresses < AUTHOR_REVEAL_PRESSES) disclaimerPresses++
            },
        ) + listOfNotNull(
            // Skriveno iznenađenje: autor se vidi posle 10 pritisaka OK na napomenu.
            TvItem(AUTHOR_ROW, stringResource(R.string.settings_author), stringResource(R.string.settings_author_name)) {}
                .takeIf { disclaimerPresses >= AUTHOR_REVEAL_PRESSES },
        )
    }


    // Nazad iz spiska vrednosti vraća na podešavanje, a iz stavki grupe na spisak grupa.
    BackHandler(enabled = inItems || openChoice != null) {
        val open = openChoice
        if (open != null && openSlot != null) {
            openSlot = null
        } else if (open != null) {
            rowFocus[open].tryRequestFocus()
            openChoice = null
        } else {
            currentGroup?.let { groupFocus[it.ordinal].tryRequestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Pozadinu sa sjajem crta početni ekran, jednom za sve kartice.
            // Margine zbog overscan-a na televizorima.
            .padding(horizontal = 48.dp, vertical = 27.dp),
    ) {
        TvHeader(title = stringResource(R.string.settings_title), modifier = Modifier.padding(bottom = 16.dp))
        // Jedan stepen sitnija slova nego u spiskovima kanala i kategorija, da stane više teksta.
        SettingsType {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                // Levo: jezik i grupe. Sve staju na ekran; pomeranje je tu samo za najveću veličinu prikaza.
                Column(
                    modifier = Modifier
                        .weight(0.30f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Jezik je prva stavka: ko ne razume trenutni jezik, nalazi ga odmah na vrhu.
                    TvTextRow(
                        text = stringResource(R.string.settings_language),
                        trailing = AppLocale.get(context).label(),
                        onClick = { languageOpen = true },
                        onFocused = {
                            focusedChoice = LANGUAGE_ROW
                            currentGroup = null
                            openChoice = null
                        },
                        modifier = Modifier.focusRequester(languageFocus),
                    )
                    groups.forEach { group ->
                        TvTextRow(
                            text = stringResource(group.title),
                            icon = group.icon,
                            trailing = "›",
                            selected = currentGroup == group,
                            // OK ili desno ulazi u stavke grupe, na stavku sa koje se izašlo (prvi put na prvu).
                            onClick = { enterItems() },
                            onFocused = {
                                focusedChoice = GROUP_ROW - group.ordinal
                                currentGroup = group
                                openChoice = null
                                returnItem = null
                            },
                            modifier = Modifier
                                .focusRequester(groupFocus[group.ordinal])
                                .onPreviewKeyEvent {
                                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight) {
                                        enterItems()
                                        true
                                    } else {
                                        false
                                    }
                                },
                        )
                    }
                }

                // Sredina: stavke grupe na kojoj je fokus. Levo se uvek vraća na tu grupu, a desno na
                // otvoren spisak vrednosti (na izabranu), nikad na red koji je slučajno u istoj visini.
                Column(
                    modifier = Modifier
                        .weight(0.38f)
                        .onFocusChanged { inItems = it.hasFocus }
                        .onPreviewKeyEvent {
                            if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (it.key) {
                                Key.DirectionLeft -> {
                                    currentGroup?.let { group -> groupFocus[group.ordinal].tryRequestFocus() }
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (openChoice != null) optionFocus.tryRequestFocus()
                                    true
                                }
                                else -> false
                            }
                        }
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items.forEachIndexed { index, item ->
                        key(item.id) {
                            TvTextRow(
                                text = item.text,
                                trailing = item.trailing,
                                checked = item.checked,
                                selected = openChoice == item.id,
                                onClick = {
                                    returnItem = item.id
                                    item.onClick()
                                },
                                onFocused = {
                                    focusedChoice = item.id
                                    currentGroup?.let { group -> lastItem[group] = item.id }
                                    if (openChoice != item.id) openChoice = null
                                },
                                modifier = Modifier
                                    .then(
                                        if (item.id == currentGroup?.let { lastItem[it] }) {
                                            Modifier.focusRequester(lastItemFocus)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(if (item.id == returnItem) Modifier.focusRequester(returnFocus) else Modifier)
                                    .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                                    .then(if (item.id >= 0) Modifier.focusRequester(rowFocus[item.id]) else Modifier)
                                    // Gore sa prve i dole sa poslednje stavke ostaje u grupi; ranije je fokus
                                    // odlazio u bočni meni (Bane, test 8. 12. 2026: grupa Snimanja).
                                    .onPreviewKeyEvent {
                                        it.type == KeyEventType.KeyDown && (
                                            (it.key == Key.DirectionDown && index == items.lastIndex) ||
                                                (it.key == Key.DirectionUp && index == 0)
                                            )
                                    },
                            )
                        }
                    }
                }

                val open = openChoice
                // Desno: spisak vrednosti. Levo (kao i Nazad) se uvek vraća tamo odakle je otvoren: sa
                // vrednosti na mesta, a sa spiska na podešavanje koje ga je otvorilo.
                Column(
                    modifier = Modifier
                        .weight(0.32f)
                        .fillMaxHeight()
                        .onPreviewKeyEvent {
                            if (it.type != KeyEventType.KeyDown || it.key != Key.DirectionLeft) {
                                return@onPreviewKeyEvent false
                            }
                            val current = openChoice ?: return@onPreviewKeyEvent false
                            if (openSlot != null) {
                                openSlot = null
                            } else {
                                rowFocus[current].tryRequestFocus()
                                openChoice = null
                            }
                            true
                        },
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Objašnjenje stoji van spiska koji se pomera, pa se vidi na kom god redu da je fokus.
                    FocusedSummary(
                        focusedChoice = { focusedChoice },
                        choices = choices,
                        reopenSummary = when {
                            autostartAllowed -> R.string.settings_reopen_after_update_summary
                            permissionScreenMissing -> R.string.settings_autostart_manual
                            else -> R.string.settings_reopen_after_update_permission
                        },
                        autostartSummary = when {
                            !autostart || autostartAllowed -> R.string.settings_autostart_summary
                            permissionScreenMissing -> R.string.settings_autostart_manual
                            else -> R.string.settings_autostart_permission
                        },
                    )
                    if (open != null) {
                        val parent = choices[open]
                        val slot = openSlot?.let { parent.slots.getOrNull(it) }
                        val choice = slot ?: parent
                        val change = stringResource(R.string.settings_language_change)
                        // Fokus staje na trenutnu vrednost (ne na prvu), pa spisak počinje od nje da bi red već postojao.
                        val focusIndex = choice.selected.coerceIn(0, (choice.options.size - 1).coerceAtLeast(0))
                        val listState = remember(open, openSlot) { LazyListState(firstVisibleItemIndex = focusIndex) }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(bottom = 27.dp),
                        ) {
                            if (slot == null && parent.slots.isNotEmpty()) {
                                // Mesta po redu važnosti; OK na mestu otvara spisak vrednosti za to mesto.
                                itemsIndexed(parent.slots) { index, item ->
                                    TvTextRow(
                                        text = "${index + 1}. ${item.value}",
                                        trailing = change,
                                        onClick = {
                                            lastSlot = index
                                            openSlot = index
                                        },
                                        modifier = if (index == lastSlot) Modifier.focusRequester(optionFocus) else Modifier,
                                    )
                                }
                            } else {
                                itemsIndexed(choice.options) { index, option ->
                                    TvTextRow(
                                        text = option,
                                        trailing = if (index == choice.selected) "✓" else null,
                                        selected = index == choice.selected,
                                        swatch = choice.swatches.getOrNull(index),
                                        onClick = {
                                            choice.onSelect(index)
                                            // Kod boje i teme spisak ostaje otvoren i fokus na izabranoj
                                            // vrednosti, da se odmah proba sledeća; Nazad ili levo zatvara.
                                            when {
                                                choice.keepOpen -> Unit
                                                // Posle izbora se opet vide mesta.
                                                slot != null -> openSlot = null
                                                else -> {
                                                    // Fokus se vraća na podešavanje pre nego što spisak vrednosti nestane.
                                                    rowFocus[open].tryRequestFocus()
                                                    openChoice = null
                                                }
                                            }
                                        },
                                        modifier = if (index == focusIndex) Modifier.focusRequester(optionFocus) else Modifier,
                                    )
                                }
                            }
                        }
                        // Fokus prelazi na vrednosti čim se otvore; Nazad ili levo ga vraća na podešavanja.
                        LaunchedEffect(open, openSlot) { optionFocus.tryRequestFocus() }
                    }
                    if (open == null) Spacer(modifier = Modifier.weight(1f))
                    if (showPreview) {
                        SubtitlePreview(
                            settings = playerSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 27.dp),
                        )
                    }
                }
            }
        }
    }
    // Desno iz bočnog menija vraća fokus na red na kome je bio, a ne na red u visini stavke menija
    // (Bane, test 8. 12. 2026: sa „Izgled” se vraćalo na „O aplikaciji”).
    val railReturn = LocalTvRailReturn.current
    DisposableEffect(railReturn) {
        val restore = {
            val row = focusedChoice
            when {
                row == null -> false
                row == LANGUAGE_ROW -> languageFocus.tryRequestFocus()
                row <= GROUP_ROW -> groupFocus.getOrNull(GROUP_ROW - row)?.tryRequestFocus() == true
                row >= 0 -> rowFocus.getOrNull(row)?.tryRequestFocus() == true
                else -> false
            } || currentGroup?.let { groupFocus[it.ordinal].tryRequestFocus() } == true
        }
        railReturn.restore = restore
        onDispose { if (railReturn.restore === restore) railReturn.restore = null }
    }
    // Fokus kreće sa reda na kome je bio (posle povratka sa podekrana ili promene jezika).
    LaunchedEffect(Unit) {
        val group = currentGroup
        if (group != null && returnItem != null) {
            repeat(RETURN_FOCUS_FRAMES) {
                if (returnFocus.tryRequestFocus()) return@LaunchedEffect
                withFrameNanos { }
            }
        }
        if (group == null) languageFocus.tryRequestFocus() else groupFocus[group.ordinal].tryRequestFocus()
    }
}

/** Jedan red u srednjoj koloni: podešavanje ili veza ka drugom ekranu. [id] bira objašnjenje desno. */
private class TvItem(
    val id: Int,
    val text: String,
    val trailing: String? = null,
    val checked: Boolean? = null,
    val onClick: () -> Unit,
)

/**
 * Objašnjenje podešavanja na kome je fokus. Fokus čita
 * samo ovaj deo, pa pomeranje D-padom ne iscrtava ponovo ceo ekran dok se spisak pomera.
 */
@Composable
private fun FocusedSummary(
    focusedChoice: () -> Int?,
    choices: List<SettingChoice>,
    autostartSummary: Int,
    reopenSummary: Int,
) {
    val focused = focusedChoice() ?: return
    val summary = when (focused) {
        in GROUP_ROW - SettingsGroup.entries.size + 1..GROUP_ROW ->
            stringResource(SettingsGroup.entries[GROUP_ROW - focused].tvSummary)
        CATEGORIES_ROW -> stringResource(R.string.settings_categories_summary)
        PARENTAL_ROW -> stringResource(R.string.settings_parental_summary)
        TRAKT_ROW -> stringResource(R.string.settings_trakt_summary)
        BACKUP_ROW -> stringResource(R.string.settings_backup_summary)
        OPENSUBTITLES_ROW -> stringResource(R.string.settings_opensubtitles_summary)
        RECORDINGS_ROW -> stringResource(R.string.settings_recordings_summary)
        REMOTE_BUTTONS_ROW -> stringResource(R.string.settings_remote_buttons_summary)
        TV_PREVIEW_ROW -> stringResource(R.string.settings_tv_preview_summary)
        VOD_PREVIEW_ROW -> stringResource(R.string.settings_tv_vod_preview_summary)
        UPDATE_CHECK_ROW -> stringResource(R.string.update_check_summary)
        RESUME_ROW -> stringResource(R.string.settings_resume_last_summary)
        CLASSIC_LOOK_ROW -> stringResource(R.string.settings_classic_look_summary)
        WEATHER_CITY_ROW -> stringResource(R.string.settings_weather_city_summary)
        PAUSE_INFO_ROW -> stringResource(R.string.settings_pause_info_summary)
        AUTO_NEXT_ROW -> stringResource(R.string.settings_auto_next_summary)
        RULE_SD_ROW -> stringResource(R.string.settings_rule_hide_sd_summary)
        RULE_PLUS_ONE_ROW -> stringResource(R.string.settings_rule_plus_one_summary)
        RULE_SAME_NAME_ROW -> stringResource(R.string.settings_rule_same_name_summary)
        LANGUAGE_ROW -> languageSummary() + " " + stringResource(R.string.settings_language_tv_summary)
        AUTO_REFRESH_ROW -> stringResource(R.string.settings_auto_refresh_summary)
        MATCH_FRAME_RATE_ROW -> stringResource(R.string.settings_match_frame_rate_summary)
        SPEED_TEST_ROW -> stringResource(R.string.settings_speed_test_summary)
        WATCH_NEXT_ROW -> stringResource(R.string.settings_watch_next_summary)
        VERSION_ROW -> stringResource(R.string.settings_version_summary)
        CRASH_REPORT_ROW -> stringResource(R.string.crash_report_summary_tv)
        BACKGROUND_LOG_ROW -> stringResource(R.string.background_log_summary_tv)
        DISCLAIMER_ROW -> stringResource(R.string.disclaimer_text)
        AUTHOR_ROW -> stringResource(R.string.settings_author_summary)
        HIDDEN_CHANNELS_ROW -> stringResource(R.string.hidden_channels_summary_tv)
        AUTOSTART_ROW -> stringResource(autostartSummary)
        REOPEN_ROW -> stringResource(reopenSummary)
        else -> choices.getOrNull(focused)?.summary.orEmpty()
    }
    // U visini teksta prvog reda spiska.
    Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Napomena važi samo za podešavanja plejera; izgled (tema, boja, veličina) se menja odmah.
        if (focused >= 0 && choices.getOrNull(focused)?.group.let { it != SettingsGroup.LOOK && it != SettingsGroup.CONTENT }) {
            Text(
                text = stringResource(R.string.settings_player_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Koliko kadrova se čeka red na koji se fokus vraća posle povratka sa podekrana. */
private const val RETURN_FOCUS_FRAMES = 10

/** Oznaka reda „Pokreni pri paljenju” na mestu rednog broja podešavanja plejera. */
private const val AUTOSTART_ROW = -1
private const val LANGUAGE_ROW = -3
private const val VERSION_ROW = -4
private const val AUTO_REFRESH_ROW = -5
private const val MATCH_FRAME_RATE_ROW = -6
private const val RESUME_ROW = -8
private const val REOPEN_ROW = -9
private const val CATEGORIES_ROW = -10
private const val PARENTAL_ROW = -11
private const val TRAKT_ROW = -12
private const val OPENSUBTITLES_ROW = -13
private const val RECORDINGS_ROW = -14
private const val TV_PREVIEW_ROW = -15
private const val VOD_PREVIEW_ROW = -16
private const val UPDATE_CHECK_ROW = -17
private const val WATCH_NEXT_ROW = -18
private const val PAUSE_INFO_ROW = -20
private const val REMOTE_BUTTONS_ROW = -21
private const val CRASH_REPORT_ROW = -23
private const val HIDDEN_CHANNELS_ROW = -24
private const val BACKUP_ROW = -25
private const val AUTO_NEXT_ROW = -26
private const val RULE_SD_ROW = -27
private const val RULE_PLUS_ONE_ROW = -28
private const val RULE_SAME_NAME_ROW = -29
private const val CLASSIC_LOOK_ROW = -30
private const val WEATHER_CITY_ROW = -31
private const val DISCLAIMER_ROW = -32
private const val AUTHOR_ROW = -33
private const val AUTHOR_REVEAL_PRESSES = 10
private const val SPEED_TEST_ROW = -34
private const val BACKGROUND_LOG_ROW = -35

/** Oznaka reda prve grupe; grupa sa rednim brojem n ima oznaku GROUP_ROW - n. */
private const val GROUP_ROW = -100

/** Tipografija Podešavanja: tekst redova, vrednosti i naslovi grupa su za jedan stepen sitniji. */
@Composable
private fun SettingsType(content: @Composable () -> Unit) {
    val type = MaterialTheme.typography
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        shapes = MaterialTheme.shapes,
        typography = type.copy(bodyLarge = type.bodyMedium, bodyMedium = type.bodySmall, titleMedium = type.titleSmall),
        content = content,
    )
}
