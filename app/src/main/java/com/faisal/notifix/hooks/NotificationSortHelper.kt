package com.faisal.notifix.hooks

import android.app.Notification
import android.service.notification.StatusBarNotification
import java.lang.reflect.Method

/**
 * Shared comparator logic for pinning ongoing, media, and foreground-service
 * notifications on top and sorting all notifications by postTime (newest first).
 */
internal object NotificationSortHelper {

    private val isMediaNotificationMethod: Method? by lazy {
        try {
            Notification::class.java.getDeclaredMethod("isMediaNotification").apply {
                isAccessible = true
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun isPinned(sbn: StatusBarNotification?): Boolean {
        if (sbn == null) return false
        if (sbn.isOngoing) return true
        val notification = sbn.notification ?: return false
        if ((notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) {
            return true
        }
        return isMediaNotification(notification)
    }

    private fun isMediaNotification(notification: Notification): Boolean {
        try {
            val result = isMediaNotificationMethod?.invoke(notification)
            if (result is Boolean) {
                return result
            }
        } catch (_: Throwable) {
            // Fallback to public API check if hidden method is unavailable.
        }
        return notification.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
    }

    fun compareByPinnedThenPostTime(
        left: StatusBarNotification?,
        right: StatusBarNotification?
    ): Int {
        if (left === right) return 0
        if (left == null) return 1
        if (right == null) return -1

        val leftPinned = isPinned(left)
        val rightPinned = isPinned(right)
        if (leftPinned != rightPinned) {
            return if (leftPinned) -1 else 1
        }

        val timeCmp = right.postTime.compareTo(left.postTime)
        if (timeCmp != 0) return timeCmp

        val leftKey = left.key
        val rightKey = right.key
        return when {
            leftKey == null && rightKey == null -> 0
            leftKey == null -> 1
            rightKey == null -> -1
            else -> leftKey.compareTo(rightKey)
        }
    }
}
