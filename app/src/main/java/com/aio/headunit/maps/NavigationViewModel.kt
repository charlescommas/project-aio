package com.aio.headunit.maps

import android.app.Application
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aio.headunit.drive.DriveStats
import com.aio.headunit.drive.Sun
import com.aio.headunit.drive.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NavUi(
    val loaded: Boolean = false,
    val files: MapFiles? = null,
    val location: GeoPoint? = null,
    val speedKmh: Float = 0f,
    val destination: Place? = null,
    val route: Route? = null,
    val routing: Boolean = false,
    val error: String? = null,
    /** Progress along [route]: index of the last route point passed, and meters left. */
    val progressIndex: Int = 0,
    val remainingM: Double = 0.0,
    val remainingS: Double = 0.0,
    val nextStep: Step? = null,
    val nextStepM: Double = 0.0,
    val arrived: Boolean = false,
    // Driving stats and preferences (shown on the dashboard)
    val odometerKm: Double = 0.0,
    val oilRemainingKm: Double = 0.0,
    val oilIntervalKm: Int = 5000,
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val isNight: Boolean = true,
    val useInternet: Boolean = true,
)

class NavigationViewModel(app: Application) : AndroidViewModel(app) {

    private val _ui = MutableStateFlow(NavUi())
    val ui: StateFlow<NavUi> = _ui.asStateFlow()

    val saved = SavedPlaces(app)
    val locationSource = LocationSource(app)
    private val stats = DriveStats(app)

    private var router: Router? = null
    private var search: PlaceSearch? = null
    private var loadJob: Job? = null
    private var routeJob: Job? = null
    private var offRouteCount = 0
    private var started = false
    private var locationStarted = false
    private var needReroute = false

    /** Finds the data files and loads the router in the background. Safe to call repeatedly. */
    init {
        _ui.value = _ui.value.copy(
            odometerKm = stats.odometerKm, oilRemainingKm = stats.oilRemainingKm, oilIntervalKm = stats.oilIntervalKm,
            themeMode = stats.themeMode, useInternet = stats.online, isNight = computeNight(stats.themeMode, null),
        )
    }

    /** GPS only (speed, odometer, day/night). Cheap, so the dashboard starts it right away. */
    fun startLocation() {
        if (locationStarted) return
        locationStarted = true
        viewModelScope.launch { locationSource.updates().collect(::onLocation) }
    }

