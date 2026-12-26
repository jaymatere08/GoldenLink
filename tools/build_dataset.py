"""
GoldenLink Pune dataset builder.

Inputs : data/raw/pune_roads_osm.json   (real OSM main roads, Overpass `out geom`)
         data/raw/pune_roads_local_osm.json (residential / local streets)
Flags  : --graph-only   rebuild only pune_graph.json, keep hospitals/history/fleet
Outputs: data/pune_graph.json           routable graph (largest SCC)
         data/hospitals.json            fictional hospitals in real Pune localities
         data/hospital_history.csv      12 months synthetic request history
         data/ambulances.json           fleet at base stations
         data/chainage_markers.csv      1 km markers along NH48 bypass & NH65

Deterministic: seeded RNG (seed 2024).
"""
import csv, heapq, json, math, random, sys
from collections import defaultdict
from datetime import datetime, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "data"
RNG = random.Random(2024)

SPEED = {  # free-flow km/h by road class (Pune urban realities)
    "motorway": 80, "motorway_link": 45, "trunk": 55, "trunk_link": 35,
    "primary": 38, "primary_link": 28, "secondary": 30, "tertiary": 24,
    # local streets (data/raw/pune_roads_local_osm.json) so pins at homes/side streets are reachable
    "residential": 18, "unclassified": 22, "living_street": 10, "secondary_link": 25, "tertiary_link": 20,
}
CLASSES = list(SPEED.keys())


def hav(a_lat, a_lon, b_lat, b_lon):
    r = 6371000.0
    p1, p2 = math.radians(a_lat), math.radians(b_lat)
    dp, dl = p2 - p1, math.radians(b_lon - a_lon)
    h = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(h))


# ---------------------------------------------------------------- graph
def build_graph():
    ways, seen_ids = [], set()
    for fn in ("pune_roads_osm.json", "pune_roads_local_osm.json"):
        f = DATA / "raw" / fn
        if not f.exists():
            continue
        for w in json.load(open(f, encoding="utf8"))["elements"]:
            if w["type"] == "way" and "geometry" in w and w["id"] not in seen_ids and w["tags"].get("highway") in SPEED:
                seen_ids.add(w["id"]); ways.append(w)
    use = defaultdict(int)
    coord = {}
    for w in ways:
        for i, (nid, g) in enumerate(zip(w["nodes"], w["geometry"])):
            coord[nid] = (g["lat"], g["lon"])
            use[nid] += 2 if i in (0, len(w["nodes"]) - 1) else 1
    junction = {n for n, c in use.items() if c >= 2}

    names = [""]
    name_idx = {"": 0}
    edges = []  # (u, v, length, cls, name, geom)
    for w in ways:
        t = w["tags"]
        cls = t["highway"]
        name = t.get("name:en") or t.get("name") or t.get("ref") or ""
        if name not in name_idx:
            name_idx[name] = len(names); names.append(name)
        oneway = t.get("oneway") in ("yes", "1", "true") or cls.startswith("motorway") or t.get("junction") == "roundabout"
        reverse = t.get("oneway") == "-1"
        ns = w["nodes"]
        start = 0
        for i in range(1, len(ns)):
            if ns[i] in junction or i == len(ns) - 1:
                seg = ns[start:i + 1]
                geom = [coord[n] for n in seg]
                length = sum(hav(*geom[k], *geom[k + 1]) for k in range(len(geom) - 1))
                if length > 0.5:
                    if reverse:
                        edges.append((seg[-1], seg[0], length, cls, name_idx[name], geom[::-1]))
                    else:
                        edges.append((seg[0], seg[-1], length, cls, name_idx[name], geom))
                        if not oneway:
                            edges.append((seg[-1], seg[0], length, cls, name_idx[name], geom[::-1]))
                start = i

    # largest strongly connected component (iterative Kosaraju)
    adj, radj = defaultdict(list), defaultdict(list)
    for u, v, *_ in edges:
        adj[u].append(v); radj[v].append(u)
    nodes = set(adj) | set(radj)
    seen, order = set(), []
    for s in nodes:
        if s in seen: continue
        stack = [(s, iter(adj[s]))]; seen.add(s)
        while stack:
            n, it = stack[-1]
            nxt = next(it, None)
            if nxt is None:
                stack.pop(); order.append(n)
            elif nxt not in seen:
                seen.add(nxt); stack.append((nxt, iter(adj[nxt])))
    comp, best = {}, None
    sizes = defaultdict(int)
    for s in reversed(order):
        if s in comp: continue
        cid = s; st = [s]; comp[s] = cid
        while st:
            n = st.pop(); sizes[cid] += 1
            for m in radj[n]:
                if m not in comp:
                    comp[m] = cid; st.append(m)
    best = max(sizes, key=sizes.get)
    keep = {n for n, c in comp.items() if c == best}
    edges = [e for e in edges if e[0] in keep and e[1] in keep]

    idx = {n: i for i, n in enumerate(sorted(keep))}
    out_nodes = [[round(coord[n][0], 6), round(coord[n][1], 6)] for n in sorted(keep)]
    out_edges = []
    for u, v, length, cls, ni, geom in edges:
        flat = []
        for la, lo in geom:
            flat += [round(la, 6), round(lo, 6)]
        out_edges.append([idx[u], idx[v], round(length, 1), CLASSES.index(cls), ni, flat])
    graph = {
        "source": "OpenStreetMap contributors (ODbL) - Pune bbox 18.40,73.70,18.72,74.05",
        "classes": CLASSES, "speedKmh": [SPEED[c] for c in CLASSES],
        "names": names, "nodes": out_nodes, "edges": out_edges,
    }
    json.dump(graph, open(DATA / "pune_graph.json", "w", encoding="utf8"), separators=(",", ":"), ensure_ascii=False)
    print(f"graph: {len(out_nodes)} nodes, {len(out_edges)} edges (SCC of {len(nodes)})")
    return graph


