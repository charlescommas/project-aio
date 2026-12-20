package com.aio.headunit.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SunTest {
    private fun jakarta(hour: Int, minute: Int = 0): Long =
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
            clear(); set(2026, Calendar.DECEMBER, 20, hour, minute)
        }.timeInMillis

    @Test
    fun jakartaDayAndNight() {
        val lat = -6.2; val lon = 106.85
        assertTrue(Sun.isDaylight(lat, lon, jakarta(12)))
        assertTrue(Sun.isDaylight(lat, lon, jakarta(7)))
        assertFalse(Sun.isDaylight(lat, lon, jakarta(3)))
        assertFalse(Sun.isDaylight(lat, lon, jakarta(21)))
        // Sunrise about 05:50 and sunset about 18:10 local in December.
        assertFalse(Sun.isDaylight(lat, lon, jakarta(5, 20)))
        assertTrue(Sun.isDaylight(lat, lon, jakarta(6, 20)))
        assertTrue(Sun.isDaylight(lat, lon, jakarta(17, 40)))
        assertFalse(Sun.isDaylight(lat, lon, jakarta(18, 40)))
    }

    @Test
    fun sunriseHourIsPlausible() {
        val riseUt = Sun.event(354, -6.2, 106.85, true) // Dec 20
        val localHour = (riseUt + 7) % 24
        assertEquals(5.8, localHour, 0.4)
    }
}
