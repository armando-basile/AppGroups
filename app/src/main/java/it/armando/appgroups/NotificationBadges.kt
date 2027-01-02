package it.armando.appgroups

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

data class AppBadgeKey(val pkg: String, val user: Long)

data class NotificationItem(
    val pkg: String,
    val user: Long,
    val groupKey: String?,
    val isGroupSummary: Boolean,
    val isOngoing: Boolean,
    val canShowBadge: Boolean,
    val number: Int,
)

/**
 * Computes active notification badge counts per (package, user) from the current status bar notifications.
 * Filters out ongoing/foreground notifications and channels with badges disabled, and avoids double-counting
 * group summary notifications when individual child notifications are present.
 */
fun computeBadgeCounts(items: List<NotificationItem>): Map<AppBadgeKey, Int> {
    val eligible = items.filter { item ->
        !item.isOngoing && item.canShowBadge
    }
    if (eligible.isEmpty()) return emptyMap()

    // Track (pkg, user, groupKey) groups that have at least one non-summary notification.
    val groupsWithChildren = HashSet<Triple<String, Long, String>>()
    for (item in eligible) {
        if (!item.isGroupSummary && !item.groupKey.isNullOrEmpty()) {
            groupsWithChildren.add(Triple(item.pkg, item.user, item.groupKey))
        }
    }

    val counts = HashMap<AppBadgeKey, Int>()
    for (item in eligible) {
        if (item.isGroupSummary && !item.groupKey.isNullOrEmpty() &&
            Triple(item.pkg, item.user, item.groupKey) in groupsWithChildren
        ) {
            continue
        }
        val key = AppBadgeKey(item.pkg, item.user)
        val contribution = if (item.number > 1) item.number else 1
        counts[key] = (counts[key] ?: 0) + contribution
    }
    return counts
}

/** Sums notification counts across the apps in a group, deduplicating by (package, user). */
fun groupBadgeCount(group: Group, counts: Map<AppBadgeKey, Int>): Int {
    if (counts.isEmpty() || group.apps.isEmpty()) return 0
    val seen = HashSet<AppBadgeKey>(group.apps.size)
    var total = 0
    for (app in group.apps) {
        if (app.isWeb) continue // web apps have no notifications of their own
        val key = AppBadgeKey(app.pkg, app.user)
        if (seen.add(key)) {
            total += counts[key] ?: 0
        }
    }
    return total
}

fun formatBadgeCount(count: Int): String = if (count > 99) "99+" else count.toString()

object NotificationBadgeStore {
    private const val PREFS = "badges"
    private const val KEY_ENABLED = "enabled"

    private val _counts = MutableStateFlow<Map<AppBadgeKey, Int>>(emptyMap())
    val counts: StateFlow<Map<AppBadgeKey, Int>> = _counts.asStateFlow()

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
        if (!enabled) {
            updateCounts(context, emptyMap())
        } else {
            BadgeNotificationListener.ensureBound(context)
        }
        WidgetHelper.updateAll(context)
    }

    fun hasListenerAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun isActive(context: Context): Boolean = isEnabled(context) && hasListenerAccess(context)

    fun groupCount(context: Context, group: Group): Int {
        if (!isActive(context)) return 0
        return groupBadgeCount(group, _counts.value)
    }

    internal fun updateCounts(context: Context, newCounts: Map<AppBadgeKey, Int>) {
        val oldCounts = _counts.value
        if (oldCounts == newCounts) return
        _counts.value = newCounts
        WidgetHelper.updateForChangedCounts(context, oldCounts, newCounts)
    }
}

class BadgeNotificationListener : NotificationListenerService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = Runnable { refreshNow() }
    private var connected = false

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        activeInstance = WeakReference(this)
        refreshNow()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
        mainHandler.removeCallbacks(refreshRunnable)
        if (activeInstance?.get() === this) activeInstance = null
        NotificationBadgeStore.updateCounts(this, emptyMap())
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        scheduleRefresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        scheduleRefresh()
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        scheduleRefresh()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(refreshRunnable)
        if (activeInstance?.get() === this) activeInstance = null
        super.onDestroy()
    }

    private fun scheduleRefresh() {
        if (!connected) return
        mainHandler.removeCallbacks(refreshRunnable)
        mainHandler.postDelayed(refreshRunnable, DEBOUNCE_MS)
    }

    internal fun refreshNow() {
        if (!connected) return
        if (!NotificationBadgeStore.isEnabled(this)) {
            NotificationBadgeStore.updateCounts(this, emptyMap())
            return
        }
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val rankingMap = runCatching { currentRanking }.getOrNull()
        val userManager = getSystemService(UserManager::class.java)
        val ranking = Ranking()

        val items = ArrayList<NotificationItem>(active.size)
        for (sbn in active) {
            if (sbn.packageName == packageName) continue
            val notification = sbn.notification ?: continue
            val flags = notification.flags
            val isOngoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
                (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
            val isGroupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
            val canShowBadge = if (rankingMap != null && rankingMap.getRanking(sbn.key, ranking)) {
                ranking.canShowBadge()
            } else {
                true
            }
            val userSerial = userManager.getSerialNumberForUser(sbn.user)
            items.add(
                NotificationItem(
                    pkg = sbn.packageName,
                    user = userSerial,
                    groupKey = sbn.groupKey,
                    isGroupSummary = isGroupSummary,
                    isOngoing = isOngoing,
                    canShowBadge = canShowBadge,
                    number = notification.number,
                ),
            )
        }
        NotificationBadgeStore.updateCounts(this, computeBadgeCounts(items))
    }

    companion object {
        private const val DEBOUNCE_MS = 200L

        @Volatile
        private var activeInstance: WeakReference<BadgeNotificationListener>? = null

        fun requestRefresh() {
            activeInstance?.get()?.let { listener ->
                listener.mainHandler.post { listener.refreshNow() }
            }
        }

        /** Refreshes counts if connected, or asks Android to rebind the listener after an update or process restart. */
        fun ensureBound(context: Context) {
            if (!NotificationBadgeStore.isActive(context)) return
            val listener = activeInstance?.get()
            if (listener != null && listener.connected) {
                listener.mainHandler.post { listener.refreshNow() }
            } else {
                runCatching {
                    requestRebind(ComponentName(context.applicationContext, BadgeNotificationListener::class.java))
                }
            }
        }
    }
}
