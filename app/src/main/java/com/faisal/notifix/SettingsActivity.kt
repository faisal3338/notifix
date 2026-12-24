package com.faisal.notifix

import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors
import com.google.android.material.divider.MaterialDivider
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.Executors

/**
 * Material You (Material 3 Dynamic Color) settings UI for Notifix.
 */
class SettingsActivity : AppCompatActivity() {

    private companion object {
        val ioExecutor = Executors.newSingleThreadExecutor()
    }

    private lateinit var preview: StatusPreview

    private fun refreshPreview() {
        val dual = dualSbSwitch.isChecked
        preview.update(dual, heightSlider.value.toInt(), maxIconsSlider.value.toInt(),
            iconScaleSlider.value.toInt(), iconSpacingSlider.value.toInt(),
            row1Row2GapSlider.value.toInt(), row1TopGapSlider.value.toInt())
        heightSlider.isEnabled = dual
        maxIconsSlider.isEnabled = dual
        row1TopGapSlider.isEnabled = dual
        row1Row2GapSlider.isEnabled = dual
        iconScaleSlider.isEnabled = dual
        iconSpacingSlider.isEnabled = dual
    }

    private var remotePrefs: SharedPreferences? = null
    private lateinit var localPrefs: SharedPreferences

    private lateinit var statusCard: MaterialCardView
    private lateinit var statusTitle: TextView
    private lateinit var statusSubtitle: TextView
    private lateinit var dualSbSwitch: MaterialSwitch
    private lateinit var heightBadge: TextView
    private lateinit var heightSlider: Slider
    private lateinit var row1Row2GapBadge: TextView
    private lateinit var row1Row2GapSlider: Slider
    private lateinit var row1TopGapBadge: TextView
    private lateinit var row1TopGapSlider: Slider
    private lateinit var maxIconsBadge: TextView
    private lateinit var maxIconsSlider: Slider
    private lateinit var iconScaleBadge: TextView
    private lateinit var iconScaleSlider: Slider
    private lateinit var iconSpacingBadge: TextView
    private lateinit var iconSpacingSlider: Slider
    private lateinit var sortSwitch: MaterialSwitch
    private lateinit var headsUpSwitch: MaterialSwitch

    private var suppressListeners = false

