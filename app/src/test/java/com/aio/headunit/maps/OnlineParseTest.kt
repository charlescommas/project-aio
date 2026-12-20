package com.aio.headunit.maps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineParseTest {
    // Shape of a real OSRM /route/v1 response (trimmed).
    private val sample = """
    {"code":"Ok","routes":[{"duration":120.0,"distance":1500.0,
      "geometry":{"type":"LineString","coordinates":[[106.80,-6.20],[106.81,-6.20],[106.81,-6.21],[106.82,-6.21]]},
      "legs":[{"steps":[
        {"name":"Jalan A","maneuver":{"type":"depart","location":[106.80,-6.20]}},
        {"name":"Jalan B","maneuver":{"type":"turn","modifier":"right","location":[106.81,-6.20]}},
        {"name":"Jalan C","maneuver":{"type":"turn","modifier":"left","location":[106.81,-6.21]}},
        {"name":"","maneuver":{"type":"arrive","location":[106.82,-6.21]}}]}]}]}
    """.trimIndent()

    @Test
    fun parsesGeometryAndSteps() {
        val r = Online.parseOsrm(sample)
        assertNotNull(r)
        r!!
        assertTrue(r.online)
        assertEquals(4, r.size)
        assertEquals(120.0, r.totalTime, 0.5)
        assertEquals(listOf(Maneuver.DEPART, Maneuver.RIGHT, Maneuver.LEFT, Maneuver.ARRIVE), r.steps.map { it.maneuver })
        assertEquals(listOf(0, 1, 2, 3), r.steps.map { it.at })
        assertEquals("Jalan B", r.steps[1].street)
    }

    @Test
    fun errorCodeGivesNull() {
        assertEquals(null, Online.parseOsrm("""{"code":"NoRoute","routes":[]}"""))
    }
}
