# **GoldenLink: Coordination Before Arrival**

A failure-aware, real-time coordination platform for Pune that connects crash reporting, ambulance selection and hospital readiness into one plan, from the first report to confirmed hospital handover. Version 3 (Java Edition) runs on Pune's real road network, plans with Monte Carlo reliability, counts down the golden hour, and coordinates several crashes at once.

|**Field**|**Details**|
|---|---|
|**Theme**|Emergency Care that Saves Crash Victims|
|**Team**|Delulu Dynamics, Pune Institute of Computer Technology (PICT), Pune, Maharashtra|
|**Status**|Working full-stack prototype (v3, Pune Edition) with a real OpenStreetMap road graph and synthetic hospital data.<br>Digital-twin evaluation (B0 to B7, 1,900 simulated crashes) complete. Field pilot not yet started.|
|**Stack**|Java 17, Spring Boot 3.3.5, WebSocket (STOMP), JGraphT, Apache Commons Math 3, React 18, Vite 5, Leaflet, Python 3|
|**Repository**|https://github.com/jaymatere08/GoldenLink|
|**Licence**|No LICENSE file included yet|

**Safety notice.** GoldenLink is a decision-support system. It is not connected to 112 ERSS, 108 EMS, PM-RAHAT, police, real ambulance fleets, hospital information systems or live traffic feeds. The road network is real OpenStreetMap data, but all hospital names, ambulances, acceptance behaviour and hospital histories in this repository are synthetic and labelled as test data. GoldenLink does not diagnose injuries, perform medical triage or dispatch resources autonomously: the urgency level is chosen by the operator from a checklist. It must not be used for real emergency response. For real emergencies, call **108** or **112**.

## **Contents**

