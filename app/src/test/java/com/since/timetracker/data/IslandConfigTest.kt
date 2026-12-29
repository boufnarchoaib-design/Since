package com.since.timetracker.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.GregorianCalendar

class IslandConfigTest {
    private val screen = 400f
    private val content = 70f

    @Test
    fun wrapsAroundACameraInTheMiddle() {
        for (center in listOf(180f, 200f, 215f)) {
            val fitted = IslandConfig().fitted(CameraHole(center - 12, center + 12, 24f), content, screen, 40f)
            assertEquals(CameraSpot.MIDDLE, fitted.camera)
            val width = content + fitted.cameraGap
            assertEquals(center, fitted.leftFor(width, screen) + width / 2, 0.5f)
            assertEquals(24f, fitted.y + fitted.height / 2, 0.01f)
        }
    }

    @Test
    fun staysAwayFromTheClockAndBatteryBesideACornerCamera() {
        for (center in listOf(30f, 370f)) {
            val fitted = IslandConfig().fitted(CameraHole(center - 12, center + 12, 24f), content, screen, 40f)
            assertEquals(CameraSpot.NONE, fitted.camera)
            assertEquals(0.5f, fitted.x)
        }
    }

    @Test
    fun withoutACameraHoleItHangsFromTheStatusBar() {
        val fitted = IslandConfig().fitted(null, content, screen, 40f)
        assertEquals(CameraSpot.NONE, fitted.camera)
        assertEquals(0.5f, fitted.x)
        assertEquals(20f, fitted.y, 0.01f)
    }

    @Test
    fun aWideNotchPushesItBelowTheStatusBar() {
        val fitted = IslandConfig().fitted(CameraHole(120f, 280f, 15f), content, screen, 40f)
        assertEquals(CameraSpot.NONE, fitted.camera)
        assertEquals(40f, fitted.y)
    }

    @Test
    fun staysOnTheScreenAtBothEnds() {
        assertEquals(IslandConfig.EDGE, IslandConfig(x = 0f).leftFor(100f, screen))
        assertEquals(screen - 100f - IslandConfig.EDGE, IslandConfig(x = 1f).leftFor(100f, screen))
    }

    @Test
    fun survivesSavingAndCorrectsBadValues() {
        val config = IslandConfig("abc", false, 0.25f, 50f, 1.5f, CameraSpot.RIGHT, 40f)
        assertEquals(config, IslandConfig.fromJson(JSONObject(config.toJson().toString())))
        assertEquals(IslandConfig(), IslandConfig.fromJson(JSONObject("{}")))
        val bad = IslandConfig.fromJson(JSONObject("""{"x":9,"y":-5,"scale":"big","camera":"top"}"""))
        assertEquals(IslandConfig(x = 1f, y = 0f), bad)
    }

    @Test
    fun hiddenDetailsStayHidden() {
        val now = GregorianCalendar(2026, 11, 29, 12, 0)
        val moment = Moment(title = "Secret", date = "2026-12-19", icon = "💍")
        val open = IslandContent.of(moment, hideDetails = false, now = now)
        assertEquals("Secret", open.title)
        assertEquals("💍", open.icon)
        val hidden = IslandContent.of(moment, hideDetails = true, now = now)
        assertEquals("🔒", hidden.icon)
        assertEquals("", hidden.date)
        assertEquals(tr("Saved date"), hidden.title)
        assertEquals(open.count, hidden.count)
    }

    @Test
    fun onlyTheClockIsLeftOnTheLastDay() {
        val now = GregorianCalendar(2026, 11, 29, 12, 0)
        val content = IslandContent.of(Moment(title = "Trip", date = "2026-12-30"), hideDetails = false, now = now)
        assertEquals("", content.count)
        assertEquals(12 * 3_600_000L, content.clock?.clockMillis)
    }
}
