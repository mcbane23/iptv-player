package com.bane23.iptvplayer.ui.mobile

import com.bane23.iptvplayer.domain.Channel
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import com.bane23.iptvplayer.ui.common.RadioViewModel
import com.bane23.iptvplayer.ui.common.lock.channel
import com.bane23.iptvplayer.ui.common.lock.LockAction
import com.bane23.iptvplayer.ui.common.lock.ItemLock
import com.bane23.iptvplayer.ui.common.lock.rememberLockMenu
import com.bane23.iptvplayer.ui.common.lock.LockMenu
import com.bane23.iptvplayer.ui.common.multiview.MultiViewAddViewModel
import com.bane23.iptvplayer.ui.common.KeepNowPlayingFresh
import com.bane23.iptvplayer.ui.common.AppMessages
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.compose.foundation.background
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import com.bane23.iptvplayer.ui.common.LiveTvUiState
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.domain.ChannelGroups
import com.bane23.iptvplayer.domain.FavoriteList
import com.bane23.iptvplayer.ui.common.FavoriteListsViewModel
import com.bane23.iptvplayer.ui.common.HiddenChannelsViewModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import com.bane23.iptvplayer.ui.common.ChannelListViewModel
import com.bane23.iptvplayer.ui.common.ChannelPreviewViewModel
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bane23.iptvplayer.ui.common.LiveTvViewModel
import com.bane23.iptvplayer.ui.common.PlaylistsViewModel
import com.bane23.iptvplayer.domain.ChannelFilter
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.liveFilterChoices
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.ui.common.theme.glassSelected

/** Oznaka za „Svi kanali” među čipovima (pravi ID-jevi kategorija su pozitivni, posebne grupe negativne). */
private const val ALL_CHANNELS = ChannelGroups.ALL

/**
 * Sekcija Uživo na telefonu. Uspravno: kategorije kao čipovi na vrhu, ispod kanali izabrane
 * kategorije u jednoj koloni; u zaglavlju je izbor aktivne liste, vodič i pretraga kanala.
 * Položeno: raspored kao na TV-u, grupe levo, kanali u sredini i pregled izabranog kanala desno.
 */
