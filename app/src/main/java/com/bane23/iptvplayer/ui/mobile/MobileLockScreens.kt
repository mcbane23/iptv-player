package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.domain.Pin
import com.bane23.iptvplayer.ui.common.AppMessages
import com.bane23.iptvplayer.ui.common.SettingsViewModel
import com.bane23.iptvplayer.ui.common.autoLockChoice
import com.bane23.iptvplayer.ui.common.icons.AppIcons
import com.bane23.iptvplayer.ui.common.lock.GateStatus
import com.bane23.iptvplayer.ui.common.lock.LockItem
import com.bane23.iptvplayer.ui.common.lock.LockTarget
import com.bane23.iptvplayer.ui.common.lock.ParentalError
import com.bane23.iptvplayer.ui.common.lock.ParentalStep
import com.bane23.iptvplayer.ui.common.lock.ParentalViewModel
import com.bane23.iptvplayer.ui.common.lock.PinGateViewModel
import com.bane23.iptvplayer.ui.common.vod.VodSearch

/** Unos PIN-a od četiri cifre; četvrta cifra ga odmah šalje. */
@Composable
fun MobilePinEntry(
    title: String,
    error: String?,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                val digits = value.filter { it.isDigit() }.take(Pin.LENGTH)
                if (digits.length == Pin.LENGTH) {
                    text = ""
                    onSubmit(digits)
                } else {
                    text = digits
                }
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier
                .padding(top = 16.dp)
                .width(200.dp)
                .focusRequester(focus),
        )
        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** Pokazuje [content] tek kada sadržaj nije zaključan ili je unet tačan PIN. */
@Composable
fun MobilePinGate(
    target: LockTarget,
    onCancel: () -> Unit,
    viewModel: PinGateViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    LaunchedEffect(target) { viewModel.check(target) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (state.status) {
        GateStatus.OPEN -> content()

        GateStatus.CHECKING -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        GateStatus.LOCKED -> AppScaffold { padding ->
            Column(modifier = Modifier.padding(padding)) {
                SectionTopBar(title = stringResource(R.string.pin_locked_title), onBack = onCancel)
                MobilePinEntry(
                    title = stringResource(R.string.pin_enter),
                    error = if (state.wrongPin) stringResource(R.string.pin_wrong) else null,
                    onSubmit = viewModel::submit,
                )
            }
        }
    }
}

/** Roditeljska zaštita na telefonu: PIN i izbor zaključanih kategorija. */
@Composable
fun MobileParentalScreen(
    onBack: () -> Unit,
    viewModel: ParentalViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Automatsko zaključavanje je ovde, iza PIN-a, a ne u Podešavanjima: bez PIN-a ne može da se isključi.
    val autoLockMinutes by settingsViewModel.autoLockMinutes.collectAsStateWithLifecycle()
    val autoLock = autoLockChoice(autoLockMinutes, settingsViewModel)
    var autoLockOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Posle zaključavanja ekran se zatvara: PIN se traži tek pri sledećem ulasku. Dok se zatvara, ostaje
    // spisak, da unos PIN-a ne sevne na trenutak.
    var closing by remember { mutableStateOf(false) }
    val lockAgain = {
        closing = true
        viewModel.lockAgain()
        AppMessages.show(context, R.string.parental_locked)
        onBack()
    }
    if (autoLockOpen) {
        TrackDialog(
            title = autoLock.title,
            options = autoLock.options.mapIndexed { option, label -> label to (option == autoLock.selected) },
            emptyText = null,
            onSelect = autoLock.onSelect,
            onDismiss = { autoLockOpen = false },
        )
    }
    AppScaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            SectionTopBar(title = stringResource(R.string.parental_title), onBack = onBack)
            val error = when (state.error) {
                ParentalError.WRONG_PIN -> stringResource(R.string.pin_wrong)
                ParentalError.MISMATCH -> stringResource(R.string.pin_mismatch)
                null -> null
            }
            when {
                state.loading -> CircularProgressIndicator(modifier = Modifier.padding(24.dp))

                state.step == ParentalStep.MANAGE || closing -> {
                    var filter by rememberSaveable { mutableStateOf("") }
                    val needle = remember(filter) { VodSearch.normalize(filter) }
                    fun found(items: List<LockItem>) =
                        if (needle.isEmpty()) items else items.filter { VodSearch.normalize(it.name).contains(needle) }
                    val channels = remember(state.channels, needle) { found(state.channels) }
                    val movies = remember(state.movies, needle) { found(state.movies) }
                    val series = remember(state.series, needle) { found(state.series) }
                    val single = remember(state.single, needle) { found(state.single) }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item(key = "hint") {
                            Text(
                                text = stringResource(R.string.parental_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        item(key = "actions") {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(onClick = lockAgain, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.parental_lock_again))
                                }
                                OutlinedButton(onClick = viewModel::changePin, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.parental_change_pin))
                                }
                                OutlinedButton(onClick = viewModel::removePin, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.parental_remove_pin))
                                }
                            }
                        }
                        item(key = "auto-lock") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { autoLockOpen = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = autoLock.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = autoLock.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = autoLock.value,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                        }
                        item(key = "search") {
                            OutlinedTextField(
                                value = filter,
                                onValueChange = { filter = it },
                                placeholder = { Text(stringResource(R.string.search_categories)) },
                                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 16.dp),
                            )
                        }
                        if (single.isEmpty() && channels.isEmpty() && movies.isEmpty() && series.isEmpty() && needle.isNotEmpty()) {
                            item(key = "nothing-found") {
                                Text(
                                    text = stringResource(R.string.search_empty_categories),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                                )
                            }
                        }
                        section("single", R.string.parental_single, single, viewModel::toggle)
                        section("channels", R.string.player_channels, channels, viewModel::toggle)
                        section("movies", R.string.vod_movies, movies, viewModel::toggle)
                        section("series", R.string.vod_series, series, viewModel::toggle)
                    }
                }

                else -> key(state.step) {
                    Column {
                        if (state.step == ParentalStep.NEW_PIN) {
                            Text(
                                text = stringResource(R.string.parental_intro),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        MobilePinEntry(
                            title = stringResource(
                                when (state.step) {
                                    ParentalStep.NEW_PIN -> R.string.pin_new
                                    ParentalStep.REPEAT_PIN -> R.string.pin_repeat
                                    else -> R.string.pin_enter
                                },
                            ),
                            error = error,
                            onSubmit = viewModel::submit,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.section(
    key: String,
    title: Int,
    items: List<LockItem>,
    onToggle: (LockItem) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = "title-$key") {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
        )
    }
    items(items, key = { it.key }) { item ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(item) }
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = item.locked, onCheckedChange = { onToggle(item) })
        }
    }
}
