package com.bane23.iptvplayer.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.paging.LoadState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.domain.ChannelGroups
import com.bane23.iptvplayer.player.PlaybackStatus
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.multiview.MultiPicker
import com.bane23.iptvplayer.ui.common.multiview.MultiTile
import com.bane23.iptvplayer.ui.common.multiview.ConnectionLimitWarning
import com.bane23.iptvplayer.ui.common.multiview.MultiViewViewModel
import com.bane23.iptvplayer.ui.common.multiview.label
import com.bane23.iptvplayer.ui.common.player.AspectMode
import com.bane23.iptvplayer.ui.common.player.KeepScreenOn
import com.bane23.iptvplayer.ui.common.player.VideoSurface
import kotlinx.coroutines.delay

/**
 * Više kanala odjednom na telefonu: 2 ili 4 polja preko celog ekrana. Dodir na polje bira čiji se
 * zvuk čuje i pokazuje opcije preko slike (nazad, broj polja, ceo ekran, promena kanala); opcije
 * se same sklone posle nekoliko sekundi.
 */
@Composable
fun MobileMultiViewScreen(
    onOpen: (channelId: Long) -> Unit,
    onBack: () -> Unit,
    viewModel: MultiViewViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = state.picker
    var controls by remember { mutableStateOf(true) }
    // Raste pri svakom dodiru, da se odbrojavanje do sklanjanja opcija krene ispočetka.
    var touches by remember { mutableIntStateOf(0) }
    val anyChannel = state.tiles.any { it.channel != null }

    // Ekran ostaje upaljen samo dok bar jedno polje pušta ili učitava sliku.
    KeepScreenOn(
        active = state.tiles.any {
            it.status == PlaybackStatus.PLAYING || it.status == PlaybackStatus.LOADING || it.status == PlaybackStatus.RETRYING
        },
    )
    ImmersiveMode()
    DisposableEffect(Unit) {
        viewModel.onForeground()
        onDispose { viewModel.onBackground() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onForeground() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onBackground() }
    BackHandler(enabled = picker != null) { viewModel.pickerBack() }

    if (picker != null) {
        Picker(picker, viewModel)
        return
    }
    // Dok nijedan kanal nije izabran, opcije ostaju na ekranu, da se vidi kako se izlazi i bira.
    LaunchedEffect(controls, touches, anyChannel) {
        if (controls && anyChannel) {
            delay(CONTROLS_TIMEOUT_MS)
            controls = false
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val landscape = maxWidth > maxHeight

        @Composable
        fun tile(index: Int, modifier: Modifier) {
            val tile = state.tiles[index]
            Tile(
                tile = tile,
                showInfo = state.showInfo,
                active = state.active == index,
                // Traka izabranog kanala stoji u dnu njegove slike, da se zna na koji kanal se odnosi.
                bar = controls && state.active == index,
                onChange = {
                    touches++
                    viewModel.openPicker(index)
                },
                onFullscreen = { tile.channel?.let { onOpen(it.id) } },
                modifier = modifier,
                onClick = {
                    touches++
                    if (tile.channel == null) {
                        viewModel.openPicker(index)
                    } else if (state.active == index && controls) {
                        controls = false
                    } else {
                        viewModel.setActive(index)
                        controls = true
                    }
                },
                onLongClick = { viewModel.openPicker(index) },
            )
        }

        if (state.count == 2 && !landscape) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                tile(0, Modifier.weight(1f))
                tile(1, Modifier.weight(1f))
            }
        } else {
            val rows = if (state.count == 2) listOf(listOf(0, 1)) else listOf(listOf(0, 1), listOf(2, 3))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                rows.forEach { row ->
                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        row.forEach { index -> tile(index, Modifier.weight(1f)) }
                    }
                }
            }
        }

        val limit = state.connectionLimit
        if (controls && limit != null && state.overLimit) {
            ConnectionLimitWarning(limit, Modifier.align(Alignment.BottomCenter))
        }
        if (controls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back), tint = Color.White)
                }
                Text(
                    text = stringResource(R.string.multiview_title),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        touches++
                        viewModel.toggleInfo()
                    },
                ) {
                    Icon(
                        AppIcons.Info,
                        contentDescription = stringResource(R.string.player_stream_info),
                        tint = if (state.showInfo) MaterialTheme.colorScheme.primary else Color.White,
                    )
                }
                listOf(2 to R.string.multiview_two, MultiViewViewModel.MAX_TILES to R.string.multiview_four).forEach { (count, label) ->
                    TextButton(
                        onClick = {
                            touches++
                            viewModel.setCount(count)
                        },
                    ) {
                        Text(
                            text = stringResource(label),
                            color = if (state.count == count) MaterialTheme.colorScheme.primary else Color.White,
                        )
                    }
                }
            }
        }
    }
}

