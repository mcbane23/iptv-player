package com.bane23.iptvplayer.data.subtitles

import android.content.Context
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.player.SubtitleChoice
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** Izbori titla po filmu ili seriji; najnoviji je na kraju. */
@Serializable
data class SubtitleChoiceIndex(val items: Map<String, SubtitleChoice> = emptyMap()) {

    /** Upisuje izbor kao najnoviji; najstariji se brišu kad ih ima više od [MAX_ITEMS]. */
    fun with(key: String, choice: SubtitleChoice): SubtitleChoiceIndex {
        val updated = LinkedHashMap(items)
        updated.remove(key)
        updated[key] = choice
        while (updated.size > MAX_ITEMS) updated.remove(updated.keys.first())
        return SubtitleChoiceIndex(updated)
    }

    companion object {
        const val MAX_ITEMS = 500

        /** Film se pamti sam za sebe, a serija jednom za sve svoje epizode. */
        fun key(playlistId: Long, itemId: Long, seriesId: Long?): String =
            if (seriesId != null) "$playlistId/s/$seriesId" else "$playlistId/m/$itemId"
    }
}

/**
 * Pamti titl izabran u plejeru za film, odnosno za celu seriju, da se sledeći put (i u sledećoj
 * epizodi) sam uključi isti. Podrazumevani jezici iz podešavanja se ne menjaju.
 */
@Singleton
class SubtitleChoices @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: SettingsStore,
) {
    private val file = File(context.filesDir, "subtitle_choices.json")
    private val lock = Mutex()

    suspend fun remember(itemId: Long, seriesId: Long?, choice: SubtitleChoice) {
        val key = key(itemId, seriesId) ?: return
        withContext(Dispatchers.IO) {
            lock.withLock {
                val current = read()
                if (current.items[key] == choice && current.items.keys.lastOrNull() == key) return@withLock
                write(current.with(key, choice))
            }
        }
    }

    suspend fun saved(itemId: Long, seriesId: Long?): SubtitleChoice? {
        val key = key(itemId, seriesId) ?: return null
        return withContext(Dispatchers.IO) { lock.withLock { read().items[key] } }
    }

    private suspend fun key(itemId: Long, seriesId: Long?): String? =
        settings.activePlaylistId.first()?.let { SubtitleChoiceIndex.key(it, itemId, seriesId) }

    private fun read(): SubtitleChoiceIndex = try {
        OpenSubtitlesJson.decodeFromString(SubtitleChoiceIndex.serializer(), file.readText())
    } catch (_: Exception) {
        // Fajla još nema ili je oštećen: kreće se od praznog spiska.
        SubtitleChoiceIndex()
    }

    private fun write(index: SubtitleChoiceIndex) {
        try {
            val partial = File(file.parentFile, "${file.name}.part")
            partial.writeText(OpenSubtitlesJson.encodeToString(SubtitleChoiceIndex.serializer(), index))
            if (!partial.renameTo(file)) partial.delete()
        } catch (_: IOException) {
            // Izbor se samo neće zapamtiti; titl i dalje radi.
        }
    }
}
