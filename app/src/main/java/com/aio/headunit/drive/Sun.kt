package com.aio.headunit.drive

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Sunrise/sunset from the "Almanac for Computers" algorithm; good to a few minutes, enough to pick day or night. */
object Sun {

    fun isDaylight(lat: Double, lon: Double, nowMs: Long): Boolean {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMs }
        val day = cal.get(Calendar.DAY_OF_YEAR)
        val rise = event(day, lat, lon, rising = true)
        val set = event(day, lat, lon, rising = false)
        if (rise.isNaN() || set.isNaN()) return true // polar day/night: not relevant here
        val utNow = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
        // Hours of daylight, and hours since sunrise now. Works even when sunrise (in UTC) is "after" sunset.
        return mod(utNow - rise, 24.0) < mod(set - rise, 24.0)
    }

    /** Fallback when there is no GPS fix yet: 06:00 to 18:00 local time. */
    fun isDaylightByClock(nowMs: Long): Boolean {
        val h = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        return h in 6..17
    }

    /** Event time in UTC hours (0..24), or NaN if the sun never rises/sets that day. */
    internal fun event(dayOfYear: Int, lat: Double, lon: Double, rising: Boolean): Double {
        val lngHour = lon / 15.0
        val t = dayOfYear + ((if (rising) 6.0 else 18.0) - lngHour) / 24.0
        val m = 0.9856 * t - 3.289
        val l = mod(m + 1.916 * sin(rad(m)) + 0.020 * sin(rad(2 * m)) + 282.634, 360.0)
        var ra = mod(deg(atan(0.91764 * tan(rad(l)))), 360.0)
        ra += floor(l / 90) * 90 - floor(ra / 90) * 90
        ra /= 15.0
        val sinDec = 0.39782 * sin(rad(l))
        val cosDec = cos(asin(sinDec))
        val cosH = (cos(rad(90.833)) - sinDec * sin(rad(lat))) / (cosDec * cos(rad(lat)))
        if (cosH > 1 || cosH < -1) return Double.NaN
        val h = (if (rising) 360 - deg(acos(cosH)) else deg(acos(cosH))) / 15.0
        return mod(h + ra - 0.06571 * t - 6.622 - lngHour, 24.0)
    }

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun mod(a: Double, b: Double): Double = ((a % b) + b) % b
}
