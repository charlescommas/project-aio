package com.aio.headunit.ui.screens

import android.location.Location
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aio.headunit.R
import com.aio.headunit.maps.GeoPoint
import com.aio.headunit.maps.MapData
import com.aio.headunit.maps.MapHost
import com.aio.headunit.maps.Maneuver
import com.aio.headunit.maps.NavigationViewModel
import com.aio.headunit.maps.Place
import com.aio.headunit.maps.formatDistance
import com.aio.headunit.maps.formatDuration
import com.aio.headunit.playback.PlayerUiState
import com.aio.headunit.ui.components.AudaIcon
import com.aio.headunit.ui.components.MiniPlayer
import com.aio.headunit.ui.theme.AudaColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PanelColor = Color(0xE6141414)
private val Accent = Color(0xFF3D8BFF)
private const val FOLLOW_ZOOM = 16

@Composable
fun MapScreen(
    player: PlayerUiState,
    positionMs: Long,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onHome: () -> Unit,
    onOpenMusic: () -> Unit,
) {
    val vm: NavigationViewModel = viewModel()
    LaunchedEffect(Unit) { vm.start() }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val files = ui.files

    when {
        !ui.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Loading map…", color = AudaColors.Muted)
        }
        files == null || !files.hasMap -> NoMapData(onHome)
        else -> MapContent(vm, player, positionMs, onTogglePlay, onNext, onHome, onOpenMusic)
    }
}

@Composable
private fun NoMapData(onHome: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Map data not found", style = MaterialTheme.typography.titleLarge)
        Text(
            "Copy the three files made by tools/build_data.py to the memory card:\n${MapData.EXPECTED}",
            color = AudaColors.Muted,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        Button(
            onClick = onHome,
            colors = ButtonDefaults.buttonColors(containerColor = AudaColors.Primary, contentColor = Color.Black),
        ) { Text("Back to dashboard") }
    }
}

