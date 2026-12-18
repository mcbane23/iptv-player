package com.bane23.iptvplayer.ui.tv

import com.bane23.iptvplayer.ui.common.LoadingMessage
import com.bane23.iptvplayer.ui.common.theme.LiveRed
import com.bane23.iptvplayer.ui.common.theme.FavoriteGold
import androidx.activity.compose.BackHandler
import android.util.Log
import com.bane23.iptvplayer.BuildConfig

import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Spacer
import com.bane23.iptvplayer.ui.common.lock.channel
import com.bane23.iptvplayer.ui.common.lock.LockAction
import com.bane23.iptvplayer.ui.common.lock.rememberLockMenu
import com.bane23.iptvplayer.ui.common.multiview.MultiViewAddViewModel
import com.bane23.iptvplayer.ui.common.KeepNowPlayingFresh
import com.bane23.iptvplayer.ui.common.AppMessages
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.bane23.iptvplayer.ui.common.userActivity
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.ui.tv.text.Text
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.domain.Category
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.ChannelGroups
import com.bane23.iptvplayer.domain.FavoriteList
import com.bane23.iptvplayer.ui.common.FavoriteListsViewModel
import com.bane23.iptvplayer.ui.common.HiddenChannelsViewModel
import com.bane23.iptvplayer.ui.common.ChannelListViewModel
import com.bane23.iptvplayer.ui.common.ChannelLogo
import com.bane23.iptvplayer.ui.common.SkeletonLogo
import com.bane23.iptvplayer.ui.common.SkeletonTextLines
import com.bane23.iptvplayer.ui.common.skeleton
import com.bane23.iptvplayer.ui.common.LiveTvViewModel
import com.bane23.iptvplayer.ui.common.LiveCategoryMemory
import com.bane23.iptvplayer.ui.common.PlaylistsViewModel
import com.bane23.iptvplayer.ui.common.accountExpiresSoon
import com.bane23.iptvplayer.ui.common.accountLine
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Icon
import com.bane23.iptvplayer.ui.common.ChannelPreviewViewModel
import com.bane23.iptvplayer.domain.ChannelFilter
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.liveFilterChoices
import com.bane23.iptvplayer.ui.common.summary
import com.bane23.iptvplayer.ui.common.guide.formatTime
import com.bane23.iptvplayer.ui.common.guide.nowUntil
import com.bane23.iptvplayer.ui.common.guide.timeRangeLeft
import com.bane23.iptvplayer.ui.common.guide.timeColumnWidth
import androidx.compose.foundation.border
import com.bane23.iptvplayer.ui.common.player.AspectMode
import com.bane23.iptvplayer.ui.common.player.VideoSurface
import com.bane23.iptvplayer.ui.common.player.statusMessage
import com.bane23.iptvplayer.ui.common.rememberNow
import kotlinx.coroutines.delay
import androidx.paging.LoadState
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.ui.common.theme.glassSelected
import com.bane23.iptvplayer.ui.common.theme.glassFocused

/** Oznaka za „Svi kanali” u izboru kategorije. */
private const val ALL_CHANNELS = ChannelGroups.ALL

/**
 * Uživo na TV-u, u tri kolone: kategorije (sa pretragom na vrhu), kanali izabrane kategorije
 * i pregled kanala na kome je fokus (slika bez zvuka i šta je na programu).
 * Kategorija se bira samim prelaskom fokusa na nju; desno se ide u kanale, OK pušta kanal.
 */
