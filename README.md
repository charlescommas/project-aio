# Head Unit

Car head-unit app for an old Samsung Galaxy Tab (SM-T285, Android 5.1). Kotlin, Jetpack Compose, Media3.
Landscape dashboard with two big tiles:

- **Music** - the Auda player (library from the memory card, queue, playlists, lyrics, sleep timer).
- **Maps** - fully offline map of Jabodetabek, GPS position, offline routing, place search. No spoken directions.

The dashboard also has a GPS speedometer, an **oil-change reminder** (distance counted from GPS; tap it to set the interval, reset after a change, or switch internet use on/off) and a **map theme** chip (Auto = day/night by sunrise and sunset, Day, Night). A now-playing strip is shown on the dashboard and on the map.

**Internet (optional, e.g. phone hotspot):** when connected, search also shows online places (Photon) and, if the offline map cannot route, a route is fetched from the public OSRM server. Only the search text or the two route coordinates are sent. Off switch: dashboard, oil card, "Use internet when available".

## Build

```
./gradlew assembleDebug        # needs JDK 17 and the Android SDK (local.properties: sdk.dir=...)
```

Two APKs are built: `app/build/outputs/apk/release/app-release.apk` (shrunk with R8, about 2-3 MB, signed with the debug key so it installs directly) and `.../debug/app-debug.apk` (about 13 MB, a fallback). Sideload either on the tablet (min Android 5.0 / API 21). GitHub Actions builds both: artifacts `headunit-apk` and `headunit-debug-apk`.

## Offline map data (one-time, on the PC)

```
pip install osmium numpy scipy
python tools/build_data.py
```

This downloads the OpenStreetMap extract of Java (about 1 GB, once), cuts out Jabodetabek and writes into `tools/out/`:

| file | used for |
|---|---|
| `jabodetabek.map` | the map you see (Mapsforge vector map) |
| `route.bin` | road graph for offline routing |
| `places.db` | offline search of streets and places |

Copy the three files to a folder named **`HeadUnit`** on the tablet's memory card (root of the card).
The app also looks in `Android/data/com.aio.headunit/files/` on the card and on internal storage.

## Using the map

- The map follows the GPS position. Dragging it stops following; the target button re-centers.
- **Search** (magnifier): street or place name, or pick Home / Work / recent places.
- **Long-press** the map to drop a pin: navigate there, or save it as Home / Work.
- While navigating the top banner shows the next turn and distance; the bottom card shows distance, time, ETA, speed and **End**. The route is recalculated if you leave it.
- Night/day map toggle is the bottom-right round button (night is the default).

## Design notes

See `docs/superpowers/specs/2026-12-20-car-head-unit-design.md`.
The router is a small custom A* over a memory-mapped graph instead of GraphHopper, because GraphHopper does not run on Android 5.1 in a 1.5 GB heap-friendly way.
