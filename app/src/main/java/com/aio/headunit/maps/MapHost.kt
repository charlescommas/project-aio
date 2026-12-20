package com.aio.headunit.maps

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.drawable.BitmapDrawable
import android.view.MotionEvent
import android.view.View
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.Style
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Point
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.util.AndroidUtil
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.layer.Layer
import org.mapsforge.map.layer.overlay.Marker
import org.mapsforge.map.layer.overlay.Polyline
import org.mapsforge.map.layer.renderer.TileRendererLayer
import org.mapsforge.map.reader.MapFile
import org.mapsforge.map.rendertheme.InternalRenderTheme
import kotlin.math.cos
import kotlin.math.sin

/**
 * Owns the Mapsforge [MapView] and the few overlays we draw (route line, car, destination pin).
 * Kept out of Compose so the heavy objects are created and released exactly once.
 */
class MapHost(private val context: Context, files: MapFiles, private val onLongPress: (GeoPoint) -> Unit, private val onUserPan: () -> Unit) {

    val mapView: MapView
    private val tileCache: org.mapsforge.map.layer.cache.TileCache
    private val mapFile: MapFile
    private val factory get() = AndroidGraphicFactory.INSTANCE

    private val routeLine: Polyline
    private val destMarker: Marker
    private val carMarker: Marker
    private val carBitmaps = HashMap<Int, org.mapsforge.core.graphics.Bitmap>()
    private val density = context.resources.displayMetrics.density

