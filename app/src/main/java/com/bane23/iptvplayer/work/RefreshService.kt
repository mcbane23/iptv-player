package com.bane23.iptvplayer.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bane23.iptvplayer.R
import com.bane23.iptvplayer.data.diag.BackgroundLog
import com.bane23.iptvplayer.ui.common.AppLocale
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Telefon: osvežavanje započeto pri otvaranju aplikacije ([StartupRefresh]) sme da se završi i kad aplikacija
 * ode u pozadinu, ali jednom, bez stalnog prekidanja i ponovnog početka (Bane, 25. 12. 2026). Bez ovog servisa
 * Android zamrzne aplikaciju čim nije na ekranu, pa skidanje stoji. Gasi se čim osvežavanje završi.
 */
@AndroidEntryPoint
class RefreshService : Service() {

    @Inject
    lateinit var refresh: StartupRefresh

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var foreground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        BackgroundLog.add(this, "SERVIS osvežavanje pokrenut")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, getString(R.string.refresh_channel), NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        scope.launch {
            refresh.state.collect { state ->
                if (!foreground) return@collect
                if (state !is StartupRefresh.State.Running) finish()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
            foreground = true
        } catch (_: Exception) {
            // Sistem ne dozvoljava servis: osvežavanje teče dok je aplikacija na ekranu, kao do sada.
            stopSelf()
            return START_NOT_STICKY
        }
        if (refresh.state.value !is StartupRefresh.State.Running) finish()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        BackgroundLog.add(this, "SERVIS osvežavanje ugašen")
        scope.cancel()
        super.onDestroy()
    }

    private fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        stopSelf()
    }

    private fun notification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_play)
            .setContentTitle(getString(R.string.refresh_notification))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

    companion object {
        private const val CHANNEL_ID = "startup_refresh"
        private const val NOTIFICATION_ID = 47

        /** Zove se dok je aplikacija na ekranu (tada sistem dozvoljava servis). */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, RefreshService::class.java))
            } catch (_: Exception) {
                // aplikacija nije u prvom planu; osvežavanje teče dok je na ekranu
            }
        }
    }
}
