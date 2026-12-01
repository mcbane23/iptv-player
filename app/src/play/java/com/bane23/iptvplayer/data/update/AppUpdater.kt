package com.bane23.iptvplayer.data.update

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Verzija sa Google Play-a (build „release”): ažurira je Play, pa aplikacija sama ništa ne proverava,
 * ne preuzima i ne instalira. Play pravila to i zabranjuju, zato ovde nema ni koda ni dozvola za to.
 * Isti oblik kao prava klasa u app/src/updater, da ekrani rade bez izmena; [enabled] skriva redove.
 */
@Singleton
class AppUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val state: StateFlow<UpdateState> = MutableStateFlow<UpdateState>(UpdateState.Idle).asStateFlow()

    val enabled: Boolean = false

    val installedVersionName: String
        get() = runCatching { packageInfo().versionName }.getOrNull().orEmpty()

    val installedVersionCode: Long
        get() = runCatching { PackageInfoCompat.getLongVersionCode(packageInfo()) }.getOrDefault(Long.MAX_VALUE)

    @Suppress("DEPRECATION")
    private fun packageInfo() = context.packageManager.getPackageInfo(context.packageName, 0)

    val reopensAfterUpdate: Flow<Boolean> = flowOf(false)

    fun checkOnStart() = Unit
    fun check(@Suppress("UNUSED_PARAMETER") userInitiated: Boolean) = Unit
    fun dismiss() = Unit
    fun downloadAndInstall() = Unit
    fun canInstall(): Boolean = false
    fun onInstallFailed() = Unit
    fun onInstallCancelled() = Unit
}
