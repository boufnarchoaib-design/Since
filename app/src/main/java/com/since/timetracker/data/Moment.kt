package com.since.timetracker.data

import java.util.UUID

val EMOJIS = listOf(
    "🎓", "❤️", "✈️", "🏠", "👶", "💍", "🎂", "🌅",
    "📸", "🐾", "💼", "🌱", "🎵", "⭐", "🏆", "🕊️"
)

val CATEGORIES = listOf(
    "Personal", "Relationships", "Education", "Travel", "Memories", "Other"
)

val DEFAULT_MILESTONE_ALERTS = listOf(100, 500, 1000)

enum class CounterDisplayMode(val key: String) {
    YMD("ymd"),
    DAYS("days"),
    WEEKS("weeks"),
    HOURS("hours");

    fun next(): CounterDisplayMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromKey(key: String?): CounterDisplayMode =
            entries.firstOrNull { it.key == key } ?: DAYS
    }
}

enum class NotifFrequency(val key: String, private val english: String) {
    OFF("off", "Off"),
    DAILY("daily", "Daily"),
    WEEKLY("weekly", "Weekly"),
    MONTHLY("monthly", "Monthly"),
    CUSTOM("custom", "Custom");

    val label: String get() = tr(english)

    companion object {
        fun fromKey(key: String?): NotifFrequency =
            entries.firstOrNull { it.key == key } ?: OFF
    }
}

enum class SortMode(val key: String, private val english: String) {
    NEWEST("new", "Newest"),
    OLDEST("old", "Oldest"),
    RECENTLY_ADDED("add", "Recently added"),
    NEXT_ANNIVERSARY("ann", "Next anniversary"),
    TITLE_AZ("az", "Title (A–Z)");

    val label: String get() = tr(english)

    companion object {
        fun fromKey(key: String?): SortMode =
            entries.firstOrNull { it.key == key } ?: NEWEST
    }
}

enum class ThemeMode(val key: String, private val english: String) {
    AUTO("auto", "Auto"),
    DARK("dark", "Dark"),
    LIGHT("light", "Light");

    val label: String get() = tr(english)

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

data class JournalNote(
    val id: String = newMomentId(),
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class PhotoItem(
    val id: String = newMomentId(),
    val fileName: String,
    val addedAt: Long = System.currentTimeMillis()
)

data class NotifConfig(
    val frequency: NotifFrequency = NotifFrequency.OFF,
    val time: String = "08:00",
    val everyDays: Int = 30,
    val customMessage: String = "",
    val milestoneAlerts: Boolean = true,
    val customMilestones: List<Int> = emptyList(),
    val countdownAlert: Boolean = true,
    /** Alert every year on the date, whatever [frequency] is. */
    val anniversaryAlert: Boolean = false,
    /** How many days before the date, or before each anniversary, to alert. */
    val headsUpDays: List<Int> = emptyList()
) {
    fun summary(): String {
        val recurring = when (frequency) {
            NotifFrequency.OFF -> tr("Reminders off")
            NotifFrequency.DAILY -> tr("Every day at {0}", time)
            NotifFrequency.WEEKLY -> tr("Every week at {0}", time)
            NotifFrequency.MONTHLY -> tr("Every month at {0}", time)
            NotifFrequency.CUSTOM -> tr("Every {0} at {1}", DateMath.plural(everyDays, TimeUnitName.DAY), time)
        }
        return listOfNotNull(
            recurring,
            tr("Yearly alert on").takeIf { anniversaryAlert },
            tr("Heads-up on").takeIf { headsUpDays.isNotEmpty() },
            tr("Milestone alerts on").takeIf { milestoneAlerts }
        ).joinToString(" · ")
    }

    fun resolvedMessage(title: String, days: Int): String {
        val trimmed = customMessage.trim()
        return if (trimmed.isNotEmpty()) {
            trimmed
                .replace("{days}", DateMath.formatNumber(days))
                .replace("{title}", title)
        } else {
            tr("It\u2019s been {0} since {1}!", DateMath.plural(days, TimeUnitName.DAY), title)
        }
    }

    /** The part that makes sense as a starting point for other dates. */
    fun asDefaults(): NotifConfig = copy(customMessage = "", customMilestones = emptyList())

    fun allMilestoneTargets(): List<Int> =
        (DEFAULT_MILESTONE_ALERTS + customMilestones).filter { it in 1..100_000 }.distinct().sorted()
}

data class AppLockConfig(
    val enabled: Boolean = false,
    val useBiometric: Boolean = true,
    val pinHash: String = "",
    val pinSalt: String = "",
    val hideNotifDetails: Boolean = false,
    val questions: List<SecurityAnswer> = emptyList()
) {
    val hasPin: Boolean get() = pinHash.isNotEmpty() && pinSalt.isNotEmpty()
}

/** Where dates marked as private stay hidden. */
data class PrivacyConfig(
    val hideInWidget: Boolean = true,
    val hideOnLockScreen: Boolean = true,
    val hideInNotifications: Boolean = true
)

data class Moment(
    val id: String = newMomentId(),
    val title: String,
    val date: String, // yyyy-MM-dd
    val icon: String = "⭐",
    val category: String = "",
    val description: String = "",
    val pinned: Boolean = false,
    val created: Long = System.currentTimeMillis(),
    val notif: NotifConfig = NotifConfig(),
    val last: Long = 0L,
    val journal: List<JournalNote> = emptyList(),
    val photos: List<PhotoItem> = emptyList(),
    val lockScreen: Boolean = false,
    val isPrivate: Boolean = false,
    /** This date's own display choices, or null to use the ones from Settings. */
    val display: DisplayConfig? = null
)

fun newMomentId(): String = UUID.randomUUID().toString().replace("-", "").take(12)