@Composable
fun TvLiveTvScreen(
    onPlay: (channelId: Long, categoryId: Long?) -> Unit,
    onManagePlaylists: () -> Unit,
    onRestore: (() -> Unit)? = null,
    onSearch: () -> Unit,
    onUnlock: () -> Unit,
    onCategories: () -> Unit = {},
    onArchive: (channelId: Long) -> Unit = {},
    onMultiView: () -> Unit = {},
    viewModel: LiveTvViewModel = hiltViewModel(),
    channelsViewModel: ChannelListViewModel = hiltViewModel(),
    previewViewModel: ChannelPreviewViewModel = hiltViewModel(),
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val liveFilter by viewModel.liveFilter.collectAsStateWithLifecycle()
    val filterCountries by viewModel.filterCountries.collectAsStateWithLifecycle()
    var filterOpen by remember { mutableStateOf(false) }
    if (filterOpen) {
        TvFilterDialog(
            title = stringResource(R.string.filter_title_channels),
            choices = liveFilterChoices(liveFilter, filterCountries, viewModel::setLiveFilter),
            resetLabel = stringResource(R.string.filter_reset),
            onReset = { viewModel.setLiveFilter(ChannelFilter()) },
            onClose = { filterOpen = false },
        )
    }
    val playlists by playlistsViewModel.state.collectAsStateWithLifecycle()
    val playlistId = state.playlistId
    // Na startu se kreće od nedavno gledanih (bez njih od omiljenih, pa svih kanala). Ključevi vraćaju izbor na početak
    // kad se lista učita i kad se promeni aktivna lista.
    var selectedCategory by rememberSaveable(state.loading, playlistId) {
        mutableStateOf(state.lastCategoryId ?: ALL_CHANNELS)
    }
    var focusedCategory by remember(state.loading, playlistId) { mutableStateOf(selectedCategory) }
    val firstFocus = remember { FocusRequester() }
    // Svaki red kanala ima svoj stalni FocusRequester, a fokus se traži po ID-u ili po mestu u spisku. Tako
    // promena cilja (poslednji kanal, prvi vidljivi, kanal za povratak) ne slaže redove iznova pri svakom koraku.
    val rowFocus = remember { ChannelRowFocus() }
    // Kanal sa koga se otišlo u kategorije: Desno se vraća na njega dok je ista kategorija izabrana (Bane, 24. 11.).
    var returnChannelId by rememberSaveable(playlistId) { mutableStateOf<Long?>(null) }
    var returnCategory by rememberSaveable(playlistId) { mutableStateOf<Long?>(null) }
    val returnChannelFocus = rowFocus.byId { returnChannelId }
    // Red u levoj koloni na kome je fokus bio pre odlaska u bočni meni; Desno iz menija vraća na njega.
    val leftRow = rememberTvLastRow()
    val railReturn = LocalTvRailReturn.current
    val channelListState = rememberLazyListState()
    val categoryListState = rememberLazyListState()
    // Tekst za traženje kategorije (polje iznad kategorija, kao kod filmova i serija).
    var categoryFilter by rememberSaveable(playlistId) { mutableStateOf("") }
    // Kanal na kome je fokus bio poslednji put, da se posle povratka iz plejera nastavi odatle.
    var lastChannelId by rememberSaveable(playlistId) { mutableStateOf<Long?>(null) }
    val channelFocus = rowFocus.byId { lastChannelId }
    // Prvi kanal vidljiv na vrhu spiska: Desno sa kategorija ide na njega (Bane), ne na kanal u visini kategorije.
    val topChannelFocus = rowFocus.byIndex { channelListState.firstVisibleItemIndex }
    // Sa spiska je otvoren plejer: posle povratka fokus ide na kanal koji je gledan poslednji, jer se
    // u plejeru kanal može promeniti.
    var openedPlayer by rememberSaveable { mutableStateOf(false) }
    // Kanal na kome je fokus, za logo i naziv u pregledu kad slike nema.
    var focusedChannel by remember { mutableStateOf<Channel?>(null) }
    // Kanal u malom pregledu: bira se prvim OK, a drugi OK na njemu ga otvara preko celog ekrana. Pregled ostaje
    // na njemu dok se listaju drugi kanali, pa listanje ništa ne učitava (Bane, 13. 12. 2026). Kad je slika
    // pregleda isključena, pregled prati fokus samo sa programom, a OK odmah otvara kanal, kao ranije.
    val previewEnabled by previewViewModel.enabled.collectAsStateWithLifecycle()
    var previewId by rememberSaveable(playlistId) { mutableStateOf<Long?>(null) }
    var previewChannel by remember { mutableStateOf<Channel?>(null) }
    val now by rememberNow()
    // Meni kategorije (dugi OK): sakrij, pomeri na vrh, uredi.
    var menuCategory by remember { mutableStateOf<Category?>(null) }
    // Kategorija koja čeka sakrivanje i red na koji fokus prelazi pre nego što njen red nestane.
    var pendingHide by remember { mutableStateOf<Long?>(null) }
    var focusTargetId by remember { mutableStateOf<Long?>(null) }
    val moveFocus = remember { FocusRequester() }
    var movedToTop by remember { mutableIntStateOf(0) }
    val favoriteLists: FavoriteListsViewModel = hiltViewModel()
    // Meni liste omiljenih (dugi OK): za „Omiljene” nova lista, za imenovanu listu ime i brisanje.
    var favoritesMenu by remember { mutableStateOf(false) }
    // Meni posle dugog OK na grupi „Nedavno gledano”.
    var recentMenu by remember { mutableStateOf(false) }
    // Šta se uklanja iz „Nedavno” dok fokus ne pređe na „Omiljene”: ID kanala ili [RECENT_CLEAR_ALL].
    var pendingRecent by remember { mutableStateOf<Long?>(null) }
    var menuList by remember { mutableStateOf<FavoriteList?>(null) }
    var menuChannel by remember { mutableStateOf<Channel?>(null) }
    // Sused kanala kome je otvoren meni: sledeći ispod, a za poslednji kanal onaj iznad njega.
    var menuNeighbor by remember { mutableStateOf<ChannelNeighbor?>(null) }
    // Kanal koji se vadi iz otvorene liste omiljenih; fokus prelazi na suseda umesto da se izgubi sa redom.
    var pendingRemoval by remember { mutableStateOf<ChannelRemoval?>(null) }
    val focusManager = LocalFocusManager.current
    var hiddenCount by remember { mutableStateOf(0) }
    val hiddenChannels: HiddenChannelsViewModel = hiltViewModel()
    val context = LocalContext.current
    var nameDialog by remember { mutableStateOf<ListNameRequest?>(null) }
    var deleteList by remember { mutableStateOf<FavoriteList?>(null) }
    // Lista koja čeka brisanje dok fokus ne pređe sa njenog reda na „Omiljene”.
    var pendingListDelete by remember { mutableStateOf<Long?>(null) }
    val favoritesFocus = remember { FocusRequester() }
    val allChannelsFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val inFavorites = selectedCategory == ChannelGroups.FAVORITES
    // OK na kategoriji je bira; drugi OK na već izabranoj ide na kanale, kao Desno (Bane).
    // Zaključana kategorija koju je korisnik hteo da otvori; otvara se sama čim PIN prođe.
    var awaitingUnlock by rememberSaveable { mutableStateOf<Long?>(null) }
    val lockMenu = rememberLockMenu(onUnlock)
    val enterChannels: () -> Boolean = {
        (returnCategory == selectedCategory && returnChannelFocus.tryRequestFocus()) || topChannelFocus.tryRequestFocus()
    }
    val pickCategory: (Long) -> Unit = { id ->
        if (state.categories.any { it.id == id && it.locked }) {
            // Kanali zaključane kategorije se ne vide, pa OK na njoj prvo traži PIN.
            awaitingUnlock = id
            onUnlock()
        } else {
            awaitingUnlock = null
            if (selectedCategory == id) enterChannels() else focusedCategory = id
        }
    }
    LaunchedEffect(awaitingUnlock, state.categories) {
        val wanted = awaitingUnlock ?: return@LaunchedEffect
        val category = state.categories.firstOrNull { it.id == wanted }
        if (category == null) awaitingUnlock = null
        if (category != null && !category.locked) {
            awaitingUnlock = null
            focusedCategory = wanted
        }
    }
    val selectedLocked = state.categories.any { it.id == selectedCategory && it.locked }
    val focusFavorites: () -> Unit = {
        // Drugi OK na već izabranoj grupi ide na kanale, kao Desno.
        if (inFavorites) {
            enterChannels()
        } else {
            focusedCategory = ChannelGroups.FAVORITES
        }
    }

    // Pregled ne sme da drži vezu kad se izađe sa ekrana ili aplikacija ode u pozadinu.
    DisposableEffect(Unit) { onDispose { previewViewModel.stop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { previewViewModel.stop() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        // Posle povratka iz plejera pregled nastavlja kanal koji je gledan; to radi povratak fokusa ispod.
        if (!openedPlayer) {
            if (previewEnabled) previewId?.let(previewViewModel::play) else lastChannelId?.let(previewViewModel::focus)
        }
    }

    // Kategorija se bira tek na OK (Bane), ne dok fokus prolazi preko nje: [focusedCategory] menjaju
    // samo pritisci, pa se kanali ne menjaju ispod fokusa dok se kreće kroz spisak.
    LaunchedEffect(focusedCategory) {
        selectedCategory = focusedCategory
    }
    LaunchedEffect(playlistId, selectedCategory) {
        if (playlistId != null) {
            channelsViewModel.select(playlistId, selectedCategory.takeIf { it != ALL_CHANNELS }, clearWhileLoading = true)
        }
    }
    // Izbor se pamti odmah (dok je aplikacija otvorena): kategorija se ionako bira tek na OK, a odloženo
    // pamćenje se gubilo kad se kanal pusti brzo, jer ekran tada nestaje.
    val categoryMemory = remember(state.loading, playlistId) { LiveCategoryMemory(selectedCategory) }
    LaunchedEffect(playlistId, selectedCategory, state.loading) {
        if (playlistId != null && !state.loading) {
            categoryMemory.changed(selectedCategory)?.let(viewModel::rememberCategory)
        }
    }
    // Sakrivanje: fokus prvo pređe na susednu kategoriju, pa tek onda red nestane.
    LaunchedEffect(pendingHide) {
        val id = pendingHide ?: return@LaunchedEffect
        var moved = false
        var attempts = 0
        while (!moved && attempts < FOCUS_RESTORE_ATTEMPTS) {
            delay(FOCUS_RESTORE_STEP_MS)
            moved = moveFocus.tryRequestFocus()
            attempts++
        }
        viewModel.hideCategory(id)
        focusTargetId = null
        pendingHide = null
    }
    LaunchedEffect(pendingListDelete) {
        val id = pendingListDelete ?: return@LaunchedEffect
        var moved = false
        var attempts = 0
        while (!moved && attempts < FOCUS_RESTORE_ATTEMPTS) {
            delay(FOCUS_RESTORE_STEP_MS)
            moved = favoritesFocus.tryRequestFocus()
            attempts++
        }
        favoriteLists.delete(id)
        pendingListDelete = null
    }
    TvFavoritePickDialog(favoriteLists)
    if (favoritesMenu) {
        TvActionDialog(
            title = stringResource(R.string.category_favorites),
            options = listOf(stringResource(R.string.favorite_list_new)),
            onSelect = { nameDialog = ListNameRequest(null) },
            onClose = { favoritesMenu = false },
        )
    }
    if (recentMenu) {
        TvActionDialog(
            title = stringResource(R.string.category_recent),
            options = listOf(stringResource(R.string.recent_clear)),
            onSelect = { pendingRecent = RECENT_CLEAR_ALL },
            onClose = { recentMenu = false },
        )
    }
    // Kad iz „Nedavno” nestaje i poslednji kanal, nestaje i sam red grupe: fokus prvo pređe na
    // „Omiljene”, pa se tek onda briše.
    LaunchedEffect(pendingRecent) {
        val target = pendingRecent ?: return@LaunchedEffect
        var moved = false
        var attempts = 0
        while (!moved && attempts < FOCUS_RESTORE_ATTEMPTS) {
            delay(FOCUS_RESTORE_STEP_MS)
            moved = favoritesFocus.tryRequestFocus()
            attempts++
        }
        focusedCategory = ChannelGroups.FAVORITES
        if (target == RECENT_CLEAR_ALL) hiddenChannels.clearRecent() else hiddenChannels.removeFromRecent(target)
        pendingRecent = null
    }
    var scheduleChannel by remember { mutableStateOf<Channel?>(null) }
    val multiView: MultiViewAddViewModel = hiltViewModel()
    menuChannel?.let { channel ->
        val inRecent = selectedCategory == ChannelGroups.RECENT
        val channelLock = lockMenu.channel(channel)
        // Isti redosled kao na telefonu: omiljeni, program kanala, uklanjanje iz nedavnih, sakrivanje,
        // pa zaključavanje (Bane, 8. 12. 2026).
        val entries = listOfNotNull(
            stringResource(R.string.category_favorites) to {
                if (inFavorites) {
                    // Bez sekcija kanal odmah izlazi iz „Omiljenih”: fokus se prvo pomeri, pa se kanal
                    // tek onda ukloni. Sa sekcijama se otvara izbor i čeka se šta će biti.
                    val direct = state.favoriteLists.isEmpty()
                    pendingRemoval = ChannelRemoval(channel.id, menuNeighbor, direct)
                    if (!direct) favoriteLists.favoriteAction(channel.id)
                } else {
                    favoriteLists.favoriteAction(channel.id)
                }
            },
            // Kanal ide u slobodno polje multija, koji se odmah otvara (Bane, 16. 12. 2026).
            stringResource(R.string.multiview_add_channel) to {
                multiView.add(channel)
                onMultiView()
            },
            stringResource(R.string.player_schedule) to { scheduleChannel = channel },
            (stringResource(R.string.recent_remove) to {
                if (state.recentCount <= 1) {
                    pendingRecent = channel.id
                } else {
                    // Fokus se vraća na kanal na vrhu vidljivog dela spiska, kao posle sakrivanja.
                    hiddenChannels.removeFromRecent(channel.id)
                    hiddenCount++
                }
            }).takeIf { inRecent },
            stringResource(R.string.channel_hide) to {
                // Fokus prvo prelazi na suseda (kanal koji dolazi na mesto sakrivenog), spisak ostaje gde
                // je, pa se kanal tek onda sakriva (Bane, 26. 11.).
                pendingRemoval = ChannelRemoval(channel.id, menuNeighbor, direct = true) {
                    hiddenChannels.hide(channel.id)
                }
                AppMessages.show(context, R.string.channel_hidden, long = true)
            },
        ) + channelLock?.actions.orEmpty().map { action ->
            stringResource(action.label) to {
                channelLock?.run(action)
                // Kanal zaključan dok PIN nije unet odmah nestaje iz spiska, kao sakriven.
                if (action == LockAction.LOCK && lockMenu.state.hasPin && !lockMenu.state.unlocked) hiddenCount++
                Unit
            }
        }
        TvActionDialog(
            title = channel.name,
            options = entries.map { it.first },
            onSelect = { option -> entries.getOrNull(option)?.second?.invoke() },
            onClose = { menuChannel = null },
        )
    }
    // Program kanala otvoren iz menija kanala (dug OK), isti panel kao u plejeru.
    scheduleChannel?.let { channel ->
        Dialog(onDismissRequest = { scheduleChannel = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(modifier = Modifier.fillMaxSize().userActivity(), contentAlignment = Alignment.CenterEnd) {
                TvChannelSchedulePanel(
                    channel = channel,
                    onArchive = {
                        scheduleChannel = null
                        onArchive(channel.id)
                    },
                    onClose = { scheduleChannel = null },
                )
            }
        }
    }
    // Sakriven kanal nestaje iz spiska zajedno sa fokusom; fokus se vraća na kanal na vrhu vidljivog dela
    // spiska, a kad kanala više nema, na izabranu kategoriju.
    LaunchedEffect(hiddenCount) {
        if (hiddenCount == 0) return@LaunchedEffect
        delay(MOVE_SETTLE_MS)
        repeat(FOCUS_RESTORE_ATTEMPTS) {
            if (topChannelFocus.tryRequestFocus()) return@LaunchedEffect
            delay(FOCUS_RESTORE_STEP_MS)
        }
        firstFocus.tryRequestFocus()
    }
    menuList?.let { list ->
        TvActionDialog(
            title = list.name,
            options = listOf(
                stringResource(R.string.favorite_list_rename),
                stringResource(R.string.category_move_up),
                stringResource(R.string.category_move_down),
                stringResource(R.string.favorite_list_delete),
                stringResource(R.string.favorite_list_new),
            ),
            onSelect = { option ->
                when (option) {
                    0 -> nameDialog = ListNameRequest(list)
                    1 -> favoriteLists.move(list.id, -1)
                    2 -> favoriteLists.move(list.id, 1)
                    3 -> deleteList = list
                    else -> nameDialog = ListNameRequest(null)
                }
            },
            onClose = { menuList = null },
        )
    }
    nameDialog?.let { request ->
        TvFavoriteListNameDialog(list = request.list, viewModel = favoriteLists, onClose = { nameDialog = null })
    }
    deleteList?.let { list ->
        TvActionDialog(
            title = stringResource(R.string.favorite_list_delete_confirm, list.name),
            options = listOf(stringResource(R.string.action_cancel), stringResource(R.string.favorite_list_delete)),
            onSelect = { option -> if (option == 1) pendingListDelete = list.id },
            onClose = { deleteList = null },
        )
    }
    LaunchedEffect(movedToTop) {
        if (movedToTop > 0) {
            // Kratka pauza da novi redosled stigne iz baze; kategorija (i fokus) je sada na vrhu.
            delay(MOVE_SETTLE_MS)
            runCatching { categoryListState.scrollToItem(0) }
        }
    }
    menuCategory?.let { category ->
        val lockKey = lockMenu.state.liveKey(category)
        val lockActions = lockMenu.actions(lockKey)
        TvActionDialog(
            title = category.name,
            options = listOf(
                stringResource(R.string.category_hide),
                stringResource(R.string.category_move_top),
                stringResource(R.string.categories_edit),
            ) + lockActions.map { stringResource(it.label) },
            onSelect = { option ->
                when (option) {
                    0 -> {
                        val list = state.categories
                        val index = list.indexOfFirst { it.id == category.id }
                        focusTargetId = (list.getOrNull(index + 1) ?: list.getOrNull(index - 1))?.id ?: ALL_CHANNELS
                        pendingHide = category.id
                    }

                    1 -> {
                        viewModel.moveCategoryToTop(category.id)
                        movedToTop++
                    }

                    2 -> onCategories()

                    else -> lockActions.getOrNull(option - 3)?.let { lockMenu.run(it, lockKey) }
                }
            },
            onClose = { menuCategory = null },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Pozadinu sa sjajem crta početni ekran, jednom za sve kartice.
            // Margine zbog overscan-a na televizorima.
            .padding(horizontal = 48.dp, vertical = 27.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.nav_live),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 24.dp),
            )
            // Aktivna lista i, za Xtream nalog, do kada važi i koliko veza. Samo informacija: fokus ne
            // staje na nju, a lista se menja na ekranu „Liste” u bočnom meniju.
            playlists.playlists.firstOrNull { it.id == playlistId }?.let { active ->
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .padding(end = 24.dp)
                        .widthIn(max = 420.dp),
                ) {
                    Text(
                        text = active.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    active.accountLine()?.let { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            // Nalog koji uskoro ističe je u boji teme.
                            color = if (active.accountExpiresSoon()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            TvClock()
        }

        when {
            state.loading -> Box(modifier = Modifier.fillMaxSize()) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    // Obrisi kolona dok se lista učitava; ništa nije fokusirano, pa daljinski čeka.
                    Column(modifier = Modifier.weight(0.26f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        repeat(SKELETON_ROWS) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 16.dp, top = 8.dp)
                                    .fillMaxWidth(0.7f)
                                    .height(16.dp)
                                    .skeleton(4.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(0.42f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(SKELETON_ROWS) {
                            Row(
                                modifier = Modifier.padding(start = 62.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SkeletonLogo(size = 36.dp)
                                SkeletonTextLines(modifier = Modifier.weight(1f).padding(start = 16.dp))
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(0.32f)
                            .aspectRatio(16f / 9f)
                            .skeleton(12.dp),
                    )
                }
                // Lista se čita duže od trena: poruka da aplikacija nije stala.
                LoadingMessage(Modifier.align(Alignment.Center))
            }

            playlistId == null -> {
                TvEmptyState(icon = AppIcons.Playlists, text = stringResource(R.string.playlists_empty))
                // Početni fokus mora biti na nekom elementu, inače daljinski ne radi ništa.
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(onClick = onManagePlaylists, modifier = Modifier.focusRequester(firstFocus)) {
                        Text(stringResource(R.string.action_add_playlist))
                    }
                    // Posle nove instalacije: sve se vraća iz fajla izvoza, bez kucanja podataka liste.
                    if (onRestore != null) {
                        TvOutlinedButton(onClick = onRestore) { Text(stringResource(R.string.backup_restore_from_file)) }
                    }
                }
                LaunchedEffect(Unit) { firstFocus.tryRequestFocus() }
            }

            else -> Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                // Levo, kao kod filmova i serija: pretraga i grupe kanala stoje zakačene na vrhu, ispod njih
                // polje za traženje kategorije i kategorije koje se skroluju. Redovi su pločice.
                val toChannels = Modifier.onPreviewKeyEvent { event ->
                    if (event.key != Key.DirectionRight) return@onPreviewKeyEvent false
                    // Ako prvi vidljivi kanal ne može da primi fokus (spisak je prazan ili se
                    // učitava), Desno radi kao i pre.
                    event.type == KeyEventType.KeyDown && enterChannels()
                }
                Column(
                    modifier = Modifier
                        .weight(0.26f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(modifier = toChannels, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TvListRow(
                            onClick = onSearch,
                            onFocused = { leftRow.focused(ROW_SEARCH) },
                            modifier = leftRow.mark(ROW_SEARCH),
                        ) { color ->
                            Icon(AppIcons.Search, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(R.string.search_channels),
                                color = color,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                    }
                    // Filter kanala: dok je uključen, red je označen i piše šta je izabrano.
                    TvListRow(
                        onClick = {
                            viewModel.loadFilterCountries()
                            filterOpen = true
                        },
                        selected = liveFilter.active,
                        onFocused = { leftRow.focused(ROW_FILTER) },
                        modifier = leftRow.mark(ROW_FILTER),
                    ) { color ->
                        Icon(AppIcons.Filter, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                        Text(
                            text = if (liveFilter.active) {
                                stringResource(R.string.filter_row_current, liveFilter.summary())
                            } else {
                                stringResource(R.string.filter_row)
                            },
                            color = color,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                    PinnedRow(
                        icon = AppIcons.Star,
                        title = stringResource(R.string.category_favorites),
                        subtitle = null,
                        trailing = state.favoriteCount.toString(),
                        selected = inFavorites,
                        onFocused = {
                            lastChannelId = null
                            leftRow.focused(ChannelGroups.FAVORITES)
                        },
                        onClick = focusFavorites,
                        onLongClick = { favoritesMenu = true },
                        modifier = focusTarget(inFavorites, firstFocus)
                            .focusRequester(favoritesFocus)
                            .then(leftRow.mark(ChannelGroups.FAVORITES)),
                    )
                    // Sekcije omiljenih kao sadržaj spiska: OK skače na prvi kanal sekcije, dugi OK je meni sekcije.
                    if (inFavorites && state.favoriteLists.isNotEmpty()) {
                        TvFavoriteSectionRows(
                            sections = state.favoriteLists,
                            onJump = { section ->
                                val start = rowFocus.sectionStart(section.id, state.favoriteSections.start(section.id))
                                if (start == null) {
                                    AppMessages.show(context, R.string.favorite_section_empty)
                                } else {
                                    scope.launch { jumpToRow(channelListState, rowFocus, start) }
                                }
                            },
                            onMenu = { menuList = it },
                        )
                    }
                    if (state.recentCount > 0) {
                        PinnedRow(
                            icon = AppIcons.History,
                            title = stringResource(R.string.category_recent),
                            subtitle = null,
                            trailing = state.recentCount.toString(),
                            selected = selectedCategory == ChannelGroups.RECENT,
                            onFocused = {
                                lastChannelId = null
                                leftRow.focused(ChannelGroups.RECENT)
                            },
                            onClick = { pickCategory(ChannelGroups.RECENT) },
                            onLongClick = { recentMenu = true },
                            modifier = focusTarget(selectedCategory == ChannelGroups.RECENT, firstFocus)
                                .then(leftRow.mark(ChannelGroups.RECENT)),
                        )
                    }
                    PinnedRow(
                        icon = AppIcons.LiveTv,
                        title = stringResource(R.string.category_all),
                        subtitle = null,
                        trailing = state.totalChannels.toString(),
                        selected = selectedCategory == ALL_CHANNELS,
                        onFocused = {
                            lastChannelId = null
                            leftRow.focused(ALL_CHANNELS)
                        },
                        onClick = { pickCategory(ALL_CHANNELS) },
                        modifier = focusTarget(selectedCategory == ALL_CHANNELS, firstFocus)
                            .then(focusTarget(focusTargetId == ALL_CHANNELS, moveFocus))
                            .focusRequester(allChannelsFocus)
                            .then(leftRow.mark(ALL_CHANNELS)),
                    )
                    }
                    // Tanka linija odvaja stalne grupe (omiljeni, nedavno, svi) od kategorija liste.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.14f)),
                    )
                    TvFilterField(
                        value = categoryFilter,
                        onChange = { categoryFilter = it },
                        placeholder = stringResource(R.string.search_categories),
                    )
                    val shownCategories = remember(state.categories, categoryFilter) {
                        val text = categoryFilter.trim()
                        if (text.isEmpty()) state.categories else state.categories.filter { it.name.contains(text, ignoreCase = true) }
                    }
                    // Nazad iz kategorija koje se skroluju vraća spisak na vrh i fokus na „Svi kanali”, odakle su
                    // pretraga i Omiljeni na par koraka; sledeći Nazad radi kao i pre (Bane, 8. 12.).
                    var categoriesFocused by remember { mutableStateOf(false) }
                    BackHandler(enabled = categoriesFocused) {
                        if (allChannelsFocus.tryRequestFocus()) {
                            categoriesFocused = false
                            scope.launch { runCatching { categoryListState.scrollToItem(0) } }
                        }
                    }
                    LazyColumn(
                        state = categoryListState,
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { categoriesFocused = it.hasFocus }
                            .then(toChannels),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(shownCategories, key = { it.id }) { category ->
                            TvTextRow(
                                text = category.name,
                                trailing = category.channelCount.toString(),
                                selected = selectedCategory == category.id,
                                onFocused = {
                                    lastChannelId = null
                                    leftRow.focused(category.id)
                                },
                                onClick = { pickCategory(category.id) },
                                onLongClick = { menuCategory = category },
                                modifier = focusTarget(selectedCategory == category.id, firstFocus)
                                    .then(focusTarget(focusTargetId == category.id, moveFocus))
                                    .then(leftRow.mark(category.id)),
                            )
                        }
                    }
                }

                val channels = channelsViewModel.channels.collectAsLazyPagingItems()
                KeepNowPlayingFresh(channels)
                Column(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight(),
                ) {
                ChannelsHeading(
                    title = when (selectedCategory) {
                        ChannelGroups.FAVORITES -> stringResource(R.string.category_favorites)
                        ChannelGroups.RECENT -> stringResource(R.string.category_recent)
                        ALL_CHANNELS -> stringResource(R.string.category_all)
                        else -> state.categories.firstOrNull { it.id == selectedCategory }?.name.orEmpty()
                    },
                )
                TvFavoriteHint()
                // Zaključana kategorija može da ostane izabrana od ranije; kanali joj se ne vide bez PIN-a.
                if (selectedLocked) TvEmptyState(icon = AppIcons.Lock, text = stringResource(R.string.category_locked_tv))
                // Redni broj reda sa fokusom; nije stanje, da korak kroz kanale ništa ne crta iznova.
                val focusedRow = remember { IntArray(1) { -1 } }
                val edgeMargin = with(LocalDensity.current) { EDGE_MARGIN.toPx() }
                // Nova grupa se još čita (velike liste i po par sekundi): obrisi redova umesto kanala prethodne grupe.
                val switching = channels.itemCount == 0 && channels.loadState.refresh is LoadState.Loading
                // Prazna grupa (npr. prazni Omiljeni): pregled ne pušta dalje kanal iz prethodne grupe (Bane, test 8. 12. 2026).
                val emptyGroup = channels.itemCount == 0 && channels.loadState.refresh is LoadState.NotLoading &&
                    channels.loadState.append.endOfPaginationReached
                // Prazni Omiljeni dobijaju uputstvo; ranije je ispod naslova bilo prazno.
                if (emptyGroup && selectedCategory == ChannelGroups.FAVORITES && !selectedLocked) {
                    TvEmptyState(icon = AppIcons.Star, text = stringResource(R.string.favorites_empty_tv))
                }
                LaunchedEffect(emptyGroup, selectedCategory) {
                    if (emptyGroup && focusedChannel != null) {
                        // Izabrani kanal u pregledu svira dalje; bez slike pregled je pratio fokus, pa staje.
                        if (!previewEnabled) previewViewModel.stop()
                        focusedChannel = null
                    }
                }
                // Nova grupa kreće od vrha spiska. Povratak iz plejera ne menja grupu, pa mesto ostaje.
                val shownCategory = remember { LongArray(1) { selectedCategory } }
                LaunchedEffect(selectedCategory) {
                    if (shownCategory[0] != selectedCategory) {
                        shownCategory[0] = selectedCategory
                        runCatching { channelListState.scrollToItem(0) }
                    }
                }
                // Nazad sa kanala vraća fokus na izabranu kategoriju (Bane, 8. 12.); odatle sledeći Nazad ide na
                // „Svi kanali”. Red kategorije daleko niz spisak se prvo dovede na ekran.
                var channelsFocused by remember { mutableStateOf(false) }
                BackHandler(enabled = channelsFocused) {
                    if (!firstFocus.tryRequestFocus()) {
                        scope.launch {
                            val categoryRow = state.categories.indexOfFirst { it.id == selectedCategory }
                            if (categoryFilter.isBlank() && categoryRow >= 0) {
                                runCatching { categoryListState.scrollToItem((categoryRow - 3).coerceAtLeast(0)) }
                            }
                            repeat(FOCUS_RESTORE_ATTEMPTS) {
                                if (firstFocus.tryRequestFocus()) return@launch
                                delay(FOCUS_RESTORE_STEP_MS)
                            }
                            // Izabrana kategorija nije na spisku (sakrivena tekstom za traženje).
                            allChannelsFocus.tryRequestFocus()
                        }
                    }
                }
                rowFocus.peek = { index -> if (index in 0 until channels.itemCount) channels.peek(index) else null }
                rowFocus.count = { channels.itemCount }
                if (switching && !selectedLocked) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(SKELETON_ROWS) {
                                Row(
                                    modifier = Modifier.padding(start = 62.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SkeletonLogo(size = 32.dp)
                                    SkeletonTextLines(modifier = Modifier.weight(1f).padding(start = 16.dp))
                                }
                            }
                        }
                        LoadingMessage(Modifier.align(Alignment.Center))
                    }
                } else LazyColumn(
                    state = channelListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onFocusChanged { channelsFocused = it.hasFocus }
                        // Levo sa kanala vraća na izabranu kategoriju, a ne na red koji je u istoj visini.
                        .onPreviewKeyEvent { event ->
                            // CH+/CH− (i Page Up/Down) u „Omiljenima” skaču na sledeću ili prethodnu sekciju.
                            val down = event.key == Key.ChannelDown || event.key == Key.PageDown
                            val up = event.key == Key.ChannelUp || event.key == Key.PageUp
                            if ((up || down) && inFavorites && state.favoriteLists.isNotEmpty()) {
                                if (event.type == KeyEventType.KeyDown) {
                                    val target = sectionStep(rowFocus.sectionStarts(state.favoriteSections.starts()), focusedRow[0], forward = down)
                                    if (target != null) scope.launch { jumpToRow(channelListState, rowFocus, target) }
                                }
                                return@onPreviewKeyEvent true
                            }
                            // Dole sa poslednjeg kanala ostaje na njemu; ranije je fokus skakao levo na
                            // „Filter” kad je spisak kratak (Bane, test 8. 12. 2026).
                            if (event.key == Key.DirectionDown && focusedRow[0] == channels.itemCount - 1 &&
                                channels.loadState.append.endOfPaginationReached
                            ) {
                                return@onPreviewKeyEvent true
                            }
                            if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                            // Ako red izabrane kategorije nije na ekranu, Levo radi kao i pre.
                            event.type == KeyEventType.KeyDown && firstFocus.tryRequestFocus()
                        }
                        .tvHeldKeyScroll(channelListState, edgeMargin) { focusedRow[0] },
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    items(count = channels.itemCount, key = channels.itemKey { it.id }) { index ->
                        val channel = channels[index]
                        // Naslov sekcije stoji iznad njenog prvog kanala, u istom redu spiska.
                        val section = channel?.favoriteSection?.takeIf { inFavorites }
                        val prior = if (section != null && index > 0) channels.peek(index - 1) else null
                        val sectionTitle = section?.takeIf { index == 0 || (prior != null && prior.favoriteSection != it) }
                            ?.let { id -> state.favoriteLists.firstOrNull { it.id == id }?.name }
                        Column {
                        if (sectionTitle != null) TvSectionTitle(sectionTitle)
                        TvListRow(
                            selected = previewEnabled && channel != null && channel.id == previewId,
                            onClick = {
                                channel?.let {
                                    if (previewEnabled && it.id != previewId) {
                                        // Prvi OK: kanal kreće u malom pregledu.
                                        previewId = it.id
                                        previewChannel = it
                                        previewViewModel.play(it.id)
                                    } else {
                                        // Pravi plejer preuzima strim iz pregleda, bez nove veze (provajderi sa jednom vezom).
                                        previewViewModel.handOff(it.id)
                                        previewId = it.id
                                        openedPlayer = true
                                        onPlay(it.id, selectedCategory.takeIf { id -> id != ALL_CHANNELS })
                                    }
                                }
                            },
                            onLongClick = {
                                channel?.let {
                                    val below = if (index + 1 < channels.itemCount) channels.peek(index + 1) else null
                                    val above = if (index > 0) channels.peek(index - 1) else null
                                    menuNeighbor = below?.let { next -> ChannelNeighbor(next.id, below = true) }
                                        ?: above?.let { previous -> ChannelNeighbor(previous.id, below = false) }
                                    menuChannel = it
                                }
                            },
                            onFocused = {
                                focusedRow[0] = index
                                channel?.let {
                                    lastChannelId = it.id
                                    returnChannelId = it.id
                                    returnCategory = selectedCategory
                                    focusedChannel = it
                                    if (!previewEnabled) previewViewModel.focus(it.id)
                                }
                            },
                            modifier = rowFocus.row(channel?.id),
                            container = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            // Niži red i manji logo, da na ekran stane kanal više.
                            verticalPadding = 6.dp,
                            description = channel?.let { listOfNotNull(it.number?.toString(), it.name, it.nowTitle).joinToString(", ") }.orEmpty(),
                        ) { color ->
                            Text(
                                text = channel?.number?.toString().orEmpty(),
                                color = color.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier
                                    .width(36.dp)
                                    .padding(end = 10.dp),
                            )
                            if (channel == null) {
                                // Strana liste se još učitava: obrisi umesto praznog reda.
                                SkeletonLogo(size = 32.dp)
                                SkeletonTextLines(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                                )
                            } else {
                                ChannelLogo(url = channel.logo, name = channel.name, size = 32.dp)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 16.dp),
                                ) {
                                    Text(
                                        text = channel.name,
                                        color = color,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val nowTitle = channel.nowTitle
                                    // Bez programa piše to, bleđe, kao na telefonu (Bane).
                                    Text(
                                        text = if (nowTitle != null) {
                                            nowUntil(nowTitle, channel.nowStopMs)
                                        } else {
                                            stringResource(R.string.channel_no_programme)
                                        },
                                        color = color.copy(alpha = if (nowTitle != null) 0.7f else 0.45f),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    channel.nowProgress(now)?.let { progress ->
                                        TvProgressBar(
                                            progress = progress,
                                            trackColor = color.copy(alpha = 0.15f),
                                            barColor = color.copy(alpha = 0.5f),
                                            modifier = Modifier.padding(top = 3.dp),
                                        )
                                    }
                                }
                                if (channel.favorite) {
                                    Icon(
                                        AppIcons.Star,
                                        contentDescription = null,
                                        tint = if (color == MaterialTheme.colorScheme.onSurface) FavoriteGold else color,
                                        modifier = Modifier
                                            .padding(start = 12.dp)
                                            .size(18.dp),
                                    )
                                }
                            }
                        }
                        }
                    }
                }
                }
                // Pregled prati kanal tek kad se listanje zaustavi (Bane, 26. 11.): pri brzom koraku kroz kanale
                // desna kolona se ne slaže iznova na svaki pritisak. Prvi kanal i izlazak sa kanala važe odmah.
                val focusPreviewChannel by produceState<Channel?>(initialValue = null) {
                    snapshotFlow { focusedChannel?.takeIf { it.id == lastChannelId } }.collectLatest { next ->
                        if (value != null && next != null) delay(PREVIEW_SETTLE_MS)
                        value = next
                    }
                }
                // Posle povratka iz plejera (ili okretanja ekrana) kanal u pregledu se traži u spisku, za logo i naziv.
                LaunchedEffect(previewId) {
                    val id = previewId ?: return@LaunchedEffect
                    repeat(PREVIEW_LOOKUP_ATTEMPTS) {
                        if (previewChannel?.id == id) return@LaunchedEffect
                        channels.itemSnapshotList.firstOrNull { it?.id == id }?.let { found ->
                            previewChannel = found
                            return@LaunchedEffect
                        }
                        delay(PREVIEW_LOOKUP_STEP_MS)
                    }
                }
                ChannelPreviewPane(
                    viewModel = previewViewModel,
                    // Kanal se čita tek u pregledu, da korak kroz kanale ne crta iznova ceo ekran.
                    channel = { if (previewEnabled) previewChannel?.takeIf { it.id == previewId } else focusPreviewChannel },
                    now = now,
                    modifier = Modifier
                        .weight(0.32f)
                        .fillMaxHeight(),
                )
                // Kanal izvađen iz otvorene liste omiljenih: fokus ostaje među kanalima, na sledećem ispod
                // (za poslednji kanal na onom iznad), a kad lista ostane prazna ide na red „Omiljeni”.
                val pick by favoriteLists.pick.collectAsStateWithLifecycle()
                val pickOpen = pick != null
                val menuOpen = menuChannel != null
                val removal = pendingRemoval
                val removalGone = removal != null && channels.itemSnapshotList.none { it?.id == removal.channelId }
                LaunchedEffect(removal, removalGone, pickOpen, menuOpen) {
                    if (removal == null || menuOpen) return@LaunchedEffect
                    val neighbor = removal.neighbor
                    if (removal.direct) {
                        val moved = neighbor != null &&
                            focusManager.moveFocus(if (neighbor.below) FocusDirection.Down else FocusDirection.Up)
                        if (!moved) firstFocus.tryRequestFocus()
                        removal.remove?.invoke() ?: favoriteLists.favoriteAction(removal.channelId)
                        pendingRemoval = null
                    } else if (removalGone) {
                        // Red je nestao dok je izbor liste otvoren. Fokus se vraća odmah, i još jednom kad
                        // se izbor zatvori, jer prozor tada ponovo traži fokus.
                        lastChannelId = neighbor?.id
                        var moved = false
                        var attempts = 0
                        while (neighbor != null && !moved && attempts < FOCUS_RESTORE_ATTEMPTS) {
                            moved = channelFocus.tryRequestFocus()
                            if (!moved) delay(FOCUS_RESTORE_STEP_MS)
                            attempts++
                        }
                        if (!moved) firstFocus.tryRequestFocus()
                        if (!pickOpen) pendingRemoval = null
                    } else if (!pickOpen) {
                        // Izbor se još nije otvorio, ili je zatvoren a kanal je ostao u listi (premešten u
                        // drugu sekciju): fokus ide za kanalom na njegovo novo mesto.
                        delay(REMOVAL_WAIT_MS)
                        val row = channels.itemSnapshotList.indexOfFirst { it?.id == removal.channelId }
                        if (row >= 0) {
                            lastChannelId = removal.channelId
                            if (channelListState.layoutInfo.visibleItemsInfo.none { it.index == row }) {
                                runCatching { channelListState.scrollToItem((row - 2).coerceAtLeast(0)) }
                            }
                            var attempts = 0
                            while (!channelFocus.tryRequestFocus() && attempts < FOCUS_RESTORE_ATTEMPTS) {
                                delay(FOCUS_RESTORE_STEP_MS)
                                attempts++
                            }
                        }
                        pendingRemoval = null
                    }
                }
                // Posle povratka iz plejera fokus ide na kanal koji je gledan, inače na izabranu kategoriju.
                LaunchedEffect(Unit) {
                    val opened = lastChannelId
                    // Dok se čeka da red kanala bude spreman, fokus privremeno stoji u bočnom meniju: meni se
                    // tada ne ističe, pa fokus vizuelno ide pravo na kanal (Bane, 5. 12.).
                    // Ulazak u Uživo iz bočnog menija: fokus ide na kanal koji je gledan poslednji, ako je u
                    // izabranoj grupi, a ne na vrh spiska (Bane, test na TV-u 10. 12.).
                    val entering = opened == null && !openedPlayer
                    val restoring = (opened != null && openedPlayer) || entering
                    if (restoring) railReturn.restoring = true
                    try {
                    if (entering && focusWatchedChannel(
                            watched = viewModel.lastPlayedChannelId(),
                            channels = channels,
                            listState = channelListState,
                            focus = channelFocus,
                            setTarget = { lastChannelId = it },
                            target = { lastChannelId },
                            position = { id -> viewModel.positionInGroup(id, selectedCategory) },
                        )
                    ) {
                        return@LaunchedEffect
                    }
                    if (opened != null && openedPlayer) {
                        // U plejeru je kanal možda promenjen: fokus ide na poslednji gledani. Ako ga u ovom
                        // spisku nema (ili još nije učitan), ostaje kanal koji je otvoren.
                        val watched = viewModel.lastPlayedChannelId()
                        // Pregled nastavlja kanal koji je poslednji bio u glavnom plejeru, i iz zaključane kategorije.
                        if (previewEnabled) (watched ?: previewId)?.let { id ->
                            previewId = id
                            previewViewModel.play(id)
                        }
                        if (selectedCategory == ChannelGroups.RECENT) {
                            // U „Nedavno” gledani kanal prelazi na vrh spiska. Fokus čeka da novi redosled stigne
                            // i ide na vrh; inače bi red sa fokusom nestao ispod njega i fokus bi pao na bočni meni.
                            val target = watched ?: opened
                            lastChannelId = target
                            var attempts = 0
                            while (channels.itemSnapshotList.firstOrNull()?.id != target && attempts < FOCUS_RESTORE_ATTEMPTS) {
                                delay(FOCUS_RESTORE_STEP_MS)
                                attempts++
                            }
                            runCatching { channelListState.scrollToItem(0) }
                            // Kanala nema u „Nedavno” (npr. iz zaključane je kategorije): fokus ide na grupu.
                            if (channels.itemSnapshotList.none { it?.id == target }) lastChannelId = null
                        } else if (watched != null && watched != opened) {
                            lastChannelId = watched
                            repeat(FOCUS_RESTORE_ATTEMPTS) {
                                delay(FOCUS_RESTORE_STEP_MS)
                                if (channelFocus.tryRequestFocus()) {
                                    openedPlayer = false
                                    return@LaunchedEffect
                                }
                                val row = channels.itemSnapshotList.indexOfFirst { it?.id == watched }
                                if (row >= 0) runCatching { channelListState.scrollToItem((row - 2).coerceAtLeast(0)) }
                            }
                            lastChannelId = opened
                            delay(FOCUS_RESTORE_STEP_MS)
                        }
                    }
                    openedPlayer = false
                    if (lastChannelId != null) {
                        // Kanali se učitavaju sa malim zakašnjenjem, pa se pokušava nekoliko puta.
                        repeat(FOCUS_RESTORE_ATTEMPTS) {
                            if (channelFocus.tryRequestFocus()) return@LaunchedEffect
                            delay(FOCUS_RESTORE_STEP_MS)
                        }
                    }
                    // Izabrana kategorija može biti daleko niz spisak; njen red mora da postoji da bi primio fokus.
                    // Zakačeni redovi su uvek na ekranu; skroluje se samo spisak kategorija.
                    val categoryRow = state.categories.indexOfFirst { it.id == selectedCategory }
                    if (categoryFilter.isBlank() && categoryRow > 3) runCatching { categoryListState.scrollToItem(categoryRow - 3) }
                    repeat(FOCUS_RESTORE_ATTEMPTS) {
                        if (firstFocus.tryRequestFocus()) return@LaunchedEffect
                        delay(FOCUS_RESTORE_STEP_MS)
                    }
                    // Izabrana kategorija je sakrivena tekstom za traženje: fokus ide na „Omiljene”.
                    favoritesFocus.tryRequestFocus()
                    } finally {
                        if (restoring) railReturn.restoring = false
                    }
                }
            }
        }
    }
}

/** Samo izabrani red nosi [requester], da bi početni fokus išao baš na njega. */
/** Zahtev za prozor sa imenom liste: [list] je null za novu listu. */
private data class ListNameRequest(val list: FavoriteList?)

/** Kanal [id] pored kanala kome je otvoren meni; [below] kaže da je ispod njega. */
private data class ChannelNeighbor(val id: Long, val below: Boolean)

/** Kanal [channelId] koji izlazi iz otvorene liste omiljenih; [direct] kad izlazi odmah, bez izbora liste. */
private data class ChannelRemoval(
    val channelId: Long,
    val neighbor: ChannelNeighbor?,
    val direct: Boolean,
    /** Šta se radi posle pomeranja fokusa kod [direct] (npr. sakrivanje); bez toga kanal izlazi iz omiljenih. */
    val remove: (() -> Unit)? = null,
)

private fun focusTarget(isTarget: Boolean, requester: FocusRequester): Modifier =
    if (isTarget) Modifier.focusRequester(requester) else Modifier

/**
 * Fokus redova kanala bez ponovnog slaganja: svaki red stalno nosi svoj [FocusRequester] i prijavljuje ga
 * pod ID-om kanala, a [byId] i [byIndex] traže fokus po trenutnoj vrednosti. [byIndex] mesto u spisku
 * pretvara u ID preko [idAt], jer se redovi posle skoka niz spisak ne mogu pouzdano tražiti po mestu.
 */
private class ChannelRowFocus {
    private val rowsById = HashMap<Long, FocusRequester>()

    /** Kanal na mestu u spisku (bez učitavanja) i broj redova; postavlja ih spisak kanala kad se složi. */
    var peek: (Int) -> Channel? = { null }
    var count: () -> Int = { 0 }

    fun idAt(index: Int): Long? = peek(index)?.id

    /** Svi redovi spiska, ili null dok neki nije učitan. */
    private fun loaded(): List<Channel>? {
        val rows = ArrayList<Channel>(count())
        for (index in 0 until count()) rows += peek(index) ?: return null
        return rows
    }

    /**
     * Počeci sekcija u „Omiljenima” po redovima koji su stvarno na spisku, a dok spisak nije ceo učitan
     * [fallback] (prebrojano u bazi). Tako skok uvek pogađa prvi kanal sekcije.
     */
    fun sectionStarts(fallback: List<Int>): List<Int> {
        val rows = loaded() ?: return fallback
        return rows.indices.filter { it == 0 || rows[it].favoriteSection != rows[it - 1].favoriteSection }
    }

    /** Mesto prvog kanala sekcije [sectionId] na spisku; dok spisak nije ceo učitan, [fallback]. */
    fun sectionStart(sectionId: Long, fallback: Int?): Int? {
        val rows = loaded() ?: return fallback
        return rows.indexOfFirst { it.favoriteSection == sectionId }.takeIf { it >= 0 }
    }

    /** Cilj fokusa koji se računa tek kad se fokus traži. */
    fun interface Target {
        fun tryRequestFocus(): Boolean
    }

    fun byId(id: () -> Long?): Target = Target { request(id()) }

    /** Fokus na red [index], ako je složen. */
    fun requestAt(index: Int): Boolean = request(idAt(index))

    /** Za proveru na TV-u (samo test verzija): šta skok zatiče. */
    fun describe(index: Int): String = "id=${idAt(index)} registered=${idAt(index)?.let { it in rowsById }} rows=${rowsById.size}"

    fun byIndex(index: () -> Int): Target = Target { request(idAt(index())) }

    private fun request(id: Long?): Boolean = id?.let { rowsById[it] }?.tryRequestFocus() == true

    @Composable
    fun row(id: Long?): Modifier {
        val requester = remember { FocusRequester() }
        DisposableEffect(id) {
            if (id != null) rowsById[id] = requester
            onDispose {
                if (id != null && rowsById[id] === requester) rowsById.remove(id)
            }
        }
        return Modifier.focusRequester(requester)
    }
}

private const val SKELETON_ROWS = 8
private const val ROW_SEARCH = "__search"
private const val ROW_FILTER = "__filter"
private const val FOCUS_RESTORE_ATTEMPTS = 10
private const val FOCUS_RESTORE_STEP_MS = 60L
// Kanal u pregledu se posle povratka traži u spisku do 4 s (velike liste se učitavaju sporije).
private const val PREVIEW_LOOKUP_ATTEMPTS = 40
private const val PREVIEW_LOOKUP_STEP_MS = 100L

/** Koliko se najduže čeka da spisak kanala stigne pri ulasku u Uživo (velike liste se čitaju i po par sekundi). */
private const val WATCHED_LOAD_WAIT_MS = 4_000
private const val MOVE_SETTLE_MS = 150L
private const val PREVIEW_SETTLE_MS = 200L
private val SECTION_ROWS_MAX_HEIGHT = 200.dp

/** Oznaka u `pendingRecent`: briše se cela lista nedavno gledanih, ne jedan kanal. */
private const val RECENT_CLEAR_ALL = Long.MIN_VALUE
private const val REMOVAL_WAIT_MS = 1500L

/** Prigušen program dok se učitava program novog kanala. */
private const val STALE_ALPHA = 0.4f

/** Diskretna traka koliko je emisija odmakla ([progress] od 0 do 1). */
@Composable
fun TvProgressBar(progress: Float, trackColor: Color, barColor: Color, modifier: Modifier = Modifier) {
    // Jedan sloj koji sam crta i podlogu i traku, umesto dva.
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .drawBehind {
                drawRect(trackColor)
                drawRect(barColor, size = size.copy(width = size.width * progress.coerceIn(0f, 1f)))
            },
    )
}

/**
 * Desna kolona: slika kanala na kome je fokus (bez zvuka) i šta je na njemu sada i sledeće.
 * Ako je pregled isključen u podešavanjima, umesto slike stoji samo prazna površina.
 */
@Composable
private fun ChannelPreviewPane(
    viewModel: ChannelPreviewViewModel,
    channel: () -> Channel?,
    now: Long,
    modifier: Modifier = Modifier,
) {
    val player by viewModel.player.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val nowNext by viewModel.nowNext.collectAsStateWithLifecycle()
    val later by viewModel.later.collectAsStateWithLifecycle()
    val nowNextChannel by viewModel.nowNextChannel.collectAsStateWithLifecycle()
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val channel = channel()
    // Dok se program novog kanala učitava, stari tekst ostaje, samo prigušen: pregled ne trepće i ne skače.
    val stale = channel != null && nowNextChannel != channel.id
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(Glass.PosterShape)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val current = player
            if (current != null) {
                VideoSurface(player = current, aspectMode = AspectMode.FIT, modifier = Modifier.fillMaxSize())
            } else if (channel != null) {
                // Slike nema (pregled isključen, kanal zaključan ili se tek pokreće): veliki logo i naziv.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Glass.Fill)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    ChannelLogo(url = channel.logo, name = channel.name, size = 72.dp)
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            } else if (enabled) {
                // Nijedan kanal još nije izabran: uputstvo u crnom okviru.
                Text(
                    text = stringResource(R.string.live_preview_hint_tv),
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp),
                )
            }
            if (current != null) {
                Text(
                    text = stringResource(R.string.live_badge),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .background(LiveRed, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            val status = statusMessage(sourceMissing = false, playback = playback)
            if (current != null && status != null) {
                Text(
                    text = status.lineSequence().first(),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        if (channel != null) {
            Row(modifier = Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(url = channel.logo, name = channel.name, size = 28.dp)
                Text(
                    text = listOfNotNull(channel.number?.toString(), channel.name).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
        // Prigušenje se primenjuje na svaki tekst posebno (ModulateAlpha), bez sloja van ekrana: delovi se ne
        // preklapaju, pa izgleda isto, a pri listanju (kad je tekst skoro uvek prigušen) ne crta se sloj više.
        Column(
            modifier = Modifier.graphicsLayer {
                alpha = if (stale) STALE_ALPHA else 1f
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        ) {
            // Kad pregled ne pušta ništa i nijedan kanal nije u fokusu (npr. prazni Omiljeni), nema ni programa:
            // ranije je ostajao program prethodnog kanala. Dok pregled pušta, program ostaje i kad fokus ode levo.
            val showProgram = channel != null || player != null
            val program = nowNext.now.takeIf { showProgram }
            if (program != null) {
                Text(
                    text = program.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = program.timeRangeLeft(now),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (program.stopMs > program.startMs) {
                    TvProgressBar(
                        progress = ((now - program.startMs).toFloat() / (program.stopMs - program.startMs)).coerceIn(0f, 1f),
                        trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f),
                        barColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                program.description?.takeIf { it.isNotBlank() }?.let { description ->
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
            // Program za naredne sate: vreme i naziv, po jedan red.
            val timeWidth = timeColumnWidth(MaterialTheme.typography.bodyMedium, gap = 10.dp)
            Column(modifier = Modifier.padding(top = 12.dp)) {
                later.takeIf { showProgram }.orEmpty().forEach { next ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.07f)),
                    )
                    Row(modifier = Modifier.padding(vertical = 6.dp)) {
                        Text(
                            text = formatTime(next.startMs),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(timeWidth),
                        )
                        Text(
                            text = next.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** Naslov nad spiskom kanala: izabrana kategorija. Broj kanala piše uz nju u spisku levo. */
@Composable
private fun ChannelsHeading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
    )
}

/**
 * Sekcije omiljenih ispod reda „Omiljeni” u levom panelu: naziv i broj kanala. Kad ih ima mnogo,
 * spisak se skroluje u svom delu, da kategorije ostanu na ekranu.
 */
@Composable
private fun TvFavoriteSectionRows(
    sections: List<FavoriteList>,
    onJump: (FavoriteList) -> Unit,
    onMenu: (FavoriteList) -> Unit,
) {
    Column(
        modifier = Modifier
            .heightIn(max = SECTION_ROWS_MAX_HEIGHT)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        sections.forEach { section ->
            TvTextRow(
                text = section.name,
                trailing = section.channelCount.toString(),
                onClick = { onJump(section) },
                onLongClick = { onMenu(section) },
            )
        }
    }
}

/** Naslov sekcije omiljenih iznad njenog prvog kanala; ne prima fokus. */
@Composable
private fun TvSectionTitle(name: String) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name.uppercase(),
            color = accent,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .padding(end = 10.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(accent.copy(alpha = 0.35f)),
        )
    }
}

/**
 * Sledeći ([forward]) ili prethodni početak sekcije u odnosu na red [current]. Unazad: početak sekcije u
 * kojoj je red, a sa njenog prvog kanala početak prethodne. Null kad dalje nema kuda.
 */
internal fun sectionStep(starts: List<Int>, current: Int, forward: Boolean): Int? =
    if (forward) starts.firstOrNull { it > current } else starts.lastOrNull { it < current }

/**
 * Skroluje spisak tako da je red [index] prvi vidljiv i daje fokus baš tom redu (po ID-u kanala). Ne čeka da
 * red ostane prvi vidljiv, jer ga fokus sa razmakom do ivice može malo pomeriti.
 */
/**
 * Fokus na kanal [watched] u spisku koji se možda još učitava: čeka da spisak stigne, dovodi red na ekran
 * (i kad taj deo spiska još nije učitan, preko [position]) i traži fokus. Ako kanala u grupi nema,
 * vraća cilj na null i false, pa fokus ide kao ranije.
 */
private suspend fun focusWatchedChannel(
    watched: Long?,
    channels: LazyPagingItems<Channel>,
    listState: LazyListState,
    focus: ChannelRowFocus.Target,
    setTarget: (Long?) -> Unit,
    target: () -> Long?,
    position: suspend (Long) -> Int?,
): Boolean {
    if (watched == null) return false
    setTarget(watched)
    var waited = 0
    while (channels.itemCount == 0 && waited < WATCHED_LOAD_WAIT_MS) {
        delay(FOCUS_RESTORE_STEP_MS)
        waited += FOCUS_RESTORE_STEP_MS.toInt()
    }
    var known: Int? = null
    var asked = false
    repeat(FOCUS_RESTORE_ATTEMPTS * 2) {
        if (focus.tryRequestFocus()) {
            // Fokus koji dolazi spolja (iz bočnog menija) sekcija preusmeri na red na kome je bio poslednji put
            // (npr. „Svi kanali”), a taj red briše cilj. Tada se traži još jednom, sada iznutra.
            if (target() == watched) return true
            setTarget(watched)
        }
        val row = channels.itemSnapshotList.indexOfFirst { it?.id == watched }
        val target = if (row >= 0) {
            row
        } else {
            if (!asked) {
                asked = true
                known = position(watched)
            }
            known
        }
        if (target == null && channels.itemCount > 0 && asked) {
            setTarget(null)
            return false
        }
        if (target != null && target < channels.itemCount) runCatching { listState.scrollToItem((target - 2).coerceAtLeast(0)) }
        delay(FOCUS_RESTORE_STEP_MS)
    }
    setTarget(null)
    return false
}

private suspend fun jumpToRow(listState: LazyListState, rows: ChannelRowFocus, index: Int) {
    runCatching { listState.scrollToItem(index) }
    repeat(FOCUS_RESTORE_ATTEMPTS) { attempt ->
        val moved = rows.requestAt(index)
        if (BuildConfig.DEBUG) {
            Log.d(JUMP_LOG, "jump index=$index attempt=$attempt first=${listState.firstVisibleItemIndex} ${rows.describe(index)} moved=$moved")
        }
        if (moved) return
        delay(FOCUS_RESTORE_STEP_MS)
    }
}

private const val JUMP_LOG = "GlowboxJump"
