# GoldenLink v3 — Pune Edition: Phased Build Plan

Scope: an end-to-end GoldenLink v3 product for **Pune Metropolitan Region only**
(bbox 18.40–18.72 N, 73.70–74.05 E — Pune city, PCMC, Hinjewadi, Hadapsar, Wagholi, Katraj).

Data policy:
- **Roads** — real OpenStreetMap road network for the Pune bbox, main roads plus residential and local streets (84,561 junctions, 190,467 directed edges), ODbL. A reported pin snaps to the nearest street; the last few metres to the exact pin are shown dashed and added to the ETA.
- **Hospitals, ambulances, history** — **synthetic**. Hospital names are fictional, placed in
  real Pune localities. 12 months of synthetic hospital-request history drive every formula
  (Beta readiness, response-time medians, log-normal travel noise, Monte Carlo reliability).
- **Chainage markers** — synthetic 1 km markers computed along the real NH48 Katraj–Dehu Road
  Bypass and NH65 Solapur Road geometry.

---

## Phase 0 — Foundations & data  ✅ (built)
| Deliverable | Detail |
|---|---|
| `tools/build_dataset.py` | OSM → routable graph (junction nodes, polyline edges, oneway, speed by class), largest strongly-connected component |
| `data/pune_graph.json` | Nodes, edges with geometry, length, free-flow speed |
| `data/hospitals.json` | ~20 fictional hospitals: capabilities (TRAUMA, CT, NEURO, CARDIAC, BURNS, ORTHO, PAEDS), beds, declared status |
| `data/hospital_history.csv` | ~25k synthetic requests over 12 months: hour, capability needed, accepted?, response seconds, outcome |
| `data/ambulances.json` | 16 ambulances (ALS/BLS) at base stations across Pune & PCMC |
| `data/chainage_markers.csv` | 1 km markers on NH48 bypass and NH65 |

## Phase 1 — Core rescue loop  ✅ (built, in-memory)
Report → Locate → Route → Readiness → Plan → Confirm → Dispatch → Track → Handover → Close.
- **LocationService**: GPS snap-to-road, chainage interpolation (`NH48 km 12.4`), accuracy radius.
- **RoutingService / RoadGraph**: JGraphT `DirectedWeightedPseudograph`, A* (haversine heuristic),
  time-of-day congestion factor for Pune peaks (09–11, 18–21), route cache, road closures.
- **ReadinessService**: Beta(α, β) posterior per hospital × capability from history with
  exponential recency decay (half-life 60 days), P_accept, P_cap (declared-status freshness),
  median response time, confidence label.
- **PlannerService / MonteCarloEngine**: Commons Math `MersenneTwister` (seeded), log-normal leg
  noise, Beta acceptance sampling, ambulance availability; reliability = P(accepted ∧ handover ≤ T).
- **ContingencySelector**: Parallel Rescue — backup for *ambulance fails* and *hospital declines*.
- **PlanManager**: atomic confirm/switch with single-active-assignment guard (D7).
- **Fleet simulator**: ambulances drive real road geometry; hospital responder simulator samples
  accept/decline from the same Beta posteriors.
- **Timeline**: append-only event log per incident.

## Phase 2 — Golden-Hour Countdown  ✅ (built)
- Urgency profiles `PLATINUM_10`, `GOLDEN_60`, `STANDARD` (40 min).
- 1 s tick computes `u` (1.0 → 2.5 → 5.0), tightens R7/R9, re-weights plan scoring
  (`etaWeight = min(0.7, 0.3u)`), urgency auto-replan every 60 s when `u > 2`,
  "FASTER OPTION" badges, R13/R14/R15, `GOLDEN_HOUR_EXCEEDED` event.

## Phase 3 — Inter-Incident Resource Deconfliction  ✅ (built)
- `ResourceRegistry` (CONSIDERING/ACTIVE/RELEASED claims), `ConflictDetector` on top-3 plans,
  `JointAssignmentSolver` brute-force minimax with PLATINUM protection and 500 ms budget,
  pre-confirmation warning, "Suggested swap" card, R16/R17.

## Phase 4 — Role apps  🟡 mostly built
Separate pages, switched from the top nav (`#/control`, `#/report`, `#/ambulance`, `#/hospital`):
- ✅ **Report a crash** — "Use my current location" (browser Geolocation, rejected outside Pune), tap-the-map
  pin, highway km-stone option, tap chips instead of typing, offline queue in localStorage (resent on reconnect,
  idempotent key), live status for the reporter.
- ✅ **Ambulance** — one big button per step (arrived → loaded → at hospital → handed over), breakdown button,
  and "Share my live location": the phone's GPS replaces the simulator for that unit (`/telemetry`).
- ✅ **Hospital** — big Accept / Can't take cards, patients on the way with ETA, tap to toggle available services.
- ✅ **Control room** — plain language ("Chance of success", "Handover in ~X min", "Worst case"), formula
  details folded under "Why this plan?".
- ⏳ Still to do: real PWA service worker (Workbox Background Sync), JWT + role-based access.

## Phase 5 — Digital twin & evidence  ✅ (sim console still to do)
- ✅ `twin/DigitalTwin.java`: seeded hidden-truth twin on the real road graph (common random numbers across
  configs). Workloads: 1,000 single crashes + 300 three-crash pile-ups. Configs B0–B7.
  Run: `java -cp target/classes;<deps> com.goldenlink.GoldenLinkApplication --goldenlink.twin.run=true --server.port=8099`
  → `data/twin/twin_outcomes.csv`; `python tools/twin_report.py` → `data/twin/twin_results.json` (paired bootstrap CI).
- Result (all 1,900 crashes, B0 → B7): median 32.7 → 29.6 min, p90 63.5 → 49.6 min, within target 55.5% → 63.8%,
  dead ends 37.7% → 0.5%; pile-up double dispatch 99.3% → 0%. Platinum 10-min handover not reachable in any config.
- ⏳ Sensitivity sweeps on targets/assumptions; sim console in the UI.

## Phase 6 — Production infrastructure  ⏳
- PostgreSQL 16 + PostGIS 3.4 via Hibernate Spatial (snap/radius/linear-referencing queries).
- Kafka topics: `incident-timeline`, `ambulance-telemetry`, `planner-jobs`; Redis route cache & claims.
- Quartz for nightly Beta decay (`LearningService`), Docker Compose for all services.

## Phase 7 — Demo hardening
- Scripted 10-minute demo (scenario runner for the timed workflow + stress variant), seeded replays,
  bottleneck register & safety-guardrail callouts in the UI.

---

## Run (current build)
Backend (Java 17, Maven bundled in `tools/maven`):
```
cd backend
..\tools\maven\bin\mvn package -DskipTests
java -jar target\goldenlink-backend-3.0.0-pune.jar          # http://localhost:8080
```
Frontend:
```
cd frontend
npm install
npm run dev                                                   # http://localhost:5173
```
Rebuild the dataset (optional): `python tools/build_dataset.py`.

### What is real vs. prototype in Phases 1–3
- In-memory state guarded by one lock (stands in for PostgreSQL row locks — Phase 6).
- In-process STOMP broker and `@Scheduled` 250 ms tick (stand in for Kafka + Quartz — Phase 6).
- Spec inconsistency resolved: the ETA-weight table (0.3 / 0.5 / 0.7 at u = 1 / 2.5 / 5) is used
  instead of `min(0.7, 0.3u)`, which would hit 0.7 already at u ≈ 2.3.
- Added rule R2 "not dispatched" (an undispatched incident otherwise raised no alert).
- Basemap: Esri Light Gray Canvas (CARTO now requires an API key).
