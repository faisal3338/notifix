package com.faisal.notifix

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import java.io.File

/**
 * Shared preference keys and safe reader for Notifix settings.
 *
 * SystemUI reads the applied dual-bar values first. Vector may retain older
 * preferences while its settings service is disconnected.
 */
object NotifixPrefs {
    const val PREFS_GROUP = "notifix_prefs"

    const val KEY_DUAL_SB_ENABLED = "dual_sb_enabled"
    const val KEY_DUAL_SB_HEIGHT_DP = "dual_sb_height_dp"
    const val KEY_DUAL_SB_MAX_ICONS = "dual_sb_max_icons"
    const val KEY_DUAL_SB_ICON_SCALE_PCT = "dual_sb_icon_scale_pct"
    const val KEY_DUAL_SB_ICON_SPACING_DP = "dual_sb_icon_spacing_dp"
    const val KEY_ROW1_TOP_GAP_REDUCE_DP = "dual_sb_row1_top_reduce_dp"
    const val KEY_ROW1_ROW2_GAP_DP = "dual_sb_row1_row2_gap_dp"
    const val KEY_SORT_ENABLED = "sort_enabled"
    const val KEY_HEADS_UP_NEWEST_ENABLED = "heads_up_newest_enabled"

    const val GLOBAL_DUAL_SB_ENABLED = "notifix_dual_sb_enabled"
    const val GLOBAL_DUAL_SB_HEIGHT_DP = "notifix_dual_sb_height_dp"
    const val GLOBAL_DUAL_SB_MAX_ICONS = "notifix_dual_sb_max_icons"
    const val GLOBAL_DUAL_SB_ICON_SCALE_PCT = "notifix_dual_sb_icon_scale_pct"
    const val GLOBAL_DUAL_SB_ICON_SPACING_DP = "notifix_dual_sb_icon_spacing_dp"
    const val GLOBAL_ROW1_TOP_GAP_REDUCE_DP = "notifix_dual_sb_row1_top_reduce_dp"
    const val GLOBAL_ROW1_ROW2_GAP_DP = "notifix_dual_sb_row1_row2_gap_dp"
    const val GLOBAL_SORT_ENABLED = "notifix_sort_enabled"
    const val GLOBAL_HEADS_UP_NEWEST_ENABLED = "notifix_heads_up_newest_enabled"

