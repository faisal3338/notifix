package com.faisal.notifix

import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.faisal.notifix.hooks.DualStatusBarHook
import com.faisal.notifix.hooks.HeadsUpNewestOnlyHook
import com.faisal.notifix.hooks.SystemServerSortHook
import com.faisal.notifix.hooks.SystemUiSortHook
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

/**
 * Notifix LSPosed/Vector module (libxposed API 101/102) for Android 16.
 *
 * Combines:
 * 1. Chronological notification sorting (newest first, one section, ongoing/media/FGS pinned)
 *    across system_server (RankingHelper) and SystemUI (ShadeListBuilder).
 * 2. Heads-Up Newest Only (HeadsUpCoordinator) so group updates show only the newest child
 *    notification as a compact heads-up card instead of expanding the entire group summary.
 * 3. Dual Status Bar (StatusBarWindowControllerImpl, PhoneStatusBarView, CollapsedStatusBarFragment)
 *    adding a dedicated second row below the system status bar for notification icons.
 */
class NotifixModule : XposedModule() {

    companion object {
        private const val TAG = "Notifix"
        private const val PKG_ANDROID = "android"
        private const val PKG_SYSTEMUI = "com.android.systemui"
        private const val DEBUG = true
    }

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        logInfo(
            TAG,
            "Module loaded in process=${param.processName}, framework=$frameworkName ($frameworkVersion), " +
                "sdk=${Build.VERSION.SDK_INT}, build=${Build.DISPLAY}"
        )
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage) return

        val prefs = safeRemotePreferences()
        when (param.packageName) {
            PKG_ANDROID -> {
                if (NotifixPrefs.isSortEnabled(prefs)) {
                    SystemServerSortHook.init(this, param.classLoader)
                }
            }
            PKG_SYSTEMUI -> {
                if (NotifixPrefs.isSortEnabled(prefs)) {
                    SystemUiSortHook.init(this, param.classLoader)
                }
                if (NotifixPrefs.isHeadsUpNewestEnabled(prefs)) {
                    HeadsUpNewestOnlyHook.init(this, param.classLoader)
                }
                DualStatusBarHook.init(this, param.classLoader, prefs)
            }
        }
    }

    internal fun safeRemotePreferences(): SharedPreferences? {
        return try {
            getRemotePreferences(NotifixPrefs.PREFS_GROUP)
        } catch (t: Throwable) {
            logWarn(TAG, "getRemotePreferences failed, using defaults: ${t.message}")
            null
        }
    }

    internal fun logDebug(tag: String, msg: String) {
        if (DEBUG) {
            log(Log.DEBUG, tag, msg)
        }
    }

    internal fun logInfo(tag: String, msg: String) {
        log(Log.INFO, tag, msg)
    }

    internal fun logWarn(tag: String, msg: String) {
        log(Log.WARN, tag, msg)
    }

    internal fun logError(tag: String, msg: String, t: Throwable? = null) {
        if (t != null) {
            log(Log.ERROR, tag, msg, t)
        } else {
            log(Log.ERROR, tag, msg)
        }
    }
}
