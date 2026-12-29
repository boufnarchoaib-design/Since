package com.since.timetracker.data

import org.json.JSONObject
import java.util.Calendar

/** Where the front camera sits inside the floating island. The keys are stored, so never rename them. */
enum class CameraSpot(val key: String, private val english: String) {
    NONE("none", "No camera"),
    LEFT("left", "Left"),
    MIDDLE("middle", "Middle"),
    RIGHT("right", "Right");

    val label: String get() = tr(english)
}

/** The front camera's hole or notch, in dp from the top left corner of the upright screen. */
data class CameraHole(val left: Float, val right: Float, val centerY: Float) {
    val width: Float get() = right - left
}

/** The floating island: which date it shows and where it sits. Sizes are in dp. */
data class IslandConfig(
    /** Null while the island is off. */
    val momentId: String? = null,
    /** Follow the camera hole that Android reports instead of the values below. */
    val auto: Boolean = true,
    /** 0 is the left edge of the screen, 1 the right edge. */
    val x: Float = 0.5f,
    val y: Float = 6f,
    val scale: Float = 1f,
    val camera: CameraSpot = CameraSpot.NONE,
    val cameraGap: Float = 28f
) {
    val height: Float get() = BASE_HEIGHT * scale

    /** The left edge of an island of [width] on a screen of [screenWidth]. */
    fun leftFor(width: Float, screenWidth: Float): Float =
        EDGE + x * (screenWidth - width - 2 * EDGE).coerceAtLeast(0f)

    /**
     * Wraps the island around a [hole] in the middle. [contentWidth] is its width without a camera gap.
     * Beside a hole in a corner Android draws its clock or battery over the island, so then, and
     * without a hole, it hangs from the middle of the status bar.
     */
    fun fitted(hole: CameraHole?, contentWidth: Float, screenWidth: Float, statusBar: Float): IslandConfig {
        val center = hole?.let { (it.left + it.right) / 2 } ?: 0f
        if (hole == null || center < screenWidth / 3 || center > screenWidth * 2 / 3) {
            return copy(x = 0.5f, y = (statusBar / 2).coerceIn(0f, MAX_Y), camera = CameraSpot.NONE)
        }
        if (hole.width > MAX_GAP) {
            // A wide notch leaves no room beside it
            return copy(x = 0.5f, y = statusBar.coerceIn(0f, MAX_Y), camera = CameraSpot.NONE)
        }
        val gap = (hole.width + 2 * HOLE_MARGIN).coerceIn(MIN_GAP, MAX_GAP)
        val width = contentWidth + gap
        val room = (screenWidth - width - 2 * EDGE).coerceAtLeast(1f)
        return copy(
            x = ((center - width / 2 - EDGE) / room).coerceIn(0f, 1f),
            y = (hole.centerY - height / 2).coerceIn(0f, MAX_Y),
            camera = CameraSpot.MIDDLE,
            cameraGap = gap
        )
    }

    fun toJson(): JSONObject = JSONObject()
        .put("date", momentId ?: "")
        .put("auto", auto)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("scale", scale.toDouble())
        .put("camera", camera.key)
        .put("gap", cameraGap.toDouble())

    companion object {
        const val BASE_HEIGHT = 32f
        const val END_PADDING = 6f
        const val EDGE = 4f
        const val HOLE_MARGIN = 3f
        const val MAX_Y = 160f
        const val MIN_SCALE = 0.8f
        const val MAX_SCALE = 1.6f
        const val MIN_GAP = 12f
        const val MAX_GAP = 90f

        fun fromJson(obj: JSONObject): IslandConfig {
            val base = IslandConfig()
            fun number(key: String, fallback: Float, range: ClosedFloatingPointRange<Float>): Float {
                val value = obj.optDouble(key, fallback.toDouble()).toFloat()
                return if (value.isNaN()) fallback else value.coerceIn(range)
            }
            return IslandConfig(
                momentId = obj.optString("date").ifEmpty { null },
                auto = obj.optBoolean("auto", base.auto),
                x = number("x", base.x, 0f..1f),
                y = number("y", base.y, 0f..MAX_Y),
                scale = number("scale", base.scale, MIN_SCALE..MAX_SCALE),
                camera = CameraSpot.entries.firstOrNull { it.key == obj.optString("camera") } ?: base.camera,
                cameraGap = number("gap", base.cameraGap, MIN_GAP..MAX_GAP)
            )
        }
    }
}

/** What the island says. [count] is empty on the last day before a date, when only [clock] is left. */
data class IslandContent(
    val icon: String,
    val title: String,
    val date: String,
    val count: String,
    val label: String,
    val clock: TimeParts?
) {
    companion object {
        fun of(moment: Moment, hideDetails: Boolean, now: Calendar = Calendar.getInstance()): IslandContent {
            val row = DisplayConfig(lockIcon = false, lockDate = true).lockRow(moment, hideDetails, now)
            return IslandContent(
                icon = if (hideDetails) "🔒" else moment.icon,
                title = row.title,
                date = row.date,
                count = row.count,
                label = row.label,
                clock = row.clock
            )
        }
    }
}
