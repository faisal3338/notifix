package com.faisal.notifix.hooks

import android.app.Notification
import android.content.SharedPreferences
import android.service.notification.StatusBarNotification
import com.faisal.notifix.NotifixModule
import com.faisal.notifix.NotifixPrefs
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executor

/**
 * Ensures that when a new notification arrives for an app with an existing notification group,
 * only the newest child notification is shown as a compact heads-up card instead of the
 * group summary (which expands and displays the entire group).
 */
internal object HeadsUpNewestOnlyHook {

    private const val TAG = "Notifix-HeadsUp"

    private const val CLS_HEADS_UP_COORDINATOR =
        "com.android.systemui.statusbar.notification.collection.coordinator.HeadsUpCoordinator"
    private const val CLS_POSTED_ENTRY =
        "com.android.systemui.statusbar.notification.collection.coordinator.HeadsUpCoordinator\$PostedEntry"
    private const val CLS_HUN_MUTATOR_IMPL =
        "com.android.systemui.statusbar.notification.collection.coordinator.HunMutatorImpl"
    private const val CLS_NOTIFICATION_ENTRY =
        "com.android.systemui.statusbar.notification.collection.NotificationEntry"
    private const val CLS_PIPELINE_ENTRY =
        "com.android.systemui.statusbar.notification.collection.PipelineEntry"
    private const val CLS_NOTIF_PIPELINE =
        "com.android.systemui.statusbar.notification.collection.NotifPipeline"
    private const val CLS_NOTIF_COLLECTION =
        "com.android.systemui.statusbar.notification.collection.NotifCollection"
    private const val CLS_HEADS_UP_MANAGER_IMPL =
        "com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl"
    private const val CLS_PLUGGABLE =
        "com.android.systemui.statusbar.notification.collection.listbuilder.pluggable.Pluggable"
    private const val CLS_UPDATE_SOURCE =
        "com.android.systemui.statusbar.notification.collection.notifcollection.UpdateSource"