# ---------------------------------------------------------------- helpers on graph
def nearest_node(graph, lat, lon):
    best, bd = 0, 1e18
    for i, (a, b) in enumerate(graph["nodes"]):
        d = (a - lat) ** 2 + ((b - lon) * 0.95) ** 2
        if d < bd: best, bd = i, d
    return best


def corridor_path(graph, a, b, name_filter):
    """Dijkstra restricted (cost-penalised) to edges whose name matches the corridor."""
    adj = defaultdict(list)
    for ei, e in enumerate(graph["edges"]):
        nm = graph["names"][e[4]]
        pen = 1.0 if any(f in nm for f in name_filter) else 25.0
        adj[e[0]].append((e[1], e[2] * pen, ei))
    dist, prev = {a: 0}, {}
    pq = [(0, a)]
    while pq:
        d, u = heapq.heappop(pq)
        if u == b: break
        if d > dist.get(u, 1e18): continue
        for v, w, ei in adj[u]:
            nd = d + w
            if nd < dist.get(v, 1e18):
                dist[v] = nd; prev[v] = (u, ei); heapq.heappush(pq, (nd, v))
    path, n = [], b
    while n != a:
        u, ei = prev[n]; path.append(ei); n = u
    path.reverse()
    pts = []
    for ei in path:
        f = graph["edges"][ei][5]
        seg = [(f[k], f[k + 1]) for k in range(0, len(f), 2)]
        pts += seg if not pts else seg[1:]
    return pts


def chainage(graph):
    corridors = [
        ("NH48", "Katraj - Dehu Road Bypass (NH48)", (18.4520, 73.8560), (18.6870, 73.7530), ["Katraj - Dehu", "Bypass", "NH48"]),
        ("NH65", "Pune - Solapur Road (NH65)", (18.5030, 73.9260), (18.4900, 74.0400), ["Solapur"]),
    ]
    rows = []
    for code, label, a, b, filt in corridors:
        pts = corridor_path(graph, nearest_node(graph, *a), nearest_node(graph, *b), filt)
        acc, next_km, km = 0.0, 0.0, 0
        rows.append([code, label, 0.0, pts[0][0], pts[0][1]])
        for k in range(1, len(pts)):
            seg = hav(*pts[k - 1], *pts[k])
            while acc + seg >= (km + 1) * 1000:
                t = ((km + 1) * 1000 - acc) / seg
                lat = pts[k - 1][0] + t * (pts[k][0] - pts[k - 1][0])
                lon = pts[k - 1][1] + t * (pts[k][1] - pts[k - 1][1])
                km += 1
                rows.append([code, label, float(km), round(lat, 6), round(lon, 6)])
            acc += seg
        print(f"chainage {code}: {km} km markers, length {acc/1000:.1f} km")
    with open(DATA / "chainage_markers.csv", "w", newline="", encoding="utf8") as f:
        w = csv.writer(f); w.writerow(["corridor", "label", "km", "lat", "lon"]); w.writerows(rows)