    fun start() {
        startLocation()
        if (started) return
        started = true
        loadJob = viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { MapData.locate(getApplication()) }
            _ui.value = _ui.value.copy(files = files, loaded = true)
            if (files == null) return@launch
            withContext(Dispatchers.IO) {
                runCatching { if (files.hasPlaces) search = PlaceSearch(files.places) }
                runCatching { if (files.hasRoute) router = Router.open(files.route) }
                    .onFailure { _ui.value = _ui.value.copy(error = "Routing data could not be loaded: ${it.message}") }
            }
        }
    }

    val canSearch get() = search != null
    val canRoute get() = router != null

    /** Offline results first; when the hotspot is on and allowed, online places are added after them. */
    suspend fun searchPlaces(query: String): List<Place> {
        val here = _ui.value.location
        val offline = search?.search(query, here) ?: emptyList()
        if (!internetUsable() || query.trim().length < 3) return offline
        val online = runCatching { Online.search(query, here) }.getOrDefault(emptyList())
            .filter { o -> offline.none { distanceM(it.point, o.point) < 80 && o.name.startsWith(it.name, ignoreCase = true) } }
        return offline + online
    }

    private fun internetUsable() = stats.online && Online.isConnected(getApplication())

    // ---- dashboard settings -------------------------------------------------------------------

    fun cycleThemeMode() = setThemeMode(stats.themeMode.next())

    fun setThemeMode(mode: ThemeMode) {
        stats.setTheme(mode)
        _ui.value = _ui.value.copy(themeMode = mode, isNight = computeNight(mode, _ui.value.location))
    }

    fun setUseInternet(on: Boolean) {
        stats.setOnline(on)
        _ui.value = _ui.value.copy(useInternet = on)
    }

    fun setOilInterval(km: Int) {
        stats.setInterval(km)
        _ui.value = _ui.value.copy(oilIntervalKm = stats.oilIntervalKm, oilRemainingKm = stats.oilRemainingKm)
    }

    fun resetOil() {
        stats.resetOil()
        _ui.value = _ui.value.copy(oilRemainingKm = stats.oilRemainingKm)
    }

    private fun computeNight(mode: ThemeMode, at: GeoPoint?): Boolean = when (mode) {
        ThemeMode.NIGHT -> true
        ThemeMode.DAY -> false
        ThemeMode.AUTO -> {
            val now = System.currentTimeMillis()
            !(if (at != null) Sun.isDaylight(at.lat, at.lon, now) else Sun.isDaylightByClock(now))
        }
    }

    fun setDestination(place: Place) {
        saved.addRecent(place)
        _ui.value = _ui.value.copy(destination = place, route = null, error = null, arrived = false)
        computeRoute()
    }

    fun clearDestination() {
        routeJob?.cancel()
        _ui.value = _ui.value.copy(
            destination = null, route = null, routing = false, error = null, nextStep = null, arrived = false,
        )
    }

    fun saveHome(place: Place) = saved.setHome(place.copy(name = "Home"))
    fun saveWork(place: Place) = saved.setWork(place.copy(name = "Work"))

    private fun computeRoute() {
        val state = _ui.value
        val dest = state.destination ?: return
        val from = state.location
        val r = router
        if (from == null) {
            _ui.value = state.copy(error = "Waiting for a GPS fix…")
            return
        }
        if (r == null && !internetUsable()) {
            _ui.value = state.copy(error = "Routing data not found on the memory card.")
            return
        }
        routeJob?.cancel()
        _ui.value = state.copy(routing = true, error = null)
        routeJob = viewModelScope.launch {
            var route = if (r == null) null else withContext(Dispatchers.Default) { runCatching { r.route(from, dest.point) }.getOrNull() }
            // No offline route (outside the map, or no road link): try the internet if allowed.
            if (route == null && internetUsable()) {
                route = withContext(Dispatchers.IO) { runCatching { Online.route(from, dest.point) }.getOrNull() }
            }
            offRouteCount = 0
            needReroute = false
            _ui.value = if (route == null) {
                _ui.value.copy(routing = false, route = null, error = "No route found (outside the map area?).")
            } else {
                progress(_ui.value.copy(routing = false, route = route, error = null), from, 0)
            }
        }
    }

    private fun onLocation(loc: Location) {
        val p = GeoPoint(loc.latitude, loc.longitude)
        val speed = if (loc.hasSpeed()) loc.speed * 3.6f else 0f
        stats.onFix(loc)
        var s = _ui.value.copy(
            location = p, speedKmh = speed,
            odometerKm = stats.odometerKm, oilRemainingKm = stats.oilRemainingKm,
            isNight = computeNight(stats.themeMode, p),
        )
        val route = s.route
        if (route != null && !s.routing) {
            s = progress(s, p, s.progressIndex)
        }
        _ui.value = s
        if (needReroute) {
            needReroute = false
            computeRoute()
        }
        // A destination was chosen before the first GPS fix arrived.
        if (route == null && s.destination != null && !s.routing && s.error?.startsWith("Waiting") == true) computeRoute()
    }

    /** Matches the position to the route, updates what is left, and triggers a reroute when off track. */
    private fun progress(s: NavUi, p: GeoPoint, fromIndex: Int): NavUi {
        val route = s.route ?: return s
        var bestI = fromIndex
        var bestD = Double.MAX_VALUE
        val end = minOf(route.size - 2, fromIndex + 80)
        for (i in maxOf(0, fromIndex - 2)..end) {
            val d = distanceToSegment(p, route, i)
            if (d < bestD) { bestD = d; bestI = i }
        }
        if (bestD > OFF_ROUTE_M) {
            if (++offRouteCount >= 4) {
                offRouteCount = 0
                needReroute = true
            }
        } else offRouteCount = 0

        val along = route.distCum[bestI] + distanceM(p.lat, p.lon, route.lat[bestI], route.lon[bestI])
            .coerceAtMost(distanceM(route.lat[bestI], route.lon[bestI], route.lat[bestI + 1], route.lon[bestI + 1]))
        val remaining = (route.totalDistance - along).coerceAtLeast(0.0)
        val remainingTime = route.totalTime * (remaining / route.totalDistance.coerceAtLeast(1.0))
        val next = route.steps.firstOrNull { it.at > bestI }
        val arrived = remaining < ARRIVE_M
        return s.copy(
            progressIndex = bestI,
            remainingM = remaining,
            remainingS = remainingTime,
            nextStep = next,
            nextStepM = next?.let { (route.distCum[it.at] - along).coerceAtLeast(0.0) } ?: 0.0,
            arrived = arrived,
        )
    }

    private fun distanceToSegment(p: GeoPoint, r: Route, i: Int): Double {
        // Work in meters around p.
        val k = Math.cos(Math.toRadians(p.lat))
        fun x(lon: Double) = Math.toRadians(lon - p.lon) * k * EARTH_RADIUS_M
        fun y(lat: Double) = Math.toRadians(lat - p.lat) * EARTH_RADIUS_M
        val ax = x(r.lon[i]); val ay = y(r.lat[i]); val bx = x(r.lon[i + 1]); val by = y(r.lat[i + 1])
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else ((-ax * dx - ay * dy) / len2).coerceIn(0.0, 1.0)
        val cx = ax + t * dx; val cy = ay + t * dy
        return Math.sqrt(cx * cx + cy * cy)
    }

    override fun onCleared() {
        stats.save()
        search?.close()
    }

    private companion object {
        const val OFF_ROUTE_M = 60.0
        const val ARRIVE_M = 35.0
    }
}
