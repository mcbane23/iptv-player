package com.bane23.iptvplayer.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.bane23.iptvplayer.ui.tv.text.Text
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.theme.glowBackground
import com.bane23.iptvplayer.data.repo.VodItem
import com.bane23.iptvplayer.ui.common.vod.VodSearch
import com.bane23.iptvplayer.ui.common.vod.VodSearchViewModel

/** Pretraga filmova, odnosno serija, kroz sve kategorije, na TV-u: polje gore, posteri ispod. */
@Composable
fun TvVodSearchScreen(
    series: Boolean,
    onOpen: (VodItem) -> Unit,
    viewModel: VodSearchViewModel = hiltViewModel(),
) {
    LaunchedEffect(series) { viewModel.open(series) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val watched by viewModel.watched.collectAsStateWithLifecycle()
    val fieldFocus = remember { FocusRequester() }
    val gridFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Posle Enter fokus prelazi na prvi rezultat čim stigne; tek kad polje izgubi fokus TV tastatura se
    // pouzdano zatvori (Bane, 11. 12. 2026, isto kao u zajedničkoj pretrazi).
    var focusResults by remember { mutableStateOf(false) }
    // Posle Nazad iz detalja fokus se vraća na otvoreni poster, ne u polje za kucanje.
    val back = rememberTvReturnFocus()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .glowBackground(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.background)
            // Margine zbog overscan-a na televizorima.
            .padding(horizontal = 48.dp, vertical = 27.dp),
    ) {
        // Isto zaglavlje kao na ostalim TV ekranima: naslov levo, sat desno.
        TvHeader(
            title = stringResource(if (series) R.string.vod_series else R.string.vod_movies),
            modifier = Modifier.padding(bottom = 16.dp),
        )
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            placeholder = {
                androidx.compose.material3.Text(
                    stringResource(if (series) R.string.search_series else R.string.search_movies),
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                if (state.query.isNotBlank()) focusResults = true
                keyboard?.hide()
            }),
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .focusRequester(fieldFocus)
                    .tvFieldExit(),
        )
        when {
            state.failed -> Column(modifier = Modifier.padding(top = 24.dp)) {
                Text(
                    text = stringResource(R.string.vod_load_failed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                TvButton(onClick = viewModel::retry, modifier = Modifier.padding(top = 12.dp)) {
                    Text(stringResource(R.string.player_retry))
                }
            }

            state.loading -> SearchNote(stringResource(R.string.vod_loading))
            state.query.isNotBlank() && state.results.isEmpty() -> SearchNote(stringResource(R.string.search_empty_vod))

            else -> LazyVerticalGrid(
                modifier = Modifier.focusRequester(gridFocus),
                columns = GridCells.Fixed(7),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 12.dp, start = 12.dp, end = 12.dp),
            ) {
                items(state.results, key = { it.id }) { item ->
                    val focusKey = item.id.toString()
                    PosterCard(
                        name = item.name,
                        poster = item.poster,
                        versions = item.versions.size,
                        onClick = {
                            back.opened()
                            onOpen(item)
                        },
                        onFocused = { back.focused(focusKey) },
                        modifier = back.target(focusKey),
                        favorite = item.id in favoriteIds,
                        watched = watched.of(item),
                        onToggleFavorite = { viewModel.toggleFavorite(item) },
                    )
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!back.restoreIfBack()) fieldFocus.tryRequestFocus()
    }
    // Rezultati prethodnog upita mogu da stoje dok se novi traži; fokus ide tek na rezultate novog.
    val current = !state.loading && state.searched.isNotEmpty() && state.searched == VodSearch.normalize(state.query)
    LaunchedEffect(focusResults, current, state.results) {
        if (!focusResults || !current) return@LaunchedEffect
        focusResults = false
        // Ništa nije nađeno: fokus ostaje u polju, da daljinski ne ostane bez fokusa.
        if (state.results.isNotEmpty()) gridFocus.tryRequestFocus()
    }
}

@Composable
private fun SearchNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 24.dp),
    )
}
