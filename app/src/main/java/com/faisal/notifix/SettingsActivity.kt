package com.faisal.notifix

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.Executors

/**
 * In-module settings UI for Notifix.
 *
 * Uses libxposed RemotePreferences when XposedService is bound, and falls back
 * to Settings.Global (via su) + local SharedPreferences so controls are always usable.
 */
class SettingsActivity : Activity() {

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var remotePrefs: SharedPreferences? = null
    private lateinit var localPrefs: SharedPreferences

    private lateinit var statusText: TextView
    private lateinit var dualSbSwitch: Switch
    private lateinit var heightLabel: TextView
    private lateinit var heightSeek: SeekBar
    private lateinit var maxIconsLabel: TextView
    private lateinit var maxIconsSeek: SeekBar
    private lateinit var sortSwitch: Switch
    private lateinit var headsUpSwitch: Switch

    private var suppressListeners = false

    private val serviceListener = object : XposedServiceHelper.OnServiceListener {
        override fun onServiceBind(service: XposedService) {
            runOnUiThread {
                remotePrefs = service.getRemotePreferences(NotifixPrefs.PREFS_GROUP)
                statusText.text = "LSPosed Service: Connected (${service.frameworkName} ${service.frameworkVersion})"
                syncLocalToRemote()
                loadValues()
            }
        }

        override fun onServiceDied(service: XposedService) {
            runOnUiThread {
                remotePrefs = null
                statusText.text = "LSPosed Service: Disconnected (using root Settings.Global fallback)"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        localPrefs = getSharedPreferences(NotifixPrefs.PREFS_GROUP, MODE_PRIVATE)

        val pad = dp(16)
        val root = ScrollView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            fitsSystemWindows = true
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(container)

        val title = TextView(this).apply {
            text = "Notifix Settings"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTypeface(typeface, Typeface.BOLD)
        }
        container.addView(title)

        statusText = TextView(this).apply {
            text = "Mode: Local + Root Settings.Global (waiting for LSPosed Service...)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, dp(12))
        }
        container.addView(statusText)

        container.addView(sectionHeader("Dual Status Bar"))

        dualSbSwitch = Switch(this).apply {
            text = "Enable Dual Status Bar"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, isChecked ->
                if (!suppressListeners) {
                    saveBool(NotifixPrefs.KEY_DUAL_SB_ENABLED, NotifixPrefs.GLOBAL_DUAL_SB_ENABLED, isChecked)
                }
            }
        }
        container.addView(dualSbSwitch)

        heightLabel = TextView(this).apply {
            text = "Row 2 Height: ${NotifixPrefs.DEFAULT_DUAL_SB_HEIGHT_DP} dp"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, dp(8), 0, dp(4))
        }
        container.addView(heightLabel)

        heightSeek = SeekBar(this).apply {
            max = NotifixPrefs.MAX_DUAL_SB_HEIGHT_DP - NotifixPrefs.MIN_DUAL_SB_HEIGHT_DP
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val dpVal = NotifixPrefs.MIN_DUAL_SB_HEIGHT_DP + progress
                    heightLabel.text = "Row 2 Height: $dpVal dp"
                    if (fromUser && !suppressListeners) {
                        saveInt(NotifixPrefs.KEY_DUAL_SB_HEIGHT_DP, NotifixPrefs.GLOBAL_DUAL_SB_HEIGHT_DP, dpVal)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        container.addView(heightSeek)

        maxIconsLabel = TextView(this).apply {
            text = "Max Notification Icons (Row 2): ${NotifixPrefs.DEFAULT_DUAL_SB_MAX_ICONS}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, dp(12), 0, dp(4))
        }
        container.addView(maxIconsLabel)

        maxIconsSeek = SeekBar(this).apply {
            max = NotifixPrefs.MAX_DUAL_SB_MAX_ICONS - NotifixPrefs.MIN_DUAL_SB_MAX_ICONS
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val count = NotifixPrefs.MIN_DUAL_SB_MAX_ICONS + progress
                    maxIconsLabel.text = "Max Notification Icons (Row 2): $count"
                    if (fromUser && !suppressListeners) {
                        saveInt(NotifixPrefs.KEY_DUAL_SB_MAX_ICONS, NotifixPrefs.GLOBAL_DUAL_SB_MAX_ICONS, count)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        container.addView(maxIconsSeek)

        container.addView(sectionHeader("Notification Behavior"))

        sortSwitch = Switch(this).apply {
            text = "Sort Notifications Newest First (One Section)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, isChecked ->
                if (!suppressListeners) {
                    saveBool(NotifixPrefs.KEY_SORT_ENABLED, NotifixPrefs.GLOBAL_SORT_ENABLED, isChecked)
                }
            }
        }
        container.addView(sortSwitch)

        headsUpSwitch = Switch(this).apply {
            text = "Heads-Up Newest Notification Only"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, isChecked ->
                if (!suppressListeners) {
                    saveBool(
                        NotifixPrefs.KEY_HEADS_UP_NEWEST_ENABLED,
                        NotifixPrefs.GLOBAL_HEADS_UP_NEWEST_ENABLED,
                        isChecked
                    )
                }
            }
        }
        container.addView(headsUpSwitch)

        val restartBtn = Button(this).apply {
            text = "Apply & Restart SystemUI"
            setOnClickListener {
                restartSystemUi()
            }
        }
        val btnLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(16)
        }
        container.addView(restartBtn, btnLp)

        val note = TextView(this).apply {
            text = "Dual Status Bar changes apply after restarting SystemUI. " +
                "Sort changes apply after rebooting or restarting SystemUI.\n" +
                "Emergency kill-switch: adb shell touch /data/local/tmp/dual_status_bar_disabled"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.START
            setPadding(0, dp(16), 0, 0)
        }
        container.addView(note)

        setContentView(root)
        loadValues()

        try {
            XposedServiceHelper.registerListener(serviceListener)
        } catch (_: Throwable) {
            statusText.text = "Mode: Local + Root Settings.Global"
        }
    }

    private fun sectionHeader(title: String): TextView {
        return TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        }
    }

