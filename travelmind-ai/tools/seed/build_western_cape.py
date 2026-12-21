"""
Builds backend/src/main/resources/seed/western-cape-places.json.gz: named places for the whole Western Cape,
from OpenStreetMap (ODbL).

  1. Finds every city, town and village in the province from low-zoom OpenFreeMap tiles.
  2. Downloads the zoom-14 tiles around each of them (plus the whole Cape Town metro) into ./tiles.
  3. Reads the points of interest from those tiles. Tile feature ids carry the OpenStreetMap id
     (id // 10, and id % 10 is 1 node, 2 way, 3 relation), so seeded places match live data exactly.
  4. Adds beaches, waterfalls, national parks, nature reserves and wine farms from Overpass, if the
     extra_*.json / beach_*.json files are present (see README in this folder).

Needs: pip install mercantile mapbox-vector-tile. Run from this folder: python build_western_cape.py
"""
import glob, gzip, json, math, os, re, subprocess, sys, collections
import mercantile, mapbox_vector_tile

HERE = os.path.dirname(os.path.abspath(__file__))
WORK = os.environ.get("SEED_WORK", HERE)
OUT = os.path.join(HERE, "..", "..", "backend", "src", "main", "resources", "seed", "western-cape-places.json.gz")

POLY = [(17.6, -30.4), (18.6, -30.4), (19.8, -31.6), (21.0, -32.0), (22.0, -32.0), (23.0, -31.9), (23.9, -32.1),
        (24.0, -33.0), (23.65, -33.95), (23.4, -34.1), (20.0, -34.9), (18.3, -34.4), (17.8, -33.0)]
RADIUS = {"city": 10000, "town": 4000, "village": 2000}

# OpenMapTiles poi (class / subclass) -> our category and the OSM tags it stands for
M = {
    "restaurant": ("RESTAURANT", {"amenity": "restaurant"}), "cafe": ("RESTAURANT", {"amenity": "cafe"}),
    "museum": ("CULTURE", {"tourism": "museum"}), "gallery": ("CULTURE", {"tourism": "gallery"}),
    "theatre": ("CULTURE", {"amenity": "theatre"}), "arts_centre": ("CULTURE", {"amenity": "arts_centre"}),
    "monument": ("CULTURE", {"historic": "monument"}), "memorial": ("CULTURE", {"historic": "memorial"}),
    "castle": ("CULTURE", {"historic": "castle"}), "fort": ("CULTURE", {"historic": "fort"}),
    "attraction": ("ATTRACTION", {"tourism": "attraction"}), "viewpoint": ("ATTRACTION", {"tourism": "viewpoint"}),
    "park": ("NATURE", {"leisure": "park"}), "garden": ("NATURE", {"leisure": "garden"}),
    "nature_reserve": ("NATURE", {"leisure": "nature_reserve"}),
    "bar": ("NIGHTLIFE", {"amenity": "bar"}), "pub": ("NIGHTLIFE", {"amenity": "pub"}), "nightclub": ("NIGHTLIFE", {"amenity": "nightclub"}),
    "mall": ("SHOPPING", {"shop": "mall"}), "department_store": ("SHOPPING", {"shop": "department_store"}),
    "marketplace": ("SHOPPING", {"amenity": "marketplace"}),
    "zoo": ("ADVENTURE", {"tourism": "zoo"}), "aquarium": ("ADVENTURE", {"tourism": "aquarium"}),
    "theme_park": ("ADVENTURE", {"tourism": "theme_park"}), "water_park": ("ADVENTURE", {"leisure": "water_park"}),
    "hotel": ("ACCOMMODATION", {"tourism": "hotel"}), "guest_house": ("ACCOMMODATION", {"tourism": "guest_house"}),
    "hostel": ("ACCOMMODATION", {"tourism": "hostel"}),
}
SKIP_GARDEN = re.compile(r"(food garden|community garden|vegetable)", re.I)
PEAKS = {"Table Mountain", "Lion's Head", "Signal Hill", "Devil's Peak", "Chapman's Peak", "Muizenberg Peak",
         "Constantiaberg", "Elsies Peak", "Noordhoek Peak", "Suther Peak", "Little Lion's Head", "Kalk Bay Peak"}
