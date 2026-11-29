package com.faisal.notifix.hooks

import android.os.Build
import android.service.notification.StatusBarNotification
import com.faisal.notifix.NotifixModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections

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
    private const val NOTIFICATION_ENTRY =
        "com.android.systemui.statusbar.notification.collection.NotificationEntry"

    @Volatile
    private var loggedFirstApply = false

    fun init(module: NotifixModule, classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT < 36) {
            module.logInfo(TAG, "Skipping: unsupported SDK ${Build.VERSION.SDK_INT}")
            return
        }
        if (Build.VERSION.SDK_INT > 36) {
            module.logWarn(TAG, "SDK ${Build.VERSION.SDK_INT} (>36), attempting Android 16 hooks")
        }

        try {
            val shadeListBuilderClass = classLoader.loadClass(SHADE_LIST_BUILDER)
            val pipelineEntryClass = classLoader.loadClass(PIPELINE_ENTRY)
            val listEntryClass = classLoader.loadClass(LIST_ENTRY)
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
            val entrySbnField: Field = notifEntryClass.getDeclaredField("mSbn")
                .apply { isAccessible = true }

            module.hook(setSectionersMethod).intercept { chain ->
                // Empty list leaves only ShadeListBuilder.DEFAULT_SECTIONER,
                // placing all notifications into one headerless section.
                val args = arrayOf<Any?>(Collections.emptyList<Any>())
                chain.proceed(args)
            }
            module.logInfo(TAG, "Hooked ShadeListBuilder.setSectioners()")

            module.hook(applyNewNotifListMethod).intercept { chain ->
                try {
                    val thisObj = chain.thisObject
                    if (thisObj != null) {
                        @Suppress("UNCHECKED_CAST")
                        val newNotifList = newNotifListField.get(thisObj) as? MutableList<Any?>
                        if (newNotifList != null && newNotifList.size > 1) {
                            Collections.sort(newNotifList) { a, b ->
                                NotificationSortHelper.compareByPinnedThenPostTime(
                                    extractSbn(a, asListEntryMethod, getRepresentativeEntryMethod, entrySbnField),
                                    extractSbn(b, asListEntryMethod, getRepresentativeEntryMethod, entrySbnField)
                                )
                            }
                            if (!loggedFirstApply) {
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

    private fun extractSbn(
        pipelineEntry: Any?,
        asListEntryMethod: Method,
        getRepresentativeEntryMethod: Method,
        entrySbnField: Field
    ): StatusBarNotification? {
        if (pipelineEntry == null) return null
        val listEntry = asListEntryMethod.invoke(pipelineEntry) ?: return null
        val repEntry = getRepresentativeEntryMethod.invoke(listEntry) ?: return null
        return entrySbnField.get(repEntry) as? StatusBarNotification
    }
}