@Composable
private fun MapContent(
    vm: NavigationViewModel,
    player: PlayerUiState,
    positionMs: Long,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onHome: () -> Unit,
    onOpenMusic: () -> Unit,
) {
    val ctx = LocalContext.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    val files = ui.files!!

    var follow by rememberSaveable { mutableStateOf(true) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var pin by remember { mutableStateOf<GeoPoint?>(null) }
    var heading by remember { mutableStateOf(0f) }

    val host = remember(files) {
        MapHost(ctx, files, onLongPress = { pin = it }, onUserPan = { follow = false })
    }
    DisposableEffect(host) { onDispose { host.destroy() } }

    BackHandler(enabled = searching) { searching = false }
    BackHandler(enabled = !searching && pin != null) { pin = null }

    LaunchedEffect(ui.isNight) { host.setNight(ui.isNight) }
    LaunchedEffect(ui.route) { host.setRoute(ui.route) }
    LaunchedEffect(ui.destination) { host.setDestination(ui.destination?.point) }
    LaunchedEffect(ui.location) {
        val p = ui.location ?: return@LaunchedEffect
        host.setCar(p, heading)
        if (follow) host.center(p)
    }
    // Heading from consecutive fixes (the GPS bearing is only valid while moving).
    LaunchedEffect(ui.location) {
        val route = ui.route
        val step = ui.progressIndex
        if (route != null && step + 1 < route.size) {
            heading = com.aio.headunit.maps.bearingDeg(
                route.lat[step], route.lon[step], route.lat[step + 1], route.lon[step + 1],
            ).toFloat()
        }
    }
    LaunchedEffect(follow) {
        if (follow) ui.location?.let { host.center(it, FOLLOW_ZOOM.coerceAtLeast(host.zoomLevel.coerceAtMost(17))) }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { host.mapView }, modifier = Modifier.fillMaxSize())

        // Left controls
        Column(Modifier.align(Alignment.TopStart).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundButton(R.drawable.ic_home, "Home", onHome)
            RoundButton(R.drawable.ic_search, "Search", { searching = true })
        }
        // Right controls
        Column(Modifier.align(Alignment.CenterEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundButton(R.drawable.ic_add, "Zoom in", { host.zoomIn() })
            RoundButton(R.drawable.ic_remove, "Zoom out", { host.zoomOut() })
            RoundButton(R.drawable.ic_my_location, "Recenter", {
                follow = true
                ui.location?.let { host.center(it, FOLLOW_ZOOM) }
            }, tint = if (follow) Accent else Color.White)
            RoundButton(R.drawable.ic_navigation, "Map theme: ${ui.themeMode.label}", { vm.cycleThemeMode() }, tint = if (ui.isNight) Accent else Color.White)
            Text(
                ui.themeMode.label,
                Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(12.dp)).background(PanelColor).padding(horizontal = 10.dp, vertical = 4.dp),
                fontSize = 14.sp,
            )
        }

        // Turn banner
        val step = ui.nextStep
        if (ui.route != null && step != null && !ui.arrived) {
            TurnBanner(
                step.maneuver, step.text, ui.nextStepM,
                Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            )
        }

        // GPS / status message
        val status = when {
            ui.error != null -> ui.error
            ui.routing -> "Calculating route…"
            ui.location == null -> if (vm.locationSource.gpsEnabled) "Waiting for GPS…" else "GPS is off. Turn on location in settings."
            ui.arrived -> "You have arrived"
            else -> null
        }
        if (status != null) {
            Text(
                status,
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (ui.route != null && step != null) 116.dp else 12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(PanelColor)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                fontSize = 18.sp,
            )
        }

        // Bottom row: music strip + trip card
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.width(400.dp)) {
                MiniPlayer(
                    state = player,
                    positionMs = positionMs,
                    onOpen = onOpenMusic,
                    onTogglePlay = onTogglePlay,
                    modifier = Modifier.padding(0.dp),
                    action = {
                        androidx.compose.material3.IconButton(onClick = onNext) {
                            AudaIcon(R.drawable.ic_skip_next, "Next", Modifier.size(32.dp))
                        }
                    },
                )
            }
            Box(Modifier.weight(1f))
            if (ui.destination != null) {
                TripCard(
                    name = ui.destination!!.name,
                    distance = if (ui.route != null) formatDistance(ui.remainingM) + (if (ui.route!!.online) " (online route)" else "") else null,
                    time = if (ui.route != null) formatDuration(ui.remainingS) else null,
                    eta = if (ui.route != null) SimpleDateFormat("HH:mm", Locale.getDefault())
                        .format(Date(System.currentTimeMillis() + (ui.remainingS * 1000).toLong())) else null,
                    speed = ui.speedKmh,
                    onEnd = { vm.clearDestination() },
                    onSaveHome = { ui.destination?.let(vm::saveHome) },
                    onSaveWork = { ui.destination?.let(vm::saveWork) },
                )
            } else if (ui.location != null) {
                Text(
                    "${ui.speedKmh.toInt()} km/h",
                    Modifier.clip(RoundedCornerShape(24.dp)).background(PanelColor).padding(horizontal = 20.dp, vertical = 12.dp),
                    fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Long-press pin
        pin?.let { p ->
            PinCard(
                Modifier.align(Alignment.Center),
                point = p,
                onGo = {
                    vm.setDestination(Place("Dropped pin", "pin", p.lat, p.lon))
                    pin = null
                    follow = true
                },
                onHomeSave = { vm.saveHome(Place("Home", "pin", p.lat, p.lon)); pin = null },
                onWorkSave = { vm.saveWork(Place("Work", "pin", p.lat, p.lon)); pin = null },
                onCancel = { pin = null },
            )
        }

        if (searching) {
            SearchPanel(
                vm = vm,
                onPick = {
                    vm.setDestination(it)
                    searching = false
                    follow = true
                },
                onClose = { searching = false },
            )
        }
    }
}

@Composable
private fun RoundButton(icon: Int, desc: String, onClick: () -> Unit, tint: Color = Color.White) {
    Box(
        Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(PanelColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { AudaIcon(icon, desc, Modifier.size(32.dp), tint = tint) }
}

private fun rotationFor(m: Maneuver): Float = when (m) {
    Maneuver.LEFT -> -90f
    Maneuver.SLIGHT_LEFT -> -45f
    Maneuver.SHARP_LEFT -> -135f
    Maneuver.RIGHT -> 90f
    Maneuver.SLIGHT_RIGHT -> 45f
    Maneuver.SHARP_RIGHT -> 135f
    Maneuver.UTURN -> 180f
    else -> 0f
}

@Composable
private fun TurnBanner(m: Maneuver, text: String, meters: Double, modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(PanelColor)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        AudaIcon(R.drawable.ic_arrow_up, null, Modifier.size(64.dp).rotate(rotationFor(m)), tint = Accent)
        Column {
            Text(formatDistance(meters), fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(text, fontSize = 20.sp, color = AudaColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(420.dp))
        }
    }
}

@Composable
private fun TripCard(
    name: String,
    distance: String?,
    time: String?,
    eta: String?,
    speed: Float,
    onEnd: () -> Unit,
    onSaveHome: () -> Unit,
    onSaveWork: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(RoundedCornerShape(28.dp)).background(PanelColor).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column {
            Text(
                if (distance != null) "$distance  ·  $time" else "Routing…",
                fontSize = 24.sp, fontWeight = FontWeight.Bold,
            )
            Text(
                listOfNotNull(name, eta?.let { "arrive $it" }).joinToString("  ·  "),
                color = AudaColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(260.dp),
            )
        }
        Text("${speed.toInt()}\nkm/h", fontSize = 16.sp, color = AudaColors.Muted)
        Box {
            Text(
                "⋮",
                Modifier.clickable { menu = true }.padding(horizontal = 14.dp, vertical = 6.dp),
                fontSize = 28.sp,
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Save as Home") }, onClick = { menu = false; onSaveHome() })
                DropdownMenuItem(text = { Text("Save as Work") }, onClick = { menu = false; onSaveWork() })
            }
        }
        Button(
            onClick = onEnd,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935), contentColor = Color.White),
        ) { Text("End", fontSize = 20.sp) }
    }
}