    private fun saveBool(prefKey: String, globalKey: String, value: Boolean) {
        localPrefs.edit().putBoolean(prefKey, value).apply()
        remotePrefs?.edit()?.putBoolean(prefKey, value)?.apply()
        val intVal = if (value) 1 else 0
        ioExecutor.execute {
            runRootCmd("settings put global $globalKey $intVal")
        }
    }

    private fun saveInt(prefKey: String, globalKey: String, value: Int) {
        localPrefs.edit().putInt(prefKey, value).apply()
        remotePrefs?.edit()?.putInt(prefKey, value)?.apply()
        ioExecutor.execute {
            runRootCmd("settings put global $globalKey $value")
        }
    }

    private fun syncLocalToRemote() {
        val rp = remotePrefs ?: return
        val editor = rp.edit()
        if (!rp.contains(NotifixPrefs.KEY_DUAL_SB_ENABLED)) {
            editor.putBoolean(
                NotifixPrefs.KEY_DUAL_SB_ENABLED,
                NotifixPrefs.isDualStatusBarEnabled(localPrefs, this)
            )
        }
        if (!rp.contains(NotifixPrefs.KEY_DUAL_SB_HEIGHT_DP)) {
            editor.putInt(
                NotifixPrefs.KEY_DUAL_SB_HEIGHT_DP,
                NotifixPrefs.getDualStatusBarHeightDp(localPrefs, this)
            )
        }
        if (!rp.contains(NotifixPrefs.KEY_DUAL_SB_MAX_ICONS)) {
            editor.putInt(
                NotifixPrefs.KEY_DUAL_SB_MAX_ICONS,
                NotifixPrefs.getDualStatusBarMaxIcons(localPrefs, this)
            )
        }
        if (!rp.contains(NotifixPrefs.KEY_SORT_ENABLED)) {
            editor.putBoolean(
                NotifixPrefs.KEY_SORT_ENABLED,
                NotifixPrefs.isSortEnabled(localPrefs, this)
            )
        }
        if (!rp.contains(NotifixPrefs.KEY_HEADS_UP_NEWEST_ENABLED)) {
            editor.putBoolean(
                NotifixPrefs.KEY_HEADS_UP_NEWEST_ENABLED,
                NotifixPrefs.isHeadsUpNewestEnabled(localPrefs, this)
            )
        }
        editor.apply()
    }

    private fun loadValues() {
        suppressListeners = true
        try {
            val prefs = remotePrefs ?: localPrefs
            dualSbSwitch.isChecked = NotifixPrefs.isDualStatusBarEnabled(prefs, this)
            val heightDp = NotifixPrefs.getDualStatusBarHeightDp(prefs, this)
            heightSeek.progress = heightDp - NotifixPrefs.MIN_DUAL_SB_HEIGHT_DP
            heightLabel.text = "Row 2 Height: $heightDp dp"
            val maxIcons = NotifixPrefs.getDualStatusBarMaxIcons(prefs, this)
            maxIconsSeek.progress = maxIcons - NotifixPrefs.MIN_DUAL_SB_MAX_ICONS
            maxIconsLabel.text = "Max Notification Icons (Row 2): $maxIcons"
            sortSwitch.isChecked = NotifixPrefs.isSortEnabled(prefs, this)
            headsUpSwitch.isChecked = NotifixPrefs.isHeadsUpNewestEnabled(prefs, this)
        } finally {
            suppressListeners = false
        }
    }

    private fun restartSystemUi() {
        ioExecutor.execute {
            val ok = runRootCmd("killall com.android.systemui")
            runOnUiThread {
                val msg = if (ok) "Restarting SystemUI..." else "Root permission needed to restart SystemUI"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun runRootCmd(cmd: String): Boolean {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            proc.waitFor() == 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
