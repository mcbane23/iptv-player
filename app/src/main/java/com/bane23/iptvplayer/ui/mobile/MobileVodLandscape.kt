package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.bane23.iptvplayer.ui.common.lock.vodItem
import com.bane23.iptvplayer.ui.common.lock.LockMenu
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.repo.ContinueItem
import com.bane23.iptvplayer.data.repo.VodCategory
import com.bane23.iptvplayer.data.repo.VodItem
import com.bane23.iptvplayer.data.repo.VodFilter
import com.bane23.iptvplayer.data.repo.VodSort
import com.bane23.iptvplayer.ui.common.vodFilterChoices
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.vod.FAVORITES_ID
import com.bane23.iptvplayer.ui.common.vod.VodLoading
import com.bane23.iptvplayer.ui.common.vod.vodLoadingHint
import com.bane23.iptvplayer.ui.common.vod.VodBrowseUiState
import com.bane23.iptvplayer.ui.common.vod.WatchedMarks
import com.bane23.iptvplayer.ui.common.vod.toVodItem
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.ui.common.theme.glassSelected

/**
 * Filmovi ili serije na telefonu u landscape-u, u dve kolone: levo Favoriti i „Nastavi gledanje”
 * zakačeni na vrhu, ispod njih polje za filtriranje i kategorije koje se skroluju; desno posteri
 * izabrane grupe. Sadržaj ide do ivica ekrana.
 */