# ---------------------------------------------------------------- hospitals (fictional names)
HOSPITALS = [
    # id, name, locality, lat, lon, level, beds, capabilities, behaviour(base accept, response median s, reliability noise)
    ("H01", "Shivajinagar Lifeline Trauma Centre", "Shivajinagar", 18.5308, 73.8475, "L1", 42, ["TRAUMA", "CT", "NEURO", "ORTHO", "ICU"], 0.86, 95),
    ("H02", "Deccan Riverside Multispeciality", "Deccan Gymkhana", 18.5167, 73.8414, "L2", 30, ["TRAUMA", "CT", "CARDIAC", "ICU"], 0.78, 140),
    ("H03", "Kothrud Neuro & Spine Institute", "Kothrud", 18.5074, 73.8077, "L2", 24, ["NEURO", "CT", "ICU"], 0.72, 160),
    ("H04", "Aundh Crescent Hospital", "Aundh", 18.5590, 73.8079, "L2", 28, ["TRAUMA", "CT", "ORTHO", "ICU"], 0.81, 120),
    ("H05", "Baner Hillside Medical Centre", "Baner", 18.5642, 73.7769, "L3", 18, ["ORTHO", "PAEDS"], 0.69, 210),
    ("H06", "Hinjewadi TechPark Emergency Hospital", "Hinjewadi Phase 1", 18.5913, 73.7389, "L2", 26, ["TRAUMA", "CT", "ICU"], 0.83, 110),
    ("H07", "Wakad Sunrise Hospital", "Wakad", 18.5990, 73.7620, "L3", 16, ["ORTHO", "CARDIAC"], 0.66, 240),
    ("H08", "Pimpri Industrial Trauma Hospital", "Pimpri", 18.6279, 73.8009, "L1", 38, ["TRAUMA", "CT", "BURNS", "ORTHO", "ICU"], 0.84, 100),
    ("H09", "Chinchwad Saraswati Hospital", "Chinchwad", 18.6446, 73.7922, "L2", 22, ["CT", "CARDIAC", "PAEDS", "ICU"], 0.74, 150),
    ("H10", "Nigdi Pradhikaran General", "Nigdi", 18.6512, 73.7700, "L3", 20, ["TRAUMA", "ORTHO"], 0.62, 260),
    ("H11", "Bhosari MIDC Care Hospital", "Bhosari", 18.6290, 73.8480, "L3", 14, ["TRAUMA", "BURNS"], 0.6, 280),
    ("H12", "Yerwada Riverview Hospital", "Yerwada", 18.5520, 73.8890, "L2", 24, ["TRAUMA", "CT", "CARDIAC", "ICU"], 0.77, 135),
    ("H13", "Viman Nagar Skyline Hospital", "Viman Nagar", 18.5679, 73.9143, "L2", 30, ["CT", "NEURO", "CARDIAC", "ICU"], 0.8, 125),
    ("H14", "Kharadi Eon Multispeciality", "Kharadi", 18.5515, 73.9476, "L2", 26, ["TRAUMA", "CT", "ORTHO", "ICU"], 0.79, 130),
    ("H15", "Wagholi Highway Trauma Unit", "Wagholi", 18.5800, 73.9800, "L3", 12, ["TRAUMA", "ORTHO"], 0.65, 230),
    ("H16", "Hadapsar Magarpatta Hospital", "Hadapsar", 18.5089, 73.9260, "L1", 40, ["TRAUMA", "CT", "NEURO", "BURNS", "ICU"], 0.85, 105),
    ("H17", "Kondhwa Greenfield Hospital", "Kondhwa", 18.4775, 73.8910, "L3", 16, ["ORTHO", "PAEDS", "CARDIAC"], 0.68, 200),
    ("H18", "Katraj Ghat Emergency Hospital", "Katraj", 18.4529, 73.8650, "L2", 22, ["TRAUMA", "CT", "ORTHO", "ICU"], 0.76, 145),
    ("H19", "Swargate Central Hospital", "Swargate", 18.5018, 73.8636, "L1", 36, ["TRAUMA", "CT", "NEURO", "CARDIAC", "PAEDS", "ICU"], 0.82, 115),
    ("H20", "Camp Cantonment Hospital", "Camp", 18.5158, 73.8790, "L2", 20, ["CARDIAC", "CT", "BURNS"], 0.71, 175),
    ("H21", "Sinhagad Road Navshakti Hospital", "Vadgaon Budruk", 18.4670, 73.8230, "L3", 14, ["TRAUMA", "ORTHO"], 0.64, 250),
    ("H22", "Warje Highway Care Centre", "Warje", 18.4840, 73.8030, "L2", 18, ["TRAUMA", "CT", "ORTHO"], 0.75, 165),
]


def build_hospitals(graph):
    out = []
    for h in HOSPITALS:
        hid, name, loc, lat, lon, level, beds, caps, acc, med = h
        out.append({
            "id": hid, "name": name, "locality": loc, "lat": lat, "lon": lon, "level": level,
            "beds": beds, "capabilities": caps, "simultaneousCapacity": 2 if level == "L1" else 1,
            "declared": {c: True for c in caps},
            "declaredUpdatedMinutesAgo": RNG.choice([3, 8, 15, 25, 45, 90, 180]),
            "phone": f"+91-20-{RNG.randint(2000,6999)}{RNG.randint(1000,9999)}",
            "_trueAccept": acc, "_trueMedianResponseS": med,
        })
    json.dump([{k: v for k, v in h.items() if not k.startswith("_")} for h in out],
              open(DATA / "hospitals.json", "w", encoding="utf8"), indent=1)
    return out


