package com.aio.headunit.maps

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.mapsforge.core.model.Tile
import org.mapsforge.map.reader.MapFile
import java.io.File

class MapFileTest {
    @Test
    fun mapCoversJakartaWithRoads() {
        val f = File("../tools/out/jabodetabek.map")
        assumeTrue("map not built", f.isFile)
        val map = MapFile(f)
        val box = map.boundingBox()
        println("bbox $box  start ${map.startPosition()}  zooms ${map.mapFileInfo.zoomLevelMin}-${map.mapFileInfo.zoomLevelMax}")
        assertTrue(box.contains(-6.1754, 106.8272))
        val tx = org.mapsforge.core.util.MercatorProjection.longitudeToTileX(106.8272, 15)
        val ty = org.mapsforge.core.util.MercatorProjection.latitudeToTileY(-6.1754, 15)
        val data = map.readMapData(Tile(tx, ty, 15.toByte(), 256))
        println("tile ways=${data.ways.size} pois=${data.pointOfInterests.size}")
        assertTrue(data.ways.size > 20)
        map.close()
    }
}
