package com.since.timetracker.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class OccasionsTest {
    private val original = Locale.getDefault()
    private val today = Ymd(2026, 12, 26)

    @Before
    fun useEnglish() = Locale.setDefault(Locale.US)

    @After
    fun restoreLanguage() = Locale.setDefault(original)

    private fun days(iso: String, config: NotifConfig) =
        Occasions.upcoming(iso, config, today).map { it.alertDay.toIso() }

    @Test
    fun nothingUnlessChosen() {
        assertTrue(Occasions.upcoming("2019-09-14", NotifConfig(), today).isEmpty())
    }

    @Test
    fun yearlyAlertIncludesTodayButNotTheDateItself() {
        val yearly = NotifConfig(anniversaryAlert = true)
        assertEquals(listOf("2026-12-26", "2027-12-26"), days("2020-12-26", yearly))
        assertEquals(listOf("2027-12-26"), days("2026-12-26", yearly))
        assertTrue(days("2027-04-09", yearly).isEmpty())
    }

    @Test
    fun leapDayFallsOnTheLastDayOfFebruary() {
        assertEquals(listOf("2027-02-28"), days("2020-02-29", NotifConfig(anniversaryAlert = true)))
    }

    @Test
    fun headsUpCrossesTheNewYear() {
        val config = NotifConfig(headsUpDays = listOf(1, 7, 30))
        // 30 days before January 10 has passed, so only the later two are left for this year
        assertEquals(listOf("2027-01-03", "2027-01-09", "2027-12-11", "2028-01-03", "2028-01-09"), days("2015-01-10", config))
    }

    @Test
    fun headsUpWorksForAFutureDate() {
        val found = Occasions.upcoming("2027-04-09", NotifConfig(headsUpDays = listOf(1, 7)), today)
        assertEquals(listOf("In 7 days: Rome", "Tomorrow: Rome"), found.map { it.message("Rome") })
    }

    @Test
    fun messagesCountTheYears() {
        val config = NotifConfig(anniversaryAlert = true, headsUpDays = listOf(7))
        val found = Occasions.upcoming("2026-01-20", config, today)
        assertEquals(listOf("In 7 days: 1 year since Rome", "1 year since Rome!"), found.take(2).map { it.message("Rome") })
    }
}