def build_history(hospitals):
    """12 months of hospital requests. Acceptance depends on hospital, capability, hour, weekday,
    load, and a slow drift so that recency weighting matters."""
    start = datetime(2025, 12, 1)
    rows = []
    rid = 0
    for h in hospitals:
        n = int(900 + h["beds"] * 22 + RNG.gauss(0, 60))
        for _ in range(n):
            ts = start + timedelta(seconds=RNG.randint(0, 365 * 86400 - 1))
            hour = ts.hour
            cap = RNG.choice(h["capabilities"] + ["TRAUMA"] * 2)
            p = h["_trueAccept"]
            if cap not in h["capabilities"]: p *= 0.25           # asked for something they lack
            if 18 <= hour <= 23: p -= 0.07                      # evening rush
            if 0 <= hour <= 5: p -= 0.10                        # thin night staffing
            if ts.weekday() >= 5: p -= 0.04
            months_ago = (start + timedelta(days=365) - ts).days / 30.0
            p += (0.10 if h["id"] in ("H06", "H14") else -0.06 if h["id"] in ("H10", "H11") else 0) * (1 - months_ago / 12)
            if cap == "CT" and RNG.random() < 0.06: p -= 0.3      # CT downtime episodes
            p = min(0.98, max(0.03, p))
            accepted = RNG.random() < p
            sigma = 0.55
            resp = max(15, int(RNG.lognormvariate(math.log(h["_trueMedianResponseS"] * (1.3 if hour < 6 else 1.0)), sigma)))
            silent = RNG.random() < 0.03
            outcome = "NO_RESPONSE" if silent else ("ACCEPTED" if accepted else "DECLINED")
            handover = None
            if outcome == "ACCEPTED":
                handover = max(4, int(RNG.lognormvariate(math.log(7), 0.4)))
            rid += 1
            rows.append([f"R{rid:06d}", h["id"], ts.isoformat(timespec="seconds"), hour, ts.weekday(), cap,
                         outcome, "" if silent else resp, "" if handover is None else handover])
    rows.sort(key=lambda r: r[2])
    with open(DATA / "hospital_history.csv", "w", newline="", encoding="utf8") as f:
        w = csv.writer(f)
        w.writerow(["request_id", "hospital_id", "timestamp", "hour", "weekday", "capability",
                    "outcome", "response_seconds", "handover_minutes"])
        w.writerows(rows)
    print(f"history: {len(rows)} requests")


AMB_BASES = [
    ("A-01", "ALS", "Shivajinagar 108 Base", 18.5300, 73.8520),
    ("A-02", "BLS", "Kothrud Depot", 18.5040, 73.8160),
    ("A-03", "ALS", "Katraj Chowk Post", 18.4570, 73.8580),
    ("A-04", "BLS", "Hinjewadi Phase 2 Post", 18.5880, 73.7200),
    ("A-05", "ALS", "Warje Bridge Post", 18.4850, 73.7990),
    ("A-06", "ALS", "Pimpri Chowk Base", 18.6240, 73.8040),
    ("A-07", "BLS", "Nigdi Bhakti-Shakti Post", 18.6610, 73.7720),
    ("A-08", "ALS", "Hadapsar Gadital Base", 18.5020, 73.9330),
    ("A-09", "BLS", "Kharadi Bypass Post", 18.5530, 73.9420),
    ("A-10", "ALS", "Viman Nagar Base", 18.5700, 73.9100),
    ("A-11", "BLS", "Swargate Depot", 18.5000, 73.8580),
    ("A-12", "ALS", "Aundh Base", 18.5620, 73.8120),
    ("A-13", "BLS", "Wagholi Post", 18.5790, 73.9810),
    ("A-14", "ALS", "Wakad Bridge Post", 18.5980, 73.7640),
    ("A-15", "BLS", "Bhosari Post", 18.6270, 73.8450),
    ("A-16", "ALS", "Chandani Chowk Post", 18.5080, 73.7790),
]


def build_ambulances():
    out = []
    for aid, typ, base, lat, lon in AMB_BASES:
        out.append({"id": aid, "type": typ, "base": base, "lat": lat, "lon": lon,
                    "crew": RNG.choice(["2 EMT", "EMT + Paramedic", "Paramedic + Driver"]),
                    "reliability": round(RNG.uniform(0.9, 0.985), 3)})
    json.dump(out, open(DATA / "ambulances.json", "w", encoding="utf8"), indent=1)
    print(f"ambulances: {len(out)}")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    g = build_graph()
    if "--graph-only" in sys.argv:
        sys.exit(0)
    chainage(g)
    hs = build_hospitals(g)
    build_history(hs)
    build_ambulances()