    init {
        if (!factoryReady) {
            AndroidGraphicFactory.createInstance(context.applicationContext as Application)
            factoryReady = true
        }
        mapView = MapView(context)
        mapView.isClickable = true
        mapView.mapScaleBar.isVisible = true
        mapView.setBuiltInZoomControls(false)
        mapView.isHapticFeedbackEnabled = true

        tileCache = AndroidUtil.createTileCache(
            context, "tiles", mapView.model.displayModel.tileSize, 1f, mapView.model.frameBufferModel.overdrawFactor,
        )
        mapFile = MapFile(files.map)
        val renderer = TileRendererLayer(
            tileCache, mapFile, mapView.model.mapViewPosition, false, true, false, factory,
        )
        renderer.setXmlRenderTheme(InternalRenderTheme.DEFAULT)
        mapView.layerManager.layers.add(renderer)

        val position = mapView.model.mapViewPosition
        position.zoomLevelMin = 10
        position.zoomLevelMax = 19
        val box = mapFile.boundingBox()
        position.mapLimit = box
        val start = mapFile.startPosition() ?: box.centerPoint
        position.center = start
        position.zoomLevel = 14

        val routePaint = factory.createPaint().apply {
            color = 0xFF3D8BFF.toInt()
            strokeWidth = 7f * density
            setStyle(Style.STROKE)
            setStrokeCap(org.mapsforge.core.graphics.Cap.ROUND)
            setStrokeJoin(org.mapsforge.core.graphics.Join.ROUND)
        }
        routeLine = Polyline(routePaint, factory)
        mapView.layerManager.layers.add(routeLine)

        destMarker = Marker(LatLong(0.0, 0.0), pinBitmap(), 0, 0).also { it.isVisible = false }
        mapView.layerManager.layers.add(destMarker)
        carMarker = Marker(LatLong(0.0, 0.0), carBitmap(0), 0, 0).also { it.isVisible = false }
        mapView.layerManager.layers.add(carMarker)

        mapView.layerManager.layers.add(object : Layer() {
            override fun draw(boundingBox: BoundingBox, zoomLevel: Byte, canvas: Canvas, topLeftPoint: Point) {}
            override fun onLongPress(tapLatLong: LatLong, layerXY: Point, tapXY: Point): Boolean {
                onLongPress(GeoPoint(tapLatLong.latitude, tapLatLong.longitude))
                return true
            }
        })
        mapView.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_MOVE) onUserPan()
            false
        }
        setNight(true)
    }

    fun setNight(night: Boolean) {
        if (!night) {
            mapView.setLayerType(View.LAYER_TYPE_NONE, null)
            return
        }
        // Invert, then rotate hue by 180 degrees so water stays blue and parks green, just dark; then dim a little.
        val m = ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
        m.postConcat(ColorMatrix(floatArrayOf(-0.574f, 1.43f, 0.144f, 0f, 0f, 0.426f, 0.43f, 0.144f, 0f, 0f, 0.426f, 1.43f, -0.856f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        val dim = ColorMatrix().apply { setScale(0.85f, 0.85f, 0.85f, 1f) }
        m.postConcat(dim)
        mapView.setLayerType(View.LAYER_TYPE_HARDWARE, AndroidPaint().apply { colorFilter = ColorMatrixColorFilter(m) })
    }

    fun setRoute(route: Route?) {
        routeLine.setPoints(
            if (route == null) emptyList() else List(route.size) { LatLong(route.lat[it], route.lon[it]) },
        )
        routeLine.requestRedraw()
    }

    fun setDestination(p: GeoPoint?) {
        destMarker.isVisible = p != null
        if (p != null) destMarker.latLong = LatLong(p.lat, p.lon)
        destMarker.requestRedraw()
    }

    fun setCar(p: GeoPoint?, headingDeg: Float) {
        carMarker.isVisible = p != null
        if (p != null) {
            carMarker.latLong = LatLong(p.lat, p.lon)
            carMarker.bitmap = carBitmap((((headingDeg + 15f) / 30f).toInt() % 12) * 30)
        }
        carMarker.requestRedraw()
    }

    fun center(p: GeoPoint, zoom: Int? = null) {
        val pos = mapView.model.mapViewPosition
        pos.center = LatLong(p.lat, p.lon)
        if (zoom != null) pos.zoomLevel = zoom.toByte()
    }

    fun zoomIn() = mapView.model.mapViewPosition.zoomIn()
    fun zoomOut() = mapView.model.mapViewPosition.zoomOut()
    val zoomLevel get() = mapView.model.mapViewPosition.zoomLevel.toInt()

    fun destroy() {
        mapView.destroyAll()
        AndroidGraphicFactory.clearResourceMemoryCache()
        runCatching { mapFile.close() }
    }

    // --- small drawn icons -------------------------------------------------------------------

    private fun toMapsforge(bmp: Bitmap) = AndroidGraphicFactory.convertToBitmap(BitmapDrawable(context.resources, bmp))

    private fun carBitmap(heading: Int): org.mapsforge.core.graphics.Bitmap = carBitmaps.getOrPut(heading) {
        val size = (56 * density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val cx = size / 2f
        val r = size * 0.42f
        val a = Math.toRadians(heading.toDouble())
        fun pt(angle: Double, len: Float) = floatArrayOf(cx + (sin(a + angle) * len).toFloat(), cx - (cos(a + angle) * len).toFloat())
        val tip = pt(0.0, r); val l = pt(Math.toRadians(145.0), r); val back = pt(Math.PI, r * 0.35f); val rr = pt(Math.toRadians(-145.0), r)
        val path = android.graphics.Path().apply {
            moveTo(tip[0], tip[1]); lineTo(l[0], l[1]); lineTo(back[0], back[1]); lineTo(rr[0], rr[1]); close()
        }
        c.drawPath(path, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF3D8BFF.toInt() })
        c.drawPath(path, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 3f * density; strokeJoin = AndroidPaint.Join.ROUND
        })
        toMapsforge(bmp)
    }

    private fun pinBitmap(): org.mapsforge.core.graphics.Bitmap {
        val size = (44 * density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val cx = size / 2f
        c.drawCircle(cx, cx, size * 0.45f, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
        c.drawCircle(cx, cx, size * 0.33f, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFE53935.toInt() })
        c.drawCircle(cx, cx, size * 0.12f, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
        return toMapsforge(bmp)
    }

    private companion object {
        var factoryReady = false
    }
}