private const val CONTROLS_TIMEOUT_MS = 4_000L

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(
    tile: MultiTile,
    showInfo: Boolean,
    active: Boolean,
    bar: Boolean,
    onChange: () -> Unit,
    onFullscreen: () -> Unit,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val player = tile.player
    Box(
        modifier = modifier
            .fillMaxSize()
            .border(
                width = 2.dp,
                color = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f),
            )
            // Bez talasa pritiska preko slike: aktivno polje pokazuje samo okvir, slika ostaje ista.
            .combinedClickable(interactionSource = null, indication = null, onClick = onClick, onLongClick = onLongClick)
            .padding(2.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (tile.channel != null && player != null) {
            VideoSurface(player = player, aspectMode = AspectMode.FIT, modifier = Modifier.fillMaxSize())
            if (bar) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "🔊 " + tile.channel.name,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onChange) {
                        Text(stringResource(R.string.multiview_change), color = Color.White, maxLines = 1)
                    }
                    TextButton(onClick = onFullscreen) {
                        Text(stringResource(R.string.multiview_fullscreen), color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                }
            } else {
                Text(
                    text = (if (active) "🔊 " else "") + tile.channel.name,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            val info = if (showInfo) tile.video.label() else null
            if (info != null) {
                Text(
                    text = info,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (tile.status == PlaybackStatus.FAILED) {
                Text(
                    text = stringResource(R.string.multiview_failed),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(8.dp),
                )
            }
        } else {
            Text(
                text = stringResource(R.string.multiview_add),
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

/** Izbor kanala za jedno polje: spisak kategorija, pa kanali izabrane kategorije. */
@Composable
private fun Picker(picker: MultiPicker, viewModel: MultiViewViewModel) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val favoriteCount by viewModel.favoriteCount.collectAsStateWithLifecycle()
    val favoriteLists by viewModel.favoriteLists.collectAsStateWithLifecycle()
    val favoritesName = stringResource(R.string.category_favorites)
    val channels = viewModel.pickerChannels.collectAsLazyPagingItems()
    val keyboard = LocalSoftwareKeyboardController.current
    AppScaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            SectionTopBar(
                title = picker.categoryName ?: stringResource(R.string.multiview_pick),
                onBack = { viewModel.pickerBack() },
            )
            val query by viewModel.pickerQuery.collectAsStateWithLifecycle()
            val results = viewModel.pickerSearch.collectAsLazyPagingItems()
            val text = query.trim()
            if (picker.categoryId == null) {
                // Pretraga kanala kroz celu listu i kategorija po nazivu, iznad spiska kategorija.
                OutlinedTextField(
                    value = query,
                    onValueChange = viewModel::setPickerQuery,
                    placeholder = { Text(stringResource(R.string.multiview_search)) },
                    leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                    trailingIcon = if (query.isEmpty()) {
                        null
                    } else {
                        {
                            IconButton(onClick = { viewModel.setPickerQuery("") }) {
                                Icon(AppIcons.Close, contentDescription = stringResource(R.string.vod_search_clear))
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            LazyColumn(modifier = Modifier.fillMaxSize().imePadding()) {
                if (picker.categoryId == null && text.isNotEmpty()) {
                    val lists = favoriteLists.filter { it.name.contains(text, ignoreCase = true) }
                    val matched = categories.filter { it.name.contains(text, ignoreCase = true) }
                    if (lists.isNotEmpty() || matched.isNotEmpty()) {
                        item(key = "title-categories") { SectionTitle(stringResource(R.string.multiview_section_categories)) }
                    }
                    items(lists, key = { it.groupId }) { list ->
                        PickerRow(list.name, list.channelCount.toString()) { viewModel.pickGroup(list.groupId, list.name) }
                    }
                    items(matched, key = { it.id }) { category ->
                        PickerRow(category.name, category.channelCount.toString()) { viewModel.pickCategory(category) }
                    }
                    if (results.itemCount > 0) {
                        item(key = "title-channels") { SectionTitle(stringResource(R.string.search_group_channels)) }
                    }
                    items(count = results.itemCount, key = results.itemKey { "channel-${it.id}" }) { index ->
                        val channel = results[index]
                        MobileChannelRow(channel = channel, onClick = { channel?.let(viewModel::pickChannel) })
                    }
                    val loading = results.loadState.refresh is LoadState.Loading
                    if (!loading && results.itemCount == 0 && lists.isEmpty() && matched.isEmpty()) {
                        item(key = "empty") { SectionTitle(stringResource(R.string.multiview_no_match)) }
                    }
                } else if (picker.categoryId == null) {
                    // Omiljeni i imenovane liste omiljenih stoje na vrhu, pre kategorija; prazni Omiljeni se ne nude.
                    if (favoriteCount > 0) {
                        item(key = ChannelGroups.FAVORITES) {
                            PickerRow(favoritesName, favoriteCount.toString()) {
                                viewModel.pickGroup(ChannelGroups.FAVORITES, favoritesName)
                            }
                        }
                    }
                    items(favoriteLists, key = { it.groupId }) { list ->
                        PickerRow(list.name, list.channelCount.toString()) { viewModel.pickGroup(list.groupId, list.name) }
                    }
                    items(categories, key = { it.id }) { category ->
                        PickerRow(category.name, category.channelCount.toString()) { viewModel.pickCategory(category) }
                    }
                } else {
                    items(count = channels.itemCount, key = channels.itemKey { it.id }) { index ->
                        // Isti red kao na Uživo: broj, logo, naziv i šta je sada na programu.
                        val channel = channels[index]
                        MobileChannelRow(channel = channel, onClick = { channel?.let(viewModel::pickChannel) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(text: String, trailing: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Naslov grupe u rezultatima pretrage (Kategorije, Kanali). */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}
