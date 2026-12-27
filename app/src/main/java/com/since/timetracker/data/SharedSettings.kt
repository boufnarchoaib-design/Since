package com.since.timetracker.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The settings that can be shared as a file. This is a fixed list on purpose: dates, the PIN and
 * the security answers have no field here, so they can't end up in the file. Null means the file
 * didn't contain a usable value and the current one should stay.
 */
data class SharedSettings(
    val theme: ThemeMode? = null,
    val sort: SortMode? = null,
    val reminders: NotifConfig? = null,
    val display: DisplayConfig? = null
) {
    fun toJson(): String {
        val root = JSONObject().put("app", "since").put("type", TYPE).put("v", 1)
        theme?.let { root.put("theme", it.key) }
        sort?.let { root.put("sort", it.key) }
        reminders?.let { root.put("reminders", remindersToJson(it)) }
        display?.let { root.put("display", it.toJson()) }
        return root.toString(2)
    }

    companion object {
        private const val TYPE = "settings"

        /** Returns null if the text isn't a Since settings file. */
        fun parse(raw: String): SharedSettings? {
            val root = try {
                JSONObject(raw.trim())
            } catch (_: JSONException) {
                return null
            }
            if (root.optString("app") != "since" || root.optString("type") != TYPE) return null
            return SharedSettings(
                theme = ThemeMode.entries.firstOrNull { it.key == root.optString("theme") },
                sort = SortMode.entries.firstOrNull { it.key == root.optString("sort") },
                reminders = root.optJSONObject("reminders")?.let(::remindersFromJson),
                display = root.optJSONObject("display")?.let(DisplayConfig::fromJson)
            ).takeIf { it != SharedSettings() }
        }

        /** Leaves out the custom message and milestones, which belong to one date. */
        fun remindersToJson(config: NotifConfig): JSONObject = JSONObject()
            .put("frequency", config.frequency.key)
            .put("time", config.time)
            .put("everyDays", config.everyDays)
            .put("milestoneAlerts", config.milestoneAlerts)
            .put("countdownAlert", config.countdownAlert)
            .put("anniversaryAlert", config.anniversaryAlert)
            .put("headsUpDays", JSONArray(config.headsUpDays))

        fun headsUpFromJson(arr: JSONArray?): List<Int> {
            if (arr == null) return emptyList()
            val stored = (0 until arr.length()).map { arr.optInt(it) }
            return Occasions.HEADS_UP_CHOICES.filter { it in stored }
        }

        fun remindersFromJson(obj: JSONObject): NotifConfig {
            val base = NotifConfig()
            return NotifConfig(
                frequency = NotifFrequency.fromKey(obj.optString("frequency")),
                time = obj.optString("time").takeIf(DateMath::validTime) ?: base.time,
                everyDays = obj.optInt("everyDays", base.everyDays).coerceIn(1, 3650),
                milestoneAlerts = obj.optBoolean("milestoneAlerts", base.milestoneAlerts),
                countdownAlert = obj.optBoolean("countdownAlert", base.countdownAlert),
                anniversaryAlert = obj.optBoolean("anniversaryAlert", base.anniversaryAlert),
                headsUpDays = headsUpFromJson(obj.optJSONArray("headsUpDays"))
            )
        }
    }
}
