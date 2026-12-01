package com.bane23.iptvplayer.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.repo.CheckLevel
import com.bane23.iptvplayer.data.repo.ListCheckRepository
import com.bane23.iptvplayer.data.repo.SpeedResult
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Merenje brzine veze do servera liste (Podešavanja › Slika i veza). */
@HiltViewModel
class SpeedTestViewModel @Inject constructor(
    private val checks: ListCheckRepository,
) : ViewModel() {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    /** Poslednji rezultat; ostaje dok se ekran ne zatvori, a prozor sa njim dok se ne zatvori. */
    private val _result = MutableStateFlow<SpeedResult?>(null)
    val result: StateFlow<SpeedResult?> = _result

    private val _shown = MutableStateFlow(false)
    val shown: StateFlow<Boolean> = _shown

    fun start() {
        if (_running.value) return
        _running.value = true
        viewModelScope.launch {
            _result.value = try {
                checks.speedTest()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SpeedResult.Failed
            }
            _running.value = false
            _shown.value = true
        }
    }

    fun dismiss() {
        _shown.value = false
    }
}

/** Mb/s sa jednom decimalom. */
fun formatMbps(value: Double): String = String.format(Locale.getDefault(), "%.1f", value)

/** Kratka vrednost za red u podešavanjima („38,2 Mb/s”), ili null dok merenja nije bilo. */
@Composable
fun SpeedResult?.shortValue(): String? = when (this) {
    is SpeedResult.Measured -> stringResource(R.string.speed_mbps, formatMbps(averageMbps))
    else -> null
}

/** Rezultat merenja kao redovi teksta sa oznakom, kao provera liste. */
@Composable
fun SpeedResult.lines(): List<Pair<CheckLevel, String>> = when (this) {
    SpeedResult.Busy -> listOf(CheckLevel.SKIPPED to stringResource(R.string.speed_busy))
    SpeedResult.Failed -> listOf(CheckLevel.FAIL to stringResource(R.string.speed_failed))
    is SpeedResult.Measured -> buildList {
        val verdict = when {
            averageMbps >= ListCheckRepository.UHD_MBPS -> CheckLevel.OK to stringResource(R.string.speed_enough_uhd)
            averageMbps >= ListCheckRepository.HD_MBPS -> CheckLevel.OK to stringResource(R.string.speed_enough_hd)
            else -> CheckLevel.WARN to stringResource(R.string.speed_low)
        }
        add(CheckLevel.OK to stringResource(R.string.speed_average, formatMbps(averageMbps)))
        add(verdict)
        add(ListCheckRepository.serverLevel(latencyMs) to stringResource(R.string.speed_latency, latencyMs))
        // Kolebanje: najsporija sekunda ispod polovine proseka.
        val steady = minMbps >= averageMbps / 2
        add(
            (if (steady) CheckLevel.OK else CheckLevel.WARN) to
                stringResource(R.string.speed_range, formatMbps(minMbps), formatMbps(maxMbps)) +
                (if (steady) "" else " " + stringResource(R.string.speed_unsteady)),
        )
        if (live) add(CheckLevel.SKIPPED to stringResource(R.string.speed_live_note))
    }
}
