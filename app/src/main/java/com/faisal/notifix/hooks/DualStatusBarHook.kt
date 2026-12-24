package com.faisal.notifix.hooks

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Insets
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.DisplayCutout
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import com.faisal.notifix.IconGeometry
import com.faisal.notifix.NotifixModule
import com.faisal.notifix.NotifixPrefs
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Dual Status Bar hook for Android 16 AOSP / EvolutionX SystemUI:
 * - Compacts Row 1 height so Row 2 sits tightly below Row 1 with configurable gap
 * - Scales notification icons cleanly without double-shrinking
 * - Compacts horizontal icon spacing in NotificationIconContainer.calculateIconXTranslations()
 *   while preserving overflow dot calculation and RTL support
 * - Keeps WindowManager LayoutParams and WindowInsets.statusBars() synchronized with total height
 */
internal object DualStatusBarHook {

    private const val TAG = "DualStatusBar"

    private const val CLS_SB_WINDOW_CONTROLLER_IMPL =
        "com.android.systemui.statusbar.window.StatusBarWindowControllerImpl"
    private const val CLS_SB_WINDOW_STATE =
        "com.android.systemui.statusbar.window.StatusBarWindowControllerImpl\$State"
    private const val CLS_PHONE_SB_VIEW =
        "com.android.systemui.statusbar.phone.PhoneStatusBarView"
    private const val CLS_COLLAPSED_SB_FRAGMENT =
        "com.android.systemui.statusbar.phone.fragment.CollapsedStatusBarFragment"
    private const val CLS_INSETS_FRAME_PROVIDER =
        "android.view.InsetsFrameProvider"
    private const val CLS_NOTIFICATION_ICON_CONTAINER =
        "com.android.systemui.statusbar.phone.NotificationIconContainer"
    private const val CLS_ICON_STATE =
        "com.android.systemui.statusbar.phone.NotificationIconContainer\$IconState"
    private const val CLS_VIEW_STATE =
        "com.android.systemui.statusbar.notification.stack.ViewState"
    private const val CLS_STATUS_BAR_ICON_VIEW =
        "com.android.systemui.statusbar.StatusBarIconView"
    private const val CLS_HOME_SB_VIEW_BINDER_IMPL =
        "com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinderImpl"
    private const val CLS_HOME_SB_HIDE_RUNNABLE =
        "com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinderImpl\$hide\$1"
    private const val CLS_HOME_SB_EMIT_12_1 =
        "com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinderImpl\$bind\$1\$1\$12\$1"
    private const val CLS_HOME_SB_EMIT_14_1 =
        "com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinderImpl\$bind\$1\$1\$14\$1"
    private const val CLS_VISIBILITY_MODEL =
        "com.android.systemui.statusbar.pipeline.shared.ui.model.VisibilityModel"
    private const val CLS_NIC_SB_VIEW_BINDER =
        "com.android.systemui.statusbar.notification.icon.ui.viewbinder.NotificationIconContainerStatusBarViewBinder"
    private const val CLS_NIC_SB_VIEW_MODEL =
        "com.android.systemui.statusbar.notification.icon.ui.viewmodel.NotificationIconContainerStatusBarViewModel"

    private const val ROW2_TAG = "notifix_row2"
    private const val NIC_TAG = "notifix_nic"
    private const val PREDRAW_TAG = "notifix_predraw_attached"

    private const val VISIBLE_ICON = 0
    private const val VISIBLE_DOT = 1
    private const val VISIBLE_HIDDEN = 2

    @Volatile
    private var stockMaxIcons: Int = 4

    @Volatile
    private var stockIconSize: Int = 0

    @Volatile
    private var cachedCutoutHeightPx: Int = -1

    @Volatile
    private var cachedPaddingTopPx: Int = 0

    @Volatile
    private var cachedStockHeightPx: Int = 0

    @Volatile
    private var lastAppliedTotalHeightPx: Int = 0
    private val liveModels = WeakHashMap<View, java.lang.ref.WeakReference<Any>>()
    private val liveControllers = WeakHashMap<View, java.lang.ref.WeakReference<Any>>()

    private val hookedClassLoaders: MutableSet<ClassLoader> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private data class DualLayoutMetrics(
        val row1TopMarginPx: Int,
        val row1TranslationYPx: Int,
        val row1ContentHeightPx: Int,
        val row2TopPx: Int,
        val row2HeightPx: Int,
        val totalHeightPx: Int
    )

    private class ReflectionHandles(cl: ClassLoader) {
        val sbWindowControllerClass: Class<*> = cl.loadClass(CLS_SB_WINDOW_CONTROLLER_IMPL)
        val sbWindowStateClass: Class<*> = cl.loadClass(CLS_SB_WINDOW_STATE)
        val phoneSbViewClass: Class<*> = cl.loadClass(CLS_PHONE_SB_VIEW)
        val collapsedSbFragmentClass: Class<*>? = runCatching { cl.loadClass(CLS_COLLAPSED_SB_FRAGMENT) }.getOrNull()
        val insetsFrameProviderClass: Class<*> = cl.loadClass(CLS_INSETS_FRAME_PROVIDER)
        val nicClass: Class<*> = cl.loadClass(CLS_NOTIFICATION_ICON_CONTAINER)
        val iconStateClass: Class<*> = cl.loadClass(CLS_ICON_STATE)
        val viewStateClass: Class<*> = cl.loadClass(CLS_VIEW_STATE)
        val sbIconViewClass: Class<*> = cl.loadClass(CLS_STATUS_BAR_ICON_VIEW)
        val homeBinderClass: Class<*> = cl.loadClass(CLS_HOME_SB_VIEW_BINDER_IMPL)
        val homeHideRunnableClass: Class<*> = cl.loadClass(CLS_HOME_SB_HIDE_RUNNABLE)
        val homeEmitClass: Class<*>? = listOf(CLS_HOME_SB_EMIT_12_1, CLS_HOME_SB_EMIT_14_1)
            .firstNotNullOfOrNull { name ->
                runCatching { cl.loadClass(name) }.getOrNull()?.takeIf { cls ->
                    optField(cls, "\$notificationIconsArea") != null
                }
            }
        val visibilityModelClass: Class<*> = cl.loadClass(CLS_VISIBILITY_MODEL)
        val nicBinderClass: Class<*> = cl.loadClass(CLS_NIC_SB_VIEW_BINDER)
        val nicViewModelClass: Class<*> = cl.loadClass(CLS_NIC_SB_VIEW_MODEL)
        val continuationClass: Class<*> = cl.loadClass("kotlin.coroutines.Continuation")