NOTABLE = {
    "Table Mountain Aerial Cableway": "Cable car to the top of Table Mountain, with rotating cars and views over the city and the Atlantic coast.",
    "V&A Waterfront": "Working harbour with shops, restaurants and the ferries to Robben Island.",
    "Kirstenbosch National Botanical Garden": "Botanical garden on the eastern slopes of Table Mountain, known for fynbos and the Tree Canopy Walkway.",
    "Two Oceans Aquarium": "Aquarium at the V&A Waterfront with sea life from the Atlantic and Indian oceans.",
    "Castle of Good Hope": "17th-century star fort built by the Dutch East India Company, the oldest surviving colonial building in South Africa.",
    "Zeitz Museum of Contemporary Art Africa": "Museum of contemporary African art in a converted grain silo at the V&A Waterfront.",
    "Bo-Kaap": "Historic neighbourhood known for its brightly painted houses and Cape Malay heritage.",
    "Company's Garden": "Historic garden in the city centre, first planted in the 1650s to supply passing ships.",
    "Iziko South African Museum": "Natural history museum in the Company's Garden, founded in 1825.",
    "Signal Hill": "Hill beside Lion's Head with views over the city and Table Bay, popular at sunset.",
    "Lion's Head": "Peak with a popular hiking trail and 360-degree views over the city and coast.",
    "Camps Bay Beach": "Wide white-sand beach below the Twelve Apostles mountains.",
    "Clifton 4th Beach": "Sheltered Atlantic beach, popular for swimming and sunbathing.",
    "Boulders Beach": "Sheltered beach near Simon's Town, home to a colony of African penguins.",
    "Muizenberg Beach": "Long False Bay beach with warmer water, known for surfing and colourful beach huts.",
    "Greenmarket Square": "Cobbled square in the city centre with a daily craft and souvenir market.",
    "Chapman's Peak": "Peak above Chapman's Peak Drive, the scenic coastal road between Hout Bay and Noordhoek.",
}
EXTRA = [("seed/table-mountain-cableway", "Table Mountain Aerial Cableway", "ATTRACTION", -33.9482, 18.4031,
          {"tourism": "attraction", "fee": "yes", "aerialway": "station"})]


def inside(lon, lat):
    c = False
    for i in range(len(POLY)):
        x1, y1 = POLY[i]; x2, y2 = POLY[(i + 1) % len(POLY)]
        if (y1 > lat) != (y2 > lat) and lon < (x2 - x1) * (lat - y1) / (y2 - y1) + x1:
            c = not c
    return c


def tile_template():
    tj = json.loads(subprocess.run(["curl", "-s", "https://tiles.openfreemap.org/planet"], capture_output=True, text=True).stdout)
    return tj["tiles"][0]


def lonlat(tx, ty, z, px, py, ext):
    n = 2 ** z; gx = (tx + px / ext) / n; gy = (ty + py / ext) / n
    return gx * 360 - 180, math.degrees(math.atan(math.sinh(math.pi * (1 - 2 * gy))))


def fetch(template, z, x, y, folder):
    p = os.path.join(folder, f"{z}_{x}_{y}.pbf")
    if not os.path.exists(p):
        subprocess.run(["curl", "-s", "-f", "-m", "30", "-o", p, template.format(z=z, x=x, y=y)])
    return p


def decode(p):
    if not os.path.exists(p):
        return {}
    b = open(p, "rb").read()
    if b[:2] == b"\x1f\x8b":
        b = gzip.decompress(b)
    return mapbox_vector_tile.decode(b, default_options={"y_coord_down": True})


def osm_id(fid):
    kind = {1: "node", 2: "way", 3: "relation"}.get(fid % 10) if fid else None
    return f"{kind}/{fid // 10}" if kind else None


