package com.bane23.iptvplayer.data.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.bane23.iptvplayer.data.prefs.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import android.annotation.SuppressLint
import androidx.profileinstaller.DeviceProfileWriter
import androidx.profileinstaller.ProfileInstaller
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Samo test verzija (Glowbox Dev, build „dev” i „debug”): verzija sa Google Play-a se ažurira preko Play-a
 * i ovog koda nema (vidi app/src/play).
 *
 * Proverava javni repo za noviji build, preuzima APK i predaje ga sistemskom instaleru.
 * Android uvek traži potvrdu „Instaliraj”, osim kad je ova aplikacija već instalirala samu sebe
 * (Android 12+), tada ažuriranje može da prođe i bez dodira.
 */
@Singleton
class AppUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val settings: SettingsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Ova verzija sama proverava i instalira ažuriranja (verzija sa Play-a nema tu mogućnost). */
    val enabled: Boolean = true

    private var job: Job? = null

    /** Poslednja instalacija je išla sa profilom koda (vidi [dexMetadata]). */
    @Volatile private var installedWithProfile = false
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private var checkedOnStart = false

    private val apkFile: File get() = File(File(context.cacheDir, "update"), "update.apk")

    val installedVersionName: String
        get() = runCatching { packageInfo().versionName }.getOrNull().orEmpty()

    val installedVersionCode: Long
        get() = runCatching { PackageInfoCompat.getLongVersionCode(packageInfo()) }.getOrDefault(Long.MAX_VALUE)

    @Suppress("DEPRECATION")
    private fun packageInfo() = context.packageManager.getPackageInfo(context.packageName, 0)

    /** Tiha provera pri startu, jednom po pokretanju. Greške se ne prikazuju. */
    fun checkOnStart() {
        if (checkedOnStart) return
        checkedOnStart = true
        // Ostatak prethodnog ažuriranja više ne treba.
        scope.launch { apkFile.parentFile?.deleteRecursively() }
        // Aplikacija je već otvorena, pa zaostala beleška o ponovnom otvaranju više ne treba.
        UpdateRelaunch.clear(context)
        check(userInitiated = false)
    }

    fun check(userInitiated: Boolean) {
        if (job?.isActive == true) return
        job = scope.launch { runCheck(userInitiated) }
    }

    private suspend fun runCheck(userInitiated: Boolean) {
        if (userInitiated) _state.value = UpdateState.Checking
        val manifest = runCatching { fetchManifest() }.getOrNull()
        currentCoroutineContext().ensureActive()
        _state.value = when {
            manifest == null -> if (userInitiated) UpdateState.Failed(UpdateError.NETWORK) else UpdateState.Idle
            UpdateManifestParser.isNewer(manifest, installedVersionCode) -> UpdateState.Available(manifest)
            userInitiated -> UpdateState.UpToDate
            else -> UpdateState.Idle
        }
    }

    /** Korisnik je odbio ili zatvorio poruku. Preuzimanje u toku se prekida. */
    fun dismiss() {
        job?.cancel()
        _state.value = UpdateState.Idle
    }

    fun downloadAndInstall() {
        val manifest = when (val s = _state.value) {
            is UpdateState.Available -> s.manifest
            is UpdateState.NeedsPermission -> s.manifest
            else -> return
        }
        if (job?.isActive == true) return
        job = scope.launch {
            val file = apkFile
            if (!file.exists() || !hashMatches(file, manifest)) {
                _state.value = UpdateState.Downloading(manifest, null)
                val ok = try {
                    download(manifest, file)
                } catch (e: CancellationException) {
                    // Korisnik je otkazao preuzimanje: nedovršen fajl se briše, a greška se ne prikazuje.
                    file.delete()
                    throw e
                } catch (_: Exception) {
                    false
                }
                if (!ok) {
                    file.delete()
                    _state.value = UpdateState.Failed(UpdateError.NETWORK)
                    return@launch
                }
                if (!hashMatches(file, manifest)) {
                    file.delete()
                    _state.value = UpdateState.Failed(UpdateError.BAD_FILE)
                    return@launch
                }
            }
            if (!canInstall()) {
                _state.value = UpdateState.NeedsPermission(manifest)
                return@launch
            }
            _state.value = UpdateState.Installing(manifest)
            runCatching { install(file) }.onFailure { onInstallFailed() }
        }
    }

    /** Da li će se aplikacija posle ažuriranja sama ponovo otvoriti (vidi [UpdateRelaunch]). */
    val reopensAfterUpdate: Flow<Boolean> =
        settings.reopenAfterUpdate.map { it && UpdateRelaunch.canReopen(context) }

    /** Da li je korisnik dozvolio instaliranje aplikacija iz ove aplikacije (Android 8+). */
    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Sistemski instaler je odbio ili je korisnik otkazao. */
    fun onInstallFailed() {
        // Ako je instaler odbio profil koda, isti APK se odmah instalira ponovo bez njega, i profil se
        // na ovom uređaju više ne šalje: ažuriranje nikad ne sme da zapne zbog ubrzanja.
        if (installedWithProfile) {
            installedWithProfile = false
            prefs.edit().putBoolean(KEY_NO_PROFILE, true).apply()
            val file = apkFile
            if (file.exists()) {
                scope.launch { runCatching { install(file) }.onFailure { onInstallFailed() } }
                return
            }
        }
        UpdateRelaunch.clear(context)
        _state.value = UpdateState.Failed(UpdateError.INSTALL)
    }

    /** Korisnik je odustao na ekranu potvrde: nudi se ponovo, APK je već preuzet. */
    fun onInstallCancelled() {
        UpdateRelaunch.clear(context)
        val s = _state.value
        if (s is UpdateState.Installing) _state.value = UpdateState.Available(s.manifest)
    }

    private fun fetchManifest(): UpdateManifest? {
        val request = Request.Builder()
            .url(UpdateSource.manifestUrl())
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return UpdateManifestParser.parse(response.body.string())
        }
    }

    private suspend fun download(manifest: UpdateManifest, file: File): Boolean {
        file.parentFile?.mkdirs()
        val request = Request.Builder().url(UpdateSource.apkUrl(manifest)).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return false
            val body = response.body
            val total = body.contentLength()
            var done = 0L
            var lastStep = -1
            body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val step = (done * 100 / total).toInt()
                            if (step != lastStep) {
                                lastStep = step
                                _state.value = UpdateState.Downloading(manifest, step / 100f)
                            }
                        }
                    }
                }
            }
        }
        return true
    }

    private fun hashMatches(file: File, manifest: UpdateManifest): Boolean {
        val expected = manifest.sha256 ?: return file.length() > 0
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == expected
    }

    /**
     * Pravi „dex metadata” (.dm) iz profila koji build stavlja u APK (assets/dexopt), kao Play: zip sa
     * `primary.prof` (i `primary.profm`). Null kad APK nema profil (debug build) ili prevođenje ne uspe.
     *
     * Android 9-11 čita profil iz APK-a takav kakav je. Android 12+ traži drugi zapis (verzija 015), inače
     * ga instaler prihvati ali ne iskoristi (na TV-u: „verify”, a ne „speed-profile”); taj zapis pravi isti
     * kod biblioteke profileinstaller koji to radi pri prvom pokretanju, ovde nad novim APK-om.
     */
    private fun dexMetadata(apk: File): ByteArray? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val prof = transcodedProfile(apk) ?: return null
            return dmZip(listOf("primary.prof" to prof))
        }
        return ZipFile(apk).use { zip ->
            val prof = zip.getEntry(DEXOPT_PROFILE) ?: return null
            val profm = zip.getEntry(DEXOPT_PROFILE_META)
            dmZip(
                listOfNotNull(
                    "primary.prof" to zip.getInputStream(prof).use { it.readBytes() },
                    profm?.let { entry -> "primary.profm" to zip.getInputStream(entry).use { it.readBytes() } },
                ),
            )
        }
    }

    /** Profil iz [apk] u zapisu ovog uređaja; null kad ga APK nema ili uređaj taj zapis ne podržava. */
    @SuppressLint("RestrictedApi")
    private fun transcodedProfile(apk: File): ByteArray? {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val info = pm.getPackageArchiveInfo(apk.path, 0)?.applicationInfo ?: return null
        info.sourceDir = apk.path
        info.publicSourceDir = apk.path
        val assets = pm.getResourcesForApplication(info).assets
        val out = File(apk.parentFile, "update.prof")
        out.delete()
        out.createNewFile()
        try {
            val ok = AtomicBoolean(true)
            val callback = object : ProfileInstaller.DiagnosticsCallback {
                override fun onDiagnosticReceived(code: Int, data: Any?) = Unit
                override fun onResultReceived(code: Int, data: Any?) {
                    // Greške su kodovi 3-9 (nepodržan zapis, profil ne postoji, ne može da se pročita...).
                    if (code in ProfileInstaller.RESULT_UNSUPPORTED_ART_VERSION..ProfileInstaller.RESULT_META_FILE_REQUIRED_BUT_NOT_FOUND) {
                        ok.set(false)
                    }
                }
            }
            val writer = DeviceProfileWriter(
                assets, { it.run() }, callback, "base.apk",
                PROFILE_ASSET, PROFILE_META_ASSET, out,
            )
            if (!writer.deviceAllowsProfileInstallerAotWrites()) return null
            if (!writer.read().transcodeIfNeeded().write() || !ok.get()) return null
            return out.readBytes().takeIf { it.isNotEmpty() }
        } finally {
            out.delete()
        }
    }

    /** Zip bez sažimanja, kao .dm koji pravi Android alat (profgen). */
    private fun dmZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { dm ->
            for ((name, bytes) in entries) {
                val crc = CRC32().apply { update(bytes) }
                dm.putNextEntry(
                    ZipEntry(name).apply {
                        method = ZipEntry.STORED
                        size = bytes.size.toLong()
                        compressedSize = bytes.size.toLong()
                        this.crc = crc.value
                    },
                )
                dm.write(bytes)
                dm.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun install(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Kad je ova aplikacija već instalirala samu sebe, sistem može da preskoči potvrdu.
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            file.inputStream().use { input ->
                session.openWrite("app.apk", 0, file.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            // Uz APK ide i profil koda (kao kod instalacije sa Play-a): Android tada prevede aplikaciju već
            // pri instalaciji, pa nova verzija od prvog pokretanja radi punom brzinom. Bez njega se prevodi
            // tek kad uređaj neko vreme miruje, a do tada je na slabom TV-u osetno sporija.
            installedWithProfile = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !prefs.getBoolean(KEY_NO_PROFILE, false)) {
                runCatching { dexMetadata(file) }.getOrNull()?.let { dm ->
                    installedWithProfile = true
                    session.openWrite("app.dm", 0, dm.size.toLong()).use { output ->
                        output.write(dm)
                        session.fsync(output)
                    }
                }
            }
            val intent = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
            // Sistem dopisuje status u intent, zato mora biti promenljiv (intent je eksplicitan).
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            // Nova verzija po ovoj belešci zna da treba da se sama ponovo otvori.
            UpdateRelaunch.mark(context)
            session.commit(pending.intentSender)
        }
    }

    private companion object {
        const val DEXOPT_PROFILE = "assets/dexopt/baseline.prof"
        const val DEXOPT_PROFILE_META = "assets/dexopt/baseline.profm"
        const val PROFILE_ASSET = "dexopt/baseline.prof"
        const val PROFILE_META_ASSET = "dexopt/baseline.profm"
        const val PREFS = "app-updater"
        const val KEY_NO_PROFILE = "no-profile"
    }
}
