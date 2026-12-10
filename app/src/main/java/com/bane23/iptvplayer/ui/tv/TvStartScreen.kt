package com.bane23.iptvplayer.ui.tv

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.bane23.iptvplayer.ui.common.player.formatLength
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.ui.tv.text.Text
import coil3.compose.AsyncImage
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.repo.ContinueItem
import com.bane23.iptvplayer.data.repo.VodItem
import com.bane23.iptvplayer.data.repo.VodKind
import com.bane23.iptvplayer.domain.Channel
import com.bane23.iptvplayer.domain.ChannelGroups
import com.bane23.iptvplayer.ui.common.ChannelLogo
import com.bane23.iptvplayer.ui.common.StartPreview
import com.bane23.iptvplayer.ui.common.TvStartViewModel
import com.bane23.iptvplayer.ui.common.guide.formatTime
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.rememberNow
import com.bane23.iptvplayer.ui.common.vod.toVodItem
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import com.bane23.iptvplayer.ui.common.theme.fadeMask
import com.bane23.iptvplayer.ui.common.theme.Glass
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.ui.common.theme.glassSelected
import com.bane23.iptvplayer.ui.common.theme.glassFocused
import com.bane23.iptvplayer.ui.common.theme.glassState
import com.bane23.iptvplayer.ui.common.theme.focusHalo

