package com.bane23.iptvplayer.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bane23.iptvplayer.data.repo.ListCheck
import com.bane23.iptvplayer.data.repo.ListCheckRepository
import com.bane23.iptvplayer.data.repo.ListStats
import com.bane23.iptvplayer.data.repo.PlaylistRepository
import com.bane23.iptvplayer.domain.Playlist
import com.bane23.iptvplayer.domain.PlaylistError
import com.bane23.iptvplayer.domain.PlaylistException
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaylistsUiState(
    val loading: Boolean = true,
    val playlists: List<Playlist> = emptyList(),
    /** Liste koje se trenutno osvežavaju. */
    val refreshing: Set<Long> = emptySet(),
    val error: PlaylistError? = null,
    /** Ime liste na koju se greška odnosi. */
    val errorPlaylistName: String? = null,
) {
    /** Kanali svih lista se prikazuju zajedno. */
    val merged: Boolean get() = playlists.any { it.merged }
}

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val repository: PlaylistRepository,
    private val checks: ListCheckRepository,
) : ViewModel() {

    /** Brojevi za kartice lista (kanali, filmovi, serije, vodič), po ID-ju liste; čitaju se iz baze. */
    private val _stats = MutableStateFlow<Map<Long, ListStats>>(emptyMap())
    val stats: StateFlow<Map<Long, ListStats>> = _stats

    /** Čita brojeve za karticu liste [id]; poziva se kad se kartica prikaže ili lista osveži. */
    fun loadStats(id: Long) {
        viewModelScope.launch {
            val value = try {
                checks.stats(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            _stats.update { it + (id to value) }
        }
    }

    /** Lista koja se upravo proverava („Proveri listu”). */
    private val _checking = MutableStateFlow<Long?>(null)
    val checking: StateFlow<Long?> = _checking

    /** Rezultat poslednje provere i ime liste, dok ga korisnik ne zatvori. */
    private val _checkResult = MutableStateFlow<Pair<String, ListCheck>?>(null)
    val checkResult: StateFlow<Pair<String, ListCheck>?> = _checkResult

    fun check(id: Long, name: String) {
        if (_checking.value != null) return
        _checking.value = id
        viewModelScope.launch {
            try {
                checks.check(id)?.let { result ->
                    _stats.update { it + (id to result.stats) }
                    _checkResult.value = name to result
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Provera sama hvata greške po koracima; ovde stiže samo neočekivano.
            } finally {
                _checking.value = null
            }
        }
    }

    fun dismissCheck() {
        _checkResult.value = null
    }

    private val refreshing = MutableStateFlow<Set<Long>>(emptySet())
    /** Greška poslednjeg osvežavanja i lista na koju se odnosi. */
    private val error = MutableStateFlow<Pair<Long, PlaylistError>?>(null)

    val state: StateFlow<PlaylistsUiState> =
        combine(repository.observePlaylists(), refreshing, error) { playlists, busy, err ->
            PlaylistsUiState(
                loading = false,
                playlists = playlists,
                refreshing = busy,
                error = err?.second,
                errorPlaylistName = err?.let { (id, _) -> playlists.firstOrNull { it.id == id }?.name },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistsUiState())

    fun refresh(id: Long) {
        if (id in refreshing.value) return
        refreshing.update { it + id }
        // Stara poruka (možda za drugu listu) više ne važi.
        error.value = null
        viewModelScope.launch {
            try {
                repository.refreshPlaylist(id)
                loadStats(id)
            } catch (e: PlaylistException) {
                error.value = id to e.error
            } finally {
                refreshing.update { it - id }
            }
        }
    }

    fun delete(id: Long) {
        if (error.value?.first == id) error.value = null
        viewModelScope.launch { repository.deletePlaylist(id) }
    }

    fun setActive(id: Long) {
        // Izbor druge liste sklanja poruku o grešci prethodne.
        if (error.value?.first != id) error.value = null
        viewModelScope.launch { repository.setActivePlaylist(id) }
    }

    /** Spaja kanale svih lista u jedan prikaz, odnosno vraća prikaz samo aktivne liste. */
    fun setAllMerged(merged: Boolean) {
        viewModelScope.launch { repository.setAllMerged(merged) }
    }

    fun dismissError() {
        error.value = null
    }
}
