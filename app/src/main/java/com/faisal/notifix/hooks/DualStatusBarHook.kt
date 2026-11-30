package com.faisal.notifix.hooks

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Insets
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import com.faisal.notifix.NotifixModule
import com.faisal.notifix.NotifixPrefs
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Dual Status Bar hook (Step B: expanded window height/insets + notification icons in Row 2).
 *
 * Targets EvolutionX Android 16 SystemUI classes directly (no bootclasspath hooks):
 * - StatusBarWindowControllerImpl.getBarLayoutParamsForRotation(int)
 * - StatusBarWindowControllerImpl.apply(State)
 * - PhoneStatusBarView.updateStatusBarHeight()
 * - CollapsedStatusBarFragment.onViewCreated(View, Bundle)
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
    private const val CLS_HOME_SB_VIEW_BINDER_IMPL =
        "com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinderImpl"
    private const val CLS_HOME_SB_HIDE_RUNNABLE =
        "com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinderImpl\$hide\$1"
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

    @Volatile
    private var stockMaxIcons: Int = 4

    private class ReflectionHandles(cl: ClassLoader) {
        val sbWindowControllerClass: Class<*> = cl.loadClass(CLS_SB_WINDOW_CONTROLLER_IMPL)
        val sbWindowStateClass: Class<*> = cl.loadClass(CLS_SB_WINDOW_STATE)
        val phoneSbViewClass: Class<*> = cl.loadClass(CLS_PHONE_SB_VIEW)
        val collapsedSbFragmentClass: Class<*> = cl.loadClass(CLS_COLLAPSED_SB_FRAGMENT)
        val insetsFrameProviderClass: Class<*> = cl.loadClass(CLS_INSETS_FRAME_PROVIDER)
        val nicClass: Class<*> = cl.loadClass(CLS_NOTIFICATION_ICON_CONTAINER)
        val homeBinderClass: Class<*> = cl.loadClass(CLS_HOME_SB_VIEW_BINDER_IMPL)
        val homeHideRunnableClass: Class<*> = cl.loadClass(CLS_HOME_SB_HIDE_RUNNABLE)
        val homeEmit14Class: Class<*> = cl.loadClass(CLS_HOME_SB_EMIT_14_1)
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

        val updateWindowHeightMethod: Method = phoneSbViewClass.getDeclaredMethod(
            "updateWindowHeight"
        ).apply { isAccessible = true }

        val onViewCreatedMethod: Method = collapsedSbFragmentClass.getDeclaredMethod(
            "onViewCreated",
            View::class.java,
            Bundle::class.java
        ).apply { isAccessible = true }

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

        val adjustVisibilityMethod: Method = homeBinderClass.getDeclaredMethod(
            "adjustVisibility",
            View::class.java,
            visibilityModelClass
        ).apply { isAccessible = true }

        val hideInitiallyMethod: Method = homeBinderClass.getDeclaredMethod(
            "hideInitially",
            Int::class.javaPrimitiveType,
            View::class.java
        ).apply { isAccessible = true }

        val hideRunnableRunMethod: Method = homeHideRunnableClass.getDeclaredMethod(
            "run"
        ).apply { isAccessible = true }

        val emit14Method: Method = homeEmit14Class.getDeclaredMethod(
            "emit",
            Any::class.java,
            continuationClass
        ).apply { isAccessible = true }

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
        val fStatusBarContents: Field = field(phoneSbViewClass, "mStatusBarContents")
        val fNotificationIconAreaInner: Field = field(collapsedSbFragmentClass, "mNotificationIconAreaInner")
        val fNicViewBinder: Field = field(collapsedSbFragmentClass, "mNicViewBinder")
        val fNicBinderViewModel: Field = field(nicBinderClass, "viewModel")
        val fNicVmMaxIcons: Field = field(nicViewModelClass, "maxIcons")
        val fNicMaxIcons: Field = field(nicClass, "mMaxIcons")
        val fHideThisHide: Field = field(homeHideRunnableClass, "\$this_hide")
        val fEmit14NotifArea: Field = field(homeEmit14Class, "\$notificationIconsArea")
        val fProvidedInsets: Field = field(WindowManager.LayoutParams::class.java, "providedInsets")
        val fParamsForRotation: Field = field(WindowManager.LayoutParams::class.java, "paramsForRotation")

        private fun field(clazz: Class<*>, name: String): Field =
            clazz.getDeclaredField(name).apply { isAccessible = true }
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

        module.logInfo(TAG, "Initializing DualStatusBar Step B")

        try {
            val h = ReflectionHandles(classLoader)

            // 1. Expand initial LayoutParams & providedInsets for portrait rotations.
            module.hook(h.getBarLayoutParamsForRotationMethod).intercept { chain ->
                val lp = chain.proceed() as? WindowManager.LayoutParams ?: return@intercept null
                try {
                    val ctx = h.fContext.get(chain.thisObject) as? Context
                    val rotation = chain.getArg(0) as? Int ?: Surface.ROTATION_0
                    if (ctx != null &&
                        NotifixPrefs.isDualStatusBarEnabled(prefs, ctx) &&
                        isPortraitRotation(rotation)
                    ) {
                        val extraPx = dpToPx(ctx, NotifixPrefs.getDualStatusBarHeightDp(prefs, ctx))
                        expandLayoutParams(lp, extraPx, h)
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "getBarLayoutParamsForRotation error", t)
                }
                lp
            }

            // 2. Re-apply expanded height & providedInsets after StatusBarWindowControllerImpl.apply(State).
            module.hook(h.applyStateMethod).intercept { chain ->
                val result = chain.proceed()
                try {
                    val controller = chain.thisObject ?: return@intercept result
                    if (!h.fIsAttached.getBoolean(controller)) return@intercept result
                    val ctx = h.fContext.get(controller) as? Context ?: return@intercept result
                    if (!NotifixPrefs.isDualStatusBarEnabled(prefs, ctx)) return@intercept result

                    val lp = h.fLp.get(controller) as? WindowManager.LayoutParams ?: return@intercept result
                    val extraPx = dpToPx(ctx, NotifixPrefs.getDualStatusBarHeightDp(prefs, ctx))
                    var changed = false

                    if (isPortraitConfig(ctx) && lp.height > 0) {
                        lp.height += extraPx
                        changed = true
                    }

                    val perRot = h.fParamsForRotation.get(lp) as? Array<*>
                    if (perRot != null) {
                        for (rot in 0 until perRot.size) {
                            if (!isPortraitRotation(rot)) continue
                            val rotLp = perRot[rot] as? WindowManager.LayoutParams ?: continue
                            expandLayoutParams(rotLp, extraPx, h)
                            changed = true
                        }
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

            // 3. Expand PhoneStatusBarView height, keep Row 1 at stock row1Height, size Row 2.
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

            // 4. Attach Row 2 and move NotificationIconContainer into it on view creation.
            module.hook(h.onViewCreatedMethod).intercept { chain ->
                val result = chain.proceed()
                try {
                    val fragment = chain.thisObject
                    val sbView = chain.getArg(0) as? ViewGroup ?: return@intercept result
                    if (h.phoneSbViewClass.isInstance(sbView)) {
                        val nic = if (fragment != null) {
                            h.fNotificationIconAreaInner.get(fragment) as? View
                        } else {
                            null
                        }
                        if (nic != null) {
                            nic.tag = NIC_TAG
                            val curMax = h.fNicMaxIcons.getInt(nic)
                            if (curMax > 0) {
                                stockMaxIcons = curMax
                            }
                        }
                        if (fragment != null) {
                            try {
                                val binder = h.fNicViewBinder.get(fragment)
                                val vm = if (binder != null) h.fNicBinderViewModel.get(binder) else null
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
                        val row2 = ensureRow2View(sbView)
                        attachRow2PreDrawGuard(row2, prefs)
                        h.updateStatusBarHeightMethod.invoke(sbView)
                        h.updateWindowHeightMethod.invoke(sbView)
                        module.logInfo(TAG, "Attached Row 2 and bound NotificationIconContainer (nic=${nic != null})")
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "onViewCreated error", t)
                }
                result
            }

            // 5. Enforce maxIcons and keep Row 2 NotificationIconContainer visible during onMeasure & layout.
            val applyNicState: (View?) -> Unit = { nic ->
                if (nic != null && isOurNic(nic)) {
                    val active = NotifixPrefs.isDualStatusBarEnabled(prefs, nic.context) &&
                        isPortraitConfig(nic.context)
                    if (active) {
                        val maxIcons = NotifixPrefs.getDualStatusBarMaxIcons(prefs, nic.context)
                        h.fNicMaxIcons.setInt(nic, maxIcons)
                        if (nic.visibility != View.VISIBLE) {
                            nic.visibility = View.VISIBLE
                        }
                        if (nic.alpha != 1f) {
                            nic.alpha = 1f
                        }
                    } else {
                        h.fNicMaxIcons.setInt(nic, stockMaxIcons)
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
                try {
                    applyNicState(chain.thisObject as? View)
                } catch (t: Throwable) {
                    module.logError(TAG, "nicCalcTranslations error", t)
                }
                chain.proceed()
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
                    if (keepNicVisible(chain.getArg(0) as? View)) {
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

            module.hook(h.emit14Method).intercept { chain ->
                val result = chain.proceed()
                try {
                    val view = h.fEmit14NotifArea.get(chain.thisObject) as? View
                    keepNicVisible(view)
                } catch (t: Throwable) {
                    module.logError(TAG, "emit14 error", t)
                }
                result
            }

            // 7. Set ViewModel.maxIcons before bindWhileAttached starts collecting.
            module.hook(h.bindWhileAttachedMethod).intercept { chain ->
                try {
                    val nic = chain.getArg(0) as? View
                    val binder = chain.thisObject
                    if (nic != null && binder != null) {
                        val vm = h.fNicBinderViewModel.get(binder)
                        if (vm != null) {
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

            module.logInfo(TAG, "Hooked StatusBarWindowControllerImpl, PhoneStatusBarView, CollapsedStatusBarFragment, NotificationIconContainer")
        } catch (t: Throwable) {
            module.logError(TAG, "Init failed (falling back to stock SystemUI)", t)
        }
    }

    private fun expandLayoutParams(
        lp: WindowManager.LayoutParams,
        extraPx: Int,
        h: ReflectionHandles
    ) {
        if (lp.height > 0) {
            lp.height += extraPx
        }
        val providers = h.fProvidedInsets.get(lp) as? Array<*> ?: return
        for (provider in providers) {
            if (provider == null) continue
            val insetsSize = h.getInsetsSizeMethod.invoke(provider) as? Insets ?: continue
            if (insetsSize.top > 0) {
                val expanded = Insets.of(
                    insetsSize.left,
                    insetsSize.top + extraPx,
                    insetsSize.right,
                    insetsSize.bottom
                )
                h.setInsetsSizeMethod.invoke(provider, expanded)
            }
        }
    }

    private fun ensureRow2View(sbView: ViewGroup): FrameLayout {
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
            Gravity.BOTTOM
        )
        sbView.addView(row2, lp)
        return row2
    }

    private fun attachRow2PreDrawGuard(row2: FrameLayout, prefs: SharedPreferences?) {
        val id = row2.resources.getIdentifier("notificationIcons", "id", row2.context.packageName)
        if (row2.getTag(if (id != 0) id else 0x7f0b9999) == PREDRAW_TAG) return
        row2.setTag(if (id != 0) id else 0x7f0b9999, PREDRAW_TAG)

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
        val row2 = sbView.findViewWithTag<View>(ROW2_TAG) as? FrameLayout ?: ensureRow2View(sbView)
        val contents = h.fStatusBarContents.get(sbView) as? ViewGroup
        val pkg = sbView.context.packageName
        val centeredAreaId = sbView.resources.getIdentifier("centered_area", "id", pkg)
        val centeredArea = if (centeredAreaId != 0) sbView.findViewById<View>(centeredAreaId) else null
        val notifIconAreaId = sbView.resources.getIdentifier("notification_icon_area", "id", pkg)
        val notifIconArea = if (notifIconAreaId != 0) sbView.findViewById<ViewGroup>(notifIconAreaId) else null
        val nic = sbView.findViewWithTag<View>(NIC_TAG)
            ?: sbView.resources.getIdentifier("notificationIcons", "id", pkg).let { id ->
                if (id != 0) sbView.findViewById<View>(id) else null
            }

        val active = NotifixPrefs.isDualStatusBarEnabled(prefs, sbView.context) && isPortraitConfig(sbView.context)
        val sbLp = sbView.layoutParams ?: return
        val row1Height = sbLp.height

        if (active && row1Height > 0) {
            val extraPx = dpToPx(sbView.context, NotifixPrefs.getDualStatusBarHeightDp(prefs, sbView.context))
            sbLp.height = row1Height + extraPx
            sbView.layoutParams = sbLp

            if (contents != null) {
                val cLp = contents.layoutParams as? FrameLayout.LayoutParams
                if (cLp != null) {
                    cLp.height = row1Height
                    cLp.gravity = Gravity.TOP
                    contents.layoutParams = cLp
                }
            }
            if (centeredArea != null) {
                val caLp = centeredArea.layoutParams as? FrameLayout.LayoutParams
                if (caLp != null) {
                    caLp.height = row1Height
                    caLp.gravity = Gravity.TOP
                    centeredArea.layoutParams = caLp
                }
            }

            val r2Lp = row2.layoutParams as? FrameLayout.LayoutParams
                ?: FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, extraPx, Gravity.BOTTOM)
            r2Lp.height = extraPx
            r2Lp.gravity = Gravity.BOTTOM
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
                h.fNicMaxIcons.setInt(nic, NotifixPrefs.getDualStatusBarMaxIcons(prefs, sbView.context))
                nic.visibility = View.VISIBLE
                nic.alpha = 1f
            }
            if (notifIconArea != null) {
                notifIconArea.visibility = View.GONE
            }
        } else {
            if (contents != null) {
                val cLp = contents.layoutParams
                if (cLp != null && cLp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                    cLp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    contents.layoutParams = cLp
                }
            }
            if (centeredArea != null) {
                val caLp = centeredArea.layoutParams
                if (caLp != null && caLp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                    caLp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    centeredArea.layoutParams = caLp
                }
            }
            if (nic != null) {
                h.fNicMaxIcons.setInt(nic, stockMaxIcons)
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
        ).toInt()
    }
}
