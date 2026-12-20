package com.aio.headunit.maps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Runs against the real data produced by tools/build_data.py; skipped when it has not been built. */
class RouterTest {

    private val file = File("../tools/out/route.bin")

    @Test
    fun routesAcrossJabodetabek() {
        assumeTrue("route.bin not built", file.isFile)
        val router = Router.open(file)
        val monas = GeoPoint(-6.1754, 106.8272)
        val bekasi = GeoPoint(-6.2349, 106.9896)
        val bogor = GeoPoint(-6.5971, 106.7997)

        val t0 = System.currentTimeMillis()
        val short = router.route(monas, bekasi)
        val ms1 = System.currentTimeMillis() - t0
        assertNotNull(short)
        println("Monas -> Bekasi: ${short!!.totalDistance / 1000} km, ${short.totalTime / 60} min, ${short.steps.size} steps, $ms1 ms")
        assertTrue(short.totalDistance in 15_000.0..45_000.0)

        val t1 = System.currentTimeMillis()
        val long = router.route(monas, bogor)
        val ms2 = System.currentTimeMillis() - t1
        assertNotNull(long)
        println("Monas -> Bogor: ${long!!.totalDistance / 1000} km, ${long.totalTime / 60} min, ${long.steps.size} steps, $ms2 ms")
        assertTrue(long.totalDistance in 35_000.0..90_000.0)
        long.steps.take(8).forEach { println("  " + it.text + " @" + it.at) }

        // Same query again must give the same answer (search state is reused between calls).
        assertEquals(long.totalDistance, router.route(monas, bogor)!!.totalDistance, 0.5)
        // A point far outside the map has no route.
        assertEquals(null, router.route(monas, GeoPoint(-7.8, 110.4)))
    }
}
