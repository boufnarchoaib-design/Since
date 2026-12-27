package com.since.timetracker.data

import org.json.JSONObject
import java.util.Calendar

/** How the lock screen counts. The keys are stored, so never rename them. */
enum class LockCounter(val key: String, private val english: String) {
    DAYS_CLOCK("clock", "Days and clock"),
    DAYS("days", "Days"),
    FULL("full", "Years, months, days"),
    NONE("none", "No counter");

    val label: String get() = tr(english)
}

/** The texts of one lock screen row. [clock] is null when no running clock should show. */
data class LockRow(
    val title: String,
    val date: String,
    val count: String,
    val label: String,
    val clock: TimeParts?
)

data class AlertText(val title: String, val body: String)

/** What the lock screen (widget and ongoing notification) and the reminders show. */
data class DisplayConfig(
    val lockIcon: Boolean = true,
    val lockTitle: Boolean = true,
    val lockDate: Boolean = false,
    val lockCounter: LockCounter = LockCounter.DAYS_CLOCK,
    val alertIcon: Boolean = true,
    val alertTitle: Boolean = true,
    val alertMessage: Boolean = true
) {
    fun lockRow(moment: Moment, hideDetails: Boolean, now: Calendar = Calendar.getInstance()): LockRow {
        val today = Ymd(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH))
        val diff = DateMath.calc(moment.date, today)
        val isToday = diff.totalDays == 0
        val time = DateMath.timeParts(moment.date, now)

        val name = nameOf(moment, lockIcon, lockTitle)
        val date = if (lockDate) DateMath.formatDate(moment.date) else ""
        val title = when {
            hideDetails -> tr("Saved date")
            name.isNotEmpty() -> name
            date.isNotEmpty() -> date
            else -> tr("Saved date")
        }
        val count = when {
            lockCounter == LockCounter.NONE -> ""
            isToday -> tr("Today")
            lockCounter == LockCounter.DAYS -> DateMath.shortDays(diff.totalDays)
            lockCounter == LockCounter.FULL -> DateMath.shortParts(diff)
            // The day before a date only the clock is left
            time.days == 0 -> ""
            else -> DateMath.shortDays(time.days)
        }
        return LockRow(
            title = title,
            date = if (hideDetails || name.isEmpty()) "" else date,
            count = count,
            label = when {
                lockCounter == LockCounter.NONE || isToday -> ""
                diff.future -> tr("left")
                else -> tr("ago")
            },
            clock = time.takeIf { lockCounter == LockCounter.DAYS_CLOCK && !isToday }
        )
    }

    /** What to call the date inside a message. */
    fun subject(moment: Moment): String = if (alertTitle) moment.title else tr("your date")

    /** [generic] is used when nothing else is left to show. */
    fun alertText(moment: Moment, message: String, generic: String, celebrate: Boolean = false): AlertText {
        val name = nameOf(moment, alertIcon, alertTitle)
        return AlertText(
            title = when {
                name.isEmpty() -> "Since"
                celebrate -> "🎉 $name"
                else -> name
            },
            body = when {
                alertMessage -> message
                name.isEmpty() -> generic
                else -> ""
            }
        )
    }

    private fun nameOf(moment: Moment, icon: Boolean, title: Boolean): String =
        listOfNotNull(moment.icon.takeIf { icon }, moment.title.takeIf { title }).joinToString(" ")

    fun toJson(): JSONObject = JSONObject()
        .put("lockIcon", lockIcon)
        .put("lockTitle", lockTitle)
        .put("lockDate", lockDate)
        .put("lockCounter", lockCounter.key)
        .put("alertIcon", alertIcon)
        .put("alertTitle", alertTitle)
        .put("alertMessage", alertMessage)

    companion object {
        fun fromJson(obj: JSONObject): DisplayConfig = DisplayConfig(
            lockIcon = obj.optBoolean("lockIcon", true),
            lockTitle = obj.optBoolean("lockTitle", true),
            lockDate = obj.optBoolean("lockDate", false),
            lockCounter = LockCounter.entries.firstOrNull { it.key == obj.optString("lockCounter") }
                ?: LockCounter.DAYS_CLOCK,
            alertIcon = obj.optBoolean("alertIcon", true),
            alertTitle = obj.optBoolean("alertTitle", true),
            alertMessage = obj.optBoolean("alertMessage", true)
        )
    }
}