def main():
    template = tile_template()
    tiles_dir = os.path.join(WORK, "tiles"); os.makedirs(tiles_dir, exist_ok=True)
    # 1. towns
    towns = {}
    for t in mercantile.tiles(17.6, -34.9, 24.0, -30.4, 10):
        d = decode(fetch(template, 10, t.x, t.y, tiles_dir))
        lay = d.get("place")
        if not lay: continue
        for f in lay["features"]:
            pr = f["properties"]
            if pr.get("class") not in RADIUS: continue
            lon, lat = lonlat(t.x, t.y, 10, *f["geometry"]["coordinates"], lay.get("extent", 4096))
            if inside(lon, lat):
                towns[pr.get("name")] = (pr["class"], lat, lon)
    print("towns:", len(towns))
    # 2. tiles
    wanted = set()
    for t in mercantile.tiles(18.30, -34.40, 18.95, -33.55, 14): wanted.add((t.x, t.y))
    for cls, lat, lon in towns.values():
        r = RADIUS[cls]; dlat = r / 111320; dlon = r / (111320 * math.cos(math.radians(lat)))
        for t in mercantile.tiles(lon - dlon, lat - dlat, lon + dlon, lat + dlat, 14): wanted.add((t.x, t.y))
    print("tiles:", len(wanted))
    # 3. places from tiles
    out = {}
    for x, y in sorted(wanted):
        d = decode(fetch(template, 14, x, y, tiles_dir))
        for lname in ("poi", "mountain_peak"):
            lay = d.get(lname)
            if not lay: continue
            ext = lay.get("extent", 4096)
            for f in lay["features"]:
                g = f["geometry"]
                if g["type"] != "Point": continue
                pr = f["properties"]
                name = (pr.get("name:en") or pr.get("name_en") or pr.get("name") or "").strip()
                if len(name) < 3: continue
                if lname == "mountain_peak":
                    if name not in PEAKS: continue
                    cat, tags = "NATURE", {"natural": "peak"}
                else:
                    key = pr.get("subclass") if pr.get("subclass") in M else (pr.get("class") if pr.get("class") in M and pr.get("class") != "park" else None)
                    if key is None or (key == "park" and pr.get("class") != "park"): continue
                    if key == "garden" and SKIP_GARDEN.search(name): continue
                    cat, tags = M[key]; tags = dict(tags)
                px, py = g["coordinates"]
                if not (0 <= px <= ext and 0 <= py <= ext): continue
                pid = osm_id(f.get("id"))
                if not pid: continue
                lon, lat = lonlat(x, y, 14, px, py, ext)
                if pr.get("indoor") in (1, True, "yes"): tags["indoor"] = "yes"
                out[pid] = {"id": pid, "name": name, "category": cat, "lat": round(lat, 6), "lon": round(lon, 6), "tags": tags}
    # 4. extras from Overpass (full OSM tags)
    for p in sorted(glob.glob(os.path.join(WORK, "extra_*.json")) + glob.glob(os.path.join(WORK, "beach_*.json"))):
        try:
            elements = json.load(open(p)).get("elements", [])
        except ValueError:
            print("skipping unreadable", p); continue
        for el in elements:
            t = el.get("tags", {}); name = t.get("name:en") or t.get("name")
            lat = el.get("lat", el.get("center", {}).get("lat")); lon = el.get("lon", el.get("center", {}).get("lon"))
            if not name or lat is None: continue
            if t.get("natural") == "beach": cat = "BEACH"
            elif t.get("waterway") == "waterfall": cat = "NATURE"; t = {**t, "natural": "waterfall"}
            elif t.get("tourism") == "wine_cellar" or t.get("craft") == "winery": cat = "ATTRACTION"
            else: cat = "NATURE"
            keep = {k: v for k, v in t.items() if k in ("natural", "leisure", "boundary", "tourism", "craft", "website", "contact:website",
                    "opening_hours", "phone", "wikidata", "image", "wikimedia_commons", "fee", "description", "addr:street",
                    "addr:housenumber", "addr:city")}
            pid = f"{el['type']}/{el['id']}"
            out[pid] = {"id": pid, "name": name, "category": cat, "lat": round(lat, 6), "lon": round(lon, 6), "tags": keep}
    for pid, name, cat, lat, lon, tags in EXTRA:
        out[pid] = {"id": pid, "name": name, "category": cat, "lat": lat, "lon": lon, "tags": tags}
    left = dict(NOTABLE)
    for r in out.values():
        if r["name"] in left: r["description"] = left.pop(r["name"])
    if left: print("descriptions not matched:", list(left))
    rows = sorted(out.values(), key=lambda r: (r["category"], r["name"]))
    lats = [r["lat"] for r in rows]; lons = [r["lon"] for r in rows]
    data = {"area": {"name": "Western Cape", "minLat": min(lats), "maxLat": max(lats), "minLon": min(lons), "maxLon": max(lons),
                     "polygon": POLY},
            "source": "OpenStreetMap contributors (ODbL), via OpenFreeMap vector tiles and Overpass",
            "places": rows}
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with gzip.open(OUT, "wt", encoding="utf-8", compresslevel=9) as f:
        json.dump(data, f, ensure_ascii=False, separators=(",", ":"))
    print(len(rows), dict(collections.Counter(r["category"] for r in rows)), os.path.getsize(OUT))


if __name__ == "__main__":
    main()