        val getBarLayoutParamsForRotationMethod: Method = sbWindowControllerClass.getDeclaredMethod(
            "getBarLayoutParamsForRotation",
            Int::class.javaPrimitiveType
        ).apply { isAccessible = true }

        val applyStateMethod: Method = sbWindowControllerClass.getDeclaredMethod(
            "apply",
            sbWindowStateClass
        ).apply { isAccessible = true }

        val updateStatusBarHeightMethod: Method = phoneSbViewClass.getDeclaredMethod(
            "updateStatusBarHeight"
        ).apply { isAccessible = true }

        val updateWindowHeightMethod: Method? = runCatching {
            phoneSbViewClass.getDeclaredMethod("updateWindowHeight").apply { isAccessible = true }
        }.getOrNull()

        val onViewCreatedMethod: Method? = collapsedSbFragmentClass?.let { cls ->
            runCatching {
                cls.getDeclaredMethod(
                    "onViewCreated",
                    View::class.java,
                    Bundle::class.java
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        val homeBindMethod: Method? = runCatching {
            homeBinderClass.declaredMethods.firstOrNull { it.name == "bind" }?.apply { isAccessible = true }
        }.getOrNull()

        val getInsetsSizeMethod: Method = insetsFrameProviderClass.getDeclaredMethod(
            "getInsetsSize"
        ).apply { isAccessible = true }

        val setInsetsSizeMethod: Method = insetsFrameProviderClass.getDeclaredMethod(
            "setInsetsSize",
            Insets::class.java
        ).apply { isAccessible = true }

        val nicOnMeasureMethod: Method = nicClass.getDeclaredMethod(
            "onMeasure",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        ).apply { isAccessible = true }

        val nicCalcTranslationsMethod: Method = nicClass.getDeclaredMethod(
            "calculateIconXTranslations"
        ).apply { isAccessible = true }

        val nicShouldForceOverflowMethod: Method? = runCatching {
            nicClass.getDeclaredMethod(
                "shouldForceOverflow",
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
        }.getOrNull()

        val adjustVisibilityMethod: Method
        val adjustVisibilityViewArgIndex: Int

        init {
            val direct = runCatching {
                homeBinderClass.getDeclaredMethod(
                    "adjustVisibility",
                    View::class.java,
                    visibilityModelClass
                ).apply { isAccessible = true }
            }.getOrNull()
            if (direct != null) {
                adjustVisibilityMethod = direct
                adjustVisibilityViewArgIndex = 0
            } else {
                adjustVisibilityMethod = homeBinderClass.getDeclaredMethod(
                    "access\$adjustVisibility",
                    homeBinderClass,
                    View::class.java,
                    visibilityModelClass
                ).apply { isAccessible = true }
                adjustVisibilityViewArgIndex = 1
            }
        }

        val hideInitiallyMethod: Method = homeBinderClass.getDeclaredMethod(
            "hideInitially",
            Int::class.javaPrimitiveType,
            View::class.java
        ).apply { isAccessible = true }

        val hideRunnableRunMethod: Method = homeHideRunnableClass.getDeclaredMethod(
            "run"
        ).apply { isAccessible = true }

        val emitMethod: Method? = homeEmitClass?.let { cls ->
            runCatching {
                cls.getDeclaredMethod("emit", Any::class.java, continuationClass).apply {
                    isAccessible = true
                }
            }.getOrNull()
        }

        val bindWhileAttachedMethod: Method = nicBinderClass.getDeclaredMethod(
            "bindWhileAttached",
            nicClass,
            Int::class.javaPrimitiveType
        ).apply { isAccessible = true }

        val fContext: Field = field(sbWindowControllerClass, "mContext")
        val fLp: Field = field(sbWindowControllerClass, "mLp")
        val fIsAttached: Field = field(sbWindowControllerClass, "mIsAttached")
        val fWindowManager: Field = field(sbWindowControllerClass, "mWindowManager")
        val fStatusBarWindowView: Field = field(sbWindowControllerClass, "mStatusBarWindowView")
        val fStatusBarContents: Field? = optField(phoneSbViewClass, "mStatusBarContents")
        val fDisplayCutout: Field? = optField(phoneSbViewClass, "mDisplayCutout")
        val fNotificationIconAreaInner: Field? = collapsedSbFragmentClass?.let { optField(it, "mNotificationIconAreaInner") }
        val fNicViewBinder: Field? = collapsedSbFragmentClass?.let { optField(it, "mNicViewBinder") }
        val fNicBinderViewModel: Field = field(nicBinderClass, "viewModel")
        val fNicVmMaxIcons: Field = field(nicViewModelClass, "maxIcons")
        val fNicMaxIcons: Field = field(nicClass, "mMaxIcons")
        val fNicIconSize: Field? = optField(nicClass, "mIconSize")
        val fNicIconStates: Field = field(nicClass, "mIconStates")
        val fNicFirstOverflowIndex: Field = field(nicClass, "mFirstOverflowIndex")
        val fNicIsShowingOverflowDot: Field = field(nicClass, "mIsShowingOverflowDot")
        val fNicWasOverflowForced: Field = field(nicClass, "mWasOverflowForced")
        val fNicVisualOverflowStart: Field = field(nicClass, "mVisualOverflowStart")
        val fNicFirstVisibleIconState: Field = field(nicClass, "mFirstVisibleIconState")
        val fIconAppearAmount: Field = field(iconStateClass, "iconAppearAmount")
        val fIconVisibleState: Field = field(iconStateClass, "visibleState")
        val fViewStateHidden: Field = field(viewStateClass, "hidden")
        val fViewStateXTranslation: Field = field(viewStateClass, "mXTranslation")
        val fViewStateYTranslation: Field = field(viewStateClass, "mYTranslation")
        val fViewStateScaleX: Field = field(viewStateClass, "mScaleX")
        val fViewStateScaleY: Field = field(viewStateClass, "mScaleY")
        val fIconDrawingSize: Field? = optField(sbIconViewClass, "mStatusBarIconDrawingSize")
        val fIconScaleToFitNew: Field? = optField(sbIconViewClass, "mScaleToFitNewIconSize")
        val fHideThisHide: Field = field(homeHideRunnableClass, "\$this_hide")
        val fEmitNotifArea: Field? = homeEmitClass?.let { optField(it, "\$notificationIconsArea") }
        val fProvidedInsets: Field = field(WindowManager.LayoutParams::class.java, "providedInsets")
        val fParamsForRotation: Field = field(WindowManager.LayoutParams::class.java, "paramsForRotation")

        private fun field(clazz: Class<*>, name: String): Field =
            clazz.getDeclaredField(name).apply { isAccessible = true }

        private fun optField(clazz: Class<*>, name: String): Field? =
            runCatching { field(clazz, name) }.getOrNull()
    }

    fun init(module: NotifixModule, classLoader: ClassLoader, prefs: SharedPreferences?) {
        if (Build.VERSION.SDK_INT < 36) {
            module.logInfo(TAG, "Skipping: unsupported SDK ${Build.VERSION.SDK_INT}")
            return
        }
        if (NotifixPrefs.isKillSwitchActive()) {
            module.logInfo(TAG, "Disabled via kill-switch file")
            return
        }

        if (runCatching { classLoader.loadClass(CLS_SB_WINDOW_CONTROLLER_IMPL) }.isFailure) {
            return
        }
        if (!hookedClassLoaders.add(classLoader)) {
            return
        }

        module.logInfo(TAG, "Initializing DualStatusBar")

        try {
            val h = ReflectionHandles(classLoader)

            // 1. Size initial LayoutParams & providedInsets for portrait rotations.
            module.hook(h.getBarLayoutParamsForRotationMethod).intercept { chain ->
                val lp = chain.proceed() as? WindowManager.LayoutParams ?: return@intercept null
                try {
                    val ctx = h.fContext.get(chain.thisObject) as? Context
                    val rotation = chain.getArg(0) as? Int ?: Surface.ROTATION_0
                    if (ctx != null &&
                        NotifixPrefs.isDualStatusBarEnabled(prefs, ctx) &&
                        isPortraitRotation(rotation)
                    ) {
                        val observedHeight = lp.height
                        if (observedHeight > 0) {
                            val stockHeight = resolveStockHeightPx(ctx, observedHeight)
                            val cutoutH = getCutoutHeightPx(ctx, null)
                            val metrics = computeDualLayoutMetrics(ctx, stockHeight, cutoutH, cachedPaddingTopPx, prefs)
                            lastAppliedTotalHeightPx = metrics.totalHeightPx
                            setLayoutParamsHeight(lp, metrics.totalHeightPx, h)
                        }
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "getBarLayoutParamsForRotation error", t)
                }
                lp
            }

            // 2. Re-apply Dual Status Bar height & providedInsets after StatusBarWindowControllerImpl.apply(State).
            module.hook(h.applyStateMethod).intercept { chain ->
                val result = chain.proceed()
                try {
                    val controller = chain.thisObject ?: return@intercept result
                    if (!h.fIsAttached.getBoolean(controller)) return@intercept result
                    (h.fStatusBarWindowView.get(controller) as? View)?.let { window ->
                        if (liveControllers[window]?.get() !== controller) {
                            liveControllers[window] = java.lang.ref.WeakReference(controller)
                        }
                    }
                    val ctx = h.fContext.get(controller) as? Context ?: return@intercept result
                    if (!NotifixPrefs.isDualStatusBarEnabled(prefs, ctx)) return@intercept result

                    val lp = h.fLp.get(controller) as? WindowManager.LayoutParams ?: return@intercept result
                    val cutoutH = getCutoutHeightPx(ctx, null)
                    var changed = false

                    val perRot = h.fParamsForRotation.get(lp) as? Array<*>
                    if (perRot != null) {
                        for (rot in 0 until perRot.size) {
                            if (!isPortraitRotation(rot)) continue
                            val rotLp = perRot[rot] as? WindowManager.LayoutParams ?: continue
                            if (rotLp.height > 0) {
                                val stockH = resolveStockHeightPx(ctx, rotLp.height)
                                val metrics = computeDualLayoutMetrics(ctx, stockH, cutoutH, cachedPaddingTopPx, prefs)
                                lastAppliedTotalHeightPx = metrics.totalHeightPx
                                setLayoutParamsHeight(rotLp, metrics.totalHeightPx, h)
                                changed = true
                            }
                        }
                    }

                    if (isPortraitConfig(ctx) && lp.height > 0) {
                        val refRotHeight = perRot?.getOrNull(Surface.ROTATION_0)
                            ?.let { it as? WindowManager.LayoutParams }
                            ?.height
                            ?.takeIf { it > 0 }
                            ?: run {
                                val stockH = resolveStockHeightPx(ctx, lp.height)
                                val totalH = computeDualLayoutMetrics(ctx, stockH, cutoutH, cachedPaddingTopPx, prefs).totalHeightPx
                                lastAppliedTotalHeightPx = totalH
                                totalH
                            }
                        setLayoutParamsHeight(lp, refRotHeight, h)
                        changed = true
                    }

                    if (changed) {
                        val wm = h.fWindowManager.get(controller) as? WindowManager
                        val winView = h.fStatusBarWindowView.get(controller) as? View
                        if (wm != null && winView != null) {
                            wm.updateViewLayout(winView, lp)
                        }
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "apply(State) error", t)
                }
                result
            }

            // 3. Compact Row 1 and place Row 2 directly below Row 1 with configured gap.
            module.hook(h.updateStatusBarHeightMethod).intercept { chain ->
                val result = chain.proceed()
                try {
                    val sbView = chain.thisObject as? ViewGroup ?: return@intercept result
                    applyPhoneStatusBarLayout(sbView, h, prefs)
                } catch (t: Throwable) {
                    module.logError(TAG, "updateStatusBarHeight error", t)
                }
                result
            }

            // 4. Attach Row 2 and bind NotificationIconContainer on view creation / binder attach.
            val attachToPhoneStatusBar: (ViewGroup, View?, Any?) -> Unit = { sbView, providedNic, binder ->
                val pkg = sbView.context.packageName
                val nic = providedNic ?: sbView.resources.getIdentifier("notificationIcons", "id", pkg).let { id ->
                    if (id != 0) sbView.findViewById<View>(id) else null
                }
                if (nic != null) {
                    nic.tag = NIC_TAG
                    val curMax = h.fNicMaxIcons.getInt(nic)
                    if (curMax > 0) {
                        stockMaxIcons = curMax
                    }
                    val curIconSize = h.fNicIconSize?.getInt(nic) ?: 0
                    if (curIconSize > 0 && stockIconSize == 0) {
                        stockIconSize = curIconSize
                    }
                }
                if (binder != null) {
                    try {
                        val vm = h.fNicBinderViewModel.get(binder)
                        if (vm != null) {
                            val active = NotifixPrefs.isDualStatusBarEnabled(prefs, sbView.context) &&
                                isPortraitConfig(sbView.context)
                            val targetMax = if (active) {
                                NotifixPrefs.getDualStatusBarMaxIcons(prefs, sbView.context)
                            } else {
                                stockMaxIcons
                            }
                            h.fNicVmMaxIcons.setInt(vm, targetMax)
                        }
                    } catch (t: Throwable) {
                        module.logError(TAG, "Failed to update ViewModel maxIcons", t)
                    }
                }
                val row2 = ensureRow2View(sbView, h, prefs)
                attachRow2PreDrawGuard(row2, prefs)
                h.updateStatusBarHeightMethod.invoke(sbView)
                h.updateWindowHeightMethod?.invoke(sbView)
                module.logInfo(TAG, "Attached Row 2 and bound NotificationIconContainer (nic=${nic != null})")
            }

            h.onViewCreatedMethod?.let { m ->
                module.hook(m).intercept { chain ->
                    val result = chain.proceed()
                    try {
                        val fragment = chain.thisObject
                        val sbView = chain.getArg(0) as? ViewGroup ?: return@intercept result
                        if (h.phoneSbViewClass.isInstance(sbView)) {
                            val nic = if (fragment != null) {
                                h.fNotificationIconAreaInner?.get(fragment) as? View
                            } else {
                                null
                            }
                            val binder = if (fragment != null) h.fNicViewBinder?.get(fragment) else null
                            attachToPhoneStatusBar(sbView, nic, binder)
                        }
                    } catch (t: Throwable) {
                        module.logError(TAG, "onViewCreated error", t)
                    }
                    result
                }
            }

            h.homeBindMethod?.let { m ->
                module.hook(m).intercept { chain ->
                    val result = chain.proceed()
                    try {
                        val sbView = chain.getArg(0) as? ViewGroup ?: return@intercept result
                        if (h.phoneSbViewClass.isInstance(sbView)) {
                            attachToPhoneStatusBar(sbView, null, null)
                        }
                    } catch (t: Throwable) {
                        module.logError(TAG, "HomeStatusBarViewBinderImpl.bind error", t)
                    }
                    result
                }
            }

            // 5. Enforce maxIcons, icon scale, and compact horizontal spacing during measure & layout.
            val applyNicState: (View?) -> Unit = { nic ->
                if (nic != null && isOurNic(nic)) {
                    val ctx = nic.context
                    val active = NotifixPrefs.isDualStatusBarEnabled(prefs, ctx) && isPortraitConfig(ctx)
                    if (active) {
                        h.fNicMaxIcons.setInt(nic, NotifixPrefs.getDualStatusBarMaxIcons(prefs, ctx))
                        if (nic.visibility != View.VISIBLE) {
                            nic.visibility = View.VISIBLE
                        }
                        if (nic.alpha != 1f) {
                            nic.alpha = 1f
                        }
                        if (nic is ViewGroup) {
                            nic.clipChildren = false
                            nic.clipToPadding = false
                            val row2HeightPx = rowLayout(ctx, prefs).height
                            val targetSize = targetIconSize(nic, row2HeightPx, prefs)
                            fitNicChildrenToHeight(nic, row2HeightPx, targetSize, h)
                        }
                    } else {
                        h.fNicMaxIcons.setInt(nic, stockMaxIcons)
                        if (stockIconSize > 0) {
                            h.fNicIconSize?.setInt(nic, stockIconSize)
                        }
                        if (nic is ViewGroup) {
                            resetNicChildrenScale(nic)
                        }
                    }
                }
            }

            module.hook(h.nicOnMeasureMethod).intercept { chain ->
                try {
                    applyNicState(chain.thisObject as? View)
                } catch (t: Throwable) {
                    module.logError(TAG, "nicOnMeasure error", t)
                }
                chain.proceed()
            }

            module.hook(h.nicCalcTranslationsMethod).intercept { chain ->
                val nic = chain.thisObject as? View
                try {
                    applyNicState(nic)
                } catch (t: Throwable) {
                    module.logError(TAG, "nicCalcTranslations pre-hook error", t)
                }
                val result = chain.proceed()
                try {
                    if (nic is ViewGroup &&
                        isOurNic(nic) &&
                        NotifixPrefs.isDualStatusBarEnabled(prefs, nic.context) &&
                        isPortraitConfig(nic.context)
                    ) {
                        compactNicIconTranslations(nic, h, prefs)
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "nicCalcTranslations post-hook error", t)
                }
                result
            }

            // 6. Prevent ongoing activity chips / HUN from hiding Row 2 notification icons.
            val keepNicVisible: (View?) -> Boolean = { view ->
                if (view != null && isPortraitConfig(view.context) &&
                    NotifixPrefs.isDualStatusBarEnabled(prefs, view.context)
                ) {
                    val notifAreaId = view.resources.getIdentifier(
                        "notification_icon_area",
                        "id",
                        view.context.packageName
                    )
                    if (view.id == notifAreaId && notifAreaId != 0) {
                        view.visibility = View.GONE
                        true
                    } else if (isOurNic(view)) {
                        view.visibility = View.VISIBLE
                        view.alpha = 1f
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            }

            module.hook(h.adjustVisibilityMethod).intercept { chain ->
                try {
                    if (keepNicVisible(chain.getArg(h.adjustVisibilityViewArgIndex) as? View)) {
                        return@intercept null
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "adjustVisibility error", t)
                }
                chain.proceed()
            }

            module.hook(h.hideInitiallyMethod).intercept { chain ->
                try {
                    if (keepNicVisible(chain.getArg(1) as? View)) {
                        return@intercept null
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "hideInitially error", t)
                }
                chain.proceed()
            }

            module.hook(h.hideRunnableRunMethod).intercept { chain ->
                try {
                    val view = h.fHideThisHide.get(chain.thisObject) as? View
                    if (keepNicVisible(view)) {
                        return@intercept null
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "hideRunnable error", t)
                }
                chain.proceed()
            }

            val emitMethod = h.emitMethod
            val fEmitNotifArea = h.fEmitNotifArea
            if (emitMethod != null && fEmitNotifArea != null) {
                module.hook(emitMethod).intercept { chain ->
                    val result = chain.proceed()
                    try {
                        val view = fEmitNotifArea.get(chain.thisObject) as? View
                        keepNicVisible(view)
                    } catch (t: Throwable) {
                        module.logError(TAG, "emit error", t)
                    }
                    result
                }
            }

            // 7. Set ViewModel.maxIcons before bindWhileAttached starts collecting.
            module.hook(h.bindWhileAttachedMethod).intercept { chain ->
                try {
                    val nic = chain.getArg(0) as? View
                    val binder = chain.thisObject
                    if (nic != null && binder != null) {
                        val vm = h.fNicBinderViewModel.get(binder)
                        if (vm != null) {
                            liveModels[nic] = java.lang.ref.WeakReference(vm)
                            val active = NotifixPrefs.isDualStatusBarEnabled(prefs, nic.context) &&
                                isPortraitConfig(nic.context)
                            if (active) {
                                h.fNicVmMaxIcons.setInt(
                                    vm,
                                    NotifixPrefs.getDualStatusBarMaxIcons(prefs, nic.context)
                                )
                            }
                        }
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "bindWhileAttached error", t)
                }
                chain.proceed()
            }

            module.logInfo(TAG, "Hooked StatusBarWindowControllerImpl, PhoneStatusBarView, NotificationIconContainer")
        } catch (t: Throwable) {
            module.logError(TAG, "Init failed (falling back to stock SystemUI)", t)
        }
    }

    private fun resolveStockHeightPx(context: Context, observedHeightPx: Int): Int {
        if (observedHeightPx > 0 && observedHeightPx != lastAppliedTotalHeightPx) {
            cachedStockHeightPx = observedHeightPx
            return observedHeightPx
        }
        if (cachedStockHeightPx > 0) {
            return cachedStockHeightPx
        }
        val res = context.resources
        val idPortrait = res.getIdentifier("status_bar_height_portrait", "dimen", "android")
        val idDefault = res.getIdentifier("status_bar_height", "dimen", "android")
        val dimenH = when {
            idPortrait != 0 -> res.getDimensionPixelSize(idPortrait)
            idDefault != 0 -> res.getDimensionPixelSize(idDefault)
            else -> dpToPx(context, 28)
        }
        if (dimenH > 0) {
            cachedStockHeightPx = dimenH
        }
        return dimenH.coerceAtLeast(1)
    }

    private fun computeDualLayoutMetrics(
        context: Context,
        stockHeightPx: Int,
        cutoutHeightPx: Int,
        paddingTopPx: Int,
        prefs: SharedPreferences?
    ): DualLayoutMetrics {
        val layout = rowLayout(context, prefs)
        val row2HeightPx = layout.height
        val topReducePx = dpToPx(context, NotifixPrefs.getRow1TopGapReduceDp(prefs, context))

        val row1ContentHeightPx = dpToPx(context, 22).coerceAtLeast(1)
        val stockCenterY = stockHeightPx / 2
        val rawTopMargin = stockCenterY - topReducePx - paddingTopPx - row1ContentHeightPx / 2
        val row1TopMarginPx = rawTopMargin.coerceAtLeast(0)
        val maxShiftUpPx = dpToPx(context, 12)
        val row1TranslationYPx = if (rawTopMargin < 0) {
            rawTopMargin.coerceAtLeast(-maxShiftUpPx)
        } else {
            0
        }

        // Row 1 text/icons have ~4dp internal bottom slack inside the 22dp container.
        val row1VisualBottomPx = paddingTopPx + row1TopMarginPx + row1TranslationYPx +
            row1ContentHeightPx - dpToPx(context, 4)
        val minClearCutoutY = if (cutoutHeightPx > 0) paddingTopPx + cutoutHeightPx else 0
        val row2TopPx = maxOf(row1VisualBottomPx, minClearCutoutY) + layout.gap
        val totalHeightPx = row2TopPx + row2HeightPx + layout.bottom

        return DualLayoutMetrics(
            row1TopMarginPx = row1TopMarginPx,
            row1TranslationYPx = row1TranslationYPx,
            row1ContentHeightPx = row1ContentHeightPx,
            row2TopPx = row2TopPx,
            row2HeightPx = row2HeightPx,
            totalHeightPx = totalHeightPx
        )
    }

    private fun getCutoutHeightPx(context: Context, sbView: ViewGroup?, h: ReflectionHandles? = null): Int {
        val viewCutout = if (sbView != null && h != null) {
            runCatching { h.fDisplayCutout?.get(sbView) as? DisplayCutout }.getOrNull()
                ?: sbView.rootWindowInsets?.displayCutout
        } else {
            null
        }
        val cutout = viewCutout ?: runCatching { context.display?.cutout }.getOrNull()
        val height = cutout?.boundingRectTop?.height() ?: -1
        if (height >= 0) {
            cachedCutoutHeightPx = height
            return height
        }
        return if (cachedCutoutHeightPx >= 0) cachedCutoutHeightPx else 0
    }

    private fun setLayoutParamsHeight(
        lp: WindowManager.LayoutParams,
        targetHeightPx: Int,
        h: ReflectionHandles
    ) {
        if (lp.height > 0) {
            lp.height = targetHeightPx
        }
        val providers = h.fProvidedInsets.get(lp) as? Array<*> ?: return
        for (provider in providers) {
            if (provider == null) continue
            val insetsSize = h.getInsetsSizeMethod.invoke(provider) as? Insets ?: continue
            if (insetsSize.top > 0) {
                h.setInsetsSizeMethod.invoke(
                    provider,
                    Insets.of(insetsSize.left, targetHeightPx, insetsSize.right, insetsSize.bottom)
                )
            }
        }
    }

    private fun ensureRow2View(sbView: ViewGroup, h: ReflectionHandles, prefs: SharedPreferences?): FrameLayout {
        val existing = sbView.findViewWithTag<View>(ROW2_TAG) as? FrameLayout
        if (existing != null) return existing

        val row2 = FrameLayout(sbView.context).apply {
            tag = ROW2_TAG
            clipChildren = false
            clipToPadding = false
        }
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            Gravity.TOP
        )
        watchSliders(sbView, row2, h, prefs)
        sbView.addView(row2, lp)
        return row2
    }

    private fun watchSliders(
        bar: ViewGroup, row: FrameLayout, h: ReflectionHandles, prefs: SharedPreferences?
    ) {
        val resolver = bar.context.contentResolver
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val refresh = Runnable {
            if (!row.isAttachedToWindow || !isPortraitConfig(bar.context)) return@Runnable
            try {
                if (!NotifixPrefs.isDualStatusBarEnabled(prefs, bar.context)) return@Runnable
                val window = liveControllers.keys.firstOrNull { it.rootView === bar.rootView }
                val controller = window?.let { liveControllers[it]?.get() }
                val oldHeight = bar.layoutParams.height
                applyPhoneStatusBarLayout(bar, h, prefs)
                val height = bar.layoutParams.height
                if (window != null && controller != null && height > 0 && height != oldHeight &&
                    window.isAttachedToWindow && h.fIsAttached.getBoolean(controller)) {
                    val lp = h.fLp.get(controller) as WindowManager.LayoutParams
                    if (lp.height > 0) {
                        val rotations = h.fParamsForRotation.get(lp) as? Array<*>
                        rotations?.forEachIndexed { i, params ->
                            if (isPortraitRotation(i) && params is WindowManager.LayoutParams) {
                                setLayoutParamsHeight(params, height, h)
                            }
                        }
                        setLayoutParamsHeight(lp, height, h)
                        (h.fWindowManager.get(controller) as WindowManager).updateViewLayout(window, lp)
                    }
                }
                // Spacing and scale can change without changing the measured bounds.
                for (i in 0 until row.childCount) {
                    val icons = row.getChildAt(i)
                    liveModels[icons]?.get()?.let { vm ->
                        h.fNicVmMaxIcons.setInt(vm, NotifixPrefs.getDualStatusBarMaxIcons(prefs, bar.context))
                    }
                    icons.requestLayout()
                    icons.invalidate()
                }
                bar.requestLayout()
            } catch (error: Throwable) {
                android.util.Log.w(TAG, "Live layout refresh failed", error)
            }
        }
        val observer = object : android.database.ContentObserver(main) {
            override fun onChange(selfChange: Boolean) {
                main.removeCallbacks(refresh)
                main.postDelayed(refresh, 90L)
            }
        }
        row.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                try {
                    with(NotifixPrefs) {
                        listOf(GLOBAL_DUAL_SB_HEIGHT_DP, GLOBAL_ROW1_ROW2_GAP_DP,
                            GLOBAL_ROW1_TOP_GAP_REDUCE_DP, GLOBAL_DUAL_SB_ICON_SCALE_PCT,
                            GLOBAL_DUAL_SB_ICON_SPACING_DP, GLOBAL_DUAL_SB_MAX_ICONS)
                    }.forEach { key ->
                        resolver.registerContentObserver(android.provider.Settings.Global.getUriFor(key),
                            false, observer)
                    }
                } catch (error: Throwable) {
                    runCatching { resolver.unregisterContentObserver(observer) }
                    android.util.Log.w(TAG, "Live slider updates unavailable", error)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                main.removeCallbacks(refresh)
                runCatching { resolver.unregisterContentObserver(observer) }
            }
        })
    }

    private fun attachRow2PreDrawGuard(row2: FrameLayout, prefs: SharedPreferences?) {
        val id = row2.resources.getIdentifier("notificationIcons", "id", row2.context.packageName)
        val tagKey = if (id != 0) id else 0x7f0b9999
        if (row2.getTag(tagKey) == PREDRAW_TAG) return
        row2.setTag(tagKey, PREDRAW_TAG)

        row2.viewTreeObserver.addOnPreDrawListener {
            try {
                if (row2.visibility == View.VISIBLE &&
                    NotifixPrefs.isDualStatusBarEnabled(prefs, row2.context) &&
                    isPortraitConfig(row2.context)
                ) {
                    for (i in 0 until row2.childCount) {
                        val child = row2.getChildAt(i)
                        if (child.visibility != View.VISIBLE) {
                            child.visibility = View.VISIBLE
                        }
                        if (child.alpha != 1f) {
                            child.animate().cancel()
                            child.alpha = 1f
                        }
                    }
                }
            } catch (_: Throwable) {
            }
            true
        }
    }

    private fun applyPhoneStatusBarLayout(
        sbView: ViewGroup,
        h: ReflectionHandles,
        prefs: SharedPreferences?
    ) {
        val row2 = sbView.findViewWithTag<View>(ROW2_TAG) as? FrameLayout ?: ensureRow2View(sbView, h, prefs)
        val pkg = sbView.context.packageName
        val contents = (runCatching { h.fStatusBarContents?.get(sbView) as? ViewGroup }.getOrNull())
            ?: sbView.resources.getIdentifier("status_bar_contents", "id", pkg).let { id ->
                if (id != 0) sbView.findViewById<ViewGroup>(id) else null
            }
        val centeredArea = sbView.resources.getIdentifier("centered_area", "id", pkg).let { id ->
            if (id != 0) sbView.findViewById<View>(id) else null
        }
        val notifIconArea = sbView.resources.getIdentifier("notification_icon_area", "id", pkg).let { id ->
            if (id != 0) sbView.findViewById<ViewGroup>(id) else null
        }
        val nic = sbView.findViewWithTag<View>(NIC_TAG)
            ?: sbView.resources.getIdentifier("notificationIcons", "id", pkg).let { id ->
                if (id != 0) sbView.findViewById<View>(id) else null
            }

        val ctx = sbView.context
        val active = NotifixPrefs.isDualStatusBarEnabled(prefs, ctx) && isPortraitConfig(ctx)
        val sbLp = sbView.layoutParams ?: return
        val observedHeightPx = sbLp.height

        if (active && observedHeightPx > 0) {
            cachedPaddingTopPx = sbView.paddingTop
            val stockHeightPx = resolveStockHeightPx(ctx, observedHeightPx)
            val cutoutH = getCutoutHeightPx(ctx, sbView, h)
            val metrics = computeDualLayoutMetrics(ctx, stockHeightPx, cutoutH, sbView.paddingTop, prefs)
            lastAppliedTotalHeightPx = metrics.totalHeightPx

            sbView.clipChildren = false
            sbView.clipToPadding = false
            sbLp.height = metrics.totalHeightPx
            sbView.layoutParams = sbLp

            if (contents != null) {
                val cLp = contents.layoutParams as? FrameLayout.LayoutParams
                if (cLp != null) {
                    cLp.height = metrics.row1ContentHeightPx
                    cLp.gravity = Gravity.TOP
                    cLp.topMargin = metrics.row1TopMarginPx
                    contents.layoutParams = cLp
                }
                contents.translationY = metrics.row1TranslationYPx.toFloat()
            }
            if (centeredArea != null) {
                val caLp = centeredArea.layoutParams as? FrameLayout.LayoutParams
                if (caLp != null) {
                    caLp.height = metrics.row1ContentHeightPx
                    caLp.gravity = Gravity.TOP
                    caLp.topMargin = metrics.row1TopMarginPx
                    centeredArea.layoutParams = caLp
                }
                centeredArea.translationY = metrics.row1TranslationYPx.toFloat()
            }

            val r2Lp = row2.layoutParams as? FrameLayout.LayoutParams
                ?: FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, metrics.row2HeightPx, Gravity.TOP)
            r2Lp.height = metrics.row2HeightPx
            r2Lp.gravity = Gravity.TOP
            r2Lp.topMargin = (metrics.row2TopPx - sbView.paddingTop).coerceAtLeast(0)
            row2.layoutParams = r2Lp
            if (contents != null) {
                row2.setPaddingRelative(contents.paddingStart, 0, contents.paddingEnd, 0)
            }
            row2.visibility = View.VISIBLE

            if (nic != null && nic.parent !== row2) {
                (nic.parent as? ViewGroup)?.removeView(nic)
                val nicLp = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER_VERTICAL or Gravity.START
                )
                row2.addView(nic, nicLp)
            }
            if (nic != null) {
                h.fNicMaxIcons.setInt(nic, NotifixPrefs.getDualStatusBarMaxIcons(prefs, ctx))
                nic.visibility = View.VISIBLE
                nic.alpha = 1f
                if (nic is ViewGroup) {
                    nic.clipChildren = false
                    nic.clipToPadding = false
                    val targetSize = targetIconSize(nic, metrics.row2HeightPx, prefs)
                    fitNicChildrenToHeight(nic, metrics.row2HeightPx, targetSize, h)
                }
            }
            if (notifIconArea != null) {
                notifIconArea.visibility = View.GONE
            }
        } else {
            if (observedHeightPx == lastAppliedTotalHeightPx && cachedStockHeightPx > 0) {
                sbLp.height = cachedStockHeightPx
                sbView.layoutParams = sbLp
            }
            if (contents != null) {
                val cLp = contents.layoutParams as? FrameLayout.LayoutParams
                if (cLp != null && (cLp.height != ViewGroup.LayoutParams.MATCH_PARENT || cLp.topMargin != 0)) {
                    cLp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    cLp.topMargin = 0
                    contents.layoutParams = cLp
                }
                contents.translationY = 0f
            }
            if (centeredArea != null) {
                val caLp = centeredArea.layoutParams as? FrameLayout.LayoutParams
                if (caLp != null && (caLp.height != ViewGroup.LayoutParams.MATCH_PARENT || caLp.topMargin != 0)) {
                    caLp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    caLp.topMargin = 0
                    centeredArea.layoutParams = caLp
                }
                centeredArea.translationY = 0f
            }
            if (nic != null) {
                h.fNicMaxIcons.setInt(nic, stockMaxIcons)
                if (stockIconSize > 0) {
                    h.fNicIconSize?.setInt(nic, stockIconSize)
                }
                if (nic is ViewGroup) {
                    resetNicChildrenScale(nic)
                }
            }
            if (nic != null && notifIconArea != null && nic.parent !== notifIconArea) {
                (nic.parent as? ViewGroup)?.removeView(nic)
                val nicLp = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                notifIconArea.addView(nic, nicLp)
            }
            if (notifIconArea != null) {
                notifIconArea.visibility = View.VISIBLE
            }
            row2.visibility = View.GONE
        }
    }

