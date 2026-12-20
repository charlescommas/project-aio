# Car Head Unit (project-aio) - Design

Date: 2026-12-20 - Status: approved by the user; implementation started (see "Changes during build")

## Intent
Turn an unused Samsung Galaxy Tab (SM-T285, 7", Android 5.1.1 / API 22, 1.5 GB RAM, 8 GB internal with ~3.6 GB free, microSD, 4G, GPS assumed) into a dedicated, mounted car head unit. One app opens to a dashboard with large touch icons: **Music** and **Maps**. It is used while driving, so: landscape, big targets, dark theme, no fiddly UI, and it must work with no internet. A phone hotspot is occasionally available but is never required.

## Goals
- Dashboard home screen with big icons (Music, Maps). Easy to add more later (Radio etc. are out for now).
- **Music**: port Auda's player (library from MediaStore / memory card, queue, playlists, lyrics, sleep timer, Now Playing, Media3/ExoPlayer service), keeping its behaviour and look.
- **Maps**: fully offline map of **Jabodetabek**, live GPS position, pick a destination, offline route with a line on the map, distance/ETA, and on-screen next-turn text. Automatic re-route when off-route.
- A small "now playing" strip on the dashboard and on the map, so music can be controlled without leaving navigation.
- Auto-start playback / launch on boot is optional later.

## Non-goals
- FM radio and internet radio (dropped).
- Spoken turn-by-turn directions (dropped, on-screen only).
- Maps outside Jabodetabek in v1. The data pipeline is written so Java or another region can be added later, but it is not shipped.
- Live traffic, online search, online routing (hotspot is a possible later bonus only).
- Google Maps / Google Play services dependencies.

## Anti-goals (failure even if it "works")
- Runs out of memory or is laggy on 1.5 GB RAM.
- Needs internet to navigate.
- Tiny controls, or anything that needs two hands or reading small text while driving.
- Changes how Auda's music player behaves (the user considers it perfected).

## Constraints
- **API 22**: Auda has `minSdk 26`; this project uses `minSdk 21`. Compose and Media3 1.5.0 both support API 21, but every Auda API call needs checking against API 22 (notification channels, foreground-service types, runtime permissions are all different/absent at this level; storage permission is install-time on 5.1).
- **RAM**: 1.5 GB total. Keep Compose screens simple, avoid big images, cap the routing graph size, run routing off the main thread.
- **Storage**: 8 GB internal, so map and routing data live on the microSD, copied there from the PC (not downloaded at runtime).
- WebView is old (Chrome 95), so no web-based map UI.
- Build with the same Gradle/Kotlin/Compose setup as Auda; installed via APK (sideload).

## Approaches considered (Maps)
- **A. Launch OsmAnd.** Least work, but a separate app, not a dashboard; needs an OsmAnd build supporting Android 5.1. Rejected by the user.
- **B. Built-in offline map + offline routing (chosen).** Mapsforge (vector `.map` file) for rendering, GraphHopper for routing, both pre-built on the PC from an OpenStreetMap Jabodetabek extract and copied to the microSD. Most work; main risk is RAM.
- **C. Offline display, online routing only.** Rejected: navigation would fail where signal is poor.

Fallback if B proves too heavy on the real tab: cut routing to a smaller area or drop to A.

## Design
**Shell.** Single-activity Compose app. Home = dashboard (two large tiles, clock, now-playing strip). Landscape locked. Tapping a tile opens that section; a persistent back/home button returns.

**Music.** Auda's `data`, `playback`, `lyrics`, and `ui` code copied in, package renamed, `minSdk` lowered, and fixed for API 22. Auda's bottom tab bar is replaced by the dashboard's navigation; its screens (Library, Queue, Now Playing, Playlists, Settings) are kept.

**Maps.**
- Rendering: Mapsforge map view reading `jabodetabek.map` from the microSD, with a day/night style.
- Location: Android `LocationManager` GPS (no Google services). Map follows the car, rotates to heading.
- Routing: GraphHopper reading a pre-built graph folder for Jabodetabek (car profile). Route is computed in the background, shown as a line, with distance, ETA, and next-turn text/arrow; re-route if off-route.
- Choosing a destination: long-press/tap on the map, plus offline search of named places (a small SQLite file of OSM place and street names built on the PC alongside the map). Recent/saved places list (Home, Work).
- Data prep: a documented PC script (download Jabodetabek extract from OSM, build `.map`, graph, and search DB, copy to microSD). Maps screen shows a clear "map data not found" message with the expected folder.

**Memory plan.** One long-lived routing instance, graph memory-mapped, map tile cache capped; verify on the real tab early (first spike after the shell works).

## Left to the builder
- Exact Mapsforge/GraphHopper versions that support API 21 and fit RAM.
- Map style, colours and icon artwork (dark, high-contrast).
- Exact search DB format.
- Order of work: shell + dashboard, Music port, then Maps (map view + GPS, then routing, then search), with an early on-device RAM check.

## Open items for the user
- Confirm the tab has a working GPS fix (try any maps app outdoors).
- Confirm Jabodetabek (not all of Java) for v1.

## Changes during build
- **Router**: GraphHopper replaced by a small custom A* router over a memory-mapped road graph (`route.bin`). GraphHopper needs Java 8+ APIs and far more heap than a 1.5 GB Android 5.1 tablet offers; the custom graph is built by `tools/build_data.py` and costs almost no Java heap.
- **Map orientation**: north-up (Mapsforge 0.21 has no map rotation); the car arrow rotates instead. Night mode is a colour filter over the day map.
- **Targets**: `minSdk 21`, `targetSdk 22`, landscape locked.
- Data prep: `python tools/build_data.py` produces `jabodetabek.map`, `route.bin`, `places.db` in `tools/out/`.
