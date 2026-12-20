package com.aio.headunit.drive

import android.content.Context
import android.location.Location
import com.aio.headunit.maps.distanceM

enum class ThemeMode(val label: String) {
    AUTO("Auto"), DAY("Day"), NIGHT("Night");

    fun next() = entries[(ordinal + 1) % entries.size]
}

/**
 * Odometer built from GPS fixes, plus the oil-change reminder (distance since the last reset).
 * Everything is kept in a small preferences file so it survives restarts.
 */
class DriveStats(context: Context) {
    private val prefs = context.getSharedPreferences("drive", Context.MODE_PRIVATE)

    var odometerKm = prefs.getFloat("odometer_km", 0f).toDouble(); private set
    var oilIntervalKm = prefs.getInt("oil_interval_km", DEFAULT_INTERVAL); private set
    private var oilLastKm = prefs.getFloat("oil_last_km", 0f).toDouble()

    var themeMode = runCatching { ThemeMode.valueOf(prefs.getString("theme", "AUTO")!!) }.getOrDefault(ThemeMode.AUTO)
        private set
    var online = prefs.getBoolean("online", true); private set

    /** Kilometres until the next oil change; negative when overdue. */
    val oilRemainingKm get() = oilLastKm + oilIntervalKm - odometerKm

    private var last: Location? = null
    private var unsaved = 0.0

    /** Adds the distance since the previous good fix. Jitter while parked and GPS jumps are ignored. */
    fun onFix(loc: Location) {
        val prev = last
        last = loc
        if (prev == null) return
        if (loc.hasAccuracy() && loc.accuracy > MAX_ACCURACY_M) return
        val dt = (loc.time - prev.time) / 1000.0
        if (dt < 0.5 || dt > 30) return
        val d = distanceM(prev.latitude, prev.longitude, loc.latitude, loc.longitude)
        val moving = if (loc.hasSpeed()) loc.speed > 1.0f else d > 10
        if (!moving || d / dt > MAX_SPEED_MS) return
        addKm(d / 1000.0)
    }

    internal fun addKm(km: Double) {
        odometerKm += km
        unsaved += km
        if (unsaved >= 0.5) save()
    }

    fun resetOil() { oilLastKm = odometerKm; save() }

    fun setInterval(km: Int) {
        // Keep the same "kilometres since last change" so changing the interval doesn't reset anything.
        oilIntervalKm = km.coerceIn(500, 20_000); save()
    }

    fun setTheme(mode: ThemeMode) { themeMode = mode; save() }
    fun setOnline(on: Boolean) { online = on; save() }

    fun save() {
        unsaved = 0.0
        prefs.edit()
            .putFloat("odometer_km", odometerKm.toFloat())
            .putFloat("oil_last_km", oilLastKm.toFloat())
            .putInt("oil_interval_km", oilIntervalKm)
            .putString("theme", themeMode.name)
            .putBoolean("online", online)
            .apply()
    }

    private companion object {
        const val DEFAULT_INTERVAL = 5000
        const val MAX_ACCURACY_M = 40f
        const val MAX_SPEED_MS = 70.0 // 250 km/h; faster than that is a GPS jump
    }
}
