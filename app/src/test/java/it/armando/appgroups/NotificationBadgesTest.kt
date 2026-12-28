package it.armando.appgroups

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationBadgesTest {
    private fun item(
        pkg: String,
        user: Long = 0L,
        groupKey: String? = null,
        isGroupSummary: Boolean = false,
        isOngoing: Boolean = false,
        canShowBadge: Boolean = true,
        number: Int = 0,
    ) = NotificationItem(
        pkg = pkg,
        user = user,
        groupKey = groupKey,
        isGroupSummary = isGroupSummary,
        isOngoing = isOngoing,
        canShowBadge = canShowBadge,
        number = number,
    )

    @Test
    fun filtersOngoingAndDisabledBadge() {
        val counts = computeBadgeCounts(
            listOf(
                item("com.music", isOngoing = true),
                item("com.silent", canShowBadge = false),
                item("com.chat"),
            ),
        )
        assertEquals(mapOf(AppBadgeKey("com.chat", 0L) to 1), counts)
    }

    @Test
    fun avoidsDoubleCountingGroupSummaryWhenChildrenExist() {
        val counts = computeBadgeCounts(
            listOf(
                item("com.mail", groupKey = "g1", isGroupSummary = true, number = 2),
                item("com.mail", groupKey = "g1"),
                item("com.mail", groupKey = "g1"),
            ),
        )
        assertEquals(mapOf(AppBadgeKey("com.mail", 0L) to 2), counts)
    }

    @Test
    fun keepsStandaloneGroupSummaryWhenNoChildrenExist() {
        val counts = computeBadgeCounts(
            listOf(
                item("com.mail", groupKey = "g1", isGroupSummary = true, number = 3),
            ),
        )
        assertEquals(mapOf(AppBadgeKey("com.mail", 0L) to 3), counts)
    }

    @Test
    fun usesNotificationNumberWhenGreaterThanOne() {
        val counts = computeBadgeCounts(
            listOf(
                item("com.chat", number = 4),
                item("com.chat", number = 0),
            ),
        )
        assertEquals(mapOf(AppBadgeKey("com.chat", 0L) to 5), counts)
    }

    @Test
    fun separatesProfilesAndDeduplicatesGroupAppsByPackageAndUser() {
        val counts = computeBadgeCounts(
            listOf(
                item("com.chat", user = 0L, number = 2),
                item("com.chat", user = 10L, number = 5),
                item("com.mail", user = 0L, number = 3),
            ),
        )
        val group = Group(
            id = "g1",
            label = "Work",
            apps = listOf(
                AppRef("com.chat", "ActivityA", 0L),
                AppRef("com.chat", "ActivityB", 0L),
                AppRef("com.chat", "ActivityA", 10L),
                AppRef("com.mail", "Main", 0L),
            ),
        )
        assertEquals(10, groupBadgeCount(group, counts))
    }

    @Test
    fun formatsBadgeCountWithCapAt99Plus() {
        assertEquals("1", formatBadgeCount(1))
        assertEquals("99", formatBadgeCount(99))
        assertEquals("99+", formatBadgeCount(100))
    }
}
