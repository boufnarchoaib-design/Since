package com.since.timetracker.data

/** One yearly or heads-up alert. [years] is 0 when [target] is the date itself. */
data class Occasion(val alertDay: Ymd, val target: Ymd, val years: Int, val daysAhead: Int) {
    fun message(subject: String): String {
        val what = if (years == 0) subject else tr("{0} since {1}", DateMath.plural(years, TimeUnitName.YEAR), subject)
        return when (daysAhead) {
            0 -> "$what!"
            1 -> tr("Tomorrow: {0}", what)
            else -> tr("In {0}: {1}", DateMath.plural(daysAhead, TimeUnitName.DAY), what)
        }
    }
}

object Occasions {
    /** Choices for how many days ahead a heads-up can come. */
    val HEADS_UP_CHOICES = listOf(1, 7, 30)
    private const val LOOKAHEAD_DAYS = 400

    /**
     * Alerts from [today] on, about a year ahead. The day of a future date itself isn't included,
     * because the countdown alert covers it.
     */
    fun upcoming(iso: String, config: NotifConfig, today: Ymd = DateMath.today()): List<Occasion> {
        val base = DateMath.parse(iso)
        val todayIso = today.toIso()
        val last = DateMath.dateAfterDays(todayIso, LOOKAHEAD_DAYS).toIso()
        val firstYear = maxOf(base.y, today.y)
        // Two years past the first one, so a 30 day heads-up for a January date is found in December
        return (firstYear..firstYear + 2).flatMap { year ->
            val target = Ymd(year, base.m, minOf(base.d, DateMath.daysInMonth(year, base.m)))
            val years = year - base.y
            buildList {
                if (config.anniversaryAlert && years > 0) add(0)
                addAll(config.headsUpDays)
            }.map { ahead ->
                Occasion(DateMath.dateAfterDays(target.toIso(), -ahead), target, years, ahead)
            }
        }.filter { it.alertDay.toIso() in todayIso..last }
            .sortedBy { it.alertDay.toIso() }
    }
}