/**
 * „Početna” na TV-u: redovi „Šta je sada na TV-u” (omiljeni kanali sa emisijom koja traje), „Nastavi
 * gledanje” i nedavno dodati filmovi i serije. Red bez sadržaja se ne prikazuje.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvStartScreen(
    onPlay: (channelId: Long, categoryId: Long?) -> Unit,
    onOpenVod: (item: VodItem, series: Boolean) -> Unit,
    autoFocus: Boolean = false,
    onAutoFocused: () -> Unit = {},
    viewModel: TvStartViewModel = hiltViewModel(),
) {
    val continueRow by viewModel.continueRow.collectAsStateWithLifecycle()
    val continueItems = continueRow?.items.orEmpty()
    val continueLoaded = continueRow?.takeUnless { it.waiting }
    val channelRow by viewModel.channelRow.collectAsStateWithLifecycle()
    val nowGroups by viewModel.nowGroups.collectAsStateWithLifecycle()
    val added by viewModel.added.collectAsStateWithLifecycle()
    val favoriteMovies by viewModel.favoriteMovies.collectAsStateWithLifecycle()
    val favoriteSeries by viewModel.favoriteSeries.collectAsStateWithLifecycle()
    val now by rememberNow()
    var menuContinue by remember { mutableStateOf<ContinueItem?>(null) }
    // Posle sklanjanja stavke fokus se vraća u redove, da ne ode u bočni meni.
    var refocus by remember { mutableStateOf(0) }
    val rowsFocus = remember { FocusRequester() }
    // Stavka na kojoj je fokus bio poslednji put. Posle povratka dugmetom Nazad (iz detalja filma ili
    // serije, iz plejera) fokus se vraća baš na nju, da ne ode u bočni meni.
    var lastFocusKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Sa „Početne” je nešto otvoreno, pa se pri sledećem prikazu fokus vraća na tu stavku.
    var returning by rememberSaveable { mutableStateOf(false) }
    val itemFocus = remember { FocusRequester() }
    // Prva stavka prvog reda, i stavka na koju je fokus sam postavljen pri ulasku na „Početnu”.
    val firstItemFocus = remember { FocusRequester() }
    var autoFocusKey by remember { mutableStateOf<String?>(null) }
    var rowsHaveFocus by remember { mutableStateOf(false) }
    val lastKey: () -> String? = { lastFocusKey }
    // Ovaj prikaz je povratak sa otvorene stavke: fokus na prvu stavku ([autoFocus]) tada ne važi.
    val cameBack = remember { BooleanArray(1) { returning } }
    LaunchedEffect(Unit) {
        if (!returning) return@LaunchedEffect
        returning = false
        // Redovi se slažu tek pri prvom crtanju, pa se pokušava nekoliko kadrova zaredom.
        repeat(RETURN_FOCUS_FRAMES) {
            if (itemFocus.tryRequestFocus()) return@LaunchedEffect
            withFrameNanos { }
        }
        // Stavke više nema u redovima (npr. odgledan film): fokus ide na prvu stavku.
        rowsFocus.tryRequestFocus()
    }
    LaunchedEffect(refocus) {
        if (refocus == 0) return@LaunchedEffect
        delay(REFOCUS_DELAY_MS)
        rowsFocus.tryRequestFocus()
    }
    menuContinue?.let { item ->
        TvActionDialog(
            title = item.name,
            options = listOf(stringResource(R.string.vod_continue_remove)),
            onSelect = {
                viewModel.dismissContinue(item)
                refocus++
            },
            onClose = { menuContinue = null },
        )
    }

    val channels = channelRow?.channels.orEmpty()
    // Kanal se pre puštanja traži po stalnom ključu dok je red sačuvan od prošlog puta (vidi StartChannels).
    val playScope = rememberCoroutineScope()
    val playChannel: (Channel, Long) -> Unit = { channel, group ->
        returning = true
        if (channelRow?.stored == true) {
            playScope.launch { viewModel.currentChannelId(channel)?.let { onPlay(it, group) } }
        } else {
            onPlay(channel.id, group)
        }
    }
    // Ključevi kanala ostaju isti kad sačuvan red zameni pravi (ID-jevi posle osvežavanja liste nisu),
    // pa fokus ostaje na istom kanalu.
    val channelKeys = remember(channels) { channelItemKeys(channels) }
    // Na kratko se ne crta ništa, da obrisi ne zatrepere kad redovi stignu odmah.
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MS)
        waited = true
    }
    // Svi redovi se crtaju odmah (Bane, 10. 12. 2026): red koji još nije stigao stoji kao sivi obrisi u
    // pravoj veličini, pa redovi ispod njega ne čekaju, a kad stigne, ništa ne skače.
    val channelsWaiting = channelRow == null
    val continueWaitingRow = continueLoaded == null
    val addedWaiting = !added.loaded
    val waitingRows = setOfNotNull(
        "channels".takeIf { channelsWaiting },
        "continue".takeIf { continueWaitingRow },
        "movies".takeIf { addedWaiting && added.movies.isEmpty() },
        "series".takeIf { addedWaiting && added.series.isEmpty() },
    )
    val rowKeys = listOfNotNull(
        "channels".takeIf { channelsWaiting || channels.isNotEmpty() },
        "continue".takeIf { continueWaitingRow || continueItems.isNotEmpty() },
        "movies".takeIf { added.movies.isNotEmpty() || addedWaiting },
        "series".takeIf { added.series.isNotEmpty() || addedWaiting },
    )
    val empty = rowKeys.isEmpty()
    // Prvi red ima stavke (ne čeka), pa fokus može na njegovu prvu stavku.
    val firstReady = rowKeys.firstOrNull()?.let { it !in waitingRows } == true

    // Fokus odmah na prvu stavku prvog reda čim redovi stignu (pokretanje aplikacije, povratak sa Nazad).
    LaunchedEffect(autoFocus, firstReady) {
        if (!autoFocus || !firstReady) return@LaunchedEffect
        if (cameBack[0]) {
            cameBack[0] = false
            onAutoFocused()
            return@LaunchedEffect
        }
        delay(REFOCUS_DELAY_MS)
        if (rowsFocus.tryRequestFocus()) {
            autoFocusKey = lastFocusKey
            onAutoFocused()
        }
    }
    // Gornji deo ekrana nikad nije prazan: dok fokus nije ni na jednoj stavci, prikazuje se prva stavka.
    LaunchedEffect(firstReady) {
        if (!firstReady || viewModel.preview.value != null) return@LaunchedEffect
        when (rowKeys.first()) {
            "channels" -> channels.firstOrNull()?.let(viewModel::focusChannel)
            "continue" -> continueItems.firstOrNull()?.let { viewModel.focusVod(it.id, it.name, it.poster, it.isSeries, progress = it.progress, leftMs = it.leftMs()) }
            "movies" -> added.movies.firstOrNull()?.let { viewModel.focusVod(it.id, it.name, it.poster, series = false, year = it.year, rating = it.rating) }
            "series" -> added.series.firstOrNull()?.let { viewModel.focusVod(it.id, it.name, it.poster, series = true, year = it.year, rating = it.rating) }
        }
    }
    // Pravi red kanala je stigao posle sačuvanog: veliki prikaz kanala u fokusu dobija sveže podatke o emisiji.
    LaunchedEffect(channelRow) {
        val key = lastFocusKey ?: return@LaunchedEffect
        if (rowOf(key) != "channels") return@LaunchedEffect
        val index = channelKeys.indexOf(key.removePrefix("channel-"))
        channels.getOrNull(index)?.let(viewModel::focusChannel)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!waited && rowKeys.any { it in waitingRows }) return@Box
        if (empty) {
            Column {
                TvHeader(
                    title = stringResource(R.string.nav_home),
                    modifier = Modifier.padding(start = 48.dp, top = 27.dp, end = 48.dp, bottom = 8.dp),
                )
                TvEmptyState(
                    icon = AppIcons.Star,
                    text = stringResource(R.string.home_empty),
                    modifier = Modifier.padding(horizontal = 48.dp),
                )
            }
            return@Box
        }
        HeroBackdrop(viewModel, Modifier.align(Alignment.TopEnd))
        TvClock(modifier = Modifier.align(Alignment.TopEnd).padding(top = 27.dp, end = 48.dp), overImage = true)
        Column(modifier = Modifier.fillMaxSize()) {
        StartHero(viewModel = viewModel, nowMs = now, skeleton = waited)
        // Redovi se pomeraju red po red: red sa fokusom je uvek ceo na vrhu, ispod zaglavlja (Bane).
        // Spisak se zato ne pomera sam za fokusom, nego ga [showRow] dovodi na red čim stavka dobije fokus.
        val rowsState = rememberLazyListState()
        val rowsScope = rememberCoroutineScope()
        val edgeSpec = LocalBringIntoViewSpec.current
        // Redni broj reda se računa iz toga koji redovi postoje, a ne iz onoga što je na ekranu: red iznad,
        // na koji fokus pređe strelicom Gore, u tom trenutku još nije među vidljivim redovima.
        val rowKeysNow by rememberUpdatedState(rowKeys)
        // Gornji red je stigao tek pošto je fokus već sam postavljen na red ispod njega (sporiji uređaj):
        // dok se korisnik nije pomerio, fokus prelazi na prvu stavku novog prvog reda i spisak se vraća na vrh.
        // Isto i kad stavka sa fokusom nestane iz reda (spojene jezičke verzije u „Nastavi gledanje”).
        val firstRow = rowKeys.firstOrNull()
        val autoItemGone = autoFocusKey?.let { key ->
            rowOf(key) == "continue" && continueItems.none { "continue-" + (if (it.isSeries) "s" else "m") + it.id == key }
        } == true
        LaunchedEffect(firstRow, autoFocusKey, autoItemGone) {
            val key = autoFocusKey ?: return@LaunchedEffect
            if (firstRow == null || (rowOf(key) == firstRow && !autoItemGone)) return@LaunchedEffect
            if ((!rowsHaveFocus && !autoItemGone) || lastFocusKey != key) {
                autoFocusKey = null
                return@LaunchedEffect
            }
            rowsState.scrollToItem(0)
            repeat(RETURN_FOCUS_FRAMES) {
                if (firstItemFocus.tryRequestFocus()) {
                    autoFocusKey = lastFocusKey
                    return@LaunchedEffect
                }
                withFrameNanos { }
            }
        }
        // Čita [rowKeysNow] pri crtanju stavke, da i već nacrtan red sazna kad prestane da bude prvi.
        val firstFocus: (String, Int) -> Modifier = { rowKey, index ->
            if (index == 0 && rowKey == rowKeysNow.firstOrNull()) Modifier.focusRequester(firstItemFocus) else Modifier
        }
        val showRow: (String) -> Unit = { rowKey ->
            val index = rowKeysNow.indexOf(rowKey)
            if (index >= 0 && (index != rowsState.firstVisibleItemIndex || rowsState.firstVisibleItemScrollOffset != 0)) {
                rowsScope.launch { rowsState.animateScrollToItem(index) }
            }
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoFocusScroll) {
        LazyColumn(
            state = rowsState,
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { rowsHaveFocus = it.hasFocus }
                .focusRequester(rowsFocus)
                .focusGroup(),
            contentPadding = PaddingValues(bottom = 27.dp),
        ) {
            // „Šta je sada na TV-u” je prvi red (Bane, 1. 12. 2026, predlog 3a).
            if ("channels" in waitingRows) {
                item(key = "channels") { WaitingRow(stringResource(R.string.home_now_on_tv), channels = true) }
            } else if (channels.isNotEmpty()) {
                item(key = "channels") {
                    val group = channelRow?.group ?: ChannelGroups.FAVORITES
                    val favoritesLabel = stringResource(
                        if (group == ChannelGroups.RECENT) R.string.home_now_recent else R.string.home_now_favorites,
                    )
                    // Čipovi samo kad postoje liste omiljenih; prvi je „Omiljeni” (ili nedavno gledani).
                    val chips = if (nowGroups.isEmpty()) {
                        emptyList()
                    } else {
                        listOf(ChannelGroups.FAVORITES to favoritesLabel) + nowGroups.map { it.groupId to it.name }
                    }
                    NowRow(
                        title = stringResource(R.string.home_now_on_tv),
                        chips = chips,
                        selected = if (group == ChannelGroups.RECENT) ChannelGroups.FAVORITES else group,
                        onSelect = viewModel::selectNowGroup,
                        onChipFocused = { showRow("channels") },
                        scrollSpec = edgeSpec,
                    ) {
                        itemsIndexed(channels, key = { index, _ -> channelKeys[index] }) { index, channel ->
                            val focusKey = "channel-" + channelKeys[index]
                            ChannelTile(
                                channel = channel,
                                nowMs = now,
                                onClick = { playChannel(channel, group) },
                                onFocused = {
                                    lastFocusKey = focusKey
                                    showRow("channels")
                                    viewModel.focusChannel(channel)
                                },
                                modifier = firstFocus("channels", index).then(Modifier.returnFocus(isLastFocused(focusKey, lastKey), itemFocus)),
                            )
                        }
                    }
                }
            }
            if ("continue" in waitingRows) {
                item(key = "continue") { WaitingRow(stringResource(R.string.vod_continue_watching)) }
            } else if ("continue" in rowKeys) {
                item(key = "continue") {
                    StartRow(stringResource(R.string.vod_continue_watching), edgeSpec) {
                        itemsIndexed(continueItems, key = { _, c -> (if (c.isSeries) "s" else "m") + c.id }) { index, item ->
                            val focusKey = "continue-" + (if (item.isSeries) "s" else "m") + item.id
                            PosterCard(
                                name = item.name,
                                poster = item.poster,
                                progress = item.progress,
                                onClick = {
                                    returning = true
                                    onOpenVod(item.toVodItem(), item.isSeries)
                                },
                                onFocused = {
                                    lastFocusKey = focusKey
                                    showRow("continue")
                                    viewModel.focusVod(item.id, item.name, item.poster, item.isSeries, progress = item.progress, leftMs = item.leftMs())
                                },
                                onLongClick = { menuContinue = item },
                                modifier = firstFocus("continue", index).then(Modifier.width(POSTER_WIDTH).returnFocus(isLastFocused(focusKey, lastKey), itemFocus)),
                            )
                        }
                    }
                }
            }
            if ("movies" in waitingRows) {
                item(key = "movies") { WaitingRow(stringResource(R.string.home_added_movies)) }
            } else if ("movies" in rowKeys) {
                item(key = "movies") {
                    StartRow(stringResource(R.string.home_added_movies), edgeSpec) {
                        itemsIndexed(added.movies, key = { _, c -> c.id }) { index, item ->
                            val focusKey = "movies-${item.id}"
                            PosterCard(
                                name = item.name,
                                poster = item.poster,
                                versions = item.versions.size,
                                onClick = {
                                    returning = true
                                    onOpenVod(item, false)
                                },
                                onFocused = {
                                    lastFocusKey = focusKey
                                    showRow("movies")
                                    viewModel.focusVod(item.id, item.name, item.poster, series = false, year = item.year, rating = item.rating)
                                },
                                favorite = item.id in favoriteMovies,
                                onToggleFavorite = { viewModel.toggleFavorite(item, series = false) },
                                modifier = firstFocus("movies", index).then(Modifier.width(POSTER_WIDTH).returnFocus(isLastFocused(focusKey, lastKey), itemFocus)),
                            )
                        }
                    }
                }
            }
            if ("series" in waitingRows) {
                item(key = "series") { WaitingRow(stringResource(R.string.home_added_series)) }
            } else if ("series" in rowKeys) {
                item(key = "series") {
                    StartRow(stringResource(R.string.home_added_series), edgeSpec) {
                        itemsIndexed(added.series, key = { _, c -> c.id }) { index, item ->
                            val focusKey = "series-${item.id}"
                            PosterCard(
                                name = item.name,
                                poster = item.poster,
                                versions = item.versions.size,
                                onClick = {
                                    returning = true
                                    onOpenVod(item, true)
                                },
                                onFocused = {
                                    lastFocusKey = focusKey
                                    showRow("series")
                                    viewModel.focusVod(item.id, item.name, item.poster, series = true, year = item.year, rating = item.rating)
                                },
                                favorite = item.id in favoriteSeries,
                                onToggleFavorite = { viewModel.toggleFavorite(item, series = true) },
                                modifier = firstFocus("series", index).then(Modifier.width(POSTER_WIDTH).returnFocus(isLastFocused(focusKey, lastKey), itemFocus)),
                            )
                        }
                    }
                }
            }
            // Prazno mesto na kraju, da i poslednji red može da dođe na vrh.
            item(key = "end") { Spacer(modifier = Modifier.fillParentMaxHeight()) }
        }
        }
        }
    }
}

/**
 * Široka slika stavke u fokusu iza gornjeg dela ekrana (izgled „Bioskop”, Bane 10. 12. 2026). Ka levo i
 * nadole se pretapa u pozadinu, pa tekst preko nje ostaje čitljiv. Kanal i stavka bez slike je nemaju.
 */
