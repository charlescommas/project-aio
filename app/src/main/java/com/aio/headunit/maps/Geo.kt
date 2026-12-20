package com.aio.headunit.maps

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

const val EARTH_RADIUS_M = 6_371_000.0

data class GeoPoint(val lat: Double, val lon: Double)

/** Equirectangular distance in meters; accurate enough (and fast) at city scale. */
fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val x = Math.toRadians(lon2 - lon1) * cos(Math.toRadians((lat1 + lat2) / 2))
    val y = Math.toRadians(lat2 - lat1)
    return sqrt(x * x + y * y) * EARTH_RADIUS_M
}

fun distanceM(a: GeoPoint, b: GeoPoint) = distanceM(a.lat, a.lon, b.lat, b.lon)

/** Initial bearing in degrees, 0..360, clockwise from north. */
fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val p1 = Math.toRadians(lat1)
    val p2 = Math.toRadians(lat2)
    val dl = Math.toRadians(lon2 - lon1)
    val y = sin(dl) * cos(p2)
    val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
    return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
}

/** Signed turn from bearing [from] to [to], -180..180 (positive = right). */
fun turnAngle(from: Double, to: Double): Double {
    var d = (to - from) % 360.0
    if (d > 180) d -= 360
    if (d < -180) d += 360
    return d
}

fun formatDistance(m: Double): String = when {
    m < 100 -> "${(m / 10).toInt() * 10} m"
    m < 1000 -> "${(m / 50).toInt() * 50} m"
    m < 10_000 -> "%.1f km".format(m / 1000)
    else -> "${(m / 1000).toInt()} km"
}

fun formatDuration(seconds: Double): String {
    val mins = ((seconds + 30) / 60).toInt().coerceAtLeast(1)
    return if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min"
}

