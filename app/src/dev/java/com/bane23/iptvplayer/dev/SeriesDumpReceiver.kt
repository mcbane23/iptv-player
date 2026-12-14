package com.bane23.iptvplayer.dev

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.bane23.iptvplayer.data.crypto.PasswordCipher
import com.bane23.iptvplayer.data.db.AppDatabase
import com.bane23.iptvplayer.data.xtream.XtreamUrls
import com.bane23.iptvplayer.domain.PlaylistType
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Samo test verzija: za svaku Xtream listu upisuje u fajl šta provajder šalje (`get_series_info`) za serije
 * čiji naziv sadrži zadati tekst, da se na pravom uređaju vidi da li je pogrešna epizoda greška provajdera.
 * Poziva ga samo adb (dozvola DUMP):
 *
 *     adb shell am broadcast -n com.bane23.iptvplayer.dev/com.bane23.iptvplayer.dev.SeriesDumpReceiver --es name Traitors
 *
 * Fajlovi idu u /sdcard/Android/data/com.bane23.iptvplayer.dev/files/series-dump/: `index.txt` (lista, samo
 * host servera, i nađene serije) i `<lista>-<serija>.json` (odgovor provajdera). Korisničko ime i lozinka se
 * nigde ne upisuju; ako ih odgovor sadrži, zamenjuju se sa `***`.
 */
class SeriesDumpReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun database(): AppDatabase
        fun passwordCipher(): PasswordCipher
        fun okHttpClient(): OkHttpClient
    }

    override fun onReceive(context: Context, intent: Intent) {
        val query = intent.getStringExtra("name")?.takeIf { it.isNotBlank() } ?: return
        val result = goAsync()
        Thread {
            try {
                dump(context, query)
            } catch (e: Exception) {
                Log.w(TAG, "SERIESDUMP greška", e)
            } finally {
                result.finish()
            }
        }.start()
    }

    private fun dump(context: Context, query: String) {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Dependencies::class.java)
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "series-dump")
        dir.deleteRecursively()
        dir.mkdirs()
        val index = StringBuilder()
        val playlists = runBlocking { deps.database().playlistDao().getAll() }
        val db = deps.database().openHelper.readableDatabase
        for (playlist in playlists) {
            val server = XtreamUrls.normalizeServer(playlist.source)
            index.append("LISTA ${playlist.id} \"${playlist.name}\" ${playlist.type} host=${server?.host}:${server?.port}\n")
            if (playlist.type != PlaylistType.XTREAM || server == null) continue
            val username = playlist.username ?: continue
            val password = try {
                deps.passwordCipher().decrypt(playlist.passwordEncrypted ?: continue)
            } catch (e: Exception) {
                index.append("  lozinka nečitljiva\n")
                continue
            }
            val matches = ArrayList<Long>()
            db.query(
                "SELECT itemId, kind, name, tmdbId, year, categoryId FROM vod_items WHERE playlistId = ? AND name LIKE ? ORDER BY kind, name",
                arrayOf<Any>(playlist.id, "%$query%"),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val kind = cursor.getString(1)
                    index.append(
                        "  $kind id=${cursor.getLong(0)} \"${cursor.getString(2)}\" tmdb=${cursor.getString(3)} " +
                            "godina=${cursor.getInt(4)} kategorija=${cursor.getString(5)}\n",
                    )
                    // Spisak serija je u tabeli pod „series” ili zamenskim mestom „series…” (vidi VodCatalogStore.slot).
                    if (kind.startsWith("series", ignoreCase = true) && cursor.getLong(0) !in matches) matches += cursor.getLong(0)
                }
            }
            for (seriesId in matches) {
                val url = XtreamUrls.playerApi(server, username, password, XtreamUrls.ACTION_SERIES_INFO) + "&series_id=$seriesId"
                val request = Request.Builder().url(url).apply { playlist.userAgent?.let { header("User-Agent", it) } }.build()
                val body = try {
                    deps.okHttpClient().newCall(request).execute().use { response ->
                        "HTTP ${response.code}\n" + (response.body?.string() ?: "")
                    }
                } catch (e: Exception) {
                    "GREŠKA ${e.javaClass.simpleName}: ${e.message}"
                }
                val masked = listOf(password, username).filter { it.length >= 4 }.fold(body) { text, secret -> text.replace(secret, "***") }
                File(dir, "${playlist.id}-$seriesId.json").writeText(masked)
                index.append("  -> ${playlist.id}-$seriesId.json ${masked.length} B\n")
            }
        }
        File(dir, "index.txt").writeText(index.toString())
        Log.i(TAG, "SERIESDUMP ${dir.absolutePath}")
    }

    private companion object {
        const val TAG = "GlowboxSeriesDump"
    }
}
