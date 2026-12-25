package com.bane23.iptvplayer.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.theme.glass
import com.bane23.iptvplayer.work.StartupRefresh
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class StartupRefreshViewModel @Inject constructor(private val refresh: StartupRefresh) : ViewModel() {
    val state = refresh.state

    fun onAppVisible() = refresh.onAppVisible()

    fun answerMobile(refreshNow: Boolean) = refresh.answerMobile(refreshNow)
}

/**
 * Osvežavanje vodiča i lista pri otvaranju aplikacije (Bane, 24. 12. 2026): tanka traka na vrhu sa tekstom
 * dok traje, a na mobilnoj mreži prvo pitanje (najviše jednom dnevno). Preko plejera ([showBar] false) se
 * traka ne prikazuje, ali skidanje teče.
 */
@Composable
internal fun StartupRefreshOverlay(showBar: Boolean, modifier: Modifier = Modifier, onBarShown: (Boolean) -> Unit = {}) {
    val viewModel: StartupRefreshViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onAppVisible() }
    val barShown = showBar && state is StartupRefresh.State.Running
    androidx.compose.runtime.SideEffect { onBarShown(barShown) }
    when (val current = state) {
        is StartupRefresh.State.Running -> if (showBar) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    // Neprovidna podloga teme, da tekst ispod ne prosija; preko nje staklena pločica kao drugde.
                    .background(MaterialTheme.colorScheme.background)
                    .glass(RectangleShape, strong = true)
                    .statusBarsPadding(),
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(
                        if (current.guide) R.string.startup_refresh_guide else R.string.startup_refresh_list,
                        current.name,
                        current.step,
                        current.total,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }

        StartupRefresh.State.AskMobile -> AlertDialog(
            onDismissRequest = { viewModel.answerMobile(false) },
            title = { Text(stringResource(R.string.startup_refresh_mobile_title)) },
            text = { Text(stringResource(R.string.startup_refresh_mobile_text)) },
            confirmButton = {
                TextButton(onClick = { viewModel.answerMobile(true) }) { Text(stringResource(R.string.startup_refresh_mobile_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.answerMobile(false) }) { Text(stringResource(R.string.startup_refresh_mobile_no)) }
            },
        )

        StartupRefresh.State.Idle -> Unit
    }
}