    private val serviceListener = object : XposedServiceHelper.OnServiceListener {
        override fun onServiceBind(service: XposedService) {
            runOnUiThread {
                remotePrefs = service.getRemotePreferences(NotifixPrefs.PREFS_GROUP)
                updateStatusBanner(
                    connected = true,
                    subtitle = "LSPosed Service Connected • ${service.frameworkName} ${service.frameworkVersion}"
                )
                syncLocalToRemote()
                loadValues()
            }
        }

        override fun onServiceDied(service: XposedService) {
            runOnUiThread {
                remotePrefs = null
                updateStatusBanner(
                    connected = false,
                    subtitle = "LSPosed Service Disconnected • Using root fallback"
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        localPrefs = getSharedPreferences(NotifixPrefs.PREFS_GROUP, MODE_PRIVATE)

        val colorSurface = attrColor(com.google.android.material.R.attr.colorSurface)
        val colorOnSurface = attrColor(com.google.android.material.R.attr.colorOnSurface)
        val colorOnSurfaceVariant = attrColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
        val colorSurfaceContainer = attrColor(com.google.android.material.R.attr.colorSurfaceContainerLow)
        val colorOutlineVariant = attrColor(com.google.android.material.R.attr.colorOutlineVariant)
        val colorPrimary = attrColor(androidx.appcompat.R.attr.colorPrimary)
        val colorSecondaryContainer = attrColor(com.google.android.material.R.attr.colorSecondaryContainer)
        val colorOnSecondaryContainer = attrColor(com.google.android.material.R.attr.colorOnSecondaryContainer)

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colorSurface)
        }
        val root = NestedScrollView(this).apply {
            setBackgroundColor(colorSurface)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            clipToPadding = false
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        root.addView(container)

        ViewCompat.setOnApplyWindowInsetsListener(screen) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        // Top Header Card
        statusCard = MaterialCardView(this).apply {
            radius = dp(24).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(colorSurfaceContainer)
        }
        val statusInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        statusTitle = TextView(this).apply {
            text = "Notifix"
            setTextColor(colorOnSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        statusSubtitle = TextView(this).apply {
            text = "Connecting to LSPosed Service..."
            setTextColor(colorOnSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, 0)
        }
        statusInner.addView(statusTitle)
        statusInner.addView(statusSubtitle)
        statusCard.addView(statusInner)
        container.addView(statusCard, cardLp(bottomMargin = dp(16)))

        // Section: Dual Status Bar
        container.addView(sectionLabel("Dual Status Bar", colorPrimary))

        val dualCard = createSectionCard(colorSurfaceContainer, colorOutlineVariant)
        val dualContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(16))
        }
        dualCard.addView(dualContent)

        dualSbSwitch = createSwitchRow(
            parent = dualContent,
            title = "Enable Dual Status Bar",
            subtitle = "Row 1 system icons • Row 2 full-width notifications",
            titleColor = colorOnSurface,
            subtitleColor = colorOnSurfaceVariant
        ) { isChecked ->
            if (!suppressListeners) {
                refreshPreview()
                saveBool(NotifixPrefs.KEY_DUAL_SB_ENABLED, NotifixPrefs.GLOBAL_DUAL_SB_ENABLED, isChecked)
            }
        }

        dualContent.addView(createDivider(colorOutlineVariant))

        preview = StatusPreview(this)
        screen.addView(preview, LinearLayout.LayoutParams(-1, dp(140)).apply {
            setMargins(dp(16), dp(8), dp(16), dp(6))
        })
        screen.addView(root, LinearLayout.LayoutParams(-1, 0, 1f))

        val heightPair = createSliderRow(
            parent = dualContent,
            title = "Row 2 Base Height",
            min = NotifixPrefs.MIN_DUAL_SB_HEIGHT_DP.toFloat(),
            max = NotifixPrefs.MAX_DUAL_SB_HEIGHT_DP.toFloat(),
            initial = NotifixPrefs.DEFAULT_DUAL_SB_HEIGHT_DP.toFloat(),
            titleColor = colorOnSurface,
            badgeBg = colorSecondaryContainer,
            badgeFg = colorOnSecondaryContainer,
            formatBadge = { "${it.toInt()} dp" }
        ) { value ->
            if (!suppressListeners) {
                saveInt(NotifixPrefs.KEY_DUAL_SB_HEIGHT_DP, NotifixPrefs.GLOBAL_DUAL_SB_HEIGHT_DP, value.toInt())
            }
        }
        heightBadge = heightPair.first
        heightSlider = heightPair.second

        dualContent.addView(createDivider(colorOutlineVariant))

        val row1Row2GapPair = createSliderRow(
            parent = dualContent,
            title = "Row 1 → Row 2 Gap",
            min = NotifixPrefs.MIN_ROW1_ROW2_GAP_DP.toFloat(),
            max = NotifixPrefs.MAX_ROW1_ROW2_GAP_DP.toFloat(),
            initial = NotifixPrefs.DEFAULT_ROW1_ROW2_GAP_DP.toFloat(),
            titleColor = colorOnSurface,
            badgeBg = colorSecondaryContainer,
            badgeFg = colorOnSecondaryContainer,
            formatBadge = { "${it.toInt()} dp" }
        ) { value ->
            if (!suppressListeners) {
                saveInt(NotifixPrefs.KEY_ROW1_ROW2_GAP_DP, NotifixPrefs.GLOBAL_ROW1_ROW2_GAP_DP, value.toInt())
            }
        }
        row1Row2GapBadge = row1Row2GapPair.first
        row1Row2GapSlider = row1Row2GapPair.second

        dualContent.addView(createDivider(colorOutlineVariant))

        val row1TopGapPair = createSliderRow(
            parent = dualContent,
            title = "Row 1 Top Offset",
            min = NotifixPrefs.MIN_ROW1_TOP_GAP_REDUCE_DP.toFloat(),
            max = NotifixPrefs.MAX_ROW1_TOP_GAP_REDUCE_DP.toFloat(),
            initial = NotifixPrefs.DEFAULT_ROW1_TOP_GAP_REDUCE_DP.toFloat(),
            titleColor = colorOnSurface,
            badgeBg = colorSecondaryContainer,
            badgeFg = colorOnSecondaryContainer,
            formatBadge = { "-${it.toInt()} dp" }
        ) { value ->
            if (!suppressListeners) {
                saveInt(
                    NotifixPrefs.KEY_ROW1_TOP_GAP_REDUCE_DP,
                    NotifixPrefs.GLOBAL_ROW1_TOP_GAP_REDUCE_DP,
                    value.toInt()
                )
            }
        }
        row1TopGapBadge = row1TopGapPair.first
        row1TopGapSlider = row1TopGapPair.second

        dualContent.addView(createDivider(colorOutlineVariant))

        val iconScalePair = createSliderRow(
            parent = dualContent,
            title = "Notification Icon Size",
            min = NotifixPrefs.MIN_DUAL_SB_ICON_SCALE_PCT.toFloat(),
            max = NotifixPrefs.MAX_DUAL_SB_ICON_SCALE_PCT.toFloat(),
            initial = NotifixPrefs.DEFAULT_DUAL_SB_ICON_SCALE_PCT.toFloat(),
            titleColor = colorOnSurface,
            badgeBg = colorSecondaryContainer,
            badgeFg = colorOnSecondaryContainer,
            formatBadge = { "${it.toInt()}%" }
        ) { value ->
            if (!suppressListeners) {
                saveInt(
                    NotifixPrefs.KEY_DUAL_SB_ICON_SCALE_PCT,
                    NotifixPrefs.GLOBAL_DUAL_SB_ICON_SCALE_PCT,
                    value.toInt()
                )
            }
        }
        iconScaleBadge = iconScalePair.first
        iconScaleSlider = iconScalePair.second

        dualContent.addView(createDivider(colorOutlineVariant))

        val iconSpacingPair = createSliderRow(
            parent = dualContent,
            title = "Icon Spacing",
            min = NotifixPrefs.MIN_DUAL_SB_ICON_SPACING_DP.toFloat(),
            max = NotifixPrefs.MAX_DUAL_SB_ICON_SPACING_DP.toFloat(),
            initial = NotifixPrefs.DEFAULT_DUAL_SB_ICON_SPACING_DP.toFloat(),
            titleColor = colorOnSurface,
            badgeBg = colorSecondaryContainer,
            badgeFg = colorOnSecondaryContainer,
            formatBadge = { "${it.toInt()} dp" }
        ) { value ->
            if (!suppressListeners) {
                saveInt(
                    NotifixPrefs.KEY_DUAL_SB_ICON_SPACING_DP,
                    NotifixPrefs.GLOBAL_DUAL_SB_ICON_SPACING_DP,
                    value.toInt()
                )
            }
        }
        iconSpacingBadge = iconSpacingPair.first
        iconSpacingSlider = iconSpacingPair.second

        dualContent.addView(createDivider(colorOutlineVariant))

        val maxIconsPair = createSliderRow(
            parent = dualContent,
            title = "Max Notification Icons",
            min = NotifixPrefs.MIN_DUAL_SB_MAX_ICONS.toFloat(),
            max = NotifixPrefs.MAX_DUAL_SB_MAX_ICONS.toFloat(),
            initial = NotifixPrefs.DEFAULT_DUAL_SB_MAX_ICONS.toFloat(),
            titleColor = colorOnSurface,
            badgeBg = colorSecondaryContainer,
            badgeFg = colorOnSecondaryContainer,
            formatBadge = { "${it.toInt()}" }
        ) { value ->
            if (!suppressListeners) {
                saveInt(NotifixPrefs.KEY_DUAL_SB_MAX_ICONS, NotifixPrefs.GLOBAL_DUAL_SB_MAX_ICONS, value.toInt())
            }
        }
        maxIconsBadge = maxIconsPair.first
        maxIconsSlider = maxIconsPair.second

        container.addView(dualCard, cardLp(bottomMargin = dp(16)))

        // Section: Notification Behavior
        container.addView(sectionLabel("Notification Behavior", colorPrimary))

        val notifCard = createSectionCard(colorSurfaceContainer, colorOutlineVariant)
        val notifContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        notifCard.addView(notifContent)

        sortSwitch = createSwitchRow(
            parent = notifContent,
            title = "Sort Newest First",
            subtitle = "Single chronological section with ongoing/media pinned",
            titleColor = colorOnSurface,
            subtitleColor = colorOnSurfaceVariant
        ) { isChecked ->
            if (!suppressListeners) {
                saveBool(NotifixPrefs.KEY_SORT_ENABLED, NotifixPrefs.GLOBAL_SORT_ENABLED, isChecked)
            }
        }

        notifContent.addView(createDivider(colorOutlineVariant))

        headsUpSwitch = createSwitchRow(
            parent = notifContent,
            title = "Heads-Up Newest Only",
            subtitle = "Show only the newest child notification in group popups",
            titleColor = colorOnSurface,
            subtitleColor = colorOnSurfaceVariant
        ) { isChecked ->
            if (!suppressListeners) {
                saveBool(
                    NotifixPrefs.KEY_HEADS_UP_NEWEST_ENABLED,
                    NotifixPrefs.GLOBAL_HEADS_UP_NEWEST_ENABLED,
                    isChecked
                )
            }
        }

        container.addView(notifCard, cardLp(bottomMargin = dp(20)))

        // Primary Apply Button
        val restartBtn = MaterialButton(this).apply {
            text = "Apply & Restart SystemUI"
            cornerRadius = dp(24)
            minimumHeight = dp(52)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setOnClickListener { restartSystemUi() }
        }
        container.addView(
            restartBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val note = TextView(this).apply {
            text = "Live Apply · Release a slider to update the portrait status bar. Restart after enabling the module or if changes do not appear. " +
                "Sort changes apply after rebooting or restarting SystemUI.\n" +
                "Kill-switch: adb shell touch /data/local/tmp/dual_status_bar_disabled"
            setTextColor(colorOnSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(4), dp(14), dp(4), 0)
        }
        container.addView(note)

        setContentView(screen)
        loadValues()

        try {
            XposedServiceHelper.registerListener(serviceListener)
        } catch (_: Throwable) {
            updateStatusBanner(false, "Local + Root Settings.Global mode")
        }
    }

    private fun updateStatusBanner(connected: Boolean, subtitle: String) {
        val bgAttr = if (connected) {
            com.google.android.material.R.attr.colorPrimaryContainer
        } else {
            com.google.android.material.R.attr.colorSurfaceVariant
        }
        val fgAttr = if (connected) {
            com.google.android.material.R.attr.colorOnPrimaryContainer
        } else {
            com.google.android.material.R.attr.colorOnSurfaceVariant
        }
        statusCard.setCardBackgroundColor(attrColor(bgAttr))
        val fg = attrColor(fgAttr)
        statusTitle.setTextColor(fg)
        statusSubtitle.setTextColor(fg)
        statusSubtitle.alpha = 0.85f
        statusSubtitle.text = subtitle
    }

    private fun createSectionCard(bgColor: Int, strokeColor: Int): MaterialCardView {
        return MaterialCardView(this).apply {
            radius = dp(24).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            setStrokeColor(ColorStateList.valueOf(strokeColor))
            setCardBackgroundColor(bgColor)
        }
    }

    private fun sectionLabel(title: String, color: Int): TextView {
        return TextView(this).apply {
            text = title
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(8), 0, dp(8), dp(8))
        }
    }

    private fun createDivider(color: Int): View {
        return MaterialDivider(this).apply {
            dividerColor = color
            alpha = 0.5f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(10)
            }
        }
    }

    private fun createSwitchRow(
        parent: LinearLayout,
        title: String,
        subtitle: String,
        titleColor: Int,
        subtitleColor: Int,
        onChanged: (Boolean) -> Unit
    ): MaterialSwitch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            }
        }
        textCol.addView(TextView(this).apply {
            text = title
            setTextColor(titleColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        textCol.addView(TextView(this).apply {
            text = subtitle
            setTextColor(subtitleColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(2), 0, 0)
        })
        val sw = MaterialSwitch(this).apply {
            setOnCheckedChangeListener { _, checked -> onChanged(checked) }
        }
        row.addView(textCol)
        row.addView(sw)
        parent.addView(row)
        return sw
    }

    private fun createSliderRow(
        parent: LinearLayout,
        title: String,
        min: Float,
        max: Float,
        initial: Float,
        titleColor: Int,
        badgeBg: Int,
        badgeFg: Int,
        formatBadge: (Float) -> String,
        onChanged: (Float) -> Unit
    ): Pair<TextView, Slider> {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(2))
        }
        val titleTv = TextView(this).apply {
            text = title
            setTextColor(titleColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val badgeCard = MaterialCardView(this).apply {
            radius = dp(12).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(badgeBg)
        }
        val badgeTv = TextView(this).apply {
            text = formatBadge(initial)
            setTextColor(badgeFg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        badgeCard.addView(badgeTv)
        header.addView(titleTv)
        header.addView(badgeCard)
        parent.addView(header)

        val slider = Slider(this).apply {
            valueFrom = min
            valueTo = max
            stepSize = 1f
            value = initial
            var tracking = false
            addOnChangeListener { _, v, fromUser ->
                badgeTv.text = formatBadge(v)
                if (fromUser) {
                    refreshPreview()
                    if (!tracking) onChanged(v)
                }
            }
            addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) { tracking = true }
                override fun onStopTrackingTouch(slider: Slider) {
                    tracking = false
                    onChanged(slider.value)
                }
            })

        }
        parent.addView(slider)
        return badgeTv to slider
    }

    private fun cardLp(bottomMargin: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            this.bottomMargin = bottomMargin
        }
    }

    private fun attrColor(attr: Int): Int {
        return MaterialColors.getColor(this, attr, 0)
    }

    private fun saveBool(prefKey: String, globalKey: String, value: Boolean) {
        val remote = remotePrefs
        localPrefs.edit().putBoolean(prefKey, value)
            .putBoolean("pending_$prefKey", remote == null).apply()
        remote?.edit()?.putBoolean(prefKey, value)?.apply()
        val intVal = if (value) 1 else 0
        ioExecutor.execute {
            runRootCmd("settings put global $globalKey $intVal")
        }
    }

    private fun saveInt(prefKey: String, globalKey: String, value: Int) {
        val remote = remotePrefs
        localPrefs.edit().putInt(prefKey, value)
            .putBoolean("pending_$prefKey", remote == null).apply()
        remote?.edit()?.putInt(prefKey, value)?.apply()
        ioExecutor.execute {
            if (!runRootCmd("settings put global $globalKey $value")) {
                runOnUiThread {
                    Toast.makeText(this, "Live Apply needs root. Use Apply & Restart to retry.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun syncLocalToRemote() {
        val rp = remotePrefs ?: return
        val editor = rp.edit()
        val synced = localPrefs.edit()
        fun needsSync(key: String): Boolean {
            val pending = localPrefs.getBoolean("pending_$key", false)
            if (pending) synced.remove("pending_$key")
            return pending || !rp.contains(key)
        }
        if (needsSync(NotifixPrefs.KEY_DUAL_SB_ENABLED)) {
            editor.putBoolean(
                NotifixPrefs.KEY_DUAL_SB_ENABLED,
                NotifixPrefs.isDualStatusBarEnabled(localPrefs, this)
            )
        }
        if (needsSync(NotifixPrefs.KEY_DUAL_SB_HEIGHT_DP)) {
            editor.putInt(
                NotifixPrefs.KEY_DUAL_SB_HEIGHT_DP,
                NotifixPrefs.getDualStatusBarHeightDp(localPrefs, this)
            )
        }
        if (needsSync(NotifixPrefs.KEY_ROW1_ROW2_GAP_DP)) {
            editor.putInt(
                NotifixPrefs.KEY_ROW1_ROW2_GAP_DP,
                NotifixPrefs.getRow1Row2GapDp(localPrefs, this)
            )
        }
        if (needsSync(NotifixPrefs.KEY_ROW1_TOP_GAP_REDUCE_DP)) {
            editor.putInt(
                NotifixPrefs.KEY_ROW1_TOP_GAP_REDUCE_DP,
                NotifixPrefs.getRow1TopGapReduceDp(localPrefs, this)
            )
        }
        if (needsSync(NotifixPrefs.KEY_DUAL_SB_ICON_SCALE_PCT)) {
            editor.putInt(
                NotifixPrefs.KEY_DUAL_SB_ICON_SCALE_PCT,
                NotifixPrefs.getDualStatusBarIconScalePct(localPrefs, this)
            )
        }
        if (needsSync(NotifixPrefs.KEY_DUAL_SB_ICON_SPACING_DP)) {
            editor.putInt(
                NotifixPrefs.KEY_DUAL_SB_ICON_SPACING_DP,
                NotifixPrefs.getDualStatusBarIconSpacingDp(localPrefs, this)
            )
        }
        if (needsSync(NotifixPrefs.KEY_DUAL_SB_MAX_ICONS)) {
            editor.putInt(
                NotifixPrefs.KEY_DUAL_SB_MAX_ICONS,
                NotifixPrefs.getDualStatusBarMaxIcons(localPrefs, this)
            )
        }
        if (needsSync(NotifixPrefs.KEY_SORT_ENABLED)) {
            editor.putBoolean(
                NotifixPrefs.KEY_SORT_ENABLED,
                NotifixPrefs.isSortEnabled(localPrefs, this)
            )
        }
        if (needsSync(NotifixPrefs.KEY_HEADS_UP_NEWEST_ENABLED)) {
            editor.putBoolean(
                NotifixPrefs.KEY_HEADS_UP_NEWEST_ENABLED,
                NotifixPrefs.isHeadsUpNewestEnabled(localPrefs, this)
            )
        }
        editor.apply()
        synced.apply()
    }

    private fun loadValues() {
        suppressListeners = true
        try {
            val prefs = remotePrefs ?: localPrefs
            fun source(key: String) = if (localPrefs.contains(key)) localPrefs else prefs
            dualSbSwitch.isChecked = NotifixPrefs.isDualStatusBarEnabled(source(NotifixPrefs.KEY_DUAL_SB_ENABLED), this)
            val heightDp = NotifixPrefs.getDualStatusBarHeightDp(source(NotifixPrefs.KEY_DUAL_SB_HEIGHT_DP), this)
            heightSlider.value = heightDp.toFloat()
            heightBadge.text = "$heightDp dp"
            val row1Row2GapDp = NotifixPrefs.getRow1Row2GapDp(source(NotifixPrefs.KEY_ROW1_ROW2_GAP_DP), this)
            row1Row2GapSlider.value = row1Row2GapDp.toFloat()
            row1Row2GapBadge.text = "$row1Row2GapDp dp"
            val row1TopGapDp = NotifixPrefs.getRow1TopGapReduceDp(source(NotifixPrefs.KEY_ROW1_TOP_GAP_REDUCE_DP), this)
            row1TopGapSlider.value = row1TopGapDp.toFloat()
            row1TopGapBadge.text = "-$row1TopGapDp dp"
            val iconScalePct = NotifixPrefs.getDualStatusBarIconScalePct(source(NotifixPrefs.KEY_DUAL_SB_ICON_SCALE_PCT), this)
            iconScaleSlider.value = iconScalePct.toFloat()
            iconScaleBadge.text = "$iconScalePct%"
            val iconSpacingDp = NotifixPrefs.getDualStatusBarIconSpacingDp(source(NotifixPrefs.KEY_DUAL_SB_ICON_SPACING_DP), this)
            iconSpacingSlider.value = iconSpacingDp.toFloat()
            iconSpacingBadge.text = "$iconSpacingDp dp"
            val maxIcons = NotifixPrefs.getDualStatusBarMaxIcons(source(NotifixPrefs.KEY_DUAL_SB_MAX_ICONS), this)
            maxIconsSlider.value = maxIcons.toFloat()
            maxIconsBadge.text = "$maxIcons"
            sortSwitch.isChecked = NotifixPrefs.isSortEnabled(prefs, this)
            headsUpSwitch.isChecked = NotifixPrefs.isHeadsUpNewestEnabled(prefs, this)
        } finally {
            suppressListeners = false
            refreshPreview()
        }
    }

    private fun restartSystemUi() {
        val values = with(NotifixPrefs) {
            mapOf(
                GLOBAL_DUAL_SB_ENABLED to if (dualSbSwitch.isChecked) 1 else 0,
                GLOBAL_DUAL_SB_HEIGHT_DP to heightSlider.value.toInt(),
                GLOBAL_DUAL_SB_MAX_ICONS to maxIconsSlider.value.toInt(),
                GLOBAL_DUAL_SB_ICON_SCALE_PCT to iconScaleSlider.value.toInt(),
                GLOBAL_DUAL_SB_ICON_SPACING_DP to iconSpacingSlider.value.toInt(),
                GLOBAL_ROW1_TOP_GAP_REDUCE_DP to row1TopGapSlider.value.toInt(),
                GLOBAL_ROW1_ROW2_GAP_DP to row1Row2GapSlider.value.toInt()
            )
        }
        // Only fixed keys and integer slider values enter the command.
        val verify = values.entries.joinToString(" && ") { (key, value) ->
            """settings put global $key $value && [ "$(settings get global $key)" = "$value" ]"""
        }
        ioExecutor.execute {
            val saved = runRootCmd(verify)
            val restarted = saved && runRootCmd("killall com.android.systemui")
            runOnUiThread {
                val msg = when {
                    !saved -> "Could not verify settings. SystemUI was not restarted."
                    !restarted -> "Settings verified. Could not restart SystemUI."
                    else -> "Settings verified. Restart requested."
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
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

/** A portrait status bar drawn in dp, independent of the device's icon font. */
private class StatusPreview(context: android.content.Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    private val arabic = resources.configuration.locales[0].language == "ar"
    private var dual = true
    private var row = 24f
    private var bottomPad = 1f
    private var limit = 20
    private var scale = 1f
    private var space = 2
    private var gap = 2f
    private var offset = 0
    private val glyphs = listOf(
        "M2 4H18V16H2Z M2 5L10 11L18 5",
        "M3 3H17V14H9L5 17V14H3Z M7 8H13",
        "M4 14H16L14 11V8A4 4 0 0 0 6 8V11Z M9 17H11",
        "M3 7H6L8 4H12L14 7H17V16H3Z M13 11A3 3 0 1 1 7 11A3 3 0 1 1 13 11",
        "M3 10L17 3L12 17L9 12Z M9 12L17 3",
        "M8 14V5L16 3V12 M8 14A2.5 2.5 0 1 1 3 14A2.5 2.5 0 1 1 8 14 M16 12A2.5 2.5 0 1 1 11 12A2.5 2.5 0 1 1 16 12",
        "M2 10H6L9 4L12 16L14 10H18",
        "M10 17L3 10C-1 4 7 1 10 6C13 1 21 4 17 10Z"
    ).map { androidx.core.graphics.PathParser.createPathFromPathData(it)!! }

    fun update(enabled: Boolean, height: Int, count: Int, size: Int = 100,
               spacing: Int = 2, distance: Int = 2, shift: Int = 0) {
        dual = enabled
        val layout = IconGeometry.layout(Math.round(height * density),
            Math.round(distance * density), Math.round(density), IconGeometry.iconPixels(density, size))
        row = layout.height / density
        bottomPad = layout.bottom / density
        limit = count
        scale = size / 100f
        space = spacing
        gap = layout.gap / density
        offset = shift
        val target = Math.round((if (dual) maxOf(71,74-shift)+gap+row+bottomPad+66 else 126f)*density)
        if (layoutParams.height != target) layoutParams = layoutParams.apply { this.height = target }
        invalidate()
    }

    override fun onDraw(c: android.graphics.Canvas) {
        super.onDraw(c)
        c.save()
        c.scale(density, density)
        val w = width / density
        val h = height / density
        val white = -1
        val ink = 0xff122c48.toInt()
        val teal = 0xff066556.toInt()
        val label = 0xff39536a.toInt()
        fun box(x: Float, y: Float, r: Float, b: Float, radius: Float, color: Int) {
            pen.color = color
            c.drawRoundRect(x,y,r,b,radius,radius,pen)
        }
        fun text(value: String, x: Float, y: Float, size: Float, color: Int, end: Boolean = false) {
            pen.textSize = size
            pen.color = color
            pen.textAlign = if (end) android.graphics.Paint.Align.RIGHT else android.graphics.Paint.Align.LEFT
            c.drawText(value,x,y,pen)
        }
        pen.shader = android.graphics.LinearGradient(0f,0f,w,h,
            intArrayOf(0xffe3eeff.toInt(),0xffedf6ff.toInt(),0xffd8f6ef.toInt()),
            null,android.graphics.Shader.TileMode.CLAMP)
        box(0f,0f,w,h,21f,white)
        pen.shader = null
        val title = if (arabic) "معاينة مباشرة" else "Live preview"
        val mode = if (dual) {
            if (arabic) "صفّان" else "Dual row"
        } else if (arabic) "صف واحد" else "Single row"
        pen.style = android.graphics.Paint.Style.STROKE
        pen.strokeWidth = 1f
        box(.5f,.5f,w-.5f,h-.5f,21f,0xffb7d3e3.toInt())
        pen.style = android.graphics.Paint.Style.FILL
        val dotX = if (arabic) w-20 else 20f
        pen.color = 0xffb3ebdc.toInt()
        c.drawCircle(dotX,22f,7f,pen)
        pen.color = 0xff007a64.toInt()
        c.drawCircle(dotX,22f,3.6f,pen)
        pen.isFakeBoldText = true
        text(title,if (arabic) w-34 else 34f,27f,16f,ink,arabic)
        pen.isFakeBoldText = false
        pen.textSize = 12f
        val badge = pen.measureText(mode)+22f
        if (w > badge+pen.measureText(title)*1.4f+60f) {
            val left = if (arabic) 12f else w-12f-badge
            box(left,10f,left+badge,34f,12f,0xffc2efe3.toInt())
            text(mode,left+11,26f,12f,teal)
        }
        val y = 64f - if (dual) offset.coerceAtMost(12) else 0
        val second = maxOf(71f,y+10f)+gap
        val bottom = if (dual) second+row+bottomPad else 81f
        box(10f,42f,w-10,bottom+9,14f,0xffc2d9e6.toInt())
        box(10f,41f,w-10,bottom+7,14f,white)
        box(w/2-7,47f,w/2+7,61f,7f,0xffcbd9e6.toInt())
        pen.color = 0xff020407.toInt()
        c.drawCircle(w/2,54f,5.8f,pen)
        text(android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date()),22f,y+5,14f,ink)
        for (i in 0..3) box(w-74+i*3.6f,y+1-i*2.5f,w-71.5f+i*3.6f,y+5,1f,ink)
        pen.strokeWidth = 1.6f
        pen.style = android.graphics.Paint.Style.STROKE
        for (r in listOf(5f,9f)) c.drawArc(w-51-r,y+4-r,w-51+r,y+4+r,225f,90f,false,pen)
        pen.style = android.graphics.Paint.Style.FILL
        c.drawCircle(w-51,y+4,1.5f,pen)
        box(w-41,y-6,w-20,y+6,6f,ink)
        text("87",w-36,y+3.3f,9f,white)
        val size = if (dual) IconGeometry.size(row, 1f, scale) else 15f
        val step = size + if (dual) space else 2
        val start = if (dual) 21f else 89f
        val available = if (dual) w-42 else w/2-12-start
        val shown = minOf(if (dual) limit else 3, ((available+step-size)/step).toInt().coerceAtLeast(0))
        c.save()
        if (dual) c.clipRect(12f,second,w-12,second+row)
        pen.style = android.graphics.Paint.Style.STROKE
        pen.strokeWidth = 2.1f
        pen.color = ink
        repeat(shown) { i ->
            c.save()
            val x = if (dual && layoutDirection == LAYOUT_DIRECTION_RTL) w-start-size-i*step else start+i*step
            c.translate(x,(if (dual) second+row/2f else y)-size/2)
            c.scale(size/20,size/20)
            c.drawPath(glyphs[i%glyphs.size],pen)
            c.restore()
        }
        pen.style = android.graphics.Paint.Style.FILL
        c.restore()
        if (dual) {
            fun dpText(value: Float): String {
                val tenths = Math.round(value * 10)
                return (if (tenths % 10 == 0) (tenths / 10).toString()
                    else (tenths / 10f).toString()) + " dp"
            }
            val labels = if (arabic) listOf("ارتفاع الصف", "حجم الأيقونة", "الأيقونات المعروضة")
                else listOf("Row height", "Icon size", "Shown / max")
            val values = listOf(dpText(row), dpText(size), "$shown / $limit")
            val column = (w-20f)/3
            for (i in 0..2) {
                val x = 10f + column * ((if (arabic) 2-i else i) + .5f)
                fun centered(value: String, baseline: Float, font: Float, color: Int) {
                    pen.textSize = font
                    val fit = font * minOf(1f, (column-8f)/pen.measureText(value))
                    pen.textSize = fit
                    text(value,x-pen.measureText(value)/2,baseline,fit,color)
                }
                centered(labels[i],h-33,12f,label)
                pen.isFakeBoldText = true
                centered(values[i],h-13,15f,ink)
                pen.isFakeBoldText = false
                if (i > 0) {
                    val edge = 10f+column*i
                    box(edge-.5f,h-43,edge+.5f,h-14,.5f,0xffb5d1df.toInt())
                }
            }
        } else {
            text(if (arabic) "صف الإشعارات الإضافي متوقف" else "Second row off",
                if (arabic) w-17 else 17f,h-14,13f,label,arabic)
        }
        c.restore()
    }
}