    const val DEFAULT_DUAL_SB_ENABLED = true
    const val DEFAULT_DUAL_SB_HEIGHT_DP = 22
    const val MIN_DUAL_SB_HEIGHT_DP = 12
    const val MAX_DUAL_SB_HEIGHT_DP = 40
    const val DEFAULT_DUAL_SB_MAX_ICONS = 20
    const val MIN_DUAL_SB_MAX_ICONS = 4
    const val MAX_DUAL_SB_MAX_ICONS = 30
    const val DEFAULT_DUAL_SB_ICON_SCALE_PCT = 115
    const val MIN_DUAL_SB_ICON_SCALE_PCT = 60
    const val MAX_DUAL_SB_ICON_SCALE_PCT = 160
    const val DEFAULT_DUAL_SB_ICON_SPACING_DP = 3
    const val MIN_DUAL_SB_ICON_SPACING_DP = 0
    const val MAX_DUAL_SB_ICON_SPACING_DP = 12
    const val DEFAULT_ROW1_TOP_GAP_REDUCE_DP = 4
    const val MIN_ROW1_TOP_GAP_REDUCE_DP = 0
    const val MAX_ROW1_TOP_GAP_REDUCE_DP = 24
    const val DEFAULT_ROW1_ROW2_GAP_DP = 2
    const val MIN_ROW1_ROW2_GAP_DP = 0
    const val MAX_ROW1_ROW2_GAP_DP = 16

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
        return readBool(prefs, context, KEY_DUAL_SB_ENABLED, GLOBAL_DUAL_SB_ENABLED, DEFAULT_DUAL_SB_ENABLED)
    }

    fun getDualStatusBarHeightDp(prefs: SharedPreferences?, context: Context? = null): Int {
        return readInt(
            prefs, context, KEY_DUAL_SB_HEIGHT_DP, GLOBAL_DUAL_SB_HEIGHT_DP,
            DEFAULT_DUAL_SB_HEIGHT_DP, MIN_DUAL_SB_HEIGHT_DP, MAX_DUAL_SB_HEIGHT_DP
        )
    }

    fun getDualStatusBarMaxIcons(prefs: SharedPreferences?, context: Context? = null): Int {
        return readInt(
            prefs, context, KEY_DUAL_SB_MAX_ICONS, GLOBAL_DUAL_SB_MAX_ICONS,
            DEFAULT_DUAL_SB_MAX_ICONS, MIN_DUAL_SB_MAX_ICONS, MAX_DUAL_SB_MAX_ICONS
        )
    }

    fun getDualStatusBarIconScalePct(prefs: SharedPreferences?, context: Context? = null): Int {
        return readInt(
            prefs, context, KEY_DUAL_SB_ICON_SCALE_PCT, GLOBAL_DUAL_SB_ICON_SCALE_PCT,
            DEFAULT_DUAL_SB_ICON_SCALE_PCT, MIN_DUAL_SB_ICON_SCALE_PCT, MAX_DUAL_SB_ICON_SCALE_PCT
        )
    }

    fun getDualStatusBarIconSpacingDp(prefs: SharedPreferences?, context: Context? = null): Int {
        return readInt(
            prefs, context, KEY_DUAL_SB_ICON_SPACING_DP, GLOBAL_DUAL_SB_ICON_SPACING_DP,
            DEFAULT_DUAL_SB_ICON_SPACING_DP, MIN_DUAL_SB_ICON_SPACING_DP, MAX_DUAL_SB_ICON_SPACING_DP
        )
    }

    fun getRow1TopGapReduceDp(prefs: SharedPreferences?, context: Context? = null): Int {
        return readInt(
            prefs, context, KEY_ROW1_TOP_GAP_REDUCE_DP, GLOBAL_ROW1_TOP_GAP_REDUCE_DP,
            DEFAULT_ROW1_TOP_GAP_REDUCE_DP, MIN_ROW1_TOP_GAP_REDUCE_DP, MAX_ROW1_TOP_GAP_REDUCE_DP
        )
    }

    fun getRow1Row2GapDp(prefs: SharedPreferences?, context: Context? = null): Int {
        return readInt(
            prefs, context, KEY_ROW1_ROW2_GAP_DP, GLOBAL_ROW1_ROW2_GAP_DP,
            DEFAULT_ROW1_ROW2_GAP_DP, MIN_ROW1_ROW2_GAP_DP, MAX_ROW1_ROW2_GAP_DP
        )
    }

    fun isSortEnabled(prefs: SharedPreferences?, context: Context? = null): Boolean {
        return readBool(prefs, context, KEY_SORT_ENABLED, GLOBAL_SORT_ENABLED, true)
    }

    fun isHeadsUpNewestEnabled(prefs: SharedPreferences?, context: Context? = null): Boolean {
        return readBool(prefs, context, KEY_HEADS_UP_NEWEST_ENABLED, GLOBAL_HEADS_UP_NEWEST_ENABLED, true)
    }

    internal fun currentAppContext(): Context? {
        return try {
            val atClass = Class.forName("android.app.ActivityThread")
            atClass.getDeclaredMethod("currentApplication").invoke(null) as? Context
        } catch (_: Throwable) {
            null
        }
    }

    private fun appliedBarValue(context: Context?, key: String): Int? {
        if (context?.packageName != "com.android.systemui" || !key.startsWith("notifix_dual_sb_")) return null
        return runCatching {
            Settings.Global.getString(context.contentResolver, key)?.toIntOrNull()
        }.getOrNull()
    }

    private fun readBool(
        prefs: SharedPreferences?,
        context: Context?,
        prefKey: String,
        globalKey: String,
        default: Boolean
    ): Boolean {
        appliedBarValue(context, globalKey)?.let { if (it == 0 || it == 1) return it == 1 }
        if (prefs != null && prefs.contains(prefKey)) {
            return try {
                prefs.getBoolean(prefKey, default)
            } catch (_: Throwable) {
                default
            }
        }
        return readGlobalBool(context?.contentResolver, globalKey, default)
    }

    private fun readInt(
        prefs: SharedPreferences?,
        context: Context?,
        prefKey: String,
        globalKey: String,
        default: Int,
        min: Int,
        max: Int
    ): Int {
        appliedBarValue(context, globalKey)?.let { return it.coerceIn(min, max) }
        if (prefs != null && prefs.contains(prefKey)) {
            return try {
                prefs.getInt(prefKey, default).coerceIn(min, max)
            } catch (_: Throwable) {
                default
            }
        }
        return readGlobalInt(context?.contentResolver, globalKey, default).coerceIn(min, max)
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