@Composable
private fun HeroBackdrop(viewModel: TvStartViewModel, modifier: Modifier = Modifier) {
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val shown = preview ?: return
    val image = shown.image
    if (shown.channel || image.isNullOrBlank()) return
    AsyncImage(
        model = image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        modifier = modifier
            .fillMaxWidth(BACKDROP_WIDTH)
            .height(HERO_HEIGHT + BACKDROP_OVERHANG)
            .fadeMask(
                // Poster razvučen preko pola ekrana bio bi mutan, pa je dok široka slika ne stigne jedva vidljiv.
                opacity = if (shown.wide) 0.85f else 0.3f,
                Brush.horizontalGradient(0f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.85f), 1f to Color.Black),
                Brush.verticalGradient(0.5f to Color.Black, 1f to Color.Transparent),
            ),
    )
}

/**
 * Veliki prikaz stavke u fokusu, iznad redova: odakle je (naziv reda), veliki naslov, godina, ocena i
 * žanr, opis, a za započet film ili seriju i koliko je ostalo; za kanal logo, emisija koja traje i šta
 * je posle nje. Visina je stalna, a tekst stoji uz donju ivicu, pa redovi ispod ne skaču dok opis stiže.
 * Dok prva stavka ne stigne, umesto teksta su sivi obrisi.
 */
