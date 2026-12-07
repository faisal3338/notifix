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

    private val ioExecutor = Executors.newSingleThreadExecutor()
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

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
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
                saveBool(NotifixPrefs.KEY_DUAL_SB_ENABLED, NotifixPrefs.GLOBAL_DUAL_SB_ENABLED, isChecked)
            }
        }

        dualContent.addView(createDivider(colorOutlineVariant))

        val heightPair = createSliderRow(
            parent = dualContent,
            title = "Row 2 Height",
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
            text = "Dual Status Bar changes apply after restarting SystemUI. " +
                "Sort changes apply after rebooting or restarting SystemUI.\n" +
                "Kill-switch: adb shell touch /data/local/tmp/dual_status_bar_disabled"
            setTextColor(colorOnSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(4), dp(14), dp(4), 0)
        }
        container.addView(note)

        setContentView(root)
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
            addOnChangeListener { _, v, fromUser ->
                badgeTv.text = formatBadge(v)
                if (fromUser) onChanged(v)
            }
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
        if (!rp.contains(NotifixPrefs.KEY_ROW1_ROW2_GAP_DP)) {
            editor.putInt(
                NotifixPrefs.KEY_ROW1_ROW2_GAP_DP,
                NotifixPrefs.getRow1Row2GapDp(localPrefs, this)
            )
        }
        if (!rp.contains(NotifixPrefs.KEY_ROW1_TOP_GAP_REDUCE_DP)) {
            editor.putInt(
                NotifixPrefs.KEY_ROW1_TOP_GAP_REDUCE_DP,
                NotifixPrefs.getRow1TopGapReduceDp(localPrefs, this)
            )
        }
        if (!rp.contains(NotifixPrefs.KEY_DUAL_SB_ICON_SCALE_PCT)) {
            editor.putInt(
                NotifixPrefs.KEY_DUAL_SB_ICON_SCALE_PCT,
                NotifixPrefs.getDualStatusBarIconScalePct(localPrefs, this)
            )
        }
        if (!rp.contains(NotifixPrefs.KEY_DUAL_SB_ICON_SPACING_DP)) {
            editor.putInt(
                NotifixPrefs.KEY_DUAL_SB_ICON_SPACING_DP,
                NotifixPrefs.getDualStatusBarIconSpacingDp(localPrefs, this)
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
            heightSlider.value = heightDp.toFloat()
            heightBadge.text = "$heightDp dp"
            val row1Row2GapDp = NotifixPrefs.getRow1Row2GapDp(prefs, this)
            row1Row2GapSlider.value = row1Row2GapDp.toFloat()
            row1Row2GapBadge.text = "$row1Row2GapDp dp"
            val row1TopGapDp = NotifixPrefs.getRow1TopGapReduceDp(prefs, this)
            row1TopGapSlider.value = row1TopGapDp.toFloat()
            row1TopGapBadge.text = "-$row1TopGapDp dp"
            val iconScalePct = NotifixPrefs.getDualStatusBarIconScalePct(prefs, this)
            iconScaleSlider.value = iconScalePct.toFloat()
            iconScaleBadge.text = "$iconScalePct%"
            val iconSpacingDp = NotifixPrefs.getDualStatusBarIconSpacingDp(prefs, this)
            iconSpacingSlider.value = iconSpacingDp.toFloat()
            iconSpacingBadge.text = "$iconSpacingDp dp"
            val maxIcons = NotifixPrefs.getDualStatusBarMaxIcons(prefs, this)
            maxIconsSlider.value = maxIcons.toFloat()
            maxIconsBadge.text = "$maxIcons"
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
