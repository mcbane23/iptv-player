package com.bane23.iptvplayer.demo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.bane23.iptvplayer.data.prefs.SettingsStore
import com.bane23.iptvplayer.data.repo.PlaylistRepository
import com.bane23.iptvplayer.domain.PlaylistDraft
import com.bane23.iptvplayer.domain.PlaylistType
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Samo debug build: dodaje Xtream listu sa izmišljenim sadržajem, za snimke ekrana za Google Play
 * (workflow „Snimci za Play”). Lista dolazi sa lažnog servera koji CI pokreće pored emulatora;
 * aplikacija sama nema nikakav sadržaj. Poziva se samo preko adb-a (dozvola DUMP ima samo shell):
 *
 * adb shell am broadcast -n com.bane23.iptvplayer.dev/com.bane23.iptvplayer.demo.DemoSeedReceiver \
 *   --es server http://10.0.2.2:8080 --es username demo --es password demo
 */
@AndroidEntryPoint
class DemoSeedReceiver : BroadcastReceiver() {

    @Inject lateinit var repository: PlaylistRepository

    @Inject lateinit var settings: SettingsStore

    override fun onReceive(context: Context, intent: Intent) {
        val server = intent.getStringExtra("server") ?: return
        val username = intent.getStringExtra("username").orEmpty()
        val password = intent.getStringExtra("password").orEmpty()
        val name = intent.getStringExtra("name") ?: "Demo"
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                settings.setDisclaimerAccepted(true)
                if (intent.getBooleanExtra("merge", false)) settings.setRuleMergeSameName(true)
                val id = repository.addPlaylist(
                    PlaylistDraft(PlaylistType.XTREAM, name, server, username, password),
                )
                Log.i(TAG, "SEED OK $id")
            } catch (e: Exception) {
                Log.e(TAG, "SEED FAILED", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "GlowboxDemo"
    }
}
