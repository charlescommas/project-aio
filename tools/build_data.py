#!/usr/bin/env python
"""
Builds the three offline data files the head-unit app needs, for Jabodetabek:

    out/jabodetabek.map   vector map (Mapsforge)
    out/route.bin         compact road graph for the in-app router
    out/places.db         offline place/street name search

Copy all three to the tablet's memory card in a folder called  HeadUnit.

Needs: Python 3.9+ with  pip install osmium numpy scipy,  and Java 11+ on PATH.
Downloads (once, into tools/work): the OpenStreetMap extract of Java island from Geofabrik,
Osmosis, and the Mapsforge map-writer plugin.

    python tools/build_data.py            # everything
    python tools/build_data.py --skip-map # only route.bin + places.db
"""
import argparse
import os
import shutil
import sqlite3
import struct
import subprocess
import sys
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
WORK = HERE / "work"
OUT = HERE / "out"

# Jabodetabek: Jakarta, Bogor, Depok, Tangerang, Bekasi (south, west, north, east)
BBOX = (-6.75, 106.38, -5.90, 107.25)

PBF_URL = "https://download.geofabrik.de/asia/indonesia/java-latest.osm.pbf"
OSMOSIS_URL = "https://github.com/openstreetmap/osmosis/releases/download/0.49.2/osmosis-0.49.2.zip"
WRITER_URL = ("https://repo1.maven.org/maven2/org/mapsforge/mapsforge-map-writer/0.21.0/"
              "mapsforge-map-writer-0.21.0-jar-with-dependencies.jar")

# Typical real-world speeds in Jakarta traffic (km/h), used as edge cost. Max must stay <= 90.
SPEEDS = {
    "motorway": 70, "motorway_link": 40, "trunk": 50, "trunk_link": 35,
    "primary": 40, "primary_link": 30, "secondary": 32, "secondary_link": 25,
    "tertiary": 28, "tertiary_link": 22, "unclassified": 25, "residential": 20,
    "living_street": 12, "road": 20, "service": 12,
}
SKIP_SERVICE = {"parking_aisle", "driveway", "drive-through", "emergency_access", "alley"}
NO_ACCESS = {"no", "private"}


def download(url, dest):
    if dest.exists():
        return
    print(f"downloading {url}")
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_suffix(dest.suffix + ".part")
    urllib.request.urlretrieve(url, tmp)
    tmp.rename(dest)


def osmosis_lib():
    """Downloads Osmosis and the Mapsforge writer plugin once; returns the lib folder."""
    root = WORK / "osmosis"
    lib = root / "osmosis-0.49.2" / "lib"
    if not lib.exists():
        zp = WORK / "osmosis.zip"
        download(OSMOSIS_URL, zp)
        with zipfile.ZipFile(zp) as z:
            z.extractall(root)
    jar = WORK / "mapsforge-map-writer-0.21.0-jar-with-dependencies.jar"
    download(WRITER_URL, jar)
    return lib, jar


def run_osmosis(args):
    lib, plugin_jar = osmosis_lib()
    # Started with java directly (not osmosis.bat) so the plugin jar can be put on the classpath.
    sep = ";" if os.name == "nt" else ":"
    cp = sep.join([str(lib / "*"), str(plugin_jar)])
    cmd = ["java", "-Xmx3g", "-cp", cp, "org.openstreetmap.osmosis.core.Osmosis"] + args
    subprocess.run(cmd, check=True)


def clip(pbf, clipped):
    if clipped.exists():
        return
    s, w, n, e = BBOX
    print("clipping Java extract to Jabodetabek ...")
    run_osmosis(["--rb", f"file={pbf}", "--bounding-box", f"top={n}", f"left={w}", f"bottom={s}",
                 f"right={e}", "completeWays=yes", "--wb", f"file={clipped}"])


def build_map(clipped, out):
    s, w, n, e = BBOX
    print("writing Mapsforge map ...")
    run_osmosis(["--rb", f"file={clipped}", "--mapfile-writer", f"file={out}", "type=hd",
                 f"bbox={s},{w},{n},{e}", "preferred-languages=id,en", "zoom-interval-conf=5,0,7,10,8,11,14,12,21",
                 "threads=2"])


