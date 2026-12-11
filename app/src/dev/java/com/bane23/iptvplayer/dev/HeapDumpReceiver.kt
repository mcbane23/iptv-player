package com.bane23.iptvplayer.dev

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Debug
import android.util.Log
import java.io.File

/**
 * Samo test verzija: snimak Java memorije na zahtev preko adb-a, da se na pravom uređaju vidi šta zauzima
 * memoriju (test verzija nije debuggable, pa `am dumpheap` ne radi). Poziva ga samo adb (dozvola DUMP):
 *
 *     adb shell am broadcast -n com.bane23.iptvplayer.dev/com.bane23.iptvplayer.dev.HeapDumpReceiver
 *
 * Snimak ide u /sdcard/Android/data/com.bane23.iptvplayer.dev/files/heap.hprof.
 */
class HeapDumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        Thread {
            try {
                val dir = context.getExternalFilesDir(null) ?: context.filesDir
                val file = File(dir, "heap.hprof")
                file.delete()
                Debug.dumpHprofData(file.absolutePath)
                Log.i(TAG, "HEAPDUMP ${file.absolutePath} ${file.length()}")
            } catch (e: Exception) {
                Log.w(TAG, "HEAPDUMP greška", e)
            } finally {
                result.finish()
            }
        }.start()
    }

    private companion object {
        const val TAG = "GlowboxHeap"
    }
}