@Composable
fun MobileLiveTvScreen(
    onPlay: (channelId: Long, categoryId: Long?) -> Unit,
    onAddPlaylist: () -> Unit,
    onRestore: (() -> Unit)? = null,
    onSearch: () -> Unit,
    onGuide: (playlistId: Long, categoryId: Long?) -> Unit,
    onMultiView: () -> Unit,
    onUnlock: () -> Unit,
    onCategories: () -> Unit = {},
    onArchive: (channelId: Long) -> Unit = {},
    viewModel: LiveTvViewModel = hiltViewModel(),
    channelsViewModel: ChannelListViewModel = hiltViewModel(),
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
    previewViewModel: ChannelPreviewViewModel = hiltViewModel(),
    radioViewModel: RadioViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Program kanala otvoren iz menija kanala (dug pritisak); dodir van panela ili Nazad ga zatvara.
    var scheduleChannel by remember { mutableStateOf<Channel?>(null) }
    scheduleChannel?.let { channel ->
        Dialog(onDismissRequest = { scheduleChannel = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { scheduleChannel = null } },
            ) {
                MobileChannelSchedulePanel(
                    channel = channel,
                    onArchive = {
                        scheduleChannel = null
                        onArchive(channel.id)
                    },
                )
            }
        }
    }
    // Čip „Radio” postoji samo kad lista ima radio stanice; tada umesto kanala prikazuje stanice.
    val radioCount = radioViewModel.stations.collectAsStateWithLifecycle().value.size
    val hasRadio = radioCount > 0
    var radioOpen by rememberSaveable { mutableStateOf(false) }
    // Izbor se ne briše dok se stanice učitavaju (npr. posle okretanja telefona).
    val radioShown = radioOpen && hasRadio
    val liveFilter by viewModel.liveFilter.collectAsStateWithLifecycle()
    val filterCountries by viewModel.filterCountries.collectAsStateWithLifecycle()
    val playlists by playlistsViewModel.state.collectAsStateWithLifecycle()
    val playlistId = state.playlistId
    // Izabrani čip; null dok korisnik ništa ne izabere (tada nedavno gledani, bez njih grupa od
    // prošlog puta, inače omiljeni ako ih ima, pa svi kanali).
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val favoriteLists: FavoriteListsViewModel = hiltViewModel()
    val hiddenChannels: HiddenChannelsViewModel = hiltViewModel()
    val context = LocalContext.current
    MobileFavoritePickDialog(favoriteLists)
    // Meni posle dugog pritiska na „Omiljene” ili na imenovanu listu omiljenih.
    var listMenu by remember { mutableStateOf<FavoriteListMenu?>(null) }
    listMenu?.let { menu ->
        MobileFavoriteListMenuDialog(menu = menu, viewModel = favoriteLists, onClose = { listMenu = null })
    }
    // Potvrda posle dugog pritiska na „Nedavno”: brisanje cele liste nedavno gledanih.
    var clearRecent by remember { mutableStateOf(false) }
    if (clearRecent) {
        AlertDialog(
            onDismissRequest = { clearRecent = false },
            text = { Text(stringResource(R.string.recent_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearRecent = false
                        hiddenChannels.clearRecent()
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { clearRecent = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    val groups = buildList {
        add(ChannelGroups.FAVORITES)
        if (state.recentCount > 0) add(ChannelGroups.RECENT)
        add(ALL_CHANNELS)
        state.categories.forEach { add(it.id) }
    }
    val selected = chosen?.takeIf { it in groups }
        ?: state.lastCategoryId?.takeIf { it in groups }
        ?: if (state.favoriteCount > 0) ChannelGroups.FAVORITES else ALL_CHANNELS
    // „Omiljeni” su jedan spisak; sekcije su naslovi u njemu i čipovi koji skroluju do njih.
    val inFavorites = selected == ChannelGroups.FAVORITES
    // Grupa koja je bila izabrana pre omiljenih, da drugi dodir na zvezdicu vrati na nju.
    var beforeFavorites by rememberSaveable { mutableStateOf<Long?>(null) }
    // Zaključana kategorija koju je korisnik hteo da otvori; otvara se sama čim PIN prođe.
    var awaitingUnlock by rememberSaveable { mutableStateOf<Long?>(null) }
    val multiView: MultiViewAddViewModel = hiltViewModel()
    val lockMenu = rememberLockMenu(onUnlock = {
        pickerOpen = false
        onUnlock()
    })
    val pick: (Long) -> Unit = { group ->
        if (group == ChannelGroups.FAVORITES && !inFavorites) beforeFavorites = selected
        chosen = group
        viewModel.rememberCategory(group)
    }
    val choose: (Long) -> Unit = { group ->
        if (state.categories.any { it.id == group && it.locked }) {
            // Kanali zaključane kategorije se ne vide, pa se prvo traži PIN.
            awaitingUnlock = group
            onUnlock()
        } else {
            awaitingUnlock = null
            pick(group)
        }
    }
    LaunchedEffect(awaitingUnlock, state.categories) {
        val wanted = awaitingUnlock ?: return@LaunchedEffect
        val category = state.categories.firstOrNull { it.id == wanted }
        if (category == null) awaitingUnlock = null
        if (category != null && !category.locked) {
            awaitingUnlock = null
            pick(wanted)
        }
    }
    // Zaključana kategorija može da ostane izabrana od ranije (ili posle „Zaključaj ponovo”).
    val selectedLocked = state.categories.any { it.id == selected && it.locked }
    val openFavorites = { choose(ChannelGroups.FAVORITES) }
    val categoryId = selected.takeIf { it != ALL_CHANNELS }

    LaunchedEffect(playlistId, categoryId) {
        if (playlistId != null) channelsViewModel.select(playlistId, categoryId)
    }

    // Providno: pozadinu sa sjajem crta početni ekran.
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            // Položen telefon nema spisak kategorija u prozoru (grupe su stalno levo), pa se otvoren
            // spisak zatvara; inače bi iskočio ponovo kad se telefon vrati uspravno.
            LaunchedEffect(landscape) { if (landscape) pickerOpen = false }
            // Izbor liste, vodič, više kanala i pretraga. Položen telefon ih nosi u naslovu nad kanalima.
            val toolbar: @Composable RowScope.(Boolean) -> Unit = { withSearch ->
                val active = playlists.playlists.firstOrNull { it.id == playlistId }
                if (active != null) {
                    PlaylistSwitcher(
                        activeName = active.name,
                        names = playlists.playlists.map { it.id to it.name },
                        onSelect = { id ->
                            chosen = null
                            playlistsViewModel.setActive(id)
                        },
                    )
                }
                if (playlistId != null) {
                    ToolbarIcon(AppIcons.Guide, stringResource(R.string.guide_title)) { onGuide(playlistId, categoryId) }
                    ToolbarIcon(AppIcons.MultiView, stringResource(R.string.multiview_title), onMultiView)
                    if (withSearch) ToolbarIcon(AppIcons.Search, stringResource(R.string.action_search), onSearch)
                    MobileCastButton()
                }
            }
            // Položen telefon sa učitanom listom nema zaglavlje: visina ide kanalima, kao na TV-u.
            val twoPane = landscape && !state.loading && playlistId != null
            // Uspravno sa učitanom listom naslov je deo vrha koji se sklanja dok se kanali listaju.
            val collapsing = !landscape && !state.loading && playlistId != null
            if (!twoPane && !collapsing) SectionTopBar(title = stringResource(R.string.nav_live)) { toolbar(true) }

            when {
                state.loading -> MobileChannelSkeletonList()

                playlistId == null -> EmptyState(
                    icon = AppIcons.Playlists,
                    text = stringResource(R.string.playlists_empty),
                    actionLabel = stringResource(R.string.action_add_playlist),
                    actionIcon = AppIcons.Add,
                    onAction = onAddPlaylist,
                    secondaryLabel = stringResource(R.string.backup_restore_from_file),
                    secondaryIcon = AppIcons.Download,
                    onSecondary = onRestore,
                )

                else -> {
                    val channels = channelsViewModel.channels.collectAsLazyPagingItems()
                    KeepNowPlayingFresh(channels)
                    // Nova kategorija kreće od vrha liste; posle povratka iz plejera ostaje gde je bila.
                    val listState = rememberLazyGridState()
                    var listShows by rememberSaveable { mutableStateOf(selected) }
                    LaunchedEffect(selected) {
                        if (listShows != selected) {
                            listShows = selected
                            listState.scrollToItem(0)
                        }
                    }
                    // Broj kanala izabrane grupe, za njen čip.
                    val headingCount = when (selected) {
                        ChannelGroups.FAVORITES -> state.favoriteCount
                        ChannelGroups.RECENT -> state.recentCount
                        ALL_CHANNELS -> state.totalChannels
                        else -> state.categories.firstOrNull { it.id == selected }?.channelCount ?: 0
                    }
                    val scope = rememberCoroutineScope()
                    // Dodir na sekciju skroluje do njenog prvog kanala (spisak se ne filtrira).
                    val jumpToSection: (FavoriteList) -> Unit = { section ->
                        val start = state.favoriteSections.start(section.id)
                        if (start == null) {
                            AppMessages.show(context, R.string.favorite_section_empty)
                        } else {
                            scope.launch { listState.scrollToItem(start) }
                        }
                    }
                    // Sekcija kanala na vrhu spiska: njen čip je istaknut, a naslov ostaje zalepljen gore.
                    val currentSection by remember(state.favoriteSections, inFavorites) {
                        derivedStateOf {
                            if (inFavorites) state.favoriteSections.sectionAt(listState.firstVisibleItemIndex) else null
                        }
                    }
                    // Red sa sekcijama omiljenih; postoji tek kad korisnik napravi bar jednu sekciju.
                    val favoriteTabs: @Composable (Modifier) -> Unit = { tabsModifier ->
                        if (inFavorites && state.favoriteLists.isNotEmpty()) {
                            FavoriteSectionChips(
                                sections = state.favoriteLists,
                                current = currentSection?.id,
                                onJump = jumpToSection,
                                onMenu = { listMenu = FavoriteListMenu(it) },
                                onNew = { listMenu = FavoriteListMenu(list = null, create = true) },
                                modifier = tabsModifier,
                            )
                        }
                    }
                    // Kanal u pregledu (samo položen telefon): prvi dodir ga bira i pušta u malom pregledu
                    // desno, drugi dodir ili dugme ga otvara preko celog ekrana, kao fokus i OK na TV-u.
                    var previewId by rememberSaveable(playlistId) { mutableStateOf<Long?>(null) }
                    val showPreview = landscape
                    val castNav = LocalCastNav.current
                    DisposableEffect(Unit) { onDispose { previewViewModel.stop() } }
                    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { previewViewModel.stop() }
                    // Povratak iz glavnog plejera: pregled i spisak prelaze na kanal koji je tamo poslednji gledan
                    // (i kad je promenjen u plejeru, i kad je iz zaključane kategorije), Bane 18. 12.
                    var awaitingReturn by rememberSaveable { mutableStateOf(false) }
                    var returnTick by remember { mutableIntStateOf(0) }
                    LifecycleEventEffect(Lifecycle.Event.ON_START) {
                        if (awaitingReturn) {
                            awaitingReturn = false
                            returnTick++
                        } else if (showPreview) {
                            previewId?.let(previewViewModel::focus)
                        }
                    }
                    LaunchedEffect(showPreview, previewId) {
                        val id = previewId
                        if (showPreview && id != null) previewViewModel.focus(id) else previewViewModel.stop()
                    }
                    // Kanal otvoren preko celog ekrana: posle povratka položen telefon ga prikazuje u pregledu,
                    // kao TV (Bane, test 8. 12. 2026: pregled je bio prazan).
                    var lastOpenedId by rememberSaveable(playlistId) { mutableStateOf<Long?>(null) }
                    LaunchedEffect(showPreview) {
                        if (showPreview && previewId == null) previewId = lastOpenedId
                    }
                    LaunchedEffect(returnTick) {
                        if (returnTick == 0) return@LaunchedEffect
                        val played = viewModel.lastPlayedChannelId() ?: lastOpenedId ?: return@LaunchedEffect
                        lastOpenedId = played
                        if (showPreview) {
                            previewId = played
                            // Isti kanal kao pre plejera: previewId se ne menja, pa ga treba pustiti ovde.
                            previewViewModel.focus(played)
                        }
                        // Red kanala se dovodi na ekran ako je van njega; spisak se možda još učitava.
                        repeat(RETURN_SCROLL_ATTEMPTS) {
                            val row = channels.itemSnapshotList.indexOfFirst { it?.id == played }
                            if (row >= 0) {
                                if (listState.layoutInfo.visibleItemsInfo.none { it.index == row }) {
                                    runCatching { listState.scrollToItem((row - 2).coerceAtLeast(0)) }
                                }
                                return@LaunchedEffect
                            }
                            delay(RETURN_SCROLL_STEP_MS)
                        }
                    }
                    val open: (Long) -> Unit = { channelId ->
                        // Pregled ne sme da drži vezu dok pravi plejer pušta kanal.
                        previewViewModel.stop()
                        awaitingReturn = true
                        lastOpenedId = channelId
                        onPlay(channelId, categoryId)
                    }
                    // Kanali kao redovi u jednoj koloni, po uzoru na TV, i uspravno i položeno.
                    val channelGrid: @Composable (Modifier) -> Unit = { gridModifier ->
                        Box(modifier = gridModifier) {
                            if (channels.itemCount == 0 && channels.loadState.refresh is LoadState.Loading) {
                                MobileChannelSkeletonList()
                            }
                            if (channels.itemCount == 0 && channels.loadState.refresh is LoadState.NotLoading) {
                                val favorites = selected == ChannelGroups.FAVORITES
                                EmptyState(
                                    icon = when {
                                        favorites -> AppIcons.StarOutline
                                        selectedLocked -> AppIcons.Lock
                                        else -> AppIcons.LiveTv
                                    },
                                    text = stringResource(
                                        when {
                                            favorites -> R.string.favorites_empty
                                            selectedLocked -> R.string.category_locked
                                            else -> R.string.channels_empty
                                        },
                                    ),
                                    actionLabel = if (selectedLocked) stringResource(R.string.category_unlock) else null,
                                    onAction = if (selectedLocked) ({ choose(selected) }) else null,
                                )
                            }
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(1),
                                state = listState,
                                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                items(count = channels.itemCount, key = channels.itemKey { it.id }) { index ->
                                    val channel = channels[index]
                                    // Naslov sekcije stoji iznad njenog prvog kanala, u istom redu spiska.
                                    val section = channel?.favoriteSection?.takeIf { inFavorites }
                                    val prior = if (section != null && index > 0) channels.peek(index - 1) else null
                                    val sectionTitle = section
                                        ?.takeIf { index == 0 || (prior != null && prior.favoriteSection != it) }
                                        ?.let { id -> state.favoriteLists.firstOrNull { it.id == id }?.name }
                                    Column {
                                    if (sectionTitle != null) SectionTitle(sectionTitle)
                                    MobileChannelCard(
                                        channel = channel,
                                        selected = showPreview && channel != null && channel.id == previewId,
                                        onClick = { tapped ->
                                            // Dok je TV povezan, pregled na telefonu bi zauzeo vezu kod provajdera.
                                            val toTv = castNav?.isConnected() == true
                                            if (!showPreview || toTv || tapped.id == previewId) open(tapped.id) else previewId = tapped.id
                                        },
                                        castCategoryId = categoryId,
                                        onToggleFavorite = favoriteLists::favoriteAction,
                                        evenHeight = true,
                                        // Program tog kanala, isti panel kao u plejeru (Bane, 8. 12. 2026).
                                        onGuide = { picked -> scheduleChannel = picked },
                                        // Kanal ide u slobodno polje multija, koji se odmah otvara (Bane, 16. 12. 2026).
                                        onAddToMulti = { picked ->
                                            multiView.add(picked)
                                            onMultiView()
                                        },
                                        onHide = { picked ->
                                            if (picked.id == previewId) previewId = null
                                            hiddenChannels.hide(picked.id)
                                            AppMessages.show(context, R.string.channel_hidden, long = true)
                                        },
                                        lock = channel?.let { shown ->
                                            lockMenu.channel(shown)?.let { lock ->
                                                ItemLock(lock.actions) { action ->
                                                    // Kanal zaključan dok PIN nije unet odmah nestaje iz spiska.
                                                    val gone = action == LockAction.LOCK && lockMenu.state.hasPin && !lockMenu.state.unlocked
                                                    if (gone && shown.id == previewId) previewId = null
                                                    lock.run(action)
                                                }
                                            }
                                        },
                                        onRemoveRecent = if (selected == ChannelGroups.RECENT) {
                                            { picked ->
                                                if (picked.id == previewId) previewId = null
                                                hiddenChannels.removeFromRecent(picked.id)
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                    }
                                }
                            }
                            // Zalepljen naslov sekcije dok se njeni kanali listaju ispod njega.
                            val stuck = currentSection
                            val showStuck by remember(state.favoriteSections) {
                                derivedStateOf {
                                    val top = currentSection
                                    top != null && (
                                        listState.firstVisibleItemIndex != state.favoriteSections.start(top.id) ||
                                            listState.firstVisibleItemScrollOffset > 0
                                        )
                                }
                            }
                            if (stuck != null && showStuck) {
                                SectionTitle(
                                    name = stuck.name,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                                        .padding(horizontal = 12.dp),
                                )
                            }
                        }
                    }

                    // Naziv izabrane grupe (zaglavlje iznad kanala položeno, sklopljen naslov uspravno).
                    val groupName = when (selected) {
                        ChannelGroups.FAVORITES -> stringResource(R.string.category_favorites)
                        ChannelGroups.RECENT -> stringResource(R.string.category_chip_recent)
                        ALL_CHANNELS -> stringResource(R.string.category_all)
                        else -> state.categories.firstOrNull { it.id == selected }?.name.orEmpty()
                    }
                    if (landscape) {
                        // Položen telefon: raspored kao Filmovi i Serije položeno. Levo traženje kategorije,
                        // grupe i kategorije; desno zaglavlje sa nazivom grupe i dugmadima, ispod kanali i
                        // pregled (Bane, 18. 12. 2026: šest ikonica levo bilo je nagurano i nejasno).
                        var categoryFilter by rememberSaveable(playlistId) { mutableStateOf("") }
                        Row(modifier = Modifier.weight(1f)) {
                            GroupPanel(
                                state = state,
                                selected = if (radioShown) NO_GROUP else selected,
                                onSelect = { group ->
                                    radioOpen = false
                                    if (group != ChannelGroups.FAVORITES) choose(group) else if (!inFavorites) openFavorites()
                                },
                                radioCount = radioCount,
                                radioSelected = radioShown,
                                onRadio = {
                                    // Pregled kanala desno se gasi, da se zvuk ne meša sa radijom.
                                    previewViewModel.stop()
                                    previewId = null
                                    radioOpen = true
                                },
                                currentSection = currentSection?.id,
                                onSection = jumpToSection,
                                categoryFilter = categoryFilter,
                                onCategoryFilter = { categoryFilter = it },
                                onHide = viewModel::hideCategory,
                                onMoveToTop = viewModel::moveCategoryToTop,
                                onManage = onCategories,
                                lockMenu = lockMenu,
                                onListMenu = { listMenu = FavoriteListMenu(it) },
                                onRecentMenu = { clearRecent = true },
                                modifier = Modifier
                                    .padding(start = 8.dp, top = 8.dp)
                                    .width(210.dp)
                                    .fillMaxHeight(),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 8.dp, end = 8.dp)
                                        .height(40.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (radioShown) stringResource(R.string.radio_title) else groupName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Text(
                                            text = " · " + (if (radioShown) radioCount else headingCount),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                    playlistId?.let { id ->
                                        HeaderPill(AppIcons.Guide, stringResource(R.string.guide_title)) { onGuide(id, categoryId) }
                                    }
                                    HeaderPill(AppIcons.MultiView, stringResource(R.string.multiview_title), onMultiView)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    FilterButton(
                                        title = stringResource(R.string.filter_title_channels),
                                        count = liveFilter.count,
                                        choices = liveFilterChoices(liveFilter, filterCountries, viewModel::setLiveFilter),
                                        onReset = { viewModel.setLiveFilter(ChannelFilter()) },
                                        onOpen = viewModel::loadFilterCountries,
                                        compact = true,
                                    )
                                    val active = playlists.playlists.firstOrNull { it.id == playlistId }
                                    if (active != null) {
                                        PlaylistSwitcher(
                                            activeName = active.name,
                                            names = playlists.playlists.map { it.id to it.name },
                                            onSelect = { id ->
                                                chosen = null
                                                categoryFilter = ""
                                                playlistsViewModel.setActive(id)
                                            },
                                            compact = true,
                                        )
                                    }
                                    MobileCastButton(compact = true)
                                }
                                // Radio ima svoj plejer na dnu spiska stanica, pa tada nema pregleda desno.
                                Row(modifier = Modifier.weight(1f)) {
                                    if (radioShown) {
                                        MobileRadioList(viewModel = radioViewModel, modifier = Modifier.weight(1f))
                                    } else {
                                        channelGrid(Modifier.weight(0.58f))
                                        val previewChannel = previewId?.let { id ->
                                            channels.itemSnapshotList.items.firstOrNull { it.id == id }
                                        }
                                        MobileChannelPreviewPane(
                                            viewModel = previewViewModel,
                                            selected = previewId != null,
                                            channel = previewChannel,
                                            onOpen = { previewId?.let(open) },
                                            modifier = Modifier
                                                .weight(0.42f)
                                                .fillMaxHeight()
                                                .padding(top = 8.dp, end = 12.dp),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Favoriti i Nedavno imaju svoje čipove; u spisku su Svi kanali (prvi red) i kategorije.
                        val pickerGroups = listOf(
                            PickerGroup(
                                key = ALL_CHANNELS.toString(),
                                label = stringResource(R.string.category_all),
                                icon = AppIcons.LiveTv,
                                count = state.totalChannels,
                                fixed = true,
                            ),
                        ) + state.categories.map { PickerGroup(it.id.toString(), it.name, count = it.channelCount) }
                        val header = rememberCollapsingHeaderState { listState.canScrollForward }
                        LaunchedEffect(selected) { header.expand() }
                        Column(modifier = Modifier.weight(1f).nestedScroll(header.connection)) {
                        CollapsingHeader(
                            state = header,
                            title = stringResource(R.string.nav_live),
                            detail = "$groupName · $headingCount",
                        ) {
                        Column {
                        SectionTopBar(title = stringResource(R.string.nav_live)) { toolbar(true) }
                        QuickGroupChips(
                            selected = if (radioShown) NO_GROUP else selected,
                            inFavorites = inFavorites && !radioShown,
                            showRecent = state.recentCount > 0,
                            onListMenu = { listMenu = FavoriteListMenu(it) },
                            onRecentMenu = { clearRecent = true },
                            label = if (radioShown) stringResource(R.string.radio_title) else groupName,
                            count = if (radioShown) radioCount else headingCount,
                            showRadio = hasRadio,
                            radioSelected = radioShown,
                            onRadio = { radioOpen = !radioShown },
                            // Zvezdica je prekidač: prvi dodir prikazuje omiljene, drugi vraća prethodnu grupu.
                            onSelect = { group ->
                                radioOpen = false
                                when {
                                    group != ChannelGroups.FAVORITES -> choose(group)
                                    inFavorites -> choose(
                                        beforeFavorites?.takeIf { it in groups && it != ChannelGroups.FAVORITES } ?: ALL_CHANNELS,
                                    )
                                    else -> openFavorites()
                                }
                            },
                            onMore = {
                                radioOpen = false
                                pickerOpen = true
                            },
                            // Filter menja listu ispod, pa stoji uz kategoriju, kao u Filmovima i Serijama.
                            trailing = {
                                if (!radioShown) {
                                    FilterButton(
                                        title = stringResource(R.string.filter_title_channels),
                                        count = liveFilter.count,
                                        choices = liveFilterChoices(liveFilter, filterCountries, viewModel::setLiveFilter),
                                        onReset = { viewModel.setLiveFilter(ChannelFilter()) },
                                        onOpen = viewModel::loadFilterCountries,
                                        compact = true,
                                    )
                                }
                            },
                        )
                        if (!radioShown) favoriteTabs(Modifier.padding(horizontal = 16.dp))
                        }
                        }
                        if (radioShown) {
                            MobileRadioList(viewModel = radioViewModel, modifier = Modifier.weight(1f))
                        } else {
                            channelGrid(Modifier.weight(1f))
                        }
                        }
                        if (pickerOpen) {
                            CategoryPickerDialog(
                                title = stringResource(R.string.nav_live),
                                groups = pickerGroups,
                                selectedKey = selected.toString(),
                                onPick = { key ->
                                    pickerOpen = false
                                    choose(key.toLong())
                                },
                                onDismiss = { pickerOpen = false },
                                actions = CategoryActions(
                                    onHide = { key -> viewModel.hideCategory(key.toLong()) },
                                    onMoveToTop = { key -> viewModel.moveCategoryToTop(key.toLong()) },
                                    onManage = {
                                        pickerOpen = false
                                        onCategories()
                                    },
                                    lockMenu = lockMenu,
                                    lockKey = { key ->
                                        state.categories.firstOrNull { it.id == key.toLongOrNull() }?.let(lockMenu.state::liveKey)
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Naziv aktivne liste u zaglavlju; ako lista ima više, dodir otvara izbor druge liste. */
/**
 * Ikonica za brzu promenu liste (naziv liste ne zauzima mesto u zaglavlju). Otvara meni sa svim
 * listama, aktivna je u boji teme. Sa jednom listom se ne prikazuje. [compact] je manje dugme.
 */
@Composable
private fun PlaylistSwitcher(
    activeName: String,
    names: List<Pair<Long, String>>,
    onSelect: (Long) -> Unit,
    compact: Boolean = false,
) {
    if (names.size < 2) return
    var open by remember { mutableStateOf(false) }
    val description = stringResource(R.string.playlists_title) + ": " + activeName
    Box {
        if (compact) {
            PanelIcon(AppIcons.Playlists, description) { open = true }
        } else {
            ToolbarIcon(AppIcons.Playlists, description) { open = true }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            names.forEach { (id, name) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = name,
                            color = if (name == activeName) MaterialTheme.colorScheme.primary else Color.Unspecified,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(id)
                    },
                )
            }
        }
    }
}

/**
 * Red iznad liste kanala, isti kao u Serijama: zvezdica (omiljeni), Nedavno i Radio kao ikonice, pa
 * jedno široko dugme sa nazivom onoga što spisak prikazuje i brojem kanala. Dugme otvara spisak
 * grupa (Svi kanali i kategorije), pa red uvek staje u širinu ekrana.
 */
@Composable
private fun QuickGroupChips(
    selected: Long,
    inFavorites: Boolean,
    showRecent: Boolean,
    onListMenu: (FavoriteList?) -> Unit,
    onRecentMenu: () -> Unit,
    // Naziv i broj na širokom dugmetu.
    label: String,
    count: Int,
    showRadio: Boolean,
    radioSelected: Boolean,
    onRadio: () -> Unit,
    onSelect: (Long) -> Unit,
    onMore: () -> Unit,
    // Alatke koje menjaju listu (Filter), desno od kategorije.
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Bez gornjeg razmaka, da čipovi stoje na istom mestu kao u Filmovima i Serijama.
            .padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Samo ikonice; nazive čitaju čitači ekrana.
        GroupChip(
            label = stringResource(R.string.category_favorites),
            selected = inFavorites,
            onClick = { onSelect(ChannelGroups.FAVORITES) },
            iconOnly = AppIcons.Star,
            onLongClick = { onListMenu(null) },
        )
        if (showRecent) {
            GroupChip(
                label = stringResource(R.string.category_recent),
                selected = selected == ChannelGroups.RECENT,
                onClick = { onSelect(ChannelGroups.RECENT) },
                iconOnly = AppIcons.History,
                onLongClick = onRecentMenu,
            )
        }
        if (showRadio) {
            GroupChip(
                label = stringResource(R.string.radio_title),
                selected = radioSelected,
                onClick = onRadio,
                iconOnly = AppIcons.Radio,
            )
        }
        // Označeno je kad prikazuje Sve kanale ili kategoriju; za omiljene, nedavno i radio je u boji ikonica.
        CategoryChipButton(
            label = label,
            count = count,
            selected = !radioSelected && !inFavorites && selected != ChannelGroups.RECENT && selected != NO_GROUP,
            onClick = onMore,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

/**
 * Sekcije omiljenih kao red čipova iznad kanala, pa „+” za novu. Dodir skroluje do sekcije (spisak se
 * ne filtrira), a istaknut je čip sekcije čiji su kanali na vrhu. Dugi pritisak otvara meni sekcije.
 */
@Composable
private fun FavoriteSectionChips(
    sections: List<FavoriteList>,
    current: Long?,
    onJump: (FavoriteList) -> Unit,
    onMenu: (FavoriteList) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .then(modifier),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sections.forEach { section ->
            GroupChip(
                label = section.name,
                selected = section.id == current,
                onClick = { onJump(section) },
                onLongClick = { onMenu(section) },
            )
        }
        GroupChip(
            label = stringResource(R.string.favorite_list_new),
            selected = false,
            onClick = onNew,
            iconOnly = AppIcons.Add,
        )
    }
}

/** Naslov sekcije omiljenih iznad njenog prvog kanala (i zalepljen na vrhu dok se sekcija lista). */
@Composable
private fun SectionTitle(name: String, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier.padding(start = 2.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name.uppercase(),
            color = accent,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = 240.dp)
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
 * Čip grupe. Sa [iconOnly] čip nosi samo tu ikonicu (npr. zvezdicu za omiljene), a [label] čitaju
 * čitači ekrana.
 */
@Composable
internal fun GroupChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leading: ImageVector? = null,
    trailing: ImageVector? = null,
    iconOnly: ImageVector? = null,
    onLongClick: (() -> Unit)? = null,
) {
    // Čip sam ne javlja dugi pritisak, pa se on prepoznaje po tome koliko dugo dodir traje.
    val interactions = remember { MutableInteractionSource() }
    var longPressed by remember { mutableStateOf(false) }
    val longPressMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val haptics = LocalHapticFeedback.current
    if (onLongClick != null) {
        val latest by rememberUpdatedState(onLongClick)
        LaunchedEffect(interactions) {
            interactions.interactions.collectLatest { interaction ->
                if (interaction is PressInteraction.Press) {
                    longPressed = false
                    delay(longPressMs)
                    longPressed = true
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    latest()
                }
            }
        }
    }
    FilterChip(
        selected = selected,
        // Otpuštanje prsta posle dugog pritiska ne sme da izabere čip.
        onClick = { if (longPressed) longPressed = false else onClick() },
        interactionSource = interactions,
        label = {
            if (iconOnly != null) {
                Icon(iconOnly, contentDescription = label, modifier = Modifier.size(18.dp))
            } else {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
            }
        },
        leadingIcon = leading?.let { icon -> { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) } },
        trailingIcon = trailing?.let { icon -> { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) } },
        // Izabrano je u boji aplikacije, kao izabran red na TV-u i u položenom prikazu.
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            selectedLabelColor = MaterialTheme.colorScheme.primary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
            selectedTrailingIconColor = MaterialTheme.colorScheme.primary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            selectedBorderWidth = 1.5.dp,
        ),
    )
}

/**
 * Spisak grupa uz levu ivicu položenog telefona, kao na TV-u: na vrhu polje za traženje kategorije,
 * pa omiljeni, nedavno, svi kanali i kategorije. Dok se traži, vide se samo kategorije koje odgovaraju. Dugi pritisak na kategoriju otvara meni (sakrij, na vrh, uredi).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupPanel(
    state: LiveTvUiState,
    selected: Long,
    onSelect: (Long) -> Unit,
    categoryFilter: String,
    onCategoryFilter: (String) -> Unit,
    onHide: (Long) -> Unit,
    onMoveToTop: (Long) -> Unit,
    onManage: () -> Unit,
    lockMenu: LockMenu,
    onListMenu: (FavoriteList?) -> Unit,
    onRecentMenu: () -> Unit,
    radioCount: Int,
    radioSelected: Boolean,
    onRadio: () -> Unit,
    currentSection: Long?,
    onSection: (FavoriteList) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Spisak se otvara tamo gde je izabrana kategorija, da posle okretanja telefona bude na vidiku.
    // Omiljeni, nedavno i svi kanali su na vrhu, pa tada spisak kreće od početka.
    val listState = remember {
        val index = state.categories.indexOfFirst { it.id == selected }
        val pinned = 3 + (if (state.recentCount > 0) 1 else 0) + (if (radioCount > 0) 1 else 0)
        // Kategorija pri vrhu se vidi i bez pomeranja: tada ostaju na vidiku i dugmad iznad spiska (Bane, test 8. 12. 2026).
        LazyListState(firstVisibleItemIndex = if (index < 0 || pinned + index < SCROLL_FROM_ROW) 0 else pinned + index - 1)
    }
    // Dok se traži kategorija, spisak pokazuje samo kategorije čiji naziv sadrži upisan tekst.
    val filtering = categoryFilter.isNotBlank()
    val shownCategories = remember(state.categories, categoryFilter) {
        val text = categoryFilter.trim()
        if (text.isEmpty()) state.categories else state.categories.filter { it.name.contains(text, ignoreCase = true) }
    }
    LaunchedEffect(filtering) { if (filtering) listState.scrollToItem(0) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    // Polje stoji iznad spiska i ne odlazi sa njim, kao kod filmova i serija i na TV-u.
    CategoryFilterField(value = categoryFilter, onChange = onCategoryFilter)
    // Isti izgled kao spisak kategorija kod filmova i serija: svaki red je svoja zaobljena pločica.
    LazyColumn(
        modifier = Modifier.weight(1f),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        if (filtering && shownCategories.isEmpty()) {
            item(key = "no-match") {
                Text(
                    text = stringResource(R.string.search_empty_categories),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
        if (!filtering) {
        item(key = ChannelGroups.FAVORITES) {
            PanelRow(
                text = stringResource(R.string.category_favorites),
                icon = AppIcons.Star,
                subtitle = stringResource(R.string.vod_total, state.favoriteCount),
                selected = selected == ChannelGroups.FAVORITES,
                onClick = { onSelect(ChannelGroups.FAVORITES) },
                onLongClick = { onListMenu(null) },
            )
        }
        // Sekcije omiljenih ispod reda „Omiljeni”, kao sadržaj spiska: dodir skroluje do sekcije.
        if (selected == ChannelGroups.FAVORITES) {
            items(state.favoriteLists, key = { "section-${it.id}" }) { section ->
                Box(modifier = Modifier.padding(start = 16.dp)) {
                    PanelRow(
                        text = section.name,
                        count = section.channelCount,
                        selected = section.id == currentSection,
                        onClick = { onSection(section) },
                        onLongClick = { onListMenu(section) },
                    )
                }
            }
        }
        if (state.recentCount > 0) {
            item(key = ChannelGroups.RECENT) {
                PanelRow(
                    text = stringResource(R.string.category_recent),
                    icon = AppIcons.History,
                    subtitle = stringResource(R.string.vod_total, state.recentCount),
                    selected = selected == ChannelGroups.RECENT,
                    onClick = { onSelect(ChannelGroups.RECENT) },
                    onLongClick = onRecentMenu,
                )
            }
        }
        item(key = ALL_CHANNELS) {
            PanelRow(
                text = stringResource(R.string.category_all),
                icon = AppIcons.LiveTv,
                subtitle = stringResource(R.string.vod_total, state.totalChannels),
                selected = selected == ALL_CHANNELS,
                onClick = { onSelect(ALL_CHANNELS) },
            )
        }
        // Radio se vidi samo kad lista ima radio stanice, isto kao čip u uspravnom prikazu.
        if (radioCount > 0) {
            item(key = "radio") {
                PanelRow(
                    text = stringResource(R.string.radio_title),
                    icon = AppIcons.Radio,
                    subtitle = stringResource(R.string.vod_total, radioCount),
                    selected = radioSelected,
                    onClick = onRadio,
                )
            }
        }
        }
        items(shownCategories, key = { it.id }) { category ->
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                PanelRow(
                    text = category.name,
                    count = category.channelCount,
                    selected = selected == category.id,
                    onClick = { onSelect(category.id) },
                    onLongClick = { menuOpen = true },
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.category_hide)) },
                        onClick = {
                            menuOpen = false
                            onHide(category.id)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.category_move_top)) },
                        onClick = {
                            menuOpen = false
                            onMoveToTop(category.id)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.categories_edit)) },
                        onClick = {
                            menuOpen = false
                            onManage()
                        },
                    )
                    val lockKey = lockMenu.state.liveKey(category)
                    lockMenu.actions(lockKey).forEach { action ->
                        DropdownMenuItem(
                            text = { Text(stringResource(action.label)) },
                            onClick = {
                                menuOpen = false
                                lockMenu.run(action, lockKey)
                            },
                        )
                    }
                }
            }
        }
    }
}
}

/**
 * Red u spisku grupa, isti kao u spisku kategorija kod filmova i serija: zaobljena pločica sa
 * ikonicom (po želji), nazivom i brojem kanala, ispod naziva ([subtitle]) ili desno ([count]).
 * Izabrani red je ceo u akcentnoj boji.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PanelRow(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    subtitle: String? = null,
    count: Int? = null,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.primary else colors.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Glass.RowShape)
            .then(if (selected) Modifier.glassSelected(colors.primary) else Modifier.glass())
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) content else colors.primary,
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                color = content,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = content.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
        if (count != null) {
            Text(
                text = count.toString(),
                color = content.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/**
 * Dugme sa ikonicom i natpisom u zaglavlju iznad kanala na položenom telefonu, za radnje koje
 * same ikonice ne objašnjavaju (vodič, više kanala).
 */
@Composable
private fun HeaderPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(COMPACT_ICON)
            .clip(Glass.PillShape)
            .glass(Glass.PillShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** Malo dugme sa ikonicom (izbor liste na položenom telefonu). [description] čitaju čitači ekrana. */
@Composable
private fun PanelIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(COMPACT_ICON)
            .clip(CircleShape)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

/** Red spiska grupa od kog se spisak pri otvaranju pomera do izabrane kategorije. */
private const val SCROLL_FROM_ROW = 7

// Posle povratka iz plejera: koliko puta i na koliko se čeka da red gledanog kanala stigne u spisak.
private const val RETURN_SCROLL_ATTEMPTS = 10
private const val RETURN_SCROLL_STEP_MS = 100L

/** Nijedna grupa nije izabrana (dok je otvoren Radio). */
private const val NO_GROUP = Long.MIN_VALUE
