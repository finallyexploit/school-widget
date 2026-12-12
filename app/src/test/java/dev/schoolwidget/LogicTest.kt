package dev.schoolwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {

    private fun weather(
        temp: Int,
        precip: Int,
        code: Int,
        snowfall: Double = 0.0,
        depth: Double = 0.0,
        day: Boolean = true
    ) = Weather(temp, precip, code, snowfall, depth, day, 0L)

    @Test
    fun parsesLessonLines() {
        val lessons = Schedule.parseDay(
            "08:30-09:15 Математика\n" +
                "09:25-10:10\n" +
                "\n" +
                "10:20–11:05 Фізкультура"
        )
        assertEquals(3, lessons.size)
        assertEquals(510, lessons[0].start)
        assertEquals(555, lessons[0].end)
        assertEquals("Математика", lessons[0].subject)
        assertEquals("", lessons[1].subject)
        assertEquals("Фізкультура", lessons[2].subject)
    }

    @Test
    fun ignoresBrokenLines() {
        assertTrue(Schedule.parseDay("").isEmpty())
        val lessons = Schedule.parseDay("8:30-9:15\nбла-бла\n10:00-09:00\n07.40-08.20 Інформатика")
        assertEquals(2, lessons.size)
        assertEquals(460, lessons[0].start)
        assertEquals("Інформатика", lessons[0].subject)
    }

    @Test
    fun formatsClock() {
        assertEquals("08:30", Fmt.hhmm(510))
        assertEquals("00:05", Fmt.hhmm(5))
        assertEquals("23:59", Fmt.hhmm(1439))
        assertEquals("45 мин", Fmt.duration(45))
        assertEquals("1 ч 10 мин", Fmt.duration(70))
    }

    @Test
    fun estimatesTravelByMode() {
        val walk = Travel.estimate("walk", 3.0)
        val bike = Travel.estimate("bike", 3.0)
        val car = Travel.estimate("car", 3.0)
        assertEquals(55, walk)
        assertTrue(bike < walk)
        assertTrue(car < bike)
        assertEquals(5, Travel.estimate("walk", 0.0).coerceAtLeast(5))
    }

    @Test
    fun haversineDistance() {
        val near = Travel.haversineKm(GeoPoint(50.4501, 30.5234), GeoPoint(50.4547, 30.5238))
        assertTrue("ожидалось ~0.5 км, получено $near", near in 0.4..0.6)
        val zero = Travel.haversineKm(GeoPoint(50.0, 30.0), GeoPoint(50.0, 30.0))
        assertEquals(0.0, zero, 0.0001)
    }

    @Test
    fun defaultScheduleIsNeutral() {
        val schedule = Schedule.defaults()
        assertEquals(6, schedule[1]?.size)
        assertEquals(6, schedule[4]?.size)
        assertEquals(6, schedule[5]?.size)
        assertEquals(0, schedule[6]?.size)
        assertEquals(0, schedule[7]?.size)

        val monday = schedule.getValue(1)
        assertEquals(8 * 60 + 30, monday.first().start)
        assertEquals(9 * 60 + 15, monday.first().end)
        assertEquals("", monday.first().subject)
        assertEquals(13 * 60 + 25, monday.last().start)
        assertEquals(14 * 60 + 10, monday.last().end)

        assertEquals(10, monday[1].start - monday[0].end)
        assertEquals(20, monday[3].start - monday[2].end)
    }

    @Test
    fun weatherPenaltyAndIcons() {
        assertEquals(0, weather(15, 10, 0).penaltyMinutes())
        assertEquals(3, weather(15, 30, 61).penaltyMinutes())
        assertEquals(7, weather(15, 50, 61).penaltyMinutes())
        assertEquals(12, weather(15, 80, 61).penaltyMinutes())
        assertEquals("\u2744", weather(-5, 10, 73).icon())
        assertEquals("\u2614", weather(10, 70, 61).icon())
    }

    @Test
    fun weatherScenes() {
        // идёт снег
        assertEquals(R.drawable.wx_snow, weather(0, 80, 73).sceneRes())
        assertEquals(R.drawable.wx_snow, weather(0, 60, 71, snowfall = 1.5).sceneRes())
        // снег лежит, но не идёт
        assertEquals(R.drawable.wx_snow_ground, weather(-3, 5, 1, depth = 4.0).sceneRes())
        // дождь и гроза
        assertEquals(R.drawable.wx_rain, weather(8, 70, 61).sceneRes())
        assertEquals(R.drawable.wx_storm, weather(18, 90, 95).sceneRes())
        // ясно днём и ночью
        assertEquals(R.drawable.wx_clear_day, weather(-2, 0, 0).sceneRes())
        assertEquals(R.drawable.wx_clear_night, weather(-2, 0, 0, day = false).sceneRes())
        // туман и облачность
        assertEquals(R.drawable.wx_fog, weather(3, 10, 45).sceneRes())
        assertEquals(R.drawable.wx_cloudy, weather(6, 20, 4).sceneRes())
    }
}