@Composable
fun MobileVodLandscape(
    series: Boolean,
    state: VodBrowseUiState,
    continueItems: List<ContinueItem>,
    favorites: List<VodItem>,
    watched: WatchedMarks,
    continueChosen: Boolean,
    onContinueChosen: (Boolean) -> Unit,
    gridState: LazyGridState,
    onSelectCategory: (VodCategory) -> Unit,
    onHideCategory: (VodCategory) -> Unit,
    onMoveCategoryToTop: (VodCategory) -> Unit,
    onCategories: () -> Unit,
    lockMenu: LockMenu,
    onToggleFavorite: (VodItem) -> Unit,
    onToggleWatched: (VodItem) -> Unit,
    onDismissContinue: (ContinueItem) -> Unit,
    onOpen: (VodItem) -> Unit,
    onSearch: () -> Unit,
    onSort: (VodSort) -> Unit,
    onFilter: (VodFilter) -> Unit,
    onRetry: () -> Unit,
    categorySearchOpen: Boolean = false,
    onOpenCategorySearch: () -> Unit = {},
    onCloseCategorySearch: () -> Unit = {},
    onQuery: (String) -> Unit = {},
) {
    val favoritesLabel = stringResource(R.string.category_favorites)
    // „Nastavi gledanje” je prikazano dok korisnik ne izabere nešto drugo, kao na TV-u. Izbor i
    // položaj mreže drži roditelj, da budu isti i kad je telefon uspravno.
    val showContinue = continueChosen && continueItems.isNotEmpty()
    val showFavorites = !showContinue && state.selected?.id == FAVORITES_ID
    var filter by rememberSaveable { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val categoryActions = CategoryActions(
        onHide = { key -> state.categories.firstOrNull { it.id == key }?.let(onHideCategory) },
        onMoveToTop = { key -> state.categories.firstOrNull { it.id == key }?.let(onMoveCategoryToTop) },
        onManage = onCategories,
        lockMenu = lockMenu,
        lockKey = { key -> lockMenu.state.vodKey(series, key) },
    )
    val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }
    val title = stringResource(if (series) R.string.vod_series else R.string.vod_movies)
    val selectedName = when {
        showContinue -> stringResource(R.string.vod_continue_watching)
        showFavorites -> favoritesLabel
        else -> state.selected?.name.orEmpty()
    }

    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(0.3f)
                .fillMaxHeight()
                .padding(start = 8.dp, top = 8.dp, end = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PaneRow(
                title = favoritesLabel,
                subtitle = stringResource(R.string.vod_total, favorites.size),
                icon = AppIcons.Star,
                selected = showFavorites,
                onClick = {
                    onContinueChosen(false)
                    onSelectCategory(VodCategory(FAVORITES_ID, favoritesLabel))
                },
            )
            if (continueItems.isNotEmpty()) {
                PaneRow(
                    title = stringResource(R.string.vod_continue_watching),
                    subtitle = stringResource(R.string.vod_total, continueItems.size),
                    icon = AppIcons.Play,
                    selected = showContinue,
                    onClick = { onContinueChosen(true) },
                )
            }
            FilterField(value = filter, onChange = { filter = it })
            val shown = remember(state.categories, filter) {
                val text = filter.trim()
                if (text.isEmpty()) state.categories else state.categories.filter { it.name.contains(text, ignoreCase = true) }
            }
            // Spisak se otvara kod izabrane kategorije, da posle okretanja telefona bude na vidiku.
            val categoriesState = remember {
                LazyListState(firstVisibleItemIndex = (state.categories.indexOf(state.selected) - 1).coerceAtLeast(0))
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = categoriesState,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                items(shown, key = { it.id }) { category ->
                    Box {
                        PaneRow(
                            title = category.name,
                            selected = !showContinue && category == state.selected,
                            onClick = {
                                onContinueChosen(false)
                                onSelectCategory(category)
                            },
                            onLongClick = { menuFor = category.id },
                        )
                        CategoryActionMenu(
                            expanded = menuFor == category.id,
                            actions = categoryActions,
                            key = category.id,
                            onDismiss = { menuFor = null },
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(0.7f)
                .fillMaxHeight(),
        ) {
            // Zaglavlje: sekcija, izabrana grupa i pretraga kroz sve kategorije.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                )
                // Pretraga u kategoriji zauzima mesto naziva izabrane grupe; Redosled i Filter ostaju uz nju.
                val categoryShown = !showContinue && !showFavorites && state.selected != null
                if (categorySearchOpen && categoryShown) {
                    CategorySearchField(
                        query = state.query,
                        onQuery = onQuery,
                        category = selectedName,
                        detail = if (state.loadingItems) null else "$selectedName · ${state.items.size}",
                        onClose = onCloseCategorySearch,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp, end = 4.dp),
                    )
                } else {
                    Text(
                        text = selectedName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                    )
                }
                VodSortButton(sort = state.sort, onSort = onSort)
                FilterButton(
                    title = stringResource(if (series) R.string.filter_title_series else R.string.filter_title_movies),
                    count = state.filter.count,
                    choices = vodFilterChoices(state.filter, onFilter),
                    onReset = { onFilter(VodFilter()) },
                )
                if (categoryShown && !categorySearchOpen) CategorySearchButton(active = false, onClick = onOpenCategorySearch)
                ToolbarIcon(
                    AppIcons.Search,
                    stringResource(if (series) R.string.search_series else R.string.search_movies),
                    onSearch,
                )
                MobileCastButton()
            }
            Box(modifier = Modifier.weight(1f)) {
                when {
                    showContinue -> PosterGrid(gridState) {
                        items(continueItems, key = { it.id }) { item ->
                            ContinueTile(item = item, onOpen = onOpen, onRemove = onDismissContinue)
                        }
                    }

                    showFavorites && favorites.isEmpty() ->
                        EmptyState(icon = AppIcons.StarOutline, text = stringResource(R.string.vod_favorites_empty))

                    showFavorites -> PosterGrid(gridState) {
                        items(favorites, key = { it.id }) { item ->
                            PosterTile(
                                name = item.name,
                                poster = item.poster,
                                versions = item.versions.size,
                                onClick = { onOpen(item) },
                                favorite = true,
                                watched = watched.of(item),
                                onToggleFavorite = { onToggleFavorite(item) },
                                onToggleWatched = if (series) null else ({ onToggleWatched(item) }),
                                lock = lockMenu.vodItem(series, item.id, item.name),
                                compact = true,
                                onPlayOnTv = playOnTv(series, item),
                            )
                        }
                    }

                    state.loadingCategories || state.loadingItems -> VodLoading(
                        series = series,
                        accent = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        hint = if (state.loadingCategories) vodLoadingHint(state.storedOnDevice) else null,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Prazan ekran se pomera, da bi povlačenje nadole (osvežavanje liste) radilo i na njemu.
                    state.categoriesFailed || state.itemsFailed -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Failure(onRetry = onRetry)
                    }

                    state.items.isEmpty() -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        EmptyState(
                            icon = if (state.query.isNotBlank()) AppIcons.Search else if (series) AppIcons.Series else AppIcons.Movies,
                            text = stringResource(vodEmptyText(state.query, state.filter.active)),
                        )
                    }

                    else -> PosterGrid(gridState) {
                        items(state.items, key = { it.id }) { item ->
                            PosterTile(
                                name = item.name,
                                poster = item.poster,
                                versions = item.versions.size,
                                onClick = { onOpen(item) },
                                favorite = item.id in favoriteIds,
                                watched = watched.of(item),
                                onToggleFavorite = { onToggleFavorite(item) },
                                onToggleWatched = if (series) null else ({ onToggleWatched(item) }),
                                lock = lockMenu.vodItem(series, item.id, item.name),
                                compact = true,
                                onPlayOnTv = playOnTv(series, item),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterGrid(state: LazyGridState, content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Adaptive(minSize = 112.dp),
        contentPadding = PaddingValues(start = 8.dp, end = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Red u levoj koloni: ikonica, naziv i, po želji, broj stavki ispod. Izabrani red je u akcentnoj boji. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PaneRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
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
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.7f),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Polje za filtriranje kategorija po nazivu, nisko da stane iznad spiska. */
@Composable
private fun FilterField(value: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(Glass.RowShape)
            .glass()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Search, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_categories),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
