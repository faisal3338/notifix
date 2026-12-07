package com.faisal.notifix.hooks

import android.content.SharedPreferences
import android.os.Build
import android.service.notification.StatusBarNotification
import com.faisal.notifix.NotifixModule
import com.faisal.notifix.NotifixPrefs
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

/**
 * Hooks SystemUI ShadeListBuilder to collapse sections into one and sort by time.
 */
internal object SystemUiSortHook {

    private const val TAG = "Notifix-SystemUI-Sort"
    private const val SHADE_LIST_BUILDER =
        "com.android.systemui.statusbar.notification.collection.ShadeListBuilder"
    private const val PIPELINE_ENTRY =
        "com.android.systemui.statusbar.notification.collection.PipelineEntry"
    private const val LIST_ENTRY =
        "com.android.systemui.statusbar.notification.collection.ListEntry"
    private const val GROUP_ENTRY =
        "com.android.systemui.statusbar.notification.collection.GroupEntry"
    private const val NOTIFICATION_ENTRY =
        "com.android.systemui.statusbar.notification.collection.NotificationEntry"

    private val hookedClassLoaders: MutableSet<ClassLoader> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    @Volatile
    private var loggedFirstApply = false

    fun init(module: NotifixModule, classLoader: ClassLoader, prefs: SharedPreferences?) {
        if (Build.VERSION.SDK_INT < 36) {
            module.logInfo(TAG, "Skipping: unsupported SDK ${Build.VERSION.SDK_INT}")
            return
        }
        if (runCatching { classLoader.loadClass(SHADE_LIST_BUILDER) }.isFailure) {
            return
        }
        if (!hookedClassLoaders.add(classLoader)) {
            return
        }
        if (Build.VERSION.SDK_INT > 36) {
            module.logWarn(TAG, "SDK ${Build.VERSION.SDK_INT} (>36), attempting Android 16 hooks")
        }

        try {
            val shadeListBuilderClass = classLoader.loadClass(SHADE_LIST_BUILDER)
            val pipelineEntryClass = classLoader.loadClass(PIPELINE_ENTRY)
            val listEntryClass = classLoader.loadClass(LIST_ENTRY)
            val groupEntryClass = runCatching { classLoader.loadClass(GROUP_ENTRY) }.getOrNull()
            val notifEntryClass = classLoader.loadClass(NOTIFICATION_ENTRY)

            val setSectionersMethod: Method = shadeListBuilderClass.getDeclaredMethod(
                "setSectioners",
                List::class.java
            ).apply { isAccessible = true }

            val applyNewNotifListMethod: Method = shadeListBuilderClass.getDeclaredMethod(
                "applyNewNotifList"
            ).apply { isAccessible = true }

            val newNotifListField: Field = shadeListBuilderClass.getDeclaredField("mNewNotifList")
                .apply { isAccessible = true }

            val asListEntryMethod: Method = pipelineEntryClass.getDeclaredMethod("asListEntry")
                .apply { isAccessible = true }
            val getRepresentativeEntryMethod: Method =
                listEntryClass.getDeclaredMethod("getRepresentativeEntry")
                    .apply { isAccessible = true }
            val getRawChildrenMethod: Method? = groupEntryClass?.let { cls ->
                runCatching { cls.getDeclaredMethod("getRawChildren").apply { isAccessible = true } }
                    .getOrNull()
            }
            val entrySbnField: Field = notifEntryClass.getDeclaredField("mSbn")
                .apply { isAccessible = true }

            val childComparator = Comparator<Any?> { a, b ->
                NotificationSortHelper.compareByPinnedThenPostTime(
                    extractEntrySbn(a, entrySbnField),
                    extractEntrySbn(b, entrySbnField)
                )
            }

            module.hook(setSectionersMethod).intercept { chain ->
                if (!NotifixPrefs.isSortEnabled(prefs, NotifixPrefs.currentAppContext())) {
                    return@intercept chain.proceed()
                }
                // Empty list leaves only ShadeListBuilder.DEFAULT_SECTIONER,
                // placing all notifications into one headerless section.
                val args = arrayOf<Any?>(Collections.emptyList<Any>())
                chain.proceed(args)
            }
            module.logInfo(TAG, "Hooked ShadeListBuilder.setSectioners()")

            module.hook(applyNewNotifListMethod).intercept { chain ->
                try {
                    val thisObj = chain.thisObject
                    if (thisObj != null &&
                        NotifixPrefs.isSortEnabled(prefs, NotifixPrefs.currentAppContext())
                    ) {
                        @Suppress("UNCHECKED_CAST")
                        val newNotifList = newNotifListField.get(thisObj) as? MutableList<Any?>
                        if (newNotifList != null) {
                            if (groupEntryClass != null && getRawChildrenMethod != null) {
                                for (item in newNotifList) {
                                    if (item != null && groupEntryClass.isInstance(item)) {
                                        @Suppress("UNCHECKED_CAST")
                                        val children = getRawChildrenMethod.invoke(item) as? MutableList<Any?>
                                        if (children != null && children.size > 1) {
                                            Collections.sort(children, childComparator)
                                        }
                                    }
                                }
                            }
                            if (newNotifList.size > 1) {
                                Collections.sort(newNotifList) { a, b ->
                                    NotificationSortHelper.compareByPinnedThenPostTime(
                                        extractEffectiveSbn(
                                            a,
                                            asListEntryMethod,
                                            getRepresentativeEntryMethod,
                                            groupEntryClass,
                                            getRawChildrenMethod,
                                            entrySbnField
                                        ),
                                        extractEffectiveSbn(
                                            b,
                                            asListEntryMethod,
                                            getRepresentativeEntryMethod,
                                            groupEntryClass,
                                            getRawChildrenMethod,
                                            entrySbnField
                                        )
                                    )
                                }
                            }
                            if (!loggedFirstApply && newNotifList.size > 1) {
                                loggedFirstApply = true
                                module.logInfo(
                                    TAG,
                                    "Sorted ${newNotifList.size} entries in applyNewNotifList()"
                                )
                            }
                        }
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "applyNewNotifList error", t)
                }
                chain.proceed()
            }
            module.logInfo(TAG, "Hooked ShadeListBuilder.applyNewNotifList()")
        } catch (t: Throwable) {
            module.logError(TAG, "Init failed", t)
        }
    }

    private fun extractEntrySbn(entry: Any?, entrySbnField: Field): StatusBarNotification? {
        if (entry == null) return null
        return runCatching { entrySbnField.get(entry) as? StatusBarNotification }.getOrNull()
    }

    private fun extractEffectiveSbn(
        pipelineEntry: Any?,
        asListEntryMethod: Method,
        getRepresentativeEntryMethod: Method,
        groupEntryClass: Class<*>?,
        getRawChildrenMethod: Method?,
        entrySbnField: Field
    ): StatusBarNotification? {
        if (pipelineEntry == null) return null
        val listEntry = asListEntryMethod.invoke(pipelineEntry) ?: return null
        val repSbn = extractEntrySbn(getRepresentativeEntryMethod.invoke(listEntry), entrySbnField)
        if (groupEntryClass == null || getRawChildrenMethod == null || !groupEntryClass.isInstance(listEntry)) {
            return repSbn
        }
        val children = getRawChildrenMethod.invoke(listEntry) as? List<*> ?: return repSbn
        var best = repSbn
        for (child in children) {
            val childSbn = extractEntrySbn(child, entrySbnField) ?: continue
            if (best == null || NotificationSortHelper.compareByPinnedThenPostTime(childSbn, best) < 0) {
                best = childSbn
            }
        }
        return best
    }
}
