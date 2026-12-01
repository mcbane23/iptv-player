package com.bane23.iptvplayer.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.epg.SportChannel
import com.bane23.iptvplayer.data.epg.SportEvent
import com.bane23.iptvplayer.data.reminder.Reminder
import com.bane23.iptvplayer.data.reminder.ReminderRepository
import com.bane23.iptvplayer.data.repo.ChannelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Utakmice iz vodiča aktivne liste (TV odeljak Sport, čip Sport u Uživo na telefonu). Spisak se pravi
 * iznova posle svakog učitavanja vodiča.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SportViewModel @Inject constructor(
    private val channels: ChannelRepository,
    private val reminderRepository: ReminderRepository,
) : ViewModel() {

    private val _notice = MutableSharedFlow<Int>(extraBufferCapacity = 1)

    /** Kratka poruka (tekst iz `strings.xml`). */
    val notice: Flow<Int> = _notice

    /** null dok se učitava; prazno kad vodič nema utakmica (tada se odeljak ne prikazuje). */
    val events: StateFlow<List<SportEvent>?> = channels.activePlaylistId
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(emptyList())
            } else {
                channels.epgRefreshedAt(id).mapLatest { load(id) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Ključevi emisija koje imaju podsetnik. */
    val reminders: StateFlow<Set<String>> = reminderRepository.reminders
        .map { list -> list.mapTo(HashSet<String>()) { it.key } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private suspend fun load(playlistId: Long): List<SportEvent> = try {
        channels.sportEvents(playlistId)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    /** Utakmica ima podsetnik na bilo kom od svojih kanala. */
    fun hasReminder(event: SportEvent, keys: Set<String>): Boolean = event.channels.any { event.reminderKey(it) in keys }

    /** Podsetnik za utakmicu koja još nije počela: uključuje ga, odnosno uklanja (sa svih njenih kanala). */
    fun toggleReminder(event: SportEvent) {
        val keys = reminders.value
        val existing = event.channels.filter { event.reminderKey(it) in keys }
        if (existing.isEmpty() && event.startMs <= System.currentTimeMillis()) return
        viewModelScope.launch {
            if (existing.isNotEmpty()) {
                existing.forEach { reminderRepository.remove(reminder(event, it)) }
                _notice.tryEmit(R.string.reminder_removed)
            } else {
                reminderRepository.add(reminder(event, event.channel))
                _notice.tryEmit(R.string.reminder_set)
            }
        }
    }

    private fun reminder(event: SportEvent, channel: SportChannel) =
        Reminder(channel.playlistId, channel.stableKey, event.startMs, channel.name, event.info.match)
}