    private fun getBaseDrawingSizePx(
        child: View?,
        h: ReflectionHandles,
        context: Context
    ): Float {
        val fallback = dpToPx(context, 15).toFloat().coerceAtLeast(1f)
        if (child == null || !h.sbIconViewClass.isInstance(child)) return fallback
        return try {
            val drawSize = h.fIconDrawingSize?.getInt(child)?.toFloat() ?: 0f
            val newFit = h.fIconScaleToFitNew?.getFloat(child) ?: 1f
            if (drawSize > 0f && newFit > 0f) drawSize * newFit else fallback
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun rowLayout(context: Context, prefs: SharedPreferences?) = IconGeometry.layout(
        dpToPx(context, NotifixPrefs.getDualStatusBarHeightDp(prefs, context)),
        dpToPx(context, NotifixPrefs.getRow1Row2GapDp(prefs, context)),
        dpToPx(context, 1),
        IconGeometry.iconPixels(context.resources.displayMetrics.density,
            NotifixPrefs.getDualStatusBarIconScalePct(prefs, context))
    )

    private fun targetIconSize(nic: ViewGroup, height: Int, prefs: SharedPreferences?): Float =
        IconGeometry.size(height.toFloat(), nic.resources.displayMetrics.density,
            NotifixPrefs.getDualStatusBarIconScalePct(prefs, nic.context) / 100f)

    private fun fitNicChildrenToHeight(
        nic: ViewGroup, row2HeightPx: Int, targetSize: Float, h: ReflectionHandles
    ) {
        if (row2HeightPx <= 0) return
        val centerY = row2HeightPx / 2f
        for (i in 0 until nic.childCount) {
            val child = nic.getChildAt(i) ?: continue
            val childHeight = child.height.takeIf { it > 0 } ?: child.measuredHeight
            if (childHeight <= 0) continue
            val childWidth = child.width.takeIf { it > 0 } ?: child.measuredWidth
            child.pivotX = childWidth / 2f
            child.pivotY = childHeight / 2f
            val scale = targetSize / getBaseDrawingSizePx(child, h, nic.context)
            child.scaleX = scale
            child.scaleY = scale
            child.translationY = centerY - (child.top + childHeight / 2f)
        }
    }

    private fun compactNicIconTranslations(
        nic: ViewGroup,
        h: ReflectionHandles,
        prefs: SharedPreferences?
    ) {
        val nicWidth = nic.width
        if (nicWidth <= 0) return

        val childCount = nic.childCount
        if (childCount == 0) return

        @Suppress("UNCHECKED_CAST")
        val iconStates = h.fNicIconStates.get(nic) as? Map<View, Any> ?: return
        val ctx = nic.context
        val isRtl = nic.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val leftBound = nic.paddingStart.toFloat()
        val rightBound = (nicWidth - nic.paddingEnd).toFloat()
        if (rightBound <= leftBound) return

        val row2HeightPx = nic.height.takeIf { it > 0 }
            ?: rowLayout(ctx, prefs).height
        val targetSize = targetIconSize(nic, row2HeightPx, prefs)
        val gapPx = dpToPx(ctx, NotifixPrefs.getDualStatusBarIconSpacingDp(prefs, ctx)).toFloat()
        val maxIcons = h.fNicMaxIcons.getInt(nic)
        val centerY = row2HeightPx / 2f

        var cursorX = leftBound
        var firstOverflowIndex = -1
        var wasOverflowForced = false
        var visualOverflowStart = 0f
        var showingOverflowDot = false
        var firstVisibleState: Any? = null

        for (i in 0 until childCount) {
            val child = nic.getChildAt(i) ?: continue
            val iconState = iconStates[child] ?: continue
            val appear = h.fIconAppearAmount.getFloat(iconState).coerceIn(0f, 1f)
            if (h.fViewStateHidden.getBoolean(iconState) || appear <= 0f || child.visibility == View.GONE) {
                h.fIconVisibleState.setInt(iconState, VISIBLE_HIDDEN)
                continue
            }
            if (firstVisibleState == null) firstVisibleState = iconState
            val slotW = child.width.toFloat().let { if (it > 0f) it else child.measuredWidth.toFloat() }
            val slotH = child.height.toFloat().let { if (it > 0f) it else child.measuredHeight.toFloat() }
            val baseDrawingW = getBaseDrawingSizePx(child, h, ctx)
            val scale = targetSize / baseDrawingW
            val visualW = targetSize
            child.pivotX = slotW / 2f
            child.pivotY = slotH / 2f

            // Keep ViewState aligned with our vertical centering and icon scale so applyIconStates() preserves them.
            h.fViewStateScaleX.setFloat(iconState, scale)
            h.fViewStateScaleY.setFloat(iconState, scale)
            if (slotH > 0f) {
                val targetTy = centerY - (child.top + slotH / 2f)
                h.fViewStateYTranslation.setFloat(iconState, targetTy)
            }

            val forceOverflow = (h.nicShouldForceOverflowMethod?.invoke(nic, i, appear, maxIcons) as? Boolean)
                ?: (i >= maxIcons && appear > 0f)
            val isLast = i == childCount - 1
            val dotReserve = if (isLast) 0f else (visualW * 0.5f).coerceAtLeast(dpToPx(ctx, 8).toFloat())
            val visualRight = cursorX + visualW + dotReserve
            val overflowing = forceOverflow || (visualRight > rightBound)

            if (firstOverflowIndex == -1 && overflowing) {
                firstOverflowIndex = i
                wasOverflowForced = forceOverflow
                visualOverflowStart = cursorX
            }

            if (firstOverflowIndex == -1) {
                h.fIconVisibleState.setInt(iconState, VISIBLE_ICON)
                val tx = IconGeometry.translation(cursorX, visualW, slotW, nicWidth, isRtl)
                h.fViewStateXTranslation.setFloat(iconState, tx - child.left)
                cursorX += appear * (visualW + gapPx)
            } else if (!showingOverflowDot) {
                val dotWidth = minOf(visualW, dpToPx(ctx, 8).toFloat())
                val dotStart = minOf(cursorX, rightBound - dotWidth)
                val tx = IconGeometry.translation(dotStart, dotWidth, slotW, nicWidth, isRtl)
                h.fViewStateXTranslation.setFloat(iconState, tx - child.left)
                h.fIconVisibleState.setInt(iconState, VISIBLE_DOT)
                showingOverflowDot = true
            } else {
                h.fIconVisibleState.setInt(iconState, VISIBLE_HIDDEN)
            }
        }

        h.fNicFirstOverflowIndex.setInt(nic, firstOverflowIndex)
        h.fNicWasOverflowForced.setBoolean(nic, wasOverflowForced)
        h.fNicVisualOverflowStart.setFloat(nic, visualOverflowStart)
        h.fNicIsShowingOverflowDot.setBoolean(nic, showingOverflowDot)
        if (firstVisibleState != null) {
            h.fNicFirstVisibleIconState.set(nic, firstVisibleState)
        }
    }

    private fun resetNicChildrenScale(nic: ViewGroup) {
        for (i in 0 until nic.childCount) {
            val child = nic.getChildAt(i) ?: continue
            child.scaleX = 1f
            child.scaleY = 1f
            child.translationY = 0f
        }
    }

    private fun isOurNic(nic: View): Boolean {
        if (NIC_TAG == nic.tag) return true
        val parent = nic.parent as? View
        return parent != null && ROW2_TAG == parent.tag
    }

    private fun isPortraitRotation(rotation: Int): Boolean {
        return rotation == Surface.ROTATION_0 || rotation == Surface.ROTATION_180
    }

    private fun isPortraitConfig(context: Context): Boolean {
        return context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    }

    private fun dpToPx(context: Context, dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            context.resources.displayMetrics
        ).roundToInt()
    }
}