@Composable
private fun StartHero(viewModel: TvStartViewModel, nowMs: Long, skeleton: Boolean) {
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        val shown = preview
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 48.dp, bottom = 6.dp)
                .fillMaxWidth(HERO_TEXT_WIDTH),
        ) {
            if (shown == null) {
                if (skeleton) HeroSkeleton()
                return@Column
            }
            Text(
                text = stringResource(heroSection(shown)).uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp, fontWeight = FontWeight.Bold),
                color = colors.primary,
                maxLines = 1,
            )
            Row(modifier = Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (shown.channel) {
                    ChannelLogo(url = shown.image, name = shown.title, size = 56.dp)
                    Spacer(modifier = Modifier.width(16.dp))
                }
                Text(
                    // Za kanal je naslov emisija koja traje; naziv kanala je u redu ispod.
                    text = if (shown.channel) shown.text ?: shown.title else shown.title,
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = if (shown.channel) {
                val start = shown.startMs
                val stop = shown.stopMs
                val time = if (start != null && stop != null && stop > nowMs) formatTime(start) + " – " + formatTime(stop) else null
                listOfNotNull(shown.title.takeIf { shown.text != null }, time).joinToString(" · ")
            } else {
                listOfNotNull(
                    shown.year.takeIf { it > 0 }?.toString(),
                    shown.rating?.let { "★ $it" },
                    shown.genre,
                ).joinToString(" · ")
            }
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onBackground.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            val description = if (shown.channel) {
                shown.next?.let { stringResource(R.string.home_now_next, it) }?.replaceFirstChar { it.uppercase() }
            } else {
                shown.text
            }
            description?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = if (shown.channel) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            // Traka koliko je odgledano (film, serija) ili koliko je emisija odmakla (kanal).
            val progress: Float?
            val left: String?
            if (shown.channel) {
                val start = shown.startMs
                val stop = shown.stopMs
                if (start != null && stop != null && stop > nowMs && stop > start) {
                    progress = ((nowMs - start).toFloat() / (stop - start)).coerceIn(0f, 1f)
                    left = stringResource(R.string.home_now_left, ((stop - nowMs + 59_999) / 60_000).toInt())
                } else {
                    progress = null
                    left = null
                }
            } else {
                progress = shown.progress
                left = shown.leftMs?.takeIf { it > 0 }?.let { stringResource(R.string.home_hero_left, formatLength(it)) }
            }
            if (progress != null) {
                Row(modifier = Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(HERO_BAR_WIDTH)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.onBackground.copy(alpha = 0.18f)),
                    ) {
                        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(progress).background(colors.primary))
                    }
                    left?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Naziv reda iz kog je stavka u velikom prikazu. */
private fun heroSection(preview: StartPreview): Int = when {
    preview.channel -> R.string.home_now_on_tv
    preview.progress != null -> R.string.vod_continue_watching
    preview.key.startsWith("s") -> R.string.home_added_series
    else -> R.string.home_added_movies
}

/** Sivi obrisi velikog prikaza dok prva stavka ne stigne: naziv reda, naslov, podaci i opis. */
@Composable
private fun HeroSkeleton() {
    val shade = MaterialTheme.colorScheme.onBackground.copy(alpha = SKELETON_ALPHA)
    val shape = RoundedCornerShape(6.dp)
    Box(modifier = Modifier.width(120.dp).height(12.dp).clip(shape).background(shade))
    Box(modifier = Modifier.padding(top = 12.dp).width(340.dp).height(34.dp).clip(shape).background(shade))
    Box(modifier = Modifier.padding(top = 12.dp).width(220.dp).height(16.dp).clip(shape).background(shade))
    Box(modifier = Modifier.padding(top = 12.dp).fillMaxWidth(0.9f).height(14.dp).clip(shape).background(shade))
    Box(modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.6f).height(14.dp).clip(shape).background(shade))
}