@Composable
private fun PinCard(
    modifier: Modifier,
    point: GeoPoint,
    onGo: () -> Unit,
    onHomeSave: () -> Unit,
    onWorkSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(PanelColor).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Dropped pin", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("%.5f, %.5f".format(point.lat, point.lon), color = AudaColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onGo, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)) {
                Text("Navigate here", fontSize = 18.sp)
            }
            Button(onClick = onHomeSave, colors = ButtonDefaults.buttonColors(containerColor = AudaColors.SurfaceHigh, contentColor = Color.White)) { Text("Set Home") }
            Button(onClick = onWorkSave, colors = ButtonDefaults.buttonColors(containerColor = AudaColors.SurfaceHigh, contentColor = Color.White)) { Text("Set Work") }
            Button(onClick = onCancel, colors = ButtonDefaults.buttonColors(containerColor = AudaColors.SurfaceHigh, contentColor = Color.White)) { Text("Cancel") }
        }
    }
}

@Composable
private fun SearchPanel(vm: NavigationViewModel, onPick: (Place) -> Unit, onClose: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val ui by vm.ui.collectAsStateWithLifecycle()

    LaunchedEffect(query) {
        if (query.length < 2) { results = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(250) // wait for typing to pause
        results = vm.searchPlaces(query)
    }

    Column(Modifier.fillMaxSize().background(Color(0xF2000000)).padding(horizontal = 24.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundButton(R.drawable.ic_close, "Close", onClose)
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search street or place") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = AudaColors.Surface,
                    unfocusedContainerColor = AudaColors.Surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp),
            )
        }
        if (!vm.canSearch) {
            Text("Place search data (places.db) not found. You can still long-press the map to pick a destination.", color = AudaColors.Muted, modifier = Modifier.padding(16.dp))
        }
        if (ui.useInternet && query.length >= 3) {
            Text("Online results appear when the hotspot is connected.", color = AudaColors.Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        val shortcuts = buildList {
            vm.saved.home?.let { add(it) }
            vm.saved.work?.let { add(it) }
            addAll(vm.saved.recents.filter { r -> r.name != "Home" && r.name != "Work" })
        }
        val list = if (query.length < 2) shortcuts else results
        LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
            items(list) { place ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(place) }.padding(vertical = 16.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AudaIcon(if (place.name == "Home") R.drawable.ic_home else R.drawable.ic_my_location, null, Modifier.size(28.dp), tint = AudaColors.Muted)
                    Column(Modifier.weight(1f)) {
                        Text(place.name, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val here = ui.location
                        val sub = listOfNotNull(
                            place.kind.takeIf { it.isNotBlank() && it != "pin" }?.let { if (it == "online") "online" else it },
                            here?.let { formatDistance(com.aio.headunit.maps.distanceM(it, place.point)) },
                        ).joinToString("  ·  ")
                        if (sub.isNotEmpty()) Text(sub, color = AudaColors.Muted)
                    }
                }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = scope
}