|**Section**|**Title**|
|---|---|
|—|[Results at a glance](#results-at-a-glance)|
|—|[Executive summary](#executive-summary)|
|1|[Theme and problem](#1-theme-and-problem)|
|2|[Solution overview](#2-solution-overview)|
|3|[How it works](#3-how-it-works)|
|4|[Setup and run](#4-setup-and-run)|
|5|[Data and components](#5-data-and-components)|
|6|[Results](#6-results)|
|7|[Demo and pitch links](#7-demo-and-pitch-links)|
|8|[Roadmap, pilot and risks](#8-roadmap-pilot-and-risks)|
|9|[Team](#9-team)|
|10|[References](#10-references)|
|Appendix A|[Glossary](#appendix-a-glossary)|

## **Results at a Glance**

All 1,900 simulated crashes (1,000 single crashes and 300 three-crash pile-ups), today's practice (B0) against the full GoldenLink system (B7):

|**Measure**|**Baseline (B0)**|**GoldenLink (B7)**|**Change, Paired with 95% CI**|
|---|---|---|---|
|Crashes that hit a dead end (hospital refusal at the door)|37.7%|0.5%|−37.2 points (−39.4 to −35.0)|
|Median time from report to hospital handover|32.7 min|29.6 min|−3.1 min (−3.9 to −2.2)|
|90th percentile (worst-case) time to handover|63.5 min|49.6 min|−13.9 min (−16.1 to −11.8)|
|Handover within the urgency target|55.5%|63.8%|+8.3 points (+6.8 to +9.7)|
|Pile-ups with two crews sent to the same patient|99.3%|0%|Eliminated by joint planning|

_Evaluation: digital twin on the real Pune road graph (84,561 junctions), seed 20261226, common random numbers across configurations, paired bootstrap with 1,000 resamples. These are model estimates under the assumptions in Section 6. They are not clinical outcomes._

## **Executive Summary**

Road crashes in India killed 1,77,175 people in 2024, and deaths per 100 accidents rose from 21.6 in 2005 to 36.3 in 2024. In the minutes after a crash, three decisions are made in sequence by different people with different information: where the victim is, which ambulance goes, and which hospital will accept the patient. Today these decisions are often made separately. The nearest hospital may not be able to treat the injury, and acceptance is confirmed only when the ambulance arrives at the door.

GoldenLink treats the response as one plan. Before an ambulance moves, it asks the hospital that is most likely to say yes, judged by capability, live status and 12 months of acceptance history. It scores every ambulance-and-hospital pair with a Monte Carlo reliability engine, keeps a backup ambulance and a pre-alerted backup hospital ready, detects silent units and silent hospitals in about a minute, tightens its alerts as the golden hour runs down, and plans simultaneous crashes jointly so that no two crews are sent to the same patient. Human operators confirm every critical decision.

In a digital twin of 1,900 simulated Pune crashes, GoldenLink cuts dead ends from 37.7% to 0.5%, cuts the worst-case (90th percentile) time to handover by 13.9 minutes and removes double dispatch in pile-ups. Travel time, which coordination does not change, remains the main constraint: the 10-minute Platinum target is not reachable in any configuration, because reaching the scene alone takes about 8 minutes. The pilot we propose tests these effects against real incidents.

## **1. Theme and Problem**

**Theme:** Emergency Care that Saves Crash Victims.

After a road crash, the response chain often breaks between the first report and hospital handover. Responders must locate the victim with incomplete information, find an ambulance that is free, and obtain acceptance from a hospital whose published status may be out of date. A single failed step restarts the search, and the nearest hospital is frequently not the one able to receive the patient. When several crashes happen close together, control rooms that plan each one separately can send the same ambulance twice.

|**Aspect**|**Description**|
|---|---|
|**Scale**|The Ministry of Road Transport and Highways (MoRTH) recorded 4,87,707 road accidents, 4,71,441 injuries and 1,77,175 deaths in India in 2024, a rate of 36.3 deaths per 100 reported accidents (21.6 in 2005). Government summaries of the evidence estimate that about half of road-crash deaths could be averted if victims reach hospital within the first hour.|
|**Who is at risk**|Two-wheeler riders, pedestrians, passengers and other motorists injured on Pune's city roads and on the NH48 and NH65 corridors.|
|**Who responds**|Witnesses and bystanders, control-room operators, ambulance crews and hospital emergency desks.|
|**Where and when**|Across the Pune Metropolitan Region (Pune city, PCMC, Hinjewadi, Hadapsar, Wagholi, Katraj), where traffic peaks at 09:00–11:30 and 17:30–21:00, and on highway stretches where a caller knows a km marker but no street address. The design case is a night-time crash on a busy arterial road, followed by a pile-up of three crashes within 1.5 km.|
|**Scope**|GoldenLink does not prevent collisions, diagnose injuries or deliver treatment. Its scope begins when an incident is reported and ends when an accepting hospital has received the patient and the handover is recorded.|

## **2. Solution Overview**

GoldenLink is a real-time web platform for authorised people in the response chain.

- **Locates** a crash from the phone's GPS, a tap on the map, or a highway km marker (NH48, NH65). The pin snaps to the nearest street on the real road graph. Reports are queued offline and resent when the connection returns.
- **Asks the hospital first.** A request goes to the chosen hospital at dispatch, and the hospital accepts or declines from its own screen before the ambulance arrives.
- **Plans for reliability, not distance.** Every ambulance-and-hospital pair is scored with 400 Monte Carlo samples of travel time, scene time, ambulance failure and hospital acceptance. The plan shows its chance of success and its worst-case time.
- **Separates what a hospital declares from how it behaves.** Declared status loses weight as it ages, and learned acceptance comes from a Bayesian (Beta) model of the hospital's history.
- **Keeps a backup ready.** Every confirmed plan carries a backup ambulance and a pre-alerted backup hospital, and switches with one operator confirmation.
- **Counts down the golden hour.** Three urgency levels (Platinum, Golden Hour, Standard) set the target. As time runs out, alerts tighten and the planner weighs speed more heavily.
- **Coordinates pile-ups.** Simultaneous crashes are planned jointly so that one ambulance is never claimed twice and Platinum patients are protected.
- **Monitors the active plan** (RescuePulse) and raises alerts for silent ambulances, silent or declining hospitals, ETA drift, reliability drops and resource contention.
- **Updates every screen live** over WebSocket, and records every step in an append-only timeline.

### **Users**

|**User**|**Uses GoldenLink to**|
|---|---|
|Reporter (witness, bystander)|Share their location and send a crash report with tap-to-choose injury details|
|Control-room operator|Verify the incident, set the urgency, confirm the plan, accept suggested swaps and handle alerts|
|Hospital emergency staff|Accept or decline requests, see patients on the way and keep services up to date|
|Ambulance crew|Receive the job and route, report each step, share live GPS and report a breakdown|
|Evaluator or auditor|Run the digital twin, export results and review the timeline|

### **Prototype Views (Four Pages in One App)**

The React app has a separate page for each role, switched from the top navigation. All pages share one live world snapshot pushed over WebSocket every 500 ms, so a change on one screen appears on every other screen, on any device on the same network.

|**Page**|**Address**|**What It Provides**|
|---|---|---|
|**Home**|`#/`|Overview and role selection|
|**Reporter**|`#/report`|"Use my current location" (browser Geolocation, rejected outside Pune), tap-the-map pin, highway km-marker option, tap chips for injuries instead of typing, offline queue with idempotent resend, and live status for the reporter.|
|**Control Room**|`#/control`|Live Pune map with active and backup routes, incident list, plain-language plan cards ("Chance of success", "Handover in ~X min", "Worst case"), formula details under "Why this plan?", golden-hour ring, alerts, and "Suggested swap" cards for pile-ups.|
|**Hospital**|`#/hospital`|Big Accept / Can't take cards for incoming requests, patients on the way with ETA, and tap-to-toggle available services.|
|**Ambulance**|`#/ambulance`|One big button per step (arrived → loaded → at hospital → handed over), route and ETA, a breakdown button, and "Share my live location", which replaces the simulator with the phone's GPS for that unit.|

### **What Is New**

1. **Ask before you move.** Most dispatch workflows find out at the hospital door whether the patient can be received. GoldenLink sends the request at dispatch and routes to a hospital that has already said yes.
2. **Reliability-ranked plans.** Plans are ranked by their simulated chance of an accepted handover within target and by their worst-case (p90) time, not by distance alone.
3. **Behavioural readiness.** Each hospital has a Beta posterior per capability and time band, learned from its history and shrunk towards its overall rate when data is thin, with a 90% credible interval shown to the operator.
4. **Golden-hour countdown.** The remaining fraction of the target drives an urgency multiplier that tightens alerts and shifts the plan score towards speed.
5. **Inter-incident deconfliction.** A joint solver plans simultaneous crashes together under capacity and Platinum-protection rules, within a 500 ms budget.
6. **Failure-aware backup.** A backup ambulance and a pre-alerted backup hospital are lined up with the primary plan, and failures are detected automatically.

### **Alignment with National Programmes**

|**Programme or System**|**How GoldenLink Aligns**|**Status**|
|---|---|---|
|112 Emergency Response Support System (ERSS)|Incident intake and status feed, so that reports are coordinated from the first call|Integration designed; prototype uses simulated reports|
|PM-RAHAT (Section 162, Motor Vehicles Act)|Timeline and acceptance evidence for designated hospitals and the digital trail for treatment|Integration designed; pilot would test interoperability|
|Ayushman Bharat Digital Mission, Health Facility Registry|Facility identifiers and capability attributes for hospitals in the registry|Identifier mapping designed|
|MoRTH electronic Detailed Accident Report (eDAR)|Incident enrichment with official accident records|Designed for the pilot stage|

### **Scaling Path**

The first deployment covers the Pune Metropolitan Region. Adding a district and then a state means building its road graph with `tools/build_dataset.py`, loading its hospitals and fleet, and connecting its feeds through the same interfaces. The planning logic does not change, so each expansion is a data and integration task rather than a redesign.

## **3. How It Works**

### **3.1 System Context**

```mermaid
flowchart LR
    R[Reporter<br>witness / bystander] -- report: GPS, map pin, km marker --> GL
    O[Control-room operator] -- verify, confirm, switch --> GL
    H[Hospital emergency staff] -- accept, decline, services --> GL
    A[Ambulance crew] -- steps, GPS, breakdown --> GL
    E[Evaluator / auditor] -- digital twin, exports --> GL
    GL((GoldenLink<br>Coordination Layer))
    GL -. incident feed, planned .-> ERSS[112 ERSS]
    GL -. claim trail, planned .-> PMR[PM-RAHAT / TMS]
    GL -. facility IDs, planned .-> HFR[ABDM Health Facility Registry]
    OSM[(OpenStreetMap<br>Pune road graph)] --> GL
    TILES[Esri Light Gray Canvas tiles] --> GL
```

_Figure 1: System context. Actors use GoldenLink through web pages. External systems are shown as planned integrations; the OpenStreetMap road graph is bundled with the prototype and the map tiles are loaded at run time._

### **3.2 Container Architecture**

```mermaid
flowchart TB
    subgraph Browser["React 18 + Vite app (:5173)"]
        P1[Reporter] --- P2[Control Room] --- P3[Hospital] --- P4[Ambulance]
    end
    subgraph Server["Spring Boot 3.3.5, Java 17 (:8080)"]
        API[REST /api] --> WE[WorldEngine<br>250 ms tick]
        WE --> PL[PlannerService<br>Monte Carlo]
        PL --> RT[RoutingService<br>CSR Dijkstra + LRU]
        PL --> RD[ReadinessService<br>Beta posteriors]
        WE --> GH[GoldenHourService]
        WE --> PU[RescuePulseEngine]
        WE --> DC[JointAssignmentSolver]
        WE --> SN[SnapshotService]
        SN --> WS[STOMP /topic/world<br>every 500 ms]
    end
    Browser -- "REST /api (proxied)" --> API
    WS -- "WebSocket /ws" --> Browser
    DATA[(data/: road graph, hospitals,<br>ambulances, 31.5k-row history)] --> Server
```

_Figure 2: Container architecture. The backend holds the whole world in memory behind one lock, advances it on a 250 ms tick and pushes a snapshot to every page over WebSocket._

|**Component**|**Responsibility**|
|---|---|
|React app (`frontend/`)|Hosts the Home, Reporter, Control Room, Hospital and Ambulance pages. Uses Leaflet for maps and `@stomp/stompjs` for live updates. Vite proxies `/api` and `/ws` to the backend.|
|`RoadGraph`|Loads the real Pune OpenStreetMap graph (84,561 junctions, 190,467 directed edges) into a JGraphT directed weighted pseudograph, keeping the largest strongly connected component.|
|`RoutingService`|Compressed Sparse Row (CSR) adjacency, binary-heap Dijkstra with lazy deletion, forward and reverse shortest-path trees, an LRU cache of 160 trees, road closures and a Pune time-of-day congestion factor.|
|`LocationService`|Snaps a GPS fix or map pin to the nearest street and interpolates highway km markers (`NH48 km 12.4`) with an accuracy radius.|
|`ReadinessService`|Builds a Beta(α, β) posterior per hospital, capability and time band from 12 months of synthetic history, with recency weighting and empirical-Bayes shrinkage. Learns from live outcomes.|
|`PlannerService`|Monte Carlo plan reliability engine (400 seeded samples per candidate, common random numbers); ranks candidates by reliability and p90 ETA.|
|`PlanManager`|Atomic confirm and switch, with one active plan per incident and one active assignment per ambulance.|
|`GoldenHourService`|Urgency profiles, the urgency multiplier u, alert thresholds and scoring weights.|
|`ConflictDetector` and `JointAssignmentSolver`|Detect ambulances claimed by several incidents and compute the joint-optimal assignment for pile-ups.|
|`RescuePulseEngine`|Rule engine for alerts R0 to R17 (Section 3.12).|
|`WorldEngine` and `ScenarioService`|The 250 ms simulation tick, the fleet and hospital-responder simulators, and scripted demo scenarios.|
|`DigitalTwin`|Seeded hidden-truth twin for the B0 to B7 evaluation (runs only with `--goldenlink.twin.run=true`).|
|`tools/`|Python: `build_dataset.py` (road graph and synthetic data) and `twin_report.py` (paired bootstrap results).|

### **3.3 Deployment**

```mermaid
flowchart LR
    subgraph Devices["Client devices (any modern browser)"]
        CR[Control room<br>desktop] & HO[Hospital<br>desktop / tablet] & AM[Ambulance<br>phone] & RE[Reporter<br>phone]
    end
    Devices -- "HTTP :5173" --> V[Vite dev server<br>React app]
    V -- "proxy /api, /ws" --> B[Spring Boot jar :8080<br>in-memory world]
    B --> D[(data/ JSON + CSV)]
```

_Figure 3: Deployment. One Spring Boot jar and one Vite server. No database, Docker, Kafka or Redis is required for the prototype; Phase 6 of the plan replaces the in-memory state with PostgreSQL + PostGIS, Kafka and Redis._

### **3.4 Response Sequence**

|**Step**|**From**|**To**|**Action / Message**|
|---|---|---|---|
|1|Reporter|GoldenLink|Crash report: GPS, map pin or km marker (offline queue)|
|2|Control room (operator)|GoldenLink|Incident claimed and verified; urgency level set (Platinum, Golden Hour or Standard)|
|3|GoldenLink planner|Control room (operator)|Ranked plans with chance of success, handover time and worst case|
|4|Control room (operator)|GoldenLink planner|Operator confirms the plan; backup ambulance and backup hospital attached|
|5|GoldenLink planner|Hospital|Hospital request sent at dispatch|
|6|GoldenLink planner|Ambulance|Assignment and route to the scene|
|7|Hospital|GoldenLink planner|Accepted (before the ambulance reaches the hospital)|
|8|Ambulance|GoldenLink planner|Live position and step updates (arrived, loaded, at hospital)|
|9|Ambulance|Hospital|Handover; incident closed and outcome fed back to readiness learning|

**Failure branch:** the assigned ambulance goes silent or reports a breakdown.

|**Step**|**From**|**To**|**Action / Message**|
|---|---|---|---|
|A|Ambulance|GoldenLink planner|No position for more than 60 s, or the breakdown button: RescuePulse raises R1 / R0|
|B|GoldenLink planner|Control room (operator)|Plan marked disrupted; operator confirms the contingency, and the backup ambulance takes over|

### **3.5 Incident Lifecycle**

```mermaid
stateDiagram-v2
    [*] --> REPORTED
    REPORTED --> CLAIMED: operator claims
    CLAIMED --> VERIFIED: verified, urgency set
    VERIFIED --> DISPATCHED: plan confirmed
    DISPATCHED --> ON_SCENE
    ON_SCENE --> TRANSPORTING: patient loaded
    TRANSPORTING --> AT_HOSPITAL
    AT_HOSPITAL --> HANDOVER
    HANDOVER --> CLOSED
    DISPATCHED --> DISPATCHED: switch to backup
    TRANSPORTING --> TRANSPORTING: switch to backup hospital
```

_Figure 4: Incident state machine. Disruptions and switches are visible on the control-room dashboard and recorded in the timeline._

### **3.6 Planning Pipeline**

|**Stage**|**Process**|**Description**|
|---|---|---|
|Input|Incident and resources|Snapped location, required capabilities, urgency level, ambulance positions and status, hospital readiness and history|
|1|Candidate generation|Every available ambulance paired with every capable hospital|
|2|Route estimation|One reverse Dijkstra tree to the scene gives every ambulance's ETA; one forward tree from the scene gives every hospital's ETA|
|3|Readiness weighting|Beta acceptance × declared-status freshness for each required capability|
|4|Monte Carlo (N = 400)|Log-normal leg and scene times, ambulance reliability, sampled hospital acceptance; common random numbers across candidates|
|5|Scoring|Reliability and p90 ETA combined with urgency-dependent weights|
|6|Contingency selection|Backup ambulance and backup hospital for the confirmed plan|
|7|Deconfliction|For simultaneous incidents, conflicts on the top plans trigger the joint solver and a "Suggested swap"|
|8|Operator decision|Confirm, swap or switch (human in the loop)|

### **3.7 Core Model**

**Behavioural readiness (Beta posterior).** For each hospital, capability and time band, history is weighted by recency, w = 0.5^(age / 60 days), and shrunk towards the hospital-wide rate p̄ with prior weight m = 8:

```
α = 1 + m·p̄ + Σ w·[accepted]
β = 1 + m·(1 − p̄) + Σ w·[declined] + 0.5·Σ w·[no response]
P_accept = α / (α + β)          90% credible interval from the Beta inverse CDF
```

**Declared-status freshness.** A declared capability loses weight as it ages:

```
P_cap = 0.55 + 0.45·exp(−ageMin / 120)   if declared, else 0.05
P_ready = P_accept × Π P_cap(required capabilities)
```

**Monte Carlo plan reliability.** For each candidate (ambulance, hospital), 400 seeded samples draw:

```
leg to scene      ~ T₁ · LogNormal(−σ²/2, σ = 0.22)
scene dwell       ~ D  · LogNormal(−σ²/2, σ = 0.30)
leg to hospital   ~ T₂ · LogNormal(−σ²/2, σ = 0.22)
ambulance ok      ~ Bernoulli(r_amb)
hospital ok       ~ Bernoulli(p · P_cap),  p ~ Beta(α, β)

reliability  = P(ok_amb ∧ ok_hosp ∧ handover ≤ max(target, 40 min))
pGoldenMet   = P(ok_amb ∧ ok_hosp ∧ handover ≤ urgency target)
```

**Golden-hour urgency.** With f the fraction of the target remaining:

```
u = 1.0                                  if f > 0.6
u = 1.0 + 1.5·(0.6 − f)/0.3              if 0.3 < f ≤ 0.6     (1.0 → 2.5)
u = 2.5 + 2.5·(0.3 − f)/0.3, max 5.0     if f ≤ 0.3           (2.5 → 5.0)
```

**Plan score.** Speed matters more as the golden hour runs out:

```
score = w_rel · reliability + w_eta · (min ETA₉₀ / ETA₉₀)
w_eta = 0.3 at u = 1,  0.5 at u = 2.5,  0.7 at u = 5 (linear between);  w_rel = 1 − w_eta
```

**Travel time.** Free-flow seconds on each edge × a Pune congestion factor for an ambulance under siren: 1.30 (09:00–11:30), 1.38 (17:30–21:00), 1.10 (other daytime hours), 0.90 (night).

**Joint assignment (pile-ups).** Enumerate combinations of each incident's top options subject to one incident per ambulance, hospital load ≤ declared capacity, and no Platinum incident slower than its independent best. Rank by Platinum targets met (descending), then max(ETA₉₀) (minimax), then min(reliability) (descending). The search has a 500 ms budget and falls back to independent planning if exceeded.

### **3.8 Design Principles**

|**Principle**|**Description**|
|---|---|
|**Human control**|Operators make every critical decision. The system proposes, explains and warns.|
|**Unknown is not unavailable**|Stale declarations lower confidence; they never remove a hospital or block a request for help.|
|**One active plan**|One active plan per incident and one active assignment per ambulance, enforced atomically under a single world lock.|
|**A backup is an option, not a second dispatch**|The backup is lined up in advance and activated only after operator confirmation.|
|**Urgency tightens, never loosens**|As the golden hour runs down, alert thresholds shrink and the planner favours speed.|
|**Plan together when crashes overlap**|Simultaneous incidents share one fleet, so they are planned jointly.|
|**Append-only record**|The timeline cannot be edited. It is also the source of evaluation data.|

### **3.9 Technology Stack**

|**Layer**|**Technology**|
|---|---|
|Frontend|React 18, Vite 5, Leaflet + react-leaflet, Recharts, lucide-react icons; Esri Light Gray Canvas basemap.|
|Live updates|STOMP over WebSocket (`/ws`, topic `/topic/world`, snapshot every 500 ms) with `@stomp/stompjs`.|
|Backend|Java 17, Spring Boot 3.3.5 (Web, WebSocket), Maven (bundled in `tools/maven`).|
|Routing|JGraphT graph loading; custom CSR Dijkstra with a binary min-heap and an LRU cache of shortest-path trees.|
|Statistics|Apache Commons Math 3: MersenneTwister, Beta distribution, log-normal sampling.|
|State|In memory behind one lock (a stand-in for PostgreSQL row locks in Phase 6).|
|Data and scripts|Python 3: `tools/build_dataset.py` (OpenStreetMap → graph, synthetic hospitals, fleet, history) and `tools/twin_report.py` (paired bootstrap).|
|Build and test|`mvn package` for the backend jar, `npm run build` for the frontend. No automated JUnit test suite is included yet.|

### **3.10 Data Model**

|**Entity**|**Key Attributes**|**Relationships**|
|---|---|---|
|`Incident`|Location, victims, urgency profile, state (REPORTED → CLOSED), active and backup plan, disruption reason, timeline|Has `HospitalRequest`, `Alert` and timeline events|
|`PlanCandidate`|Ambulance, hospital, ETAs (p10, p50, p90), reliability, pGoldenMet, score, factors|Belongs to `Incident`|
|`Hospital`|Locality, level (L1 to L3), beds, capabilities (TRAUMA, CT, ICU, ORTHO, CARDIAC, NEURO, PAEDS, BURNS), simultaneous capacity, declared status and its age|Referenced by plans and requests|
|`HospitalRequest`|Status (PENDING, ACCEPTED, DECLINED), sent and answered times|Links `Incident` and `Hospital`|
|`Ambulance`|Type (ALS or BLS), base, crew, reliability, position, route, last telemetry|Assigned to one `Incident` at a time|
|`Alert`|Rule (R0 to R17), severity (WARNING, CRITICAL), message, suggested action|Belongs to an `Incident`|
|`JointSuggestion`|Proposed swap for overlapping incidents|Links several `Incident`s|

### **3.11 Repository Layout**

```
GoldenLink/
├── README.md                         # This document
├── PLAN.md                           # Phased build plan and status
├── GoldenLink_Pitch_Deck_v3.pptx     # Full pitch deck (22 slides)
├── GoldenLink_Pitch_Deck_v3_10slides.pptx
├── media/                            # Intro and safety videos
├── data/
│   ├── pune_graph.json               # Real Pune road graph (84,561 nodes, 190,467 edges)
│   ├── hospitals.json                # 22 fictional hospitals in real Pune localities
│   ├── ambulances.json               # 16 ambulances (9 ALS, 7 BLS)
│   ├── hospital_history.csv          # 31,537 synthetic hospital requests (12 months)
│   ├── chainage_markers.csv          # Synthetic 1 km markers on NH48 and NH65
│   ├── raw/                          # OpenStreetMap extracts used to build the graph
│   └── twin/                         # Digital-twin outcomes, results and metadata
├── tools/
│   ├── build_dataset.py              # Builds the graph and all synthetic data
│   ├── twin_report.py                # Paired bootstrap → twin_results.json
│   ├── intro_video.py, safety_video.py
│   └── maven/                        # Bundled Maven
├── backend/                          # Spring Boot 3.3.5, Java 17
│   ├── pom.xml
│   └── src/main/java/com/goldenlink/
│       ├── GoldenLinkApplication.java
│       ├── api/                      # ApiController, SnapshotService
│       ├── config/                   # WebConfig, WebSocketConfig (STOMP)
│       ├── core/                     # World, SimClock, Geo
│       ├── routing/                  # RoadGraph, RoutingService, RouteResult
│       ├── location/                 # LocationService (snap, km markers)
│       ├── readiness/                # ReadinessService, HospitalStats
│       ├── planner/                  # PlannerService, PlanCandidate
│       ├── plan/                     # PlanManager
│       ├── goldenhour/               # GoldenHourService, UrgencyProfile
│       ├── deconfliction/            # ConflictDetector, JointAssignmentSolver
│       ├── pulse/                    # RescuePulseEngine, Alert
│       ├── incident/, hospital/, ambulance/
│       ├── sim/                      # WorldEngine (250 ms tick), ScenarioService
│       └── twin/                     # DigitalTwin (B0 to B7 evaluation)
└── frontend/                         # React 18 + Vite
    ├── package.json, vite.config.js  # Proxies /api and /ws to :8080
    └── src/
        ├── App.jsx, lib.js, main.jsx, styles.css
        ├── pages/                    # Home, Reporter, ControlRoom, HospitalPage, Crew
        └── components/               # MapView, BaseMap, IncidentPanel, Sidebar, Ring, ...
```

### **3.12 Routing, Readiness and Alerts (Prototype)**

#### **Routing and ETA Estimation**

- **Graph:** real OpenStreetMap roads for the Pune bbox (18.40–18.72 N, 73.70–74.05 E), main roads plus residential and local streets, with one-way rules and speed by road class.
- **Algorithm:** binary-heap Dijkstra with lazy deletion over CSR arrays. A reverse tree rooted at the scene gives every ambulance's time to the scene in one search; a forward tree from the scene gives every hospital.
- **Cache:** an LRU cache of 160 trees (about 1 MB each, against about 10 MB for boxed JGraphT trees), keyed by node, direction and road-closure version.
- **Last metres:** the reported pin snaps to the nearest street; the remaining distance is shown dashed and added to the ETA.
- **Closures:** a closed road costs 8 × its free-flow time, so routes avoid it.

#### **Urgency Profiles**

|**Level**|**Target**|**Typical Case (operator checklist)**|
|---|---|---|
|**Platinum**|10 minutes|Cardiac arrest or severe haemorrhage suspected|
|**Golden Hour**|60 minutes|Major trauma, head or internal injuries|
|**Standard**|40 minutes|Other cases|

Countdown zones: GREEN (more than 60% left), AMBER (30–60%), RED (10–30%), FLASH (10% or less).

#### **RescuePulse Alert Rules**

|**Rule**|**Alert**|**Severity**|**Trigger**|
|---|---|---|---|
|R0|Plan disrupted|Critical|Ambulance breakdown or hospital decline on the active plan; confirm the contingency|
|R1|Telemetry stale|Warning / Critical|No position from the assigned ambulance for more than 60 s (critical above 150 s)|
|R2|Not dispatched|Warning / Critical|Incident waiting for dispatch more than 120 s (critical above 300 s)|
|R4|Hospital silent|Warning / Critical|Request pending more than 3 min (critical above 5 min); phone the hospital|
|R5|Hospital declined|Critical|The active hospital declined; switch to the backup hospital|
|R7|ETA drift|Warning|Projected handover slips beyond min(20%/u of the remaining time, 3 min/u)|
|R9|Reliability drop|Warning / Critical|Plan reliability falls by more than 15%/u (critical at twice that)|
|R13|Golden hour 30% left|Warning|Less than 30% of the urgency target remains|
|R14|Golden hour 10% left|Critical|Less than 10% remains|
|R15|Target exceeded|Critical|The urgency target has passed|
|R16|Ambulance contention|Warning / Critical|One ambulance is in the top plans of several incidents|
|R17|Hospital overload|Warning / Critical|More patients heading to a hospital than its simultaneous capacity|

### **3.13 Spring Boot Backend API**

The backend runs on port 8080. The frontend reaches it through the Vite proxy, and receives the live world on WebSocket topic `/topic/world`.

|**Method and Endpoint**|**Description**|
|---|---|
|`GET /api/world`|Full world snapshot (incidents, plans, hospitals, ambulances, alerts)|
|`GET /api/meta`|Static metadata (graph size, hospitals, capabilities, profiles)|
|`POST /api/reports`|Create a crash report|
|`POST /api/incidents/{id}/claim`|Operator claims the incident|
|`POST /api/incidents/{id}/verify`|Verify and set the urgency level|
|`POST /api/incidents/{id}/replan`|Re-run the planner|
|`POST /api/incidents/{id}/confirm`|Confirm a plan; backup attached and hospital request sent|
|`POST /api/incidents/{id}/accept-suggestion`|Accept a joint "Suggested swap"|
|`POST /api/incidents/{id}/close`|Close the incident|
|`POST /api/hospitals/{hid}/requests/{rid}/respond`|Hospital accepts or declines a request|
|`POST /api/hospitals/{hid}/declared`|Update declared services|
|`POST /api/ambulances/{id}/fail`|Report a breakdown|
|`POST /api/ambulances/{id}/unavailable`|Mark a unit unavailable|
|`POST /api/ambulances/{id}/telemetry`|Push live GPS from the crew's phone|
|`POST /api/ambulances/{id}/telemetry/stop`|Return the unit to the simulator|
|`POST /api/ambulances/{id}/advance`|Crew step (arrived, loaded, at hospital, handed over)|
|`POST /api/ambulances/{id}/restore`|Restore a failed unit|
|`POST /api/roads/close`, `/api/roads/open-all`|Close a road segment, or reopen all|
|`POST /api/sim/speed`, `/sim/autorespond`, `/sim/fastforward`|Simulation controls|
|`POST /api/sim/scenario/{name}`|Load a scenario: `demo`, `pileup`, `single-solapur` or `reset`|

## **4. Setup and Run**

### **4.1 Prerequisites**

- **Backend:** JDK 17. Maven is bundled in `tools/maven`, and a pre-built jar may already exist in `backend/target/`.
- **Frontend:** Node.js 18 or newer, with npm.
- **Scripts (optional):** Python 3.10+ to rebuild the dataset or the twin report.
- **Memory:** the backend loads the full road graph; about 1.5 GB of free RAM is recommended.

### **4.2 Start the System**

#### **Start the backend (port 8080)**

```powershell
cd backend
..\tools\maven\bin\mvn package -DskipTests     # only needed after code changes
java -jar target\goldenlink-backend-3.0.0-pune.jar
```

Wait for `Started GoldenLinkApplication` (about 20 to 30 seconds, while the road graph loads).

#### **Start the frontend (port 5173)**

```powershell
cd frontend
npm install          # first time only
npm run dev
```

|**Interface**|**Address**|
|---|---|
|Home|`http://localhost:5173`|
|Control Room|`http://localhost:5173/#/control`|
|Reporter|`http://localhost:5173/#/report`|
|Hospital|`http://localhost:5173/#/hospital`|
|Ambulance|`http://localhost:5173/#/ambulance`|

To use the Reporter or Ambulance page from a phone on the same Wi-Fi, run `npm run dev -- --host` and open the computer's IP address on port 5173. Browser GPS needs HTTPS or `localhost`.

### **4.3 Demo Scenario (Quick Walkthrough)**

|**Step**|**Action**|**What You Should See**|
|---|---|---|
|**1. Report**|On the Reporter page, tap **Use my current location** (or tap the map at a public road), choose the injury chips and send the report.|The crash appears on the Control Room map within a second.|
|**2. Verify**|In the Control Room, claim and verify the incident and choose the urgency level.|Ranked plans with chance of success, handover time and worst case. Open **Why this plan?** for the formulas.|
|**3. Confirm**|Confirm the top plan.|The ambulance is assigned, the route appears, and the backup ambulance and backup hospital are shown.|
|**4. Hospital**|On the Hospital page, **Accept** the request (or **Can't take** it).|Accept is recorded; a decline raises R5 and offers the backup hospital.|
|**5. Ambulance**|On the Ambulance page, press each step button, or press the breakdown button.|Live progress on every page; a breakdown raises R0 and the backup takes over after confirmation.|
|**6. Pile-up**|Report two more crashes close together, or run the `pileup` scenario.|Contention alerts (R16) and a **Suggested swap** card from the joint solver.|
|**7. Close**|Complete the handover and close the incident.|The timeline shows every step with time stamps.|

A scripted scenario can be loaded at any time:

```powershell
Invoke-RestMethod -Method Post http://localhost:8080/api/sim/scenario/demo
```

### **4.4 Regenerate the Dataset and Run the Digital Twin**

```powershell
python tools/build_dataset.py                       # road graph + synthetic hospitals, fleet, history

cd backend
..\tools\maven\bin\mvn compile dependency:build-classpath "-Dmdep.outputFile=cp.txt"
java -Xmx3g -cp "target/classes;$(Get-Content cp.txt)" com.goldenlink.GoldenLinkApplication --goldenlink.twin.run=true --server.port=8099
cd ..
python tools/twin_report.py                         # → data/twin/twin_results.json
```

The twin writes `data/twin/twin_outcomes.csv` (13,300 rows) and `twin_meta.json`, and takes about two minutes. The report script computes the paired bootstrap confidence intervals in Section 6.

### **4.5 Tests**

No automated JUnit test suite is included yet. The workflow is checked manually with the demo scenario in Section 4.3, and the planning logic is exercised end to end by the digital twin.

### **4.6 Troubleshooting**

|**Problem**|**Fix**|
|---|---|
|Page shows "Connecting to GoldenLink…"|The backend is not ready yet. Wait for `Started GoldenLinkApplication`, then refresh.|
|Port 8080 already in use|An old backend is still running. Stop it: `Get-NetTCPConnection -LocalPort 8080 \| ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }`|
|`java` is not recognised|Install JDK 17 and add it to PATH; check with `java -version`.|
|Backend stops with an out-of-memory error|Close other applications, or start with `java -Xmx2g -jar ...`.|
|"Use my current location" is refused|The location is outside the Pune bbox, or the page is not on HTTPS / `localhost`. Tap the map instead.|
|Map tiles do not load|Check the internet connection; the road graph and routes still work offline.|

### **4.7 Stop**

Press `Ctrl+C` in the terminals running the backend and the frontend.

## **5. Data and Components**

### **5.1 Public Datasets and Registries**

The following public sources inform the system design, the demo geography and the planned pilot data. No real patient or hospital records are included.

|**Source**|**Publisher and Access**|**Use in GoldenLink**|
|---|---|---|
|Road Accidents in India 2024|MoRTH; official report [1]|Scale of the problem; Section 1 statistics|
|Road Accidents in India 2021, Table 1.6|MoRTH; official report [2]|Historical severity series (21.6 deaths per 100 accidents in 2005)|
|OpenStreetMap (Pune extract)|OpenStreetMap contributors, ODbL [11]|The routable Pune road graph used at run time|
|Health Facility Registry (HFR)|National Health Authority, ABDM [8, 9]|Facility identifiers and capability attributes for the pilot|
|National hospital directory with geocodes|AIKosh (Government of India open data) [10]|Candidate hospital lists for pilot districts|
|PM-RAHAT scheme|Section 162 of the Motor Vehicles Act, 1988 [5, 6, 7]|Regulatory context: 112 ERSS integration, eDAR and the treatment trail|
|Esri Light Gray Canvas tiles|Esri [16]|Prototype basemap|

**Licensing.** OpenStreetMap-derived data is used under the Open Database License (ODbL) with attribution: “© OpenStreetMap contributors”. Government datasets are cited for problem framing and are not bundled as runtime data.

### **5.2 Synthetic Data (Demo and Evaluation)**

|**Dataset**|**Generation**|**Purpose**|
|---|---|---|
|Hospitals (22)|Fictional names placed in real Pune localities; levels L1 to L3; 536 beds in total; capabilities TRAUMA, CT, ICU, ORTHO, CARDIAC, NEURO, PAEDS, BURNS; declared status with an age|Planning and readiness|
|Ambulances (16)|9 ALS and 7 BLS units at base stations across Pune and PCMC, each with a crew and reliability|Dispatch and fleet simulation|
|Hospital history (31,537 requests)|12 months of synthetic requests: hour, weekday, capability, outcome (accepted, declined, no response), response seconds and handover minutes, drawn from each hospital's hidden true behaviour|Beta readiness, response-time medians|
|Chainage markers (56)|1 km markers computed along the real NH48 Katraj–Dehu Road bypass and NH65 Solapur Road geometry|Highway km-marker location|
|Traffic|Time-of-day congestion factors and log-normal noise, not measured traffic|Travel times|
|Digital-twin world|Hidden truth per crash: travel shocks, stale status, silent hospitals, load-based declines and ambulance failures|Evaluation (Section 6)|

### **5.3 Components and Cost**

|**Item**|**Detail**|**Cost**|
|---|---|---|
|Software|Open-source stack listed in Section 3.9|Open source; licences checked for each release|
|Student prototype|Hosting, testing and basic services|INR 20,000 to 50,000, assuming student labour and open-source software|
|Controlled pilot|Hosting, SMS, mapping, integration, security assessment and field operations|To be quoted once partner requirements are known|
|Hardware|None; this is a software solution|Not applicable|

### **5.4 Privacy, Security and Compliance**

**Minimisation.** Hospitals see only what they need to decide: approximate area, ETA, number of people, required capabilities and urgency. Reporter contact details are visible only to operators.

**Location.** The reporter's GPS is used only to place the crash, and is rejected outside the Pune service area.

**Access control (pilot requirement).** JWT authentication and role-based access for each page, with every operator action written to the append-only timeline.

**Transport and storage.** All network traffic uses TLS in a real deployment. Secrets are supplied through environment variables and are not stored in the repository.

**Legal basis.** Any real deployment must comply with the Digital Personal Data Protection Act, 2023 [13], and with the data-sharing rules of the relevant health and emergency authorities. Legal review is a precondition for the pilot.

**Prototype status.** The current prototype has no authentication or role-based access control, no encrypted medical profile and no live SMS gateway. The prototype stores no real patient data.

### **5.5 Responsible AI and Fairness**

**No autonomous decisions.** GoldenLink makes no clinical triage decision: the operator chooses the urgency level from a checklist, and every plan needs operator confirmation.

**Explainability.** Every plan shows its chance of success, expected handover and worst case, with the full formula under "Why this plan?".

**Uncertainty.** Readiness estimates carry 90% credible intervals, and thin history is shrunk towards the hospital's overall rate rather than trusted on its own.

**Fairness.** Acceptance estimates could disadvantage hospitals with little history, such as smaller or peripheral facilities. Empirical-Bayes shrinkage softens this, and the pilot tracks outcomes by facility type and area.

**Feedback.** Operators can override any recommendation; overrides are recorded for review.

## **6. Results**

### **6.1 What the Evidence Supports**

|**Claim**|**Evidence**|**Where to Look**|
|---|---|---|
|Asking the hospital first removes dead ends|Single crashes: 32.7% to 1.1% from B0 to B1 alone; 0.6% for the full system|Section 6.3|
|GoldenLink cuts the worst-case wait|p90 handover 63.5 to 49.6 min across all crashes (paired CI −16.1 to −11.8)|Section 6.3|
|GoldenLink raises on-target handovers|55.5% to 63.8% across all crashes (+6.8 to +9.7 points)|Section 6.3|
|Joint planning is needed for pile-ups|Double dispatch 99.7% with independent planning (B6), 0% with joint planning (B7)|Section 6.4|
|Joint planning also speeds up pile-ups|B6 to B7: median handover −2.1 min (−2.7 to −1.3), on-scene 13.1 to 11.2 min|Section 6.4|
|The 10-minute Platinum target needs more fleet, not just coordination|0% met in every configuration; reaching the scene alone takes about 8 min|Section 6.5|
|The evaluation is reproducible|Fixed seed; one command reruns the twin and one regenerates the tables|Section 6.7|

### **6.2 Evaluation Design**

**Digital twin.** A seeded hidden-truth world on the real Pune road graph. The planner sees only what GoldenLink would see (declared status, history, telemetry); the twin holds the truth (true acceptance, true travel times, which units fail). Every crash draws its random variables once, and all configurations use the same draws (common random numbers), so differences are paired.

**Workloads.** S = 1,000 single crashes across Pune. M = 300 pile-ups of three crashes within 1.5 km (900 patients).

**Configurations.** Each configuration adds one capability to the one before it.

|**Config**|**Adds**|**Hospital Choice**|**Failure Handling**|
|---|---|---|---|
|B0|Baseline: nearest ambulance, nearest capable hospital|Asked at the door; a refusal costs 5 min and a re-route|Discovered by phone (log-normal, median 5 min)|
|B1|Hospital asked at dispatch|Request at dispatch (about 60 s), before driving|Phone|
|B2|Monte Carlo reliability scoring with Beta readiness and P_cap|Best reliability and p90 ETA, not nearest|Phone|
|B3|Backup ambulance and pre-alerted backup hospital|Primary plus backup|Backup ready, manual detection|
|B4|RescuePulse automated monitoring|As B3|Silent ambulance detected in 45–90 s; silent hospital phoned at 3 min instead of a 5 min timeout|
|B5|Golden-hour urgency re-weighting|Reliability target ≥ 40 min; fastest-first once the target has passed|As B4|
|B6|B5 applied to pile-ups, each crash planned independently|Same snapshot for every crash|Double dispatch discovered after about 2.5 min|
|B7|Joint deconfliction (full system)|Joint search over the top 8 options per crash|As B4; replacements never take another crash's ambulance|

On single crashes B6 and B7 behave like B5, so S reports B0 to B5 and B7 = B5; M reports B6 and B7 separately.

**Assumptions.** Every assumption is a named parameter in `DigitalTwin.java`.

|**Parameter**|**Value**|**Basis**|
|---|---|---|
|Travel time|Free-flow × time-of-day congestion × traffic shock (×1.5 with probability 0.08) × LogNormal(σ = 0.22)|Assumption for Pune city traffic|
|Scene dwell|360 s × LogNormal(σ = 0.30)|Assumption|
|Hospital acceptance|Hidden true rate per hospital, adjusted for night, evening, weekend and drift|Same generator as the history|
|Stale declared status|Downtime probability 0.03 + 0.20·(1 − exp(−age/120 min))|Assumption|
|Hospital at capacity|Declines with probability 0.55|Assumption|
|Silent hospitals|3% of requests get no answer|Assumption|
|Ambulance failure|1 − unit reliability (reliability 0.90 to 0.98)|Fleet data|
|Planner samples|400 Monte Carlo samples per candidate|Implementation setting|
|Bootstrap|1,000 paired resamples of crashes|Implementation setting|

### **6.3 Main Results**

**Single crashes (S, 1,000 crashes)**

|**Config**|**Median Handover (min)**|**p90 (min)**|**p95 (min)**|**Within Target (%)**|**Dead Ends (%)**|**Golden Hour Met (%)**|**Standard Met (%)**|
|---|---|---|---|---|---|---|---|
|**B0**|28.8|59.6|67.6|65.2|32.7|90.6|72.8|
|**B1**|25.9|45.9|57.6|71.1|1.1|95.2|83.9|
|**B2**|27.8|45.9|56.2|71.2|1.0|95.4|83.9|
|**B3**|27.7|45.5|54.9|71.7|0.8|95.9|84.7|
|**B4**|27.4|44.3|53.0|72.0|0.6|96.1|85.3|
|**B5 = B7**|27.8|46.9|54.4|71.9|0.6|95.9|85.3|

**Pile-ups (M, 300 pile-ups, 900 patients)**

|**Config**|**Median Handover (min)**|**p90 (min)**|**Within Target (%)**|**Dead Ends (%)**|**On-Scene Median (min)**|**Double Dispatch (% of pile-ups)**|
|---|---|---|---|---|---|---|
|**B0**|37.4|68.8|44.8|43.2|13.1|99.3|
|**B1**|32.1|55.8|53.4|1.7|13.1|99.3|
|**B2**|33.4|54.8|54.1|0.9|13.0|99.7|
|**B3**|33.4|54.7|54.4|0.7|13.0|99.7|
|**B4**|33.3|54.1|54.8|0.4|13.0|99.7|
|**B6**|33.8|55.5|54.7|0.3|13.1|99.7|
|**B7**|31.7|53.3|54.8|0.3|11.2|**0.0**|

### **Paired differences, B0 against B7, 95% CI**

|**Workload**|**Δ Median Handover (min)**|**Δ p90 (min)**|**Δ Within Target (points)**|**Δ Dead Ends (points)**|
|---|---|---|---|---|
|**Single (1,000)**|28.8 → 27.8 (−2.2 to −0.1)|59.6 → 46.9 (−15.7 to −9.4)|65.2 → 71.9 (+5.2 to +8.5)|32.7 → 0.6 (−35.0 to −29.5)|
|**Pile-ups (300)**|37.4 → 31.7 (−7.5 to −4.3)|68.8 → 53.3 (−19.4 to −11.8)|44.8 → 54.8 (+7.6 to +12.3)|43.2 → 0.3 (−45.7 to −39.9)|
|**All (1,900)**|32.7 → 29.6 (−3.9 to −2.2)|63.5 → 49.6 (−16.1 to −11.8)|55.5 → 63.8 (+6.8 to +9.7)|37.7 → 0.5 (−39.4 to −35.0)|

**Reading the results.** Most of the gain in reliability comes from B1, which asks the hospital before the ambulance drives: dead ends fall from 32.7% to 1.1%. Reliability scoring (B2) trades a slightly longer median for a safer choice of hospital, and the backup and monitoring layers (B3, B4) mainly shorten the tail: p95 falls from 56.2 to 53.0 minutes. Golden-hour re-weighting (B5) gives up a little of the single-crash p90 to put the most urgent patients first. The tables make the trade-off visible: removing almost all dead ends shortens the median by about 1 to 3 minutes, because driving and on-scene time dominate the timeline, but it shortens the worst case by 13 to 15 minutes.

### **6.4 Pile-ups: Independent against Joint Planning**

|**Measure (300 pile-ups)**|**B6 Independent**|**B7 Joint**|**Paired Change, 95% CI**|
|---|---|---|---|
|Double dispatch|99.7%|0%|Eliminated|
|Median handover|33.8 min|31.7 min|−2.1 min (−2.7 to −1.3)|
|p90 handover|55.5 min|53.3 min|−2.2 min (−4.2 to −0.3)|
|On-scene median|13.1 min|11.2 min|−1.9 min|
|Within target|54.7%|54.8%|+0.1 points (−1.6 to +1.6)|
|Operations per incident|2.19|1.61|Fewer re-assignments|

When three crashes are planned from the same snapshot, each planner picks the same best ambulance, so nearly every pile-up starts with a double dispatch that has to be discovered and undone. The joint solver assigns different ambulances from the start, which reaches the scene about 2 minutes sooner.

### **6.5 Interpretation**

- **Destination reliability is the main gain.** Dead ends fall from 37.7% to 0.5% overall, because the hospital is asked before the ambulance moves.
- **The tail matters more than the median.** The p90 time to handover falls by 13.9 minutes. These are the patients most likely to die.
- **Travel time dominates handover time.** Coordination does not shorten the road. The median falls by about 3 minutes.
- **Platinum needs more fleet.** The 10-minute Platinum target is met in 0% of cases in every configuration, because reaching the scene alone takes about 8 minutes (median on-scene arrival 7.9 min for single crashes). This target needs more ambulances closer to demand, or first responders, not only better coordination.
- **Golden Hour cases do well.** Under B4 to B7, 96% of single-crash Golden Hour patients and 92% of pile-up Golden Hour patients are handed over within 60 minutes.
- **Pile-ups need joint planning.** Every independent configuration double-dispatches in almost every pile-up; joint planning removes it completely.

### **6.6 Limitations and Threats to Validity**

**Model, not field data.** The results come from a digital twin. Absolute times depend on the assumed speeds, congestion and response distributions, and will change in the field.

**Hospital behaviour is simulated.** Acceptance and response rates come from a generator. Any advantage shows that the mechanism works under those assumptions, not that real hospitals behave this way.

**Traffic is assumed.** Travel times use time-of-day factors and log-normal noise, not measured traffic.

**Shared generator.** The planner's history and the twin's truth come from related synthetic models, which may flatter the readiness model. A pilot must test it against real hospital behaviour.

**No sensitivity sweeps yet.** Sweeps over fleet size, stale-status share and failure rates are planned (Phase 5).

**Post-pickup failures.** A failure after the patient is loaded is recorded but not re-planned in the twin.

**No clinical outcomes.** Nothing here measures mortality, morbidity or clinical quality.

**Prototype limits.** No authentication or role-based access, no service worker for true offline use, in-memory state that resets on restart, and no automated test suite or licence yet.

### **6.7 Reproducibility**

Seed 20261226; 1,000 single crashes and 300 pile-ups; 400 Monte Carlo samples per planning call; 1,000 paired bootstrap resamples; about 2 minutes of run time. Outputs: `data/twin/twin_outcomes.csv` (13,300 rows), `twin_meta.json` (all run parameters) and `twin_results.json` (every table in this section). Commands are in Section 4.4.

## **7. Demo and Pitch Links**

|**Item**|**Status / Details**|
|---|---|
|Intro video|`media/GoldenLink_Intro.mp4` (19.5 s)|
|Safety video|`media/GoldenLink_Safety.mp4` (33.7 s)|
|Prototype demo video|To be recorded from the script in the project notes|
|Pitch deck|`GoldenLink_Pitch_Deck_v3.pptx` (22 slides) and `GoldenLink_Pitch_Deck_v3_10slides.pptx`|
|Build plan|`PLAN.md`|
|Source code|https://github.com/jaymatere08/GoldenLink|

## **8. Roadmap, Pilot and Risks**

### **8.1 Roadmap**

|**Stage**|**What Happens**|**What It Needs**|
|---|---|---|
|**Phases 0 to 3 (complete)**|Real Pune road graph, core rescue loop, golden-hour countdown, pile-up deconfliction|Project team|
|**Phase 4 (mostly complete)**|Role pages built; still to add a PWA service worker and JWT role-based access|Project team|
|**Phase 5 (complete; console to do)**|Digital twin and B0 to B7 evidence; sensitivity sweeps and an in-app simulation console still to add|Project team|
|**Phase 6**|PostgreSQL 16 + PostGIS, Kafka (incident timeline, telemetry, planner jobs), Redis route cache and claims, Quartz learning jobs, Docker Compose|Hosting budget|
|**Phase 7**|Scripted 10-minute demo, seeded replays, stress variant|Project team|
|**Controlled pilot**|One area of Pune with real readiness data, compared against matched baseline incidents|A sponsor; 2 to 3 hospitals; one ambulance operator; an approved data exchange; clinical, legal and security review|
|**Scale**|More districts, then a state, through the same interfaces|Integration agreements; funding for hosting, SMS and mapping|

|**Phase**|**Indicative Window (Months)**|
|---|---|
|Prototype hardening and tests|M0–M3|
|Twin calibration and sensitivity analysis|M2–M5|
|Stakeholder workshops (112, EMS, hospitals)|M3–M6|
|Approvals: MoU, ethics, data-protection review|M5–M10|
|Integration: hospitals, ambulance operator, data exchange|M9–M14|
|Controlled pilot in Pune|M14–M20|
|Evaluation and independent report|M20–M24|
|Scale-up plan: district, then state|M22–M30|

**Our ask.** A pilot sponsor, and two or three Pune hospitals willing to share readiness data and test the accept-before-arrival workflow.

### **8.2 Risk Register**

|**Risk**|**Likelihood**|**Impact**|**Mitigation**|
|---|---|---|---|
|Approval and data-sharing delays|High|High|Start with a sponsor letter and a data-protection impact assessment; use synthetic data until approved|
|Hospital adoption and readiness data quality|Medium|High|Start with 2 to 3 hospitals; one-tap Accept / Can't take; show data age prominently|
|Ambulance operator integration|Medium|High|Begin with the crew's phone GPS and step buttons already in the prototype|
|Mobile connectivity|High|Medium|Offline report queue with idempotent resend; km-marker location without GPS|
|Routing data quality|Medium|Medium|Validate routed times against field measurements before each release|
|Privacy and misuse of data|Low|High|Role-based access, logging, encryption and minimisation; no medical data in the prototype|
|Over-reliance on automated plans|Medium|High|Human confirmation at every critical step; explainable estimates; override logging|
|Funding for scale-up|Medium|Medium|Costs are staged; the prototype cost is under INR 50,000|

## **9. Team**

Delulu Dynamics, Pune Institute of Computer Technology (PICT), Pune, Maharashtra

|**Member**|**GitHub**|**Role**|**Contribution**|
|---|---|---|---|
|Diksha Jadhav|[@Dikshajadhav7](https://github.com/Dikshajadhav7)|Team member|Project development and documentation|
|Jay Matere|[@jaymatere08](https://github.com/jaymatere08)|Team member|Project development and documentation|

Questions, bug reports and suggestions are welcome: please open an issue on the [GitHub repository](https://github.com/jaymatere08/GoldenLink/issues).

## **10. References**

1. Ministry of Road Transport and Highways, Road Accidents in India 2024, Executive Summary and Section 1. https://morth.gov.in/backend/documents/uploaded/Road%20Accidents%20in%20India%20-%202024.pdf
2. Ministry of Road Transport and Highways, Road Accidents in India 2021, Table 1.6 (historical severity series). https://morth.gov.in/backend/documents/uploaded/1755600426_RA_2021_Compressed.pdf
3. Dataful, compilation of MoRTH road-accident reports, protective-gear and annual fatality data. Figures should be checked against official tables before publication.
4. GoldenLink v3 Java Edition specification. Internal project description of the workflow, formulas and prototype boundaries.
5. Press Information Bureau, Ministry of Road Transport and Highways, written reply on PM-RAHAT, 11 March 2026. https://pib.gov.in/PressReleseDetailm.aspx?PRID=2238637
6. Press Information Bureau, Ministry of Road Transport and Highways, cashless treatment of road accident victims. https://www.pib.gov.in/PressReleseDetailm.aspx?PRID=2220125
7. Notification S.O. 2015(E), 5 May 2025, Prime Minister Road Accident Victims' Hospitalisation and Assured Treatment Scheme, as described in the PIB release [5].
8. National Health Authority, Ayushman Bharat Digital Mission, Health Facility Registry. https://facility.abdm.gov.in
9. National Health Authority, Health Facility Registry: SOP for verifiers. https://abdm.gov.in
10. AIKosh, National hospital directory with geocodes and additional parameters. https://aikosh.indiaai.gov.in
11. OpenStreetMap contributors, map data under the Open Database License (ODbL). https://www.openstreetmap.org/copyright
12. JGraphT, a Java library of graph theory data structures and algorithms. https://jgrapht.org
13. Digital Personal Data Protection Act, 2023 (India).
14. Motor Vehicles Act, 1988, Section 162, as referenced in MoRTH and PIB releases [5, 6].
15. Apache Commons Math 3. https://commons.apache.org/proper/commons-math/
16. Esri World Light Gray Canvas basemap tiles, used in the prototype.

## **Appendix A. Glossary**

|**Term**|**Meaning**|
|---|---|
|**ABDM**|Ayushman Bharat Digital Mission|
|**ALS / BLS**|Advanced / Basic Life Support ambulance|
|**B0 to B7**|Evaluation configurations, from baseline to full system|
|**Beta posterior**|A probability distribution for a hospital's acceptance rate, updated from its history|
|**CI**|Confidence interval (95% unless stated)|
|**Common random numbers**|Using identical random draws for every configuration, so that comparisons are paired|
|**CSR**|Compressed Sparse Row, a compact array layout for graph adjacency|
|**Dead end**|A crash where the ambulance reaches a hospital that refuses the patient|
|**Digital twin**|A simulated copy of the Pune response system that holds the hidden truth|
|**Double dispatch**|Two incidents assigned the same ambulance at the same time|
|**DPDP Act**|Digital Personal Data Protection Act, 2023|
|**eDAR**|Electronic Detailed Accident Report (MoRTH)|
|**ERSS**|Emergency Response Support System (112)|
|**Golden Hour / Platinum / Standard**|Urgency levels with 60, 10 and 40 minute targets|
|**HFR**|Health Facility Registry|
|**LRU cache**|A cache that evicts the least recently used entry first|
|**MoRTH**|Ministry of Road Transport and Highways|
|**ODbL**|Open Database License (OpenStreetMap data)|
|**p90**|90th percentile: 9 in 10 patients are handed over faster than this|
|**PM-RAHAT**|Prime Minister's Road Accident Victims' Hospitalisation and Assured Treatment Scheme|
|**RescuePulse**|GoldenLink's rule-based monitoring engine (alerts R0 to R17)|
|**STOMP**|Simple Text Oriented Messaging Protocol, used over WebSocket for live updates|
|**u**|Golden-hour urgency multiplier, from 1.0 to 5.0|