/**
 * Red koji još nije spreman: naslov i sivi obrisi kartica u pravoj veličini (kanali ili posteri), da redovi
 * ispod ne skoknu kad stigne. Ne prima fokus i ne pomera se, da ne troši ništa dok se čeka.
 */
@Composable
private fun WaitingRow(title: String, channels: Boolean = false) {
    val shade = MaterialTheme.colorScheme.onBackground.copy(alpha = SKELETON_ALPHA)
    Column(modifier = Modifier.padding(top = 10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 48.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 43.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(if (channels) 4 else 8) {
                if (channels) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 5.dp)
                            .width(CHANNEL_WIDTH)
                            .height(CHANNEL_HEIGHT)
                            .clip(Glass.RowShape)
                            .background(shade),
                    )
                } else {
                    Column(modifier = Modifier.width(POSTER_WIDTH).padding(5.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(Glass.PosterShape)
                                .background(shade),
                        )
                        Box(
                            modifier = Modifier
                                .padding(top = 8.dp, bottom = 18.dp)
                                .fillMaxWidth(0.7f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(shade),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Ključevi kanala u redu: stalni ključ kanala, a ID samo kad ga nema. Isti kanal se u redu ne ponavlja, ali
 * se za svaki slučaj ponovljen ključ razlikuje rednim brojem, jer spisak ne sme imati dva ista ključa.
 */
private fun channelItemKeys(channels: List<Channel>): List<String> {
    val seen = HashSet<String>()
    return channels.mapIndexed { index, channel ->
        val key = channel.stableKey.ifEmpty { "#" + channel.id }
        if (seen.add(key)) key else "$key~$index"
    }
}

/** Koliko je ostalo do kraja započetog filma ili epizode; null kad se dužina ne zna. */
private fun ContinueItem.leftMs(): Long? = if (durationMs > 0) (durationMs - positionMs).coerceAtLeast(0) else null

/** Jedan red „Početne”: naslov i vodoravan spisak. Fokus se pri povratku u red vraća na istu stavku. */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun StartRow(
    title: String,
    // Vodoravno se red i dalje pomera za fokusom, kao svi spiskovi na TV-u.
    scrollSpec: BringIntoViewSpec,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Column(modifier = Modifier.padding(top = 10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 48.dp),
        )
        val rowState = rememberLazyListState()
        CompositionLocalProvider(LocalBringIntoViewSpec provides scrollSpec) {
            LazyRow(
                state = rowState,
                modifier = Modifier.fillMaxWidth().hidePassedItems(rowState).focusRestorer(),
                // Mesto za uvećan poster u fokusu i margina za overscan.
                contentPadding = PaddingValues(horizontal = 43.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

/**
 * Red „Šta je sada na TV-u”: naslov, čipovi za izbor liste omiljenih (kad liste postoje) i kanali.
 * Strelica gore sa kanala vodi na čipove.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun NowRow(
    title: String,
    chips: List<Pair<Long, String>>,
    selected: Long,
    onSelect: (Long) -> Unit,
    onChipFocused: () -> Unit,
    scrollSpec: BringIntoViewSpec,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Column(modifier = Modifier.padding(top = 10.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(end = 8.dp),
            )
            if (chips.isNotEmpty()) {
                CompositionLocalProvider(LocalBringIntoViewSpec provides scrollSpec) {
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(chips.size, key = { chips[it].first }) { index ->
                            val (group, name) = chips[index]
                            NowChip(
                                text = name,
                                selected = group == selected,
                                onClick = { onSelect(group) },
                                onFocused = onChipFocused,
                            )
                        }
                    }
                }
            }
        }
        val rowState = rememberLazyListState()
        CompositionLocalProvider(LocalBringIntoViewSpec provides scrollSpec) {
            LazyRow(
                state = rowState,
                modifier = Modifier.fillMaxWidth().hidePassedItems(rowState).focusRestorer(),
                contentPadding = PaddingValues(horizontal = 43.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

/** Čip za izbor liste u redu „Šta je sada na TV-u”: izabran je u boji teme, u fokusu pun akcenat. */
@Composable
private fun NowChip(text: String, selected: Boolean, onClick: () -> Unit, onFocused: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .glassState(colors.primary, focused, selected = selected, shape = shape)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocused()
                focused = it.isFocused
            }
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

/**
 * Da li je stavka [key] ona na kojoj je fokus bio poslednji. Stavka prati samo ovaj odgovor, a ne samu
 * vrednost, pa se pri koraku D-pada iznova crtaju samo dve stavke, a ne svi redovi.
 */
@Composable
private fun isLastFocused(key: String, lastKey: () -> String?): Boolean =
    remember(key) { derivedStateOf { lastKey() == key } }.value

/** Red kome pripada stavka sa ključem fokusa [focusKey] (ključevi redova iz `rowKeys`). */
private fun rowOf(focusKey: String): String =
    when (val prefix = focusKey.substringBefore('-')) {
        "channel" -> "channels"
        else -> prefix
    }

/** Samo stavka na koju se fokus vraća nosi [requester]. */
private fun Modifier.returnFocus(isTarget: Boolean, requester: FocusRequester): Modifier =
    if (isTarget) focusRequester(requester) else this

/** Kanal na „Početnoj”: logo, naziv, emisija koja je sada na programu i tanka traka koliko je odmakla. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelTile(
    channel: Channel,
    nowMs: Long,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = Glass.RowShape
    val content = if (focused) colors.onPrimary else colors.onSurface
    Box(
        modifier = modifier
            .padding(horizontal = 5.dp)
            .width(CHANNEL_WIDTH)
            .height(CHANNEL_HEIGHT)
            .focusHalo(focused, colors.primary)
            .clip(shape)
            .glassState(colors.primary, focused, selected = false, shape = shape)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocused()
                focused = it.isFocused
            }
            .combinedClickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .tvItemSemantics(listOfNotNull(channel.name, channel.nowTitle, nowLine(channel, nowMs)).joinToString(", "))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogo(url = channel.logo, name = channel.name, size = 40.dp)
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = content.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = channel.nowTitle ?: stringResource(R.string.home_now_no_guide),
                    style = MaterialTheme.typography.bodyLarge,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                nowLine(channel, nowMs)?.let { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        channel.nowProgress(nowMs)?.let { progress ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(progress)
                    .height(3.dp)
                    .background(if (focused) colors.onPrimary.copy(alpha = 0.6f) else colors.primary.copy(alpha = 0.8f)),
            )
        }
    }
}

/** „još 25 min · zatim Vesti” za kanal sa vodičem; null kad se ne zna kada se emisija završava. */
@Composable
private fun nowLine(channel: Channel, nowMs: Long): String? {
    val stop = channel.nowStopMs ?: return null
    if (stop <= nowMs) return null
    val minutes = ((stop - nowMs + 59_999) / 60_000).toInt()
    val left = stringResource(R.string.home_now_left, minutes)
    return channel.nextTitle?.let { left + " · " + stringResource(R.string.home_now_next, it) } ?: left
}

/**
 * Ne crta stavke reda koje su otišle levo, iza prve cele: one bi stajale ispod bočnog menija i videle se
 * kroz njegovo staklo (Bane). Seče se tačno na desnoj ivici takve stavke, pa oreol i uvećan poster prve
 * cele stavke ostaju vidljivi.
 */
private fun Modifier.hidePassedItems(state: LazyListState): Modifier = drawWithContent {
    val info = state.layoutInfo
    val passed = info.visibleItemsInfo.lastOrNull { it.offset < 0 }
    if (passed == null) {
        drawContent()
    } else {
        val far = size.width + size.height
        val edge = info.beforeContentPadding + passed.offset + passed.size.toFloat()
        clipRect(left = edge, top = -far, right = far, bottom = far) {
            this@drawWithContent.drawContent()
        }
    }
}

// Manji posteri nego na Filmovima: gornji deo ekrana pripada velikom prikazu, a red sa fokusom staje ceo
// ispod njega, uz naslov sledećeg reda.
private val POSTER_WIDTH = 112.dp
private val HERO_HEIGHT = 250.dp
private const val HERO_TEXT_WIDTH = 0.58f
private val HERO_BAR_WIDTH = 180.dp
private const val BACKDROP_WIDTH = 0.72f
// Slika se pruža i malo ispod velikog prikaza, iza naslova prvog reda, pa nema oštre ivice.
private val BACKDROP_OVERHANG = 56.dp
private const val SKELETON_ALPHA = 0.08f
private val CHANNEL_WIDTH = 280.dp
private val CHANNEL_HEIGHT = 84.dp
private const val REFOCUS_DELAY_MS = 150L
private const val RETURN_FOCUS_FRAMES = 30
private const val LOADING_DELAY_MS = 300L