# ------------------------------------------------------------------------------------------------
def build_graph_and_places(clipped, route_out, places_out):
    import numpy as np
    import osmium
    from scipy.sparse import csr_matrix
    from scipy.sparse.csgraph import connected_components

    ways = []       # per way: (start offset into node arrays, count, oneway(0 both,1 fwd,-1 rev), speed kmh, name id)
    refs, lats, lons = [], [], []
    names = {}      # name -> id
    place_rows = {}  # (lc name, lat bucket, lon bucket) -> (name, kind, lat, lon)

    def add_place(name, kind, lat, lon, bucket=100):
        key = (name.lower(), round(lat * bucket), round(lon * bucket))
        if key not in place_rows:
            place_rows[key] = (name, kind, lat, lon)

    poi_keys = ("amenity", "shop", "tourism", "leisure", "office", "historic", "aeroway")
    keys = ("highway", "place", "railway", "public_transport") + poi_keys

    def poi_kind(tags):
        for k in poi_keys:
            v = tags.get(k)
            if v:
                return v.replace("_", " ")
        if tags.get("railway") in ("station", "halt", "tram_stop"):
            return "station"
        if tags.get("public_transport") == "station":
            return "station"
        return None

    fp = osmium.FileProcessor(str(clipped)).with_locations().with_filter(osmium.filter.KeyFilter(*keys))
    count = 0
    for o in fp:
        count += 1
        if count % 200000 == 0:
            print(f"  ... {count} objects")
        tags = o.tags
        name = tags.get("name")
        if o.is_node():
            if not name:
                continue
            kind = tags.get("place") or poi_kind(tags)
            if kind and o.location.valid():
                add_place(name, kind, o.location.lat, o.location.lon)
            continue
        if not o.is_way():
            continue
        try:
            pts = [(n.ref, n.lat, n.lon) for n in o.nodes]
        except osmium.InvalidLocationError:
            continue
        if len(pts) < 2:
            continue
        hw = tags.get("highway")
        if hw:
            if name and hw in SPEEDS:
                mid = pts[len(pts) // 2]
                add_place(name, "street", mid[1], mid[2], bucket=50)
            speed = SPEEDS.get(hw)
            if speed is None or tags.get("area") == "yes":
                continue
            if hw == "service" and tags.get("service") in SKIP_SERVICE:
                continue
            if tags.get("access") in NO_ACCESS and tags.get("motor_vehicle") not in ("yes", "permissive", "destination"):
                continue
            if tags.get("motor_vehicle") in NO_ACCESS or tags.get("motorcar") == "no":
                continue
            ow = tags.get("oneway")
            if ow in ("yes", "true", "1"):
                direction = 1
            elif ow == "-1":
                direction = -1
            elif tags.get("junction") in ("roundabout", "circular") or hw in ("motorway", "motorway_link"):
                direction = 1
            else:
                direction = 0
            label = name or tags.get("ref")
            nid = -1
            if label:
                nid = names.setdefault(label, len(names))
            ways.append((len(refs), len(pts), direction, speed, nid))
            for r, la, lo in pts:
                refs.append(r); lats.append(la); lons.append(lo)
        else:
            if not name:
                continue
            kind = tags.get("place") or poi_kind(tags)
            if kind:
                la = sum(p[1] for p in pts) / len(pts)
                lo = sum(p[2] for p in pts) / len(pts)
                add_place(name, kind, la, lo)

    print(f"{len(ways)} routable ways, {len(place_rows)} places")
    refs = np.array(refs, dtype=np.int64)
    lat_a = np.array(lats, dtype=np.float64)
    lon_a = np.array(lons, dtype=np.float64)
    uniq, first_idx, inverse = np.unique(refs, return_index=True, return_inverse=True)
    n = len(uniq)
    node_lat = np.round(lat_a[first_idx] * 1e6).astype(np.int32)
    node_lon = np.round(lon_a[first_idx] * 1e6).astype(np.int32)

    src, dst, speed_kmh, name_id = [], [], [], []
    for start, cnt, direction, speed, nid in ways:
        idx = inverse[start:start + cnt]
        a, b = idx[:-1], idx[1:]
        if direction >= 0:
            src.append(a); dst.append(b)
        if direction <= 0:
            src.append(b); dst.append(a)
        k = (len(a) if direction == 0 else len(a))
        times = 2 if direction == 0 else 1
        speed_kmh.append(np.full(len(a) * times, speed, dtype=np.float32))
        name_id.append(np.full(len(a) * times, nid, dtype=np.int32))
    src = np.concatenate(src); dst = np.concatenate(dst)
    speed_kmh = np.concatenate(speed_kmh); name_id = np.concatenate(name_id)
    keep = src != dst
    src, dst, speed_kmh, name_id = src[keep], dst[keep], speed_kmh[keep], name_id[keep]

    # Keep only the largest strongly connected piece so every snapped point can reach every other.
    g = csr_matrix((np.ones(len(src), dtype=np.int8), (src, dst)), shape=(n, n))
    _, comp = connected_components(g, directed=True, connection="strong")
    biggest = np.bincount(comp).argmax()
    alive = comp == biggest
    remap = -np.ones(n, dtype=np.int64)
    remap[alive] = np.arange(alive.sum())
    emask = alive[src] & alive[dst]
    src, dst, speed_kmh, name_id = remap[src[emask]], remap[dst[emask]], speed_kmh[emask], name_id[emask]
    node_lat, node_lon = node_lat[alive], node_lon[alive]
    n = len(node_lat)

    # Edge lengths and travel times
    la1 = node_lat[src] / 1e6; lo1 = node_lon[src] / 1e6
    la2 = node_lat[dst] / 1e6; lo2 = node_lon[dst] / 1e6
    dy = np.radians(la2 - la1)
    dx = np.radians(lo2 - lo1) * np.cos(np.radians((la1 + la2) / 2))
    dist = (np.sqrt(dx * dx + dy * dy) * 6371000.0).astype(np.float32)
    cost = (dist / (speed_kmh / 3.6)).astype(np.float32)

    order = np.argsort(src, kind="stable")
    src, dst, dist, cost, name_id = src[order], dst[order], dist[order], cost[order], name_id[order]
    first = np.zeros(n + 1, dtype=np.int32)
    np.cumsum(np.bincount(src, minlength=n), out=first[1:])

    # Only keep street names that are still used, renumbered.
    inv_names = [None] * len(names)
    for k, v in names.items():
        inv_names[v] = k
    used = np.unique(name_id[name_id >= 0])
    new_id = -np.ones(len(names), dtype=np.int32)
    new_id[used] = np.arange(len(used))
    name_id = np.where(name_id >= 0, new_id[np.maximum(name_id, 0)], -1).astype(np.int32)
    blobs = [inv_names[i].encode("utf-8") for i in used]
    offs = np.zeros(len(blobs) + 1, dtype=np.int32)
    offs[1:] = np.cumsum([len(b) for b in blobs])

    route_out.parent.mkdir(parents=True, exist_ok=True)
    with open(route_out, "wb") as f:
        f.write(struct.pack("<8i", 0x41494F52, 1, n, len(dst), len(blobs), 0, 0, 0))
        for arr in (node_lat, node_lon, first, dst.astype(np.int32), cost, dist, name_id, offs):
            f.write(np.ascontiguousarray(arr).astype("<i4" if arr.dtype.kind == "i" else "<f4").tobytes())
        f.write(b"".join(blobs))
    print(f"route.bin: {n} nodes, {len(dst)} edges, {route_out.stat().st_size / 1e6:.1f} MB")

    if places_out.exists():
        places_out.unlink()
    db = sqlite3.connect(places_out)
    db.execute("PRAGMA journal_mode=DELETE")
    db.execute("CREATE TABLE places(name TEXT, lc TEXT COLLATE NOCASE, kind TEXT, lat REAL, lon REAL)")
    db.executemany("INSERT INTO places VALUES (?,?,?,?,?)",
                   [(nm, nm.lower(), kind, la, lo) for (nm, kind, la, lo) in place_rows.values()])
    db.execute("CREATE INDEX places_lc ON places(lc)")
    db.commit()
    db.execute("VACUUM")
    db.close()
    print(f"places.db: {len(place_rows)} places, {places_out.stat().st_size / 1e6:.1f} MB")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--skip-map", action="store_true", help="do not build the Mapsforge .map")
    ap.add_argument("--pbf", help="use this OSM .pbf instead of downloading the Java extract")
    args = ap.parse_args()

    OUT.mkdir(exist_ok=True); WORK.mkdir(exist_ok=True)
    pbf = Path(args.pbf) if args.pbf else WORK / "java.osm.pbf"
    if not pbf.exists():
        download(PBF_URL, pbf)
    clipped = WORK / "jabodetabek.osm.pbf"
    clip(pbf, clipped)
    if not args.skip_map:
        build_map(clipped, OUT / "jabodetabek.map")
    build_graph_and_places(clipped, OUT / "route.bin", OUT / "places.db")
    print("\nDone. Copy the files in tools/out to a folder named HeadUnit on the tablet's memory card.")


if __name__ == "__main__":
    sys.exit(main())
