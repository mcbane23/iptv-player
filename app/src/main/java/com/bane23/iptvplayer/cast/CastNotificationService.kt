package com.bane23.iptvplayer.cast

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.bane23.iptvplayer.MainActivity
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.ui.common.AppLocale
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Obaveštenje na telefonu dok se sadržaj pušta na ovu aplikaciju na TV-u (i dok je pauziran); za
 * Chromecast Android prikazuje svoje: naziv, uređaj,
 * pauza, premotavanje za filmove i prekid veze, i na zaključanom ekranu. Dodir otvara daljinski.
 * Servis drži aplikaciju živom, pa veza, daljinski i pamćenje pozicije rade i kad se ne vidi.
 * Pokreće ga [CastHub] kad na TV ode sadržaj; gasi se sam kad sadržaja ili veze više nema.
 */
@AndroidEntryPoint
class CastNotificationService : Service() {
    @Inject lateinit var hub: CastHub

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private var foreground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        com.bane23.iptvplayer.data.diag.BackgroundLog.add(this, "SERVIS obaveštenje za TV pokrenut")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, getString(R.string.cast_notification_channel), NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        session = MediaSession(this, "cast").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = setPlaying(true)

                    override fun onPause() = setPlaying(false)

                    override fun onStop() = hub.stop()

                    override fun onSeekTo(pos: Long) = hub.seekTo(pos)

                    override fun onFastForward() = hub.seekBy(SEEK_MS)

                    override fun onRewind() = hub.seekBy(-SEEK_MS)
                },
            )
        }
        scope.launch {
            // Obaveštenje se osvežava samo kad se promeni ono što prikazuje, ne svake sekunde.
            combine(hub.state, hub.showNotification) { state, show -> if (show) View.of(state) else null }
                .distinctUntilChanged()
                .collect { view ->
                    if (view == null) {
                        if (foreground) shutdown()
                    } else {
                        publish(view)
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(View.of(hub.state.value)), type)
            foreground = true
        } catch (_: IllegalStateException) {
            // Sistem ne dozvoljava servis iz pozadine: TV pušta i dalje, samo bez obaveštenja.
            stopSelf()
            return START_NOT_STICKY
        } catch (_: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_TOGGLE -> hub.togglePlayPause()
            ACTION_BACK -> hub.seekBy(-SEEK_MS)
            ACTION_FORWARD -> hub.seekBy(SEEK_MS)
            ACTION_STOP -> hub.stop()
        }
        if (!hub.showNotification.value) shutdown()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        com.bane23.iptvplayer.data.diag.BackgroundLog.add(this, "SERVIS obaveštenje za TV ugašen")
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }

    private fun setPlaying(playing: Boolean) {
        if (hub.state.value.playing != playing) hub.togglePlayPause()
    }

    private fun shutdown() {
        session?.isActive = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        stopSelf()
    }

    private fun publish(view: View) {
        session?.apply {
            setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, view.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, getString(R.string.cast_playing_on, view.device))
                    .build(),
            )
            var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
            if (!view.live) actions = actions or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
            setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(
                        if (view.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                        if (view.playing) 1f else 0f,
                    )
                    .build(),
            )
            isActive = true
        }
        if (foreground) getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(view))
    }

    private fun notification(view: View?): Notification {
        val immutable = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val launch = (packageManager.getLaunchIntentForPackage(packageName) ?: Intent(this, MainActivity::class.java))
            .putExtra(EXTRA_OPEN_REMOTE, true)
        val open = PendingIntent.getActivity(this, REQUEST_OPEN, launch, immutable)
        val playing = view?.playing == true
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder
            .setSmallIcon(R.drawable.ic_notif_play)
            .setContentTitle(view?.title?.takeIf { it.isNotBlank() } ?: getString(R.string.app_name))
            .setContentText(getString(R.string.cast_playing_on, view?.device.orEmpty()))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        val compact = mutableListOf<Int>()
        var index = 0
        if (view?.live == false) {
            builder.addAction(action(R.drawable.ic_notif_rewind, getString(R.string.cast_notification_back), ACTION_BACK, 1))
            index++
        }
        builder.addAction(
            action(
                if (playing) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
                getString(if (playing) R.string.player_pause else R.string.player_play),
                ACTION_TOGGLE,
                2,
            ),
        )
        compact += index++
        if (view?.live == false) {
            builder.addAction(action(R.drawable.ic_notif_forward, getString(R.string.cast_notification_forward), ACTION_FORWARD, 3))
            index++
        }
        builder.addAction(action(R.drawable.ic_notif_stop, getString(R.string.cast_disconnect), ACTION_STOP, 4))
        compact += index
        val style = Notification.MediaStyle().setShowActionsInCompactView(*compact.toIntArray())
        session?.let { style.setMediaSession(it.sessionToken) }
        return builder.setStyle(style).build()
    }

    private fun action(icon: Int, label: String, action: String, requestCode: Int): Notification.Action {
        val intent = PendingIntent.getService(
            this,
            requestCode,
            Intent(this, CastNotificationService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, intent).build()
    }

    /** Ono što obaveštenje prikazuje; null kad na TV-u nema sadržaja (ili veze). */
    private data class View(val title: String, val device: String, val playing: Boolean, val live: Boolean) {
        companion object {
            fun of(state: CastState): View? {
                val device = state.deviceName ?: return null
                val media = state.media ?: return null
                return View(media.title, device, state.playing || state.buffering, media.live)
            }
        }
    }

    companion object {
        /** Dodir na obaveštenje: aplikacija otvara daljinski. */
        const val EXTRA_OPEN_REMOTE = "com.bane23.iptvplayer.cast.OPEN_REMOTE"

        private const val CHANNEL_ID = "cast_playback"
        private const val NOTIFICATION_ID = 43
        private const val REQUEST_OPEN = 10
        private const val ACTION_TOGGLE = "com.bane23.iptvplayer.cast.TOGGLE"
        private const val ACTION_BACK = "com.bane23.iptvplayer.cast.BACK"
        private const val ACTION_FORWARD = "com.bane23.iptvplayer.cast.FORWARD"
        private const val ACTION_STOP = "com.bane23.iptvplayer.cast.STOP"
        private const val SEEK_MS = 10_000L

        /** Pokreće obaveštenje; zove se dok je aplikacija u prvom planu (kad se sadržaj pošalje). */
        fun start(context: Context) {
            try {
                androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, CastNotificationService::class.java))
            } catch (_: IllegalStateException) {
                // aplikacija nije u prvom planu; obaveštenja nema, TV pušta i dalje
            } catch (_: SecurityException) {
                // isto
            }
        }
    }
}
