package com.faisal.notifix

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import java.io.File

/**
 * Shared preference keys and safe reader for Notifix settings.
 *
 * Reads from libxposed RemotePreferences when available, and falls back to
 * Settings.Global (written via root if XposedService is not bound) so
 * in-app controls always work on rooted devices.
 */
object NotifixPrefs {
    const val PREFS_GROUP = "notifix_prefs"

    const val KEY_DUAL_SB_ENABLED = "dual_sb_enabled"
    const val KEY_DUAL_SB_HEIGHT_DP = "dual_sb_height_dp"
    const val KEY_DUAL_SB_MAX_ICONS = "dual_sb_max_icons"
    const val KEY_SORT_ENABLED = "sort_enabled"
    const val KEY_HEADS_UP_NEWEST_ENABLED = "heads_up_newest_enabled"

    const val GLOBAL_DUAL_SB_ENABLED = "notifix_dual_sb_enabled"
    const val GLOBAL_DUAL_SB_HEIGHT_DP = "notifix_dual_sb_height_dp"
    const val GLOBAL_DUAL_SB_MAX_ICONS = "notifix_dual_sb_max_icons"
    const val GLOBAL_SORT_ENABLED = "notifix_sort_enabled"
    const val GLOBAL_HEADS_UP_NEWEST_ENABLED = "notifix_heads_up_newest_enabled"

    const val DEFAULT_DUAL_SB_ENABLED = true
    const val DEFAULT_DUAL_SB_HEIGHT_DP = 24
    const val MIN_DUAL_SB_HEIGHT_DP = 16
    const val MAX_DUAL_SB_HEIGHT_DP = 40
    const val DEFAULT_DUAL_SB_MAX_ICONS = 20
    const val MIN_DUAL_SB_MAX_ICONS = 4
    const val MAX_DUAL_SB_MAX_ICONS = 30

    private const val KILL_SWITCH_PATH = "/data/local/tmp/dual_status_bar_disabled"

    fun isKillSwitchActive(): Boolean {
        return try {
            File(KILL_SWITCH_PATH).exists()
        } catch (_: Throwable) {
            false
        }
    }

    fun isDualStatusBarEnabled(prefs: SharedPreferences?, context: Context? = null): Boolean {
        if (isKillSwitchActive()) return false
        if (prefs != null && prefs.contains(KEY_DUAL_SB_ENABLED)) {
            return try {
                prefs.getBoolean(KEY_DUAL_SB_ENABLED, DEFAULT_DUAL_SB_ENABLED)
            } catch (_: Throwable) {
                DEFAULT_DUAL_SB_ENABLED
            }
        }
        return readGlobalBool(context?.contentResolver, GLOBAL_DUAL_SB_ENABLED, DEFAULT_DUAL_SB_ENABLED)
    }

    fun getDualStatusBarHeightDp(prefs: SharedPreferences?, context: Context? = null): Int {
        if (prefs != null && prefs.contains(KEY_DUAL_SB_HEIGHT_DP)) {
            return try {
                prefs.getInt(KEY_DUAL_SB_HEIGHT_DP, DEFAULT_DUAL_SB_HEIGHT_DP)
                    .coerceIn(MIN_DUAL_SB_HEIGHT_DP, MAX_DUAL_SB_HEIGHT_DP)
            } catch (_: Throwable) {
                DEFAULT_DUAL_SB_HEIGHT_DP
            }
        }
        return readGlobalInt(
            context?.contentResolver,
            GLOBAL_DUAL_SB_HEIGHT_DP,
            DEFAULT_DUAL_SB_HEIGHT_DP
        ).coerceIn(MIN_DUAL_SB_HEIGHT_DP, MAX_DUAL_SB_HEIGHT_DP)
    }

    fun getDualStatusBarMaxIcons(prefs: SharedPreferences?, context: Context? = null): Int {
        if (prefs != null && prefs.contains(KEY_DUAL_SB_MAX_ICONS)) {
            return try {
                prefs.getInt(KEY_DUAL_SB_MAX_ICONS, DEFAULT_DUAL_SB_MAX_ICONS)
                    .coerceIn(MIN_DUAL_SB_MAX_ICONS, MAX_DUAL_SB_MAX_ICONS)
            } catch (_: Throwable) {
                DEFAULT_DUAL_SB_MAX_ICONS
            }
        }
        return readGlobalInt(
            context?.contentResolver,
            GLOBAL_DUAL_SB_MAX_ICONS,
            DEFAULT_DUAL_SB_MAX_ICONS
        ).coerceIn(MIN_DUAL_SB_MAX_ICONS, MAX_DUAL_SB_MAX_ICONS)
    }

    fun isSortEnabled(prefs: SharedPreferences?, context: Context? = null): Boolean {
        if (prefs != null && prefs.contains(KEY_SORT_ENABLED)) {
            return try {
                prefs.getBoolean(KEY_SORT_ENABLED, true)
            } catch (_: Throwable) {
                true
            }
        }
        return readGlobalBool(context?.contentResolver, GLOBAL_SORT_ENABLED, true)
    }

    fun isHeadsUpNewestEnabled(prefs: SharedPreferences?, context: Context? = null): Boolean {
        if (prefs != null && prefs.contains(KEY_HEADS_UP_NEWEST_ENABLED)) {
            return try {
                prefs.getBoolean(KEY_HEADS_UP_NEWEST_ENABLED, true)
            } catch (_: Throwable) {
                true
            }
        }
        return readGlobalBool(context?.contentResolver, GLOBAL_HEADS_UP_NEWEST_ENABLED, true)
    }

    private fun readGlobalBool(cr: ContentResolver?, key: String, default: Boolean): Boolean {
        if (cr == null) return default
        return try {
            val v = Settings.Global.getInt(cr, key, if (default) 1 else 0)
            v != 0
        } catch (_: Throwable) {
            default
        }
    }

    private fun readGlobalInt(cr: ContentResolver?, key: String, default: Int): Int {
        if (cr == null) return default
        return try {
            Settings.Global.getInt(cr, key, default)
        } catch (_: Throwable) {
            default
        }
    }
}
