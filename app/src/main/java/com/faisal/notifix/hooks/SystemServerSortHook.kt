package com.faisal.notifix.hooks

import android.os.Build
import android.service.notification.StatusBarNotification
import com.faisal.notifix.NotifixModule
import java.lang.reflect.Method
import java.util.Collections

/**
 * Hooks system_server (android scope) notification ranking.
 */
internal object SystemServerSortHook {

    private const val TAG = "Notifix-system_server"
    private const val RANKING_HELPER = "com.android.server.notification.RankingHelper"
    private const val NOTIFICATION_RECORD = "com.android.server.notification.NotificationRecord"

    @Volatile
    private var loggedFirstSort = false

    fun init(module: NotifixModule, classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT < 36) {
            module.logInfo(TAG, "Skipping: unsupported SDK ${Build.VERSION.SDK_INT}")
            return
        }
        if (Build.VERSION.SDK_INT > 36) {
            module.logWarn(TAG, "SDK ${Build.VERSION.SDK_INT} (>36), attempting Android 16 hooks")
        }

        try {
            val rankingHelperClass = classLoader.loadClass(RANKING_HELPER)
            val notificationRecordClass = classLoader.loadClass(NOTIFICATION_RECORD)
            val getSbnMethod: Method = notificationRecordClass.getDeclaredMethod("getSbn").apply {
                isAccessible = true
            }
            val sortMethod: Method = rankingHelperClass.getDeclaredMethod(
                "sort",
                ArrayList::class.java
            ).apply { isAccessible = true }

            module.hook(sortMethod).intercept { chain ->
                val result = chain.proceed()
                try {
                    @Suppress("UNCHECKED_CAST")
                    val list = chain.getArg(0) as? ArrayList<Any?>
                    if (list != null && list.size > 1) {
                        Collections.sort(list) { a, b ->
                            NotificationSortHelper.compareByPinnedThenPostTime(
                                extractSbn(a, getSbnMethod),
                                extractSbn(b, getSbnMethod)
                            )
                        }
                        if (!loggedFirstSort) {
                            loggedFirstSort = true
                            module.logInfo(TAG, "Sorted ${list.size} records in RankingHelper.sort()")
                        }
                    }
                } catch (t: Throwable) {
                    module.logError(TAG, "RankingHelper.sort() error", t)
                }
                result
            }
            module.logInfo(TAG, "Hooked RankingHelper.sort(ArrayList)")
        } catch (t: Throwable) {
            module.logError(TAG, "Init failed", t)
        }
    }

    private fun extractSbn(
        notificationRecord: Any?,
        getSbnMethod: Method
    ): StatusBarNotification? {
        if (notificationRecord == null) return null
        return getSbnMethod.invoke(notificationRecord) as? StatusBarNotification
    }
}
