package com.since.timetracker.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderQueueTest {
    private val now = 1_000L
    private fun alert(source: String, at: Long) = ScheduledOccurrence(source, at, "title", "body")

    @Test
    fun dueAlertThatNeverCameIsMissed() {
        val late = alert("a|recurring", 900)
        val next = alert("a|recurring", 2_000)
        val (missed, ahead) = ReminderScheduler.splitDue(listOf(next, late), setOf(late.key, next.key), now)
        assertEquals(listOf(late), missed)
        assertEquals(listOf(next), ahead)
    }

    @Test
    fun shownAlertDoesNotComeAgain() {
        val (missed, _) = ReminderScheduler.splitDue(listOf(alert("a|recurring", 900)), emptySet(), now)
        assertEquals(emptyList<ScheduledOccurrence>(), missed)
    }

    @Test
    fun movingAnAlertIntoThePastDoesNotSendIt() {
        val before = alert("a|recurring", 2_000)
        val after = alert("a|recurring", 900)
        val (missed, ahead) = ReminderScheduler.splitDue(listOf(after), setOf(before.key), now)
        assertEquals(emptyList<ScheduledOccurrence>(), missed + ahead)
    }

    @Test
    fun alertsAheadAreInOrder() {
        val (_, ahead) = ReminderScheduler.splitDue(listOf(alert("b", 3_000), alert("a", 2_000)), emptySet(), now)
        assertEquals(listOf(2_000L, 3_000L), ahead.map { it.atMillis })
    }
}