    private val hookedClassLoaders: MutableSet<ClassLoader> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private class ReflectionHandles(cl: ClassLoader) {
        val coordinatorClass: Class<*> = cl.loadClass(CLS_HEADS_UP_COORDINATOR)
        val postedEntryClass: Class<*> = cl.loadClass(CLS_POSTED_ENTRY)
        val hunMutatorClass: Class<*> = cl.loadClass(CLS_HUN_MUTATOR_IMPL)
        val notifEntryClass: Class<*> = cl.loadClass(CLS_NOTIFICATION_ENTRY)
        val pipelineEntryClass: Class<*> = cl.loadClass(CLS_PIPELINE_ENTRY)
        val notifPipelineClass: Class<*> = cl.loadClass(CLS_NOTIF_PIPELINE)
        val notifCollectionClass: Class<*> = cl.loadClass(CLS_NOTIF_COLLECTION)
        val headsUpManagerImplClass: Class<*> = cl.loadClass(CLS_HEADS_UP_MANAGER_IMPL)
        val pluggableClass: Class<*> = cl.loadClass(CLS_PLUGGABLE)
        val updateSourceClass: Class<*>? = runCatching { cl.loadClass(CLS_UPDATE_SOURCE) }.getOrNull()
        val kotlinPairClass: Class<*> = cl.loadClass("kotlin.Pair")

        val handlePostedEntryMethod: Method = coordinatorClass.getDeclaredMethod(
            "handlePostedEntry",
            postedEntryClass,
            hunMutatorClass,
            String::class.java
        ).apply { isAccessible = true }

        val bindForAsyncHeadsUpMethod: Method = coordinatorClass.getDeclaredMethod(
            "bindForAsyncHeadsUp",
            postedEntryClass
        ).apply { isAccessible = true }

        val cancelHeadsUpBindMethod: Method = coordinatorClass.getDeclaredMethod(
            "cancelHeadsUpBind",
            notifEntryClass
        ).apply { isAccessible = true }

        val isEntryBindingMethod: Method = coordinatorClass.getDeclaredMethod(
            "isEntryBinding",
            pipelineEntryClass
        ).apply { isAccessible = true }

        val isHeadsUpEntryMethod: Method = headsUpManagerImplClass.getDeclaredMethod(
            "isHeadsUpEntry",
            String::class.java
        ).apply { isAccessible = true }

        val isPinnedByUserMethod: Method? = runCatching {
            headsUpManagerImplClass.getDeclaredMethod(
                "isPinnedByUser",
                String::class.java
            ).apply { isAccessible = true }
        }.getOrNull()

        val invalidateListMethod: Method = pluggableClass.getDeclaredMethod(
            "invalidateList",
            String::class.java
        ).apply { isAccessible = true }

        // Android 16 QPR / 17 (SDK 37):
        // (NotificationEntry, boolean wasAdded, UpdateSource wasUpdatedBy,
        //  boolean shouldHeadsUpEver, boolean shouldHeadsUpAgain,
        //  boolean isFromUserAction, boolean isHeadsUpEntry, boolean isPinnedByUser, boolean isBinding)
        val postedEntryCtor9: Constructor<*>? = updateSourceClass?.let { us ->
            runCatching {
                postedEntryClass.getDeclaredConstructor(
                    notifEntryClass,
                    Boolean::class.javaPrimitiveType,
                    us,
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        // Android 16 initial:
        // (NotificationEntry, boolean wasAdded, boolean wasUpdated,
        //  boolean shouldHeadsUpEver, boolean shouldHeadsUpAgain,
        //  boolean isPinnedByUser, boolean isHeadsUpEntry, boolean isBinding)
        val postedEntryCtor8: Constructor<*>? = runCatching {
            postedEntryClass.getDeclaredConstructor(
                notifEntryClass,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType
            ).apply { isAccessible = true }
        }.getOrNull()

        init {
            if (postedEntryCtor9 == null && postedEntryCtor8 == null) {
                throw NoSuchMethodException("Unsupported HeadsUpCoordinator\$PostedEntry constructor signature")
            }
        }

        val kotlinPairCtor: Constructor<*> = kotlinPairClass.getDeclaredConstructor(
            Any::class.java,
            Any::class.java
        ).apply { isAccessible = true }

        // HeadsUpCoordinator fields
        val fNotifPipeline: Field = field(coordinatorClass, "mNotifPipeline")
        val fPostedEntries: Field = field(coordinatorClass, "mPostedEntries")
        val fHeadsUpManager: Field = field(coordinatorClass, "mHeadsUpManager")
        val fNotifPromoter: Field = field(coordinatorClass, "mNotifPromoter")
        val fExecutor: Field = field(coordinatorClass, "mExecutor")

        // PostedEntry fields
        val fPeEntry: Field = field(postedEntryClass, "entry")
        val fPeKey: Field = field(postedEntryClass, "key")
        val fPeWasAdded: Field = field(postedEntryClass, "wasAdded")
        val fPeShouldHeadsUpEver: Field = field(postedEntryClass, "shouldHeadsUpEver")
        val fPeShouldHeadsUpAgain: Field = field(postedEntryClass, "shouldHeadsUpAgain")
        val fPeIsHeadsUpEntry: Field = field(postedEntryClass, "isHeadsUpEntry")
        val fPeIsBinding: Field = field(postedEntryClass, "isBinding")

        // Pipeline / Collection / Entry / Mutator fields
        val fNotifCollection: Field = field(notifPipelineClass, "mNotifCollection")
        val fReadOnlySet: Field = field(notifCollectionClass, "mReadOnlyNotificationSet")
        val fEntryKey: Field = field(pipelineEntryClass, "key")
        val fEntrySbn: Field = field(notifEntryClass, "mSbn")
        val fMutatorDeferred: Field = field(hunMutatorClass, "deferred")

        private fun field(clazz: Class<*>, name: String): Field =
            clazz.getDeclaredField(name).apply { isAccessible = true }
    }

    fun init(module: NotifixModule, classLoader: ClassLoader, prefs: SharedPreferences?) {
        if (runCatching { classLoader.loadClass(CLS_HEADS_UP_COORDINATOR) }.isFailure) {
            return
        }
        if (!hookedClassLoaders.add(classLoader)) {
            return
        }
        try {
            val h = ReflectionHandles(classLoader)
            module.hook(h.handlePostedEntryMethod).intercept { chain ->
                if (!NotifixPrefs.isHeadsUpNewestEnabled(prefs, NotifixPrefs.currentAppContext())) {
                    return@intercept chain.proceed()
                }
                onHandlePostedEntry(module, chain, h)
            }
            module.logInfo(TAG, "Hooked HeadsUpCoordinator.handlePostedEntry successfully")
        } catch (t: Throwable) {
            module.logError(TAG, "Failed to initialize hooks (fail-open, SystemUI behavior unchanged)", t)
        }
    }

    private fun onHandlePostedEntry(
        module: NotifixModule,
        chain: XposedInterface.Chain,
        h: ReflectionHandles
    ): Any? {
        try {
            val coordinator = chain.thisObject ?: return chain.proceed()
            val postedEntry = chain.getArg(0) ?: return chain.proceed()
            val hunMutator = chain.getArg(1)
            val reason = chain.getArg(2) as? String

            val summaryEntry = h.fPeEntry.get(postedEntry) ?: return chain.proceed()
            val summarySbn = h.fEntrySbn.get(summaryEntry) as? StatusBarNotification
                ?: return chain.proceed()
            val summaryNotif = summarySbn.notification ?: return chain.proceed()

            // Fast path: non-summary notifications (standalone or child) behave normally.
            if ((summaryNotif.flags and Notification.FLAG_GROUP_SUMMARY) == 0) {
                return chain.proceed()
            }

            // Only intercept when the summary would actually show or update a heads-up.
            val shouldHeadsUpEver = h.fPeShouldHeadsUpEver.getBoolean(postedEntry)
            if (!shouldHeadsUpEver) {
                return chain.proceed()
            }

            val notifPipeline = h.fNotifPipeline.get(coordinator) ?: return chain.proceed()
            val notifCollection = h.fNotifCollection.get(notifPipeline) ?: return chain.proceed()
            val allEntries = h.fReadOnlySet.get(notifCollection) as? Collection<*>
                ?: return chain.proceed()

            val groupKey = summarySbn.groupKey ?: return chain.proceed()
            val children = ArrayList<Any>()
            for (candidate in allEntries) {
                if (candidate == null || candidate === summaryEntry) continue
                val sbn = h.fEntrySbn.get(candidate) as? StatusBarNotification ?: continue
                if (groupKey == sbn.groupKey &&
                    (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
                ) {
                    children.add(candidate)
                }
            }

            // Edge case: app posted only a group summary and no children -> keep normal HUN.
            if (children.isEmpty()) {
                module.logDebug(TAG, "Allowing summary-only HUN for ${summarySbn.key} (0 children)")
                return chain.proceed()
            }

            // Suppress the group summary from becoming/staying a heads-up.
            val summaryKey = h.fPeKey.get(postedEntry) as? String ?: summarySbn.key
            val isSummaryHeadsUp = h.fPeIsHeadsUpEntry.getBoolean(postedEntry)
            val isSummaryBinding = h.fPeIsBinding.getBoolean(postedEntry)
            if (isSummaryBinding) {
                h.cancelHeadsUpBindMethod.invoke(coordinator, summaryEntry)
            }
            if (isSummaryHeadsUp && hunMutator != null) {
                @Suppress("UNCHECKED_CAST")
                val deferred = h.fMutatorDeferred.get(hunMutator) as? MutableList<Any>
                deferred?.add(h.kotlinPairCtor.newInstance(summaryKey, true))
            }

            // Check whether at least one child is already going to show/update HUN.
            val postedEntriesMap = h.fPostedEntries.get(coordinator) as? Map<*, *>
            val headsUpManager = h.fHeadsUpManager.get(coordinator)
            var childWillShowHun = false
            for (child in children) {
                val childKey = h.fEntryKey.get(child) as? String ?: continue
                val childPosted = postedEntriesMap?.get(childKey)
                val childShouldHun = childPosted != null &&
                    h.fPeShouldHeadsUpEver.getBoolean(childPosted) &&
                    (h.fPeWasAdded.getBoolean(childPosted) ||
                        h.fPeShouldHeadsUpAgain.getBoolean(childPosted) ||
                        h.fPeIsHeadsUpEntry.getBoolean(childPosted) ||
                        h.fPeIsBinding.getBoolean(childPosted))
                val childAlreadyActive = (headsUpManager != null &&
                    h.headsUpManagerImplClass.isInstance(headsUpManager) &&
                    h.isHeadsUpEntryMethod.invoke(headsUpManager, childKey) as Boolean) ||
                    (h.isEntryBindingMethod.invoke(coordinator, child) as Boolean)

                if (childShouldHun || childAlreadyActive) {
                    childWillShowHun = true
                    break
                }
            }

            if (childWillShowHun) {
                module.logDebug(
                    TAG,
                    "Suppressed group summary HUN key=$summaryKey pkg=${summarySbn.packageName} " +
                        "children=${children.size} reason=$reason (child already showing HUN)"
                )
                return null
            }

            // Fallback: summary alerted without an alerting child (e.g. summary-only update).
            // Transfer HUN to the newest child and invalidate promoter so it isolates for HUN.
            val newestChild = children.maxWithOrNull(
                compareBy<Any>(
                    { (h.fEntrySbn.get(it) as StatusBarNotification).notification.`when` },
                    { (h.fEntrySbn.get(it) as StatusBarNotification).postTime }
                )
            ) ?: return chain.proceed()

            val newestKey = h.fEntryKey.get(newestChild) as? String ?: return chain.proceed()
            val isChildHun = headsUpManager != null &&
                h.headsUpManagerImplClass.isInstance(headsUpManager) &&
                (h.isHeadsUpEntryMethod.invoke(headsUpManager, newestKey) as Boolean)
            val isChildPinned = headsUpManager != null &&
                h.headsUpManagerImplClass.isInstance(headsUpManager) &&
                ((h.isPinnedByUserMethod?.invoke(headsUpManager, newestKey) as? Boolean) == true)
            val isChildBinding = h.isEntryBindingMethod.invoke(coordinator, newestChild) as Boolean

            val syntheticPosted = buildSyntheticPostedEntry(
                h = h,
                entry = newestChild,
                isChildHun = isChildHun,
                isChildPinned = isChildPinned,
                isChildBinding = isChildBinding
            )
            h.bindForAsyncHeadsUpMethod.invoke(coordinator, syntheticPosted)

            val promoter = h.fNotifPromoter.get(coordinator)
            val executor = h.fExecutor.get(coordinator) as? Executor
            if (promoter != null && executor != null) {
                executor.execute {
                    try {
                        h.invalidateListMethod.invoke(promoter, "Notifix-transfer:$newestKey")
                    } catch (t: Throwable) {
                        module.logError(TAG, "Failed to invalidate promoter for $newestKey", t)
                    }
                }
            }

            module.logDebug(
                TAG,
                "Transferred summary HUN key=$summaryKey -> newestChild=$newestKey " +
                    "pkg=${summarySbn.packageName} reason=$reason"
            )
            return null
        } catch (t: Throwable) {
            module.logError(TAG, "Exception in handlePostedEntry hook; falling back to original", t)
            return chain.proceed()
        }
    }

    private fun buildSyntheticPostedEntry(
        h: ReflectionHandles,
        entry: Any,
        isChildHun: Boolean,
        isChildPinned: Boolean,
        isChildBinding: Boolean
    ): Any {
        h.postedEntryCtor9?.let { ctor9 ->
            return ctor9.newInstance(
                entry,
                false, // wasAdded
                null,  // wasUpdatedBy (UpdateSource?)
                true,  // shouldHeadsUpEver
                true,  // shouldHeadsUpAgain
                false, // isFromUserAction
                isChildHun,
                isChildPinned,
                isChildBinding
            )
        }
        val ctor8 = h.postedEntryCtor8
            ?: throw IllegalStateException("No PostedEntry constructor available")
        return ctor8.newInstance(
            entry,
            false, // wasAdded
            false, // wasUpdated
            true,  // shouldHeadsUpEver
            true,  // shouldHeadsUpAgain
            isChildPinned,
            isChildHun,
            isChildBinding
        )
    }
}
