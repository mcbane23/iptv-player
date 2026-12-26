package com.bane23.iptvplayer.data.diag

import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Samo test verzija (Glowbox Dev): kratak dnevnik onoga što aplikacija radi kad nije na ekranu (Bane, 22. 12.
 * 2026: telefon je javljao veliku potrošnju baterije i mobilnih podataka u pozadini). Beleži pokretanje
 * procesa, odlazak u pozadinu i povratak, poslove u pozadini (trajanje, ishod, preuzeto) i servise sa
 * obaveštenjem. Uz svaki red ide ukupno primljeno i poslato od pokretanja telefona, pa se vidi i potrošnja
 * između dva reda. Zvanično izdanje ne beleži ništa.
 */
object BackgroundLog {
    private const val FILE_NAME = "pozadina.log"
    private const val MAX_LINES = 600
    private const val KEEP_LINES = 400
    private const val MB = 1024.0 * 1024.0

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "background-log").apply { isDaemon = true } }
    private val time = SimpleDateFormat("dd.MM. HH:mm:ss", Locale.US)

    @Volatile
    private var file: File? = null

    /** Plejeri koji nisu oslobođeni; u pozadini bi trebalo da ih nema (osim puštanja u pozadini i radija). */
    val openPlayers = java.util.concurrent.atomic.AtomicInteger()

    /** Uključen samo u test verziji (paket .dev). */
    fun enabled(context: Context): Boolean = context.packageName.endsWith(".dev")

    /** Pokretanje procesa; prati i odlazak aplikacije sa ekrana i povratak. */
    fun start(application: Application) {
        if (!enabled(application)) return
        file = File(application.filesDir, FILE_NAME)
        NetUsage.enabled = true
        val version = try {
            @Suppress("DEPRECATION")
            application.packageManager.getPackageInfo(application.packageName, 0).versionCode
        } catch (_: Exception) {
            0
        }
        add(application, "PROCES pokrenut, verzija $version")
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                private var started = 0

                override fun onActivityStarted(activity: Activity) {
                    if (started++ == 0) add(application, "EKRAN aplikacija vidljiva")
                }

                override fun onActivityStopped(activity: Activity) {
                    if (--started == 0) add(application, "EKRAN aplikacija u pozadini, otvorenih plejera ${openPlayers.get()}")
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    /** Upisuje red sa vremenom, mrežom, punjenjem, ekranom i ukupnim saobraćajem aplikacije. */
    fun add(context: Context, event: String) {
        val target = file ?: return
        val app = context.applicationContext
        // Šta je aplikacija preuzela od prethodnog reda, po vrsti (vidi NetUsage).
        val usage = NetUsage.takeSummary()?.let { " | preuzeto od prošlog reda: $it" }.orEmpty()
        val line = "${time.format(Date())} | $event | ${state(app)}$usage"
        writer.execute {
            try {
                target.appendText(line + "\n")
                val lines = target.readLines()
                if (lines.size > MAX_LINES) target.writeText(lines.takeLast(KEEP_LINES).joinToString("\n", postfix = "\n"))
            } catch (_: Exception) {
                // dnevnik nije bitan za rad aplikacije
            }
        }
    }

    /**
     * Posao u pozadini [name]: beleži početak i kraj, trajanje, ishod i koliko je preuzeto i poslato za to vreme.
     * Prekid od strane sistema (npr. posle 10 minuta ili kad nestane mreže) se vidi kao „prekinut”.
     */
    suspend fun <T> track(context: Context, name: String, attempt: Int, stopReason: () -> Int?, block: suspend () -> T): T {
        if (file == null) return block()
        val startMs = android.os.SystemClock.elapsedRealtime()
        val rx = rxBytes()
        val tx = txBytes()
        add(context, "POSAO $name počeo (pokušaj ${attempt + 1})")
        var outcome = "prekinut"
        try {
            val result = block()
            outcome = result.toString()
            return result
        } catch (e: kotlinx.coroutines.CancellationException) {
            outcome = "prekinut" + (stopReason()?.let { " (razlog $it)" } ?: "")
            throw e
        } catch (e: Exception) {
            outcome = "greška ${e.javaClass.simpleName}"
            throw e
        } finally {
            val seconds = (android.os.SystemClock.elapsedRealtime() - startMs) / 1000
            val down = (rxBytes() - rx) / MB
            val up = (txBytes() - tx) / MB
            add(context, "POSAO $name kraj: $outcome, ${seconds}s, preuzeto %.1f MB, poslato %.1f MB".format(Locale.US, down, up))
        }
    }

    /** Ceo dnevnik, najnoviji redovi na vrhu; prazan kad nema ničeg. */
    fun text(context: Context): String {
        val target = file ?: File(context.filesDir, FILE_NAME)
        return try {
            if (target.exists()) target.readLines().asReversed().joinToString("\n") else ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun rxBytes(): Long = TrafficStats.getUidRxBytes(Process.myUid()).coerceAtLeast(0)

    private fun txBytes(): Long = TrafficStats.getUidTxBytes(Process.myUid()).coerceAtLeast(0)

    private fun state(context: Context): String {
        val network = try {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            val caps = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
            when {
                caps == null -> "bez mreže"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "kabl"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobilni"
                else -> "druga mreža"
            }
        } catch (_: Exception) {
            "?"
        }
        val battery = context.getSystemService(BatteryManager::class.java)
        val level = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val plugged = battery?.isCharging == true
        val screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        val total = (rxBytes() + txBytes()) / MB
        return "$network, baterija $level%${if (plugged) " (puni se)" else ""}, ekran ${if (screenOn) "uključen" else "ugašen"}, " +
            "ukupno %.0f MB".format(Locale.US, total)
    }
}
