# **GoldenLink: Coordination Before Arrival** 

A failure-aware decision-support platform that connects crash reporting, ambulance selection and hospital readiness into one time-stamped response, from the first report to confirmed hospital handover. 

|**Field**|**Details**|
|---|---|
|**Theme**|Emergency Care that Saves Crash Victims|
|**Team**|Delulu Dynamics, Pune Institute of Computer Technology (PICT), Pune, Maharashtra|
|**Status**|Working web prototype with synthetic Pune data, deployed on Vercel with an optional Spring Boot API.<br>Reference evaluation complete. Field pilot not yet started.|
|**Stack**|HTML/CSS/JS, Leaflet, OSRM, Esri World Topo / OSM France tiles, Python 3, Java 17, Spring Boot 3.3.5,<br>Maven, H2|
|**Repository**|https://github.com/jaymatere08/GoldenLink|
|**Licence**|No LICENSE file included yet|



**Safety notice.** GoldenLink is a decision-support system. It is not connected to 112 ERSS, 108 EMS, PM-RAHAT, police, real ambulance fleets, hospital information systems or live traffic feeds. All names, locations, travel times, acceptance behaviour and hospital histories in this repository are synthetic Pune data and labelled as test data. GoldenLink does not diagnose injuries, perform medical triage or dispatch resources autonomously. It must not be used for real emergency response. For real emergencies, call **108** or **112** . 

## **Contents** 

|**Section**|**Title**|**Source Page**|
|---|---|---|
|—|GoldenLink: Coordination Before Arrival|1|
|—|Results at a glance|2|
|—|Executive summary|2|
|1|Theme and problem|2|
|2|Solution overview|3|
|3|How it works|5|
|4|Setup and run|15|
|5|Data and components|17|
|6|Results|20|
|7|Demo and pitch links|25|
|8|Roadmap, pilot and risks|25|
|9|Team|26|
|10|References|27|
|Appendix A|Glossary|27|



GoldenLink: Coordination Before Arrival — README 

Page 1 of 28 

## **Results at a Glance** 

|**Measure**|**Baseline**<br>**(B0)**|**GoldenLink**<br>**(B4)**|**Change, Paired with 95% CI**|
|---|---|---|---|
|Incidents with a failed destination|62.7%|16.7%|−46.0 points (−49.2 to −42.7)|
|Median time from report to hospital|10.6 min|4.8 min|−5.8 min (−6.2 to −5.3), a 55%|
|acceptance|||reduction|
|Handover within 40 minutes|34.2%|36.5%|+2.3 points (+1.3 to +3.4)|
|Median time from report to handover|45.9 min|44.9 min|−0.95 min (−1.66 to −0.53)|
|90th percentile time to handover|79.9 min|77.6 min|−2.3 min (point estimate)|



_Evaluation: 1,000 seeded incidents per configuration (seed 42), common random numbers across configurations, paired bootstrap with 2,000 resamples. These are model estimates under the assumptions in Section 6. They are not clinical outcomes._ 

## **Executive Summary** 

Road crashes in India kill about 1.8 lakh people a year. In the minutes after a crash, the response depends on three decisions made in sequence by different people with different information: where the victim is, which ambulance goes, and which hospital will accept the patient. Today these decisions are often made separately. The nearest hospital may not be able to treat the injury, and the acceptance is confirmed only after the ambulance has set out. 

GoldenLink treats the response as one plan. It ranks complete ambulance-and-hospital chains by their estimated chance of handover within a target time, keeps a reviewed backup ready, detects failures as they happen, and records every step in a time-stamped timeline. Human operators make every critical decision. 

In a reference corridor model, GoldenLink reduces incidents with a failed destination by 46 percentage points and halves the time to hospital acceptance. It also modestly increases the share of handovers within 40 minutes. Travel time, which coordination does not change, is the main constraint, and fleet size is the largest lever. The pilot we propose tests these effects against real incidents. 

## **1. Theme and Problem** 

**Theme:** Emergency Care that Saves Crash Victims. 

After a road crash, the response chain often breaks between the first report and hospital handover. Responders must locate the victim with incomplete information, find an ambulance that is free, and obtain acceptance from a hospital whose published status may be out of date. A single failed step restarts the search, and the nearest hospital is frequently not the one able to receive the patient. 

GoldenLink: Coordination Before Arrival — README 

Page 2 of 28 

|**Aspect**|**Description**|
|---|---|
|**Scale**|The Ministry of Road Transport and Highways (MoRTH) recorded 4,87,707 road accidents, 4,71,441 injuries<br>and 1,77,175 deaths in India in 2024, a rate of 36.3 deaths per 100 reported accidents. National and State<br>Highways accounted for about 52.2% of accidents and 58.8% of deaths. Government summaries of the<br>evidence estimate that about half of road-crash deaths could be averted if victims reach hospital within the<br>first hour.|
|**Who is at**<br>**risk**|Two-wheeler riders, pedestrians, passengers and other motorists injured on urban corridors and on National<br>and State Highways.|
|**Who**<br>**responds**|Witnesses and bystanders, control-room operators, ambulance crews and hospital emergency desks.|
|**Where**<br>**and when**|On highway stretches where a caller knows a road number or kilometre marker but no street address, mobile<br>data may be unreliable, and the nearest trauma-capable hospital may be far away. The period of concern runs<br>from the collision until the patient is handed over. The design case is a night-time two-wheeler crash on a<br>highway stretch with weak coverage.|
|**Scope**|GoldenLink does not prevent collisions, diagnose injuries or deliver treatment. Its scope begins when an<br>incident is reported and ends when an authorised receiving facility has accepted the patient and the handover<br>is recorded.|



## **2. Solution Overview** 

GoldenLink is a web-based coordination platform for authorised people in the response chain. 

- Locates a crash from GPS or from a highway identifier and kilometre marker. Reports are saved offline and sent when connectivity returns. 

- Ranks complete ambulance-and-hospital chains by estimated on-time handover probability, not by distance alone. 

- Separates what a hospital declares, when it last confirmed that, and how it answered this incident. Stale information is marked unconfirmed and is never counted as capacity. 

- Prepares a reviewed backup plan while the primary plan runs, and switches only with operator confirmation. 

- Monitors the active plan and raises alerts for missing acknowledgements, silent ambulances, changed hospital readiness and route delays. 

- Records every action in an append-only, time-stamped timeline that also supplies the evidence for evaluation. 

### **Users** 

|**User**|**Uses GoldenLink to**|
|---|---|
|Reporter (witness, bystander)|Send a crash report by web form, offline queue or SMS|
|Control-room operator|Verify the incident, confirm or edit the plan, and handle alerts|
|Hospital emergency staff|Update readiness; accept, decline or question a request|



GoldenLink: Coordination Before Arrival — README 

Page 3 of 28 

|**User**|**Uses GoldenLink to**|
|---|---|
|Ambulance crew|Receive the assignment, report status and share position|
|Evaluator or auditor|Run simulations, export results and review the timeline|



### **Prototype Views (Four Views in One App)** 

All four operational views live inside `index.html` and sync live across open tabs through 

`BroadcastChannel('goldenlink')` and `localStorage` . 

|**View**|**What It Provides**|
|---|---|
|**Reporter**|Drop a pin on the Pune map by GPS, click-to-pin or highway presets (<br>`NH48` ,<br>`NH65` ,<br>`NH60` ,<br>`NH548` ,<br>`Satara Rd` ) with kilometre marker and lane notes. Includes a simulated offline queue and mock SMS<br>fallback text.|
|**Control**<br>**Room**|KPI command strip (Open incidents, Action required, Units available, Open alerts), a searchable and<br>filterable incident queue, a live Pune map with active and backup routes, and a tabbed workbench (Details,<br>Hospital Match, Alerts, Log, Trust Scores).|
|**Hospital**|Incoming case view with Accept, Decline (with reason) and Request info actions, live capability readiness<br>toggles (Confirmed, Ageing, Unconfirmed) and the historical trust score badge.|
|**Ambulance**|Unit selector (<br>`A1`to<br>`A5` ), active route and ETA, simulated or device GPS telemetry, playback speed<br>control (1x to 20x), unit status updates and out-of-service reporting.|



### **What Is New** 

1. **Whole-response matching.** Most dispatch workflows choose an ambulance and a hospital as two separate decisions. GoldenLink scores each complete chain, including the fallback hospital, as one plan. 

2. **Failure-aware backup.** The primary plan and its backup are chosen together. The backup must not share a hospital or route dependency with the primary, so the two are unlikely to fail for the same reason. 

3. **Highway-first location.** Incidents are located from a road number and kilometre marker, with GPS used when it is reliable and an SMS fallback when data is weak. 

4. **Explainable reliability.** Each plan shows its estimated chance of handover within the target time and the factors behind it. Estimates are labelled as estimates, not guarantees. 

5. **Authorised, audited emergency profile.** Consented medical details are visible only to authorised hospital staff for a care-related purpose. Every access is logged. 

### **Alignment with National Programmes** 

|**Programme or System**|**How GoldenLink Aligns**|**Status**|
|---|---|---|
|112 Emergency Response|Incident intake and status feed, so that reports|Integration designed; prototype|
|Support System (ERSS)|are coordinated from the first call|uses a simulated feed|
|PM-RAHAT (Section 162, Motor|Timeline and acceptance evidence for designated|Integration designed; pilot|
|Vehicles Act)|hospitals and the digital trail for treatment|would test interoperability|



GoldenLink: Coordination Before Arrival — README 

Page 4 of 28 

|**Programme or System**|**How GoldenLink Aligns**|**Status**|
|---|---|---|
|Ayushman Bharat Digital|Facility identifiers and capability attributes for|Identifier mapping designed|
|Mission, Health Facility Registry|hospitals in the registry||
|MoRTH electronic Detailed|Incident enrichment with official accident|Designed for the pilot stage|
|Accident Report (eDAR)|records||



### **Scaling Path** 

The first deployment covers one highway corridor. Adding a district and then a state means loading its road graph and marker data and connecting its feeds through the same adapter interfaces. The planning logic does not change, so each expansion is a data and integration task rather than a redesign. 

## **3. How It Works** 

### **3.1 System Context** 

**Figure 1: System Context** 



<!-- Start of picture text -->
ACTORS<br>re report: port: web web, , offline offline, , SMS SMS<br>Reporter (witness / bystander)<br>Control-room operator verif verify, y, confirm confirm, , switch switch<br>readiness readiness, , acce accept, pt, decline decline<br>Hospital emergency staff<br>Ambulance crew assi assignment, gnment, status status, , GPS GPS<br>Evaluator and auditor scenarios scenarios, , ex exports ports<br>GoldenLink<br>Coordination Layer<br>EXTERNAL SYSTEMS & DATA<br>incident feed incident feed<br>112 ERSS (integration planned)<br>alerts / claim trail alerts / claim trail<br>SMS gateway (mock) / PM-RAHAT<br>facilit facility y IDs IDs<br>ABDM Health Facility Registry<br>route and ETA re route and ETA requests quests<br>OSRM driving API / OpenStreetMap<br>ma map p tiles tiles<br>Esri / OSM France map tiles<br><!-- End of picture text -->

Figure 1: System context. Actors use GoldenLink through web clients. External systems are shown as planned integrations or data sources; OSRM and the map tile providers are used by the prototype at run time. 

GoldenLink: Coordination Before Arrival — README 

Page 5 of 28 

**3.2 Container Architecture** 

**Figure 2: Container Architecture** 



<!-- Start of picture text -->
index.html: single-file web app<br>RescueGraph (ranking)<br>Reporter view<br>RescuePulse (rules)<br>Control Room view<br>Spring Boot REST + SSE (optional, :8080) Coordination service Live event service (SSE)<br>Hospital view<br>Trust scores<br>Ambulance view<br>H2 in-memory DB<br>BroadcastChannel + localStorage schema.sql + data.sql<br>synthetic data synthetic data<br>OSRM API, map tiles Python scripts and data/<br>routing, ETA and basemaps seed 42: history, trust scores<br><!-- End of picture text -->

Figure 2: Container architecture. The four views run in one single-file web app that works on its own with sample data. An optional Spring Boot service adds REST and Server-Sent Events interfaces and an embedded H2 database. 

|**Component**|**Responsibility**|
|---|---|
|Single-file web app<br>(<br>`index.html` )|Hosts the Reporter, Control Room, Hospital and Ambulance views. Uses Leaflet for maps and<br>syncs state across open tabs with<br>`BroadcastChannel`and<br>`localStorage` . Frontend state<br>persists per browser.|
|Reporter view|Collects GPS, click-to-pin or highway preset location with kilometre marker and lane notes,<br>victims and scene observations. Simulated offline queue and mock SMS fallback text.|
|Control-room view|KPI strip, incident queue, live map with active and backup routes, and the workbench (Details,<br>Hospital Match, Alerts, Log, Trust Scores). The only place where plans are confirmed or<br>switched.|
|Hospital view|Incoming case card with Accept, Decline (with reason) and Request info actions, capability<br>readiness toggles and the trust score badge.|
|Ambulance view|Unit selector (A1 to A5), active route and ETA, simulated or device GPS telemetry, playback<br>speed (1x to 20x), status updates and out-of-service reporting.|
|Routing and ETA|Public OSRM driving API with a 4-second timeout; offline Haversine fallback. Used for unit-to-<br>scene and scene-to-hospital legs.|
|Dispatch ranking<br>(RescueGraph)|Scores every available ambulance-and-hospital pair from 0 to 100 using adjustable weights<br>(Section 3.12). Also run server-side by the optional backend.|
|RescuePulse|Rule engine that raises alerts for declined requests, missing acknowledgements, unavailable units,<br>delayed GPS, unconfirmed readiness, route delays and unclaimed reports.|
|Optional Spring Boot<br>API|REST controllers for incidents, hospitals, ambulances, alerts, timeline and dashboard; Server-<br>Sent Events stream at<br>`/api/events` . Services:<br>`CoordinationService` ,|
||`LiveEventService` ,<br>`RescueGraphService` ,<br>`RescuePulseService` .|



GoldenLink: Coordination Before Arrival — README 

Page 6 of 28 

|**Component**|**Responsibility**|
|---|---|
|Embedded H2|In-memory store seeded with Pune hospitals, ambulances and trust scores. Data resets whenever|
|database|the server restarts.|
|Synthetic data scripts|Python scripts generate 240 hospital history cases and compute hospital trust scores (seed 42).|



### **3.3 Deployment** 

**Figure 3: Deployment on Vercel with an Optional Backend** 



<!-- Start of picture text -->
Client devices (any modern browser)<br>Control room (desktop) Hospital (desktop / tablet) Ambulance (phone / tablet) Reporter (phone / desktop)<br>HTTPS HTTPS /api (optional) /api (optional)<br>Vercel static hosting (zero build, output directory ./) Optional backend: localhost:8080 or Render / Railway<br>index.html (single-file web app) Spring Boot 3.3.5, Java 17<br>Reporter, Control Room, Hospital, Ambulance REST controllers, SSE /api/events<br>data/ and vercel.json (security headers) H2 in-memory database (resets on restart)<br>OSRM public driving API (4 s timeout, Haversine fallback) Esri World Topo / OpenStreetMap France tiles<br><!-- End of picture text -->

Figure 3: Deployment. The frontend is a zero-build static site. The Spring Boot backend is optional; when it runs, the frontend detects _`/api/health`_ and mirrors key actions to the database. 

No Docker Compose, `.env` file, React or npm build, PostgreSQL/PostGIS or Redis is required. The backend can run on `localhost:8080` or be deployed separately (for example on Render or Railway), in which case `window.GL_API_BASE = 'https://<your-backend>/api'` is defined before the main script block in `index.html` . 

### **3.4 Response Sequence** 

Figure 4: Response sequence from report to handover, including the failure branch handled by RescuePulse and the operator-approved switch. 

|**Step**|**From**|**To**|**Action / Message**|
|---|---|---|---|
|1|Reporter|Control room (operator)|Crash report: GPS or km marker (offline queue)|
|2|Control room (operator)|GoldenLink planner|Incident created; location resolved|
|3|GoldenLink planner|Control room (operator)|Ranked plans with reliability and factors|
|4|Control room (operator)|GoldenLink planner|Operator confirms primary and backup|
|5|GoldenLink planner|Hospital H1|Hospital request (app); readiness reconfirmed if stale|
|6|GoldenLink planner|Ambulance A2|Ambulance assignment and route|



GoldenLink: Coordination Before Arrival — README 

Page 7 of 28 

|**Step**|**From**|**To**|**Action / Message**|
|---|---|---|---|
|7|Hospital H1|GoldenLink planner|Accepted (before the ambulance reaches the hospital)|
|8|Ambulance A2|GoldenLink planner|Position and crew status every 10 seconds|
|9|GoldenLink planner|Ambulance A2|Depart after acceptance and on-scene time|
|10|Ambulance A2|Hospital H1|Handover at hospital; both parties confirm|
|11|GoldenLink planner|Control room (operator)|Timeline sealed; outcome updates learned acceptance|



**Failure branch:** ambulance silent for 1 to 3 minutes (B4 detection window). 

|**Step**|**From**|**To**|**Action / Message**|
|---|---|---|---|
|A|Ambulance A2|GoldenLink planner|No position update: RescuePulse raises an alert|
|B|GoldenLink planner|Control room (operator)|Operator approves switch to backup (under 1 minute)|



### **3.5 Incident Lifecycle** 



<!-- Start of picture text -->
Figure 5: Incident State Machine<br>report saved<br>REPORTED duplicate merged<br>operator claims<br>false alarm<br>VERIFIED CANCELLED<br>ranked plan planner timeout<br>PLANNED (provisional) DEGRADED (nearest-resource)<br>operator confirms operator selects<br>CONFIRMED<br>failure/refusal<br>ON_SCENE DISPATCHED SWITCHING<br>backup approved<br>both confirm sealed<br>TRANSPORTING HANDED_OVER CLOSED<br><!-- End of picture text -->

Figure 5: Incident state machine. Transitions to SWITCHING and DEGRADED are always visible on the controlroom dashboard and recorded in the timeline. 

### **3.6 Planning Pipeline** 

|**Stage**|**Process**|**Description**|
|---|---|---|
|Input|Incident & Resource|Incident location (chainage or GPS), required capability, ambulance positions and|
||Inputs|status, hospital readiness and acceptance history|
|1|Candidate generation|Ambulance and hospital pairs|



GoldenLink: Coordination Before Arrival — README 

Page 8 of 28 

|**Stage**|**Process**|**Description**|
|---|---|---|
|2|Route estimation|Shortest paths on the road graph, leg-time distributions|
|3|Readiness weighting|Declarations decay with age; stale fields trigger reconfirmation|
|4|Monte Carlo scenarios<br>(N = 500)|Shared traffic shock, failures, refusals, non-response|
|5|Chain evaluation|Primary ambulance with ordered hospital chain (h1, h2)|
|6|Contingency selection|Backup ambulance and hospital that do not share a dependency|
|7|Ranked plans|On-time probability, expected handover time, factors shown to the operator|
|8|Operator decision|Confirm, edit or switch (human in the loop)|



Figure 6: Planning pipeline. The planner ranks complete response plans and leaves the final decision with the operator. 

### **3.7 Core Model** 

Let _T_ = 40 minutes be the target time from report to handover, and _H_ the handover time for a plan. 

**Declaration confidence.** A hospital's declared capability loses weight as it ages, where τf is a freshness constant set per field: 

|_c_f(_t_) = exp(−Δ_t_/ τf)|
|---|



**Acceptance estimate.** The planner blends the declaration with learned acceptance from the hospital's history, where αh and βh are a Beta prior updated with outcomes and decayed daily: 

|_p̂_h=_c_·_p_h<br>declared+ (1 −_c_)|·_p_h<br>learned,|_p_h<br>learned= αh/ (αh+ βh)|
|---|---|---|



**Leg times.** Travel times carry shared traffic noise, so legs in the same incident are correlated: 

_t_ ij = ( _d_ ij / _v_ ) · exp(σ · (√ρ · _Z_ + √(1 − ρ) · εij)),   σ = 0.25, ρ = 0.5 

**Chain success.** For an ambulance _a_ and an ordered hospital chain (h1, h2), with switch delay δ and fallback delay _f_ , where Ah indicates that hospital _h_ accepts and performa indicates that the ambulance performs the assignment: 

_S_ ( _a_ , h1, h2) = 1[performa] · (1[Ah1] · 1[ _H_ a,h1 + δ ≤ _T_ ] + 1[¬Ah1] · 1[Ah2] · 1[ _H_ a,h2 + δ + _f_ ≤ _T_ ]) 

GoldenLink: Coordination Before Arrival — README 

Page 9 of 28 

**Plan objective.** The primary plan (a1, h1, h2) and backup ambulance a2 are chosen to maximise the expected success below, with ties broken by lower expected handover time, E[min( _H_ , 120)]: 

E[ _S_ (a1, h1, h2) + (1 − performa1) · _S_ δswitch(a2, h1, h2) ] 

**Handover time.** Transport starts only after acceptance and on-scene care: 

_H_ = max( _t_ arrive scene + _t_ on scene, _t_ accept) + _t_ transport + _t_ handover 

### **3.8 Design Principles** 

|**Principle**|**Description**|
|---|---|
|**Human control**|Operators make every critical decision. The system proposes, explains and warns.|
|**Unknown is not unavailable**|Stale or missing data lowers confidence and triggers reconfirmation. It never removes<br>a resource or blocks a request for help.|
|**One active plan**|Transactions with row locks and version checks enforce one active plan per incident<br>and one active assignment per ambulance.|
|**A backup is an option, not a**<br>**second dispatch**|The backup is reviewed in advance and activated only after operator confirmation.|
|**Degrade, do not fail silently**|If planning runs out of time, the interface shows a labelled list of nearest resources.|
|**Append-only record**|The timeline cannot be edited. It is also the source of the evaluation data.|



### **3.9 Technology Stack** 

|**Layer**|**Technology in the Supplied Source Code**|
|---|---|
|Frontend|Single-file HTML/CSS/JavaScript app (<br>`index.html` ); Leaflet maps; Esri World Topo (default) and<br>OpenStreetMap France (Street toggle, automatic fallback) tiles.|
|Routing|Public OSRM driving API with a 4-second timeout; Haversine fallback at a 1.3 road factor.|
|Backend<br>(optional)|Java 17; Spring Boot 3.3.5; Spring Web and Spring Data JPA; Maven (no<br>`mvnw`wrapper included).|
|Database|H2 in-memory (<br>`jdbc:h2:mem:goldenlinkdb` ), console at<br>`/h2-console` ; resets on restart.|
|Live updates|`BroadcastChannel`and<br>`localStorage`across tabs on one browser; REST plus Server-Sent Events<br>(<br>`/api/events` ) from the backend. WebSocket/STOMP is not used.|
|Planning|Weighted RescueGraph candidate ranking (0 to 100) in the prototype; Monte Carlo evaluation belongs to<br>the reference model.|
|Data and<br>scripts|Python 3.10+ (standard library only):<br>`generate_hospital_history.py`and<br>`calculate_trust_scores.py` .|
|Hosting|Vercel static deployment (<br>`vercel.json` ,<br>`.vercelignore` ); no build command.|



GoldenLink: Coordination Before Arrival — README 

Page 10 of 28 

|**Layer**|**Technology in the Supplied Source Code**|
|---|---|
|Build and test|No frontend build step. No automated JUnit test suite is included yet.|



### **3.10 Data Model** 

Figure 7: Core data model. Every state change writes a timeline event, so the record can be audited and replayed. 

|**Entity**|**Key Attributes**|**Relationships**|
|---|---|---|
|`incident`|Reported location and details; verified and<br>claimed state; assigned unit and hospital;<br>hospital response; handover; closed state|Has<br>`dispatch_plan` ,<br>`alert`and<br>`timeline_event`records|
|`dispatch_plan`|Ranked candidate ambulance-and-hospital<br>plans; the confirmed plan; backup plan|Belongs to<br>`incident` ; links to<br>`ambulance`and<br>`hospital`|
|`hospital`|Pune hospital; capability readiness flags<br>(<br>`trauma` ,<br>`intake` ,<br>`ct` ,<br>`neuro` ,<br>`icu` ,<br>`blood` ); freshness status|Has one<br>`hospital_trust_score` ;<br>referenced by<br>`dispatch_plan`|
|`hospital_trust_score`|Acceptance rate, acknowledgement speed,<br>readiness freshness, handover completion, on-<br>time handover; score and tier|Belongs to<br>`hospital`|
|`ambulance`|Unit<br>`A1`to<br>`A5` ; availability status; latest GPS<br>fix|Referenced by<br>`dispatch_plan`|
|`alert`|Severity (critical, warning, info); active,<br>acknowledged or resolved state|Belongs to<br>`incident`|
|`timeline_event`|Append-only time-stamped action record;<br>exportable as CSV|Belongs to<br>`incident`(optional filter<br>by incident)|



The backend defines seven entities in an embedded H2 database, seeded from `data.sql` with Pune hospitals, ambulances and trust scores. Backend data resets whenever the server restarts; frontend state persists per browser in `localStorage` . 

GoldenLink: Coordination Before Arrival — README 

Page 11 of 28 

### **3.11 Repository Layout** 

```
GoldenLink/
├── index.html                        # Single-file web app (4 views)
├── README.md                         # Project documentation
├── GoldenLink_README_Updated.pdf     # Updated PDF of this README
├── vercel.json                       # Vercel config & security headers
├── .vercelignore                     # Excludes backend/, scripts/ from deploy
├── data/
│   ├── hospital_history.csv          # 240 synthetic cases (40/hospital, seed 42)
│   ├── hospital_trust_scores.csv     # Computed hospital trust scores (CSV)
│   └── hospital_trust_scores.json    # Computed hospital trust scores (JSON)
├── scripts/
│   ├── generate_hospital_history.py  # Generates hospital_history.csv
│   └── calculate_trust_scores.py     # Weighted, Bayesian-smoothed trust scores
└── backend/                          # Optional Spring Boot REST API + H2
    ├── pom.xml                       # Java 17, Spring Boot 3.3.5, JPA, H2
    ├── README.md                     # Backend endpoint summary
    └── src/main/
        ├── java/com/goldenlink/
        │   ├── GoldenLinkApplication.java
        │   ├── config/               # CorsConfig
        │   ├── model/                # Alert, Ambulance, DispatchPlan, Hospital,
        │   │                         # HospitalTrustScore, Incident, TimelineEvent
        │   ├── repository/           # One repository per model class
        │   ├── service/              # CoordinationService, LiveEventService,
        │   │                         # RescueGraphService, RescuePulseService
        │   └── controller/           # Alert, Ambulance, Dashboard, EventStream,
        │                             # Health, Hospital, Incident, Timeline
        └── resources/
            ├── application.properties  # H2 config & /h2-console
            ├── schema.sql              # Relational table definitions
            └── data.sql                # Seeded Pune hospitals, units, scores
```

### **3.12 Routing, Ranking, Trust and Alerts (Prototype)** 

#### **Routing and ETA Estimation** 

- **Primary route:** public OSRM driving API ( `router.project-osrm.org/route/v1/driving` ) with a 4- second timeout. 

- **Offline fallback:** Haversine distance × 1.3 road factor, divided by 30 km/h on city roads or 50 km/h on highways. 

- **40-minute target estimate:** elapsed minutes + unit-to-scene ETA + 8 min on-scene handling + scene-tohospital ETA + 5 min handover buffer, mapped through a logistic curve weighted by the hospital acceptance estimate. 

#### **Dispatch Ranking Score (0 to 100)** 

Every available ambulance-and-hospital pair is scored using adjustable weights. 

|**Factor**|**Default**<br>**Weight**|**Scoring Logic**|
|---|---|---|
|Unit ETA to scene|25|Linear decay from 0 min (100%) to 30 min (0%)|
|Scene to hospital|15|Linear decay from 0 min (100%) to 30 min (0%)|
|ETA|||
|Required|25|Share of incident needs confirmed (<br>`trauma` ,<br>`intake` ,<br>`ct` ,<br>`neuro` ,<br>`icu` ,|
|capabilities||`blood` )|



GoldenLink: Coordination Before Arrival — README 

Page 12 of 28 

|**Factor**|**Default**<br>**Weight**|**Scoring Logic**|
|---|---|---|
|Status freshness|12|Fresh <30 min (1.0), Ageing 30 to 120 min (0.6), Unconfirmed ≥120 min (0.0)|
|Acceptance<br>history|10|Time-decayed blend of baseline acceptance and declared capability share|
|GPS reliability|5|Age bucket (≤30 s: 1.0, ≤60 s: 0.6, >60 s: 0.25) × unit reliability|
|Penalties|Dynamic|−25 points per missing declared capability; uncertainty penalty × (5 × unconfirmed<br>+ 8 if GPS >60 s + 3 if unsure)|



#### **Historical Hospital Trust Scores (Synthetic)** 

Computed by `scripts/calculate_trust_scores.py` from 240 seeded synthetic cases ( `data/hospital_history.csv` , 40 per hospital, seed 42) using mild Bayesian smoothing (prior weight 5, prior mean 0.70). Weights: acceptance rate 30%; acknowledgement speed (≤15 s scores 1.0, ≥90 s scores 0.0) 20%; readiness freshness rate 20%; handover completion rate among accepted cases 20%; on-time handover (≤40 min) 10%. 

|**ID**|**Hospital (Pune)**|**Cases**|**Accept**<br>**%**|**Avg**<br>**Ack**|**Fresh**<br>**%**|**Trust**<br>**Score**|**Tier**|
|---|---|---|---|---|---|---|---|
|`H4`|Deenanath Mangeshkar Hospital|40|90.0%|26.6 s|97.5%|**90.0**|High|
|`H1`|Sassoon General Hospital, Pune|40|90.0%|34.9 s|85.0%|**84.9**|High|
|`H2`|Ruby Hall Clinic|40|92.5%|27.9 s|65.0%|**82.1**|High|
|`H6`|Aditya Birla Memorial Hospital,<br>Chinchwad|40|85.0%|40.4 s|60.0%|**76.3**|Medium|
|`H3`|Jehangir Hospital|40|57.5%|54.5 s|77.5%|**67.5**|Medium|
|`H5`|Sahyadri Hospital, Deccan|40|77.5%|59.4 s|57.5%|**65.6**|Medium|



#### **RescuePulse Alert Rules** 

|**Alert**|**Severity**|**Trigger**|
|---|---|---|
|Hospital declined|Critical|Primary hospital declined; triggers backup review|
|No acknowledgement|Warning|No hospital reply past timeout (default 60 s)|
|Unit unavailable|Critical|Assigned ambulance marked out of service|
|GPS delayed|Warning|No GPS fix past threshold (default 25 s)|
|Unconfirmed readiness|Warning|Required capability is stale (≥120 min) or unavailable|
|Route delay|Warning|Delay exceeds ETA increase threshold (default 25%)|
|Unclaimed report / Unknown status|Warning / Info|Unverified >30 s, or consciousness marked Not sure|



GoldenLink: Coordination Before Arrival — README 

Page 13 of 28 

### **3.13 Spring Boot Backend API** 

The optional backend runs on port 8080. When it is detected, the frontend status pill changes from _Sample data_ to _API connected_ . 

|**Method and Endpoint**|**Description**|
|---|---|
|`GET /api/health`|Service status and database indicator|
|`GET /api/dashboard/summary`|Open incidents, available units, total hospitals, open alerts|
|`GET /api/events`|Server-Sent Events (SSE) stream for live updates|
|`GET /api/hospitals`|List all Pune hospitals|
|`PUT /api/hospitals/{id}/readiness`|Update capability readiness flags|
|`GET /api/hospitals/trust-scores`|Ranked trust scores from synthetic history|
|`GET /api/hospitals/{id}/trust-score`|Single hospital trust score|
|`GET /api/ambulances`|List ambulance units (A1 to A5)|
|`POST /api/ambulances/{id}/gps`|Update ambulance GPS fix|
|`PUT /api/ambulances/{id}/status`|Update unit availability status|
|`GET /api/incidents`|List incidents (newest first)|
|`POST /api/incidents`|Create a new incident report|
|`POST /api/incidents/{id}/verify`|Claim and verify an incident|
|`POST /api/incidents/{id}/plan`|Run server-side RescueGraph ranking|
|`GET /api/incidents/{id}/plans`|Fetch saved candidate plans for an incident|
|`POST /api/incidents/{id}/confirm-plan`|Confirm active plan and assign unit|
|`POST /api/incidents/{id}/hospital-response`|Record hospital accept or decline (raises a critical alert on<br>decline)|
|`POST /api/incidents/{id}/switch-backup`|Switch incident to backup unit and hospital|
|`POST /api/incidents/{id}/handover`|Mark two-party handover completed|
|`POST /api/incidents/{id}/close`|Close incident and release ambulance|
|`GET /api/alerts`|List active and resolved alerts|
|`POST /api/alerts/{id}/ack` ,<br>`/resolve` ,<br>`/ack-`<br>`all`|Acknowledge or resolve alerts|
|`GET /api/timeline`|List append-only timeline events (optional<br>`?incidentId=` )|
|`GET /api/timeline/export.csv`|Export timeline as CSV|



GoldenLink: Coordination Before Arrival — README 

Page 14 of 28 

**4. Setup and Run** 

### **4.1 Prerequisites** 

**Frontend:** any modern browser (Chrome, Edge, Firefox). 

- **Local HTTP server (optional, recommended over** **`file://` ):** Python 3. 

- **Trust-score scripts:** Python 3.10+ (standard library only, no `pip install` needed). 

- **Optional backend:** JDK 17 and Apache Maven ( `mvn` ). No `mvnw` wrapper is included. 

### **4.2 Start the System** 

#### **Run the frontend locally** 

```
git clone https://github.com/jaymatere08/GoldenLink.git
cd GoldenLink
# Recommended: run a lightweight local HTTP server
python -m http.server 5500
# Open http://localhost:5500/index.html
```

You can also double-click `index.html` directly. Map tiles use keyless Esri World Topo Map (default) and OpenStreetMap France ( `Street` toggle, automatic fallback). 

|**Interface**|**Address**|**Access**|
|---|---|---|
|Control room|`http://localhost:5500/index.html`|Select Control Room|
|Hospital|`http://localhost:5500/index.html`|Select Hospital|
|Ambulance|`http://localhost:5500/index.html`|Select Ambulance|
|Reporter|`http://localhost:5500/index.html`|Select Reporter|



#### **Run the optional Spring Boot backend (port 8080)** 

```
cd backend
mvn spring-boot:run
```

When running on `localhost:8080` , the frontend detects `/api/health` , switches its status pill from _Sample data_ to _API connected_ , and mirrors key actions to the H2 database. The H2 console is at `http://localhost:8080/h2-console` (JDBC URL `jdbc:h2:mem:goldenlinkdb` , username `sa` , blank password). Because H2 runs in memory, backend data resets whenever the server restarts. 

#### **Deploy the frontend to Vercel** 

```
npx vercel login
npx vercel --prod
```

`vercel.json` and `.vercelignore` are preconfigured for zero-build static deployment. Framework preset: _Other_ ; build command: none; output directory: `./` . Vercel ignores `backend/` and `scripts/` . If the Spring 

GoldenLink: Coordination Before Arrival — README 

Page 15 of 28 

Boot backend is deployed separately (for example on Render or Railway), define <mark>`window.GL_API_BASE = 'https://<your-backend>/api'`</mark> before the main `<script>` block in `index.html` . 

### **4.3 Demo Scenario (Quick Walkthrough)** 

|**Step**|**Action**|**What You Should See**|
|---|---|---|
|**1. Report**|In Reporter, click**Pin Shivajinagar, Pune**(or a highway<br>preset), choose road type, fill details and click**Submit report**.|A synthetic incident appears in the<br>Control Room queue.|
|**2. Verify**|In Control Room, click**Verify & Claim**, then**Find hospitals**.<br>Open**Hospital Match**and expand**Score breakdown**.|Ranked ambulance-and-hospital<br>options with ETA, Score and Trust.|
|**3. Dispatch**|In Control Room, click**Dispatch**on the top option.|The unit is assigned and a backup route<br>is prepared automatically.|
|**4. Hospital**|In Hospital, select the assigned hospital and click**Accept**(or<br>**Decline**).|Accept is recorded; Decline raises a<br>critical alert and switches to the<br>backup.|
|**5.**<br>**Ambulance**|In Ambulance, track the active unit (playback speed 1x to<br>20x). Confirm arrival handover on**both**the Ambulance and<br>Hospital tabs.|Two-party handover is recorded.|
|**6. Close**|In Control Room, click**Close incident**and export the audit log<br>from**Log → JSON / CSV**.|The incident is closed and the timeline<br>is exported.|



### **4.4 Regenerate the Synthetic Dataset and Trust Scores** 

```
python scripts/generate_hospital_history.py
python scripts/calculate_trust_scores.py
```

Outputs are written to `data/hospital_history.csv` , `data/hospital_trust_scores.json` and 

`data/hospital_trust_scores.csv` . The generator is deterministic (seed 42). The prototype does not execute the 1,000-incident reference evaluation described in the research model. 

### **4.5 Tests** 

No automated JUnit test suite is included yet, and there is no frontend build step to run. The workflow is checked manually with the demo scenario in Section 4.3. 

### **4.6 Troubleshooting** 

|**Problem**|**Fix**|
|---|---|
|Status pill shows_Sample data_|The backend is not detected. Start it with<br>`mvn spring-boot:run`so that|
||`localhost:8080/api/health`responds.|
|Backend data is missing after a|H2 runs in memory and resets on restart. Frontend state persists per browser in|
|restart|`localStorage` .|



GoldenLink: Coordination Before Arrival — README 

Page 16 of 28 

|**Problem**|**Fix**|
|---|---|
|Deployed frontend does not reach a<br>separately hosted backend|Define<br>`window.GL_API_BASE`before the main script block in<br>`index.html` .|
|Map tiles do not load|The app falls back automatically from Esri World Topo to OpenStreetMap France;<br>the<br>`Street`toggle selects it directly.|
|Tabs do not stay in sync|Cross-tab sync works only on the same browser and device. Multi-device sync<br>would need the frontend to subscribe to<br>`/api/events` .|
|A port is already in use|Pick another port for<br>`python -m http.server`(for example<br>`5501` ), or stop the<br>process using port 8080.|



### **4.7 Stop** 

Press `Ctrl+C` in the terminal running the local HTTP server or the backend. 

## **5. Data and Components** 

### **5.1 Public Datasets and Registries** 

The following public sources inform the system design, the demo geography and the planned pilot data. Where a source is used for the demo, the demo data is generated to match its structure. No real patient or hospital records are included. 

|**Source**|**Publisher and Access**|**Use in GoldenLink**|
|---|---|---|
|Road Accidents in India<br>2024|MoRTH; official report [1]|Scale of the problem; Section 1 statistics|
|Road Accidents in India<br>2021, Table 1.6|MoRTH; official report [2]|Historical severity series for the evidence<br>chart|
|Protective-gear and fatality<br>compilation|Dataful, compiled from MoRTH reports [3]|Non-use of helmets and seat belts; annual<br>fatality trend|
|Health Facility Registry<br>(HFR)|National Health Authority, Ayushman<br>Bharat Digital Mission; registration and<br>verification process [8, 9]|Unique facility identifiers and capability<br>attributes for hospitals|
|National hospital directory<br>with geocodes|AIKosh (Government of India open data),<br>with facility type, ownership and services<br>[10]|Candidate hospital lists and geocoded<br>locations for pilot districts|
|OpenStreetMap India extract|Geofabrik daily extract, licensed under<br>ODbL [11]|Road graph for routing and the highway<br>corridor geometry|
|India Health Facilities<br>Import|OpenStreetMap community, based on<br>government directories [12]|Cross-check of facility points against the<br>road graph|



GoldenLink: Coordination Before Arrival — README 

Page 17 of 28 

|**Source**|**Publisher and Access**|**Use in GoldenLink**|
|---|---|---|
|PM-RAHAT scheme|Notified under Section 162 of the Motor<br>Vehicles Act, 1988, on 5 May 2025;<br>launched 13 February 2026 [5, 6, 7]|Regulatory context: 112 ERSS integration,<br>eDAR and Transaction Management<br>System trail, designated hospitals|
|OSRM public driving API|Project OSRM, router.project-osrm.org [15]|Prototype route and ETA estimates (4-<br>second timeout, Haversine fallback)|
|Esri World Topo Map and<br>OpenStreetMap France<br>raster tiles|Esri; OpenStreetMap France (keyless tiles)<br>[16]|Prototype basemaps (Esri default, OSM<br>France as the Street toggle and fallback)|



**Licensing.** OpenStreetMap-derived data is used under the Open Database License (ODbL) with attribution: “© OpenStreetMap contributors”. Government datasets are used under the applicable open government licence. These references are cited for problem framing and are not bundled as runtime data. 

**Validation.** Routed distances are checked against reference measurements before pilot use. Community reports have flagged distance anomalies in Geofabrik extracts around Pune, so the pilot region is validated against field measurements and the routing graph is versioned with each release. 

### **5.2 Synthetic Data (Demo and Evaluation)** 

|**Dataset**|**Generation**|**Purpose**|
|---|---|---|
|Demo corridor<br>(reference model)|A 20 km highway stretch; incidents placed uniformly along it|Demonstration and<br>evaluation|
|Hospitals, reference<br>model (four)|Names, chainage, trauma capability and true acceptance rates are fixed<br>in the configuration|Demonstration and<br>evaluation|
|Ambulance bases,<br>reference model (5 by<br>default)|Spread along a 70 km window that includes towns beyond the stretch|Demonstration and<br>evaluation|
|Hospital histories,<br>reference model (40<br>cases each)|Simulated from the true acceptance rate. The true rate is held only by<br>the simulator, never in the application database.|Learned acceptance|
|Pune prototype<br>hospitals (six)|H1 to H6 seeded in<br>`data.sql`(Sassoon, Ruby Hall, Jehangir,<br>Deenanath Mangeshkar, Sahyadri Deccan, Aditya Birla Chinchwad)|Hospital Match and<br>readiness toggles|
|Pune prototype<br>ambulances (five)|Units A1 to A5 seeded in<br>`data.sql`|Dispatch ranking<br>and GPS telemetry|
|Prototype hospital<br>history (240 cases)|`scripts/generate_hospital_history.py` , 40 per hospital, seed<br>42, deterministic|Input to trust scores|
|Hospital trust scores|`scripts/calculate_trust_scores.py` ; written to CSV and JSON|Trust badge and<br>ranking|
|Traffic and congestion|Configurable log-normal assumptions, not measured traffic|Travel times|



GoldenLink: Coordination Before Arrival — README 

Page 18 of 28 

Marker data for the demo stretch was hand-digitised from OpenStreetMap geometry and visible kilometre markers. Median openings and U-turns on the stretch are annotated by hand. 

### **5.3 Components and Cost** 

|**Item**|**Detail**|**Cost**|
|---|---|---|
|Software|Open-source stack listed in Section 3.9|Open source; licences checked for each release|
|Student|Hosting, testing and basic services|INR 20,000 to 50,000, assuming student labour and open-|
|prototype||source software. Salaries and live-service integrations are<br>excluded.|
|Controlled|Hosting, SMS, mapping, integration,|To be quoted once partner requirements are known|
|pilot|security assessment and field operations||
|Hardware|None; this is a software solution|Not applicable|



### **5.4 Privacy, Security and Compliance** 

**Minimisation.** Hospitals see only the case summary they need to decide: approximate area, ETA, number of people, required capabilities and urgency. Reporter contact details are visible only to operators. 

**Access control.** Access is role-based. Every operator action is written to an append-only audit trail. 

**Medical profile.** The emergency profile is encrypted in transit and at rest. Each view and change is logged. Scheme eligibility is shown as a possible match until it is verified through the official channel. 

**Transport and storage.** All network traffic uses TLS. Secrets are supplied through environment variables and are not stored in the repository. 

**Rate limits.** Report submission and API calls are rate-limited through Redis. 

**Legal basis.** Any real deployment must comply with the Digital Personal Data Protection Act, 2023 [13], and with the data-sharing rules of the relevant health and emergency authorities. Legal review is a precondition for the pilot. 

**Prototype status.** The current prototype has no authentication or role-based access control, no encrypted emergency medical profile and no live SMS gateway. The controls above are requirements for the pilot. 

**Prototype data.** The prototype stores no real patient data. 

### **5.5 Responsible AI and Fairness** 

**No autonomous decisions.** GoldenLink makes no automated clinical triage decisions and sends no dispatch on its own. 

**Explainability.** Every recommendation shows its estimated on-time probability and the factors behind it. The prototype shows an expandable score breakdown with ETA, Score and Trust. 

**Uncertainty.** Estimates carry confidence intervals. Hospitals with little history show a low-data warning. 

**Fairness.** Acceptance estimates could systematically disadvantage hospitals with limited history, such as rural facilities. The pilot tracks outcomes by facility type and district, and the planner's prior is reviewed by operators 

GoldenLink: Coordination Before Arrival — README 

Page 19 of 28 

before it is used in production. 

**Feedback.** Operators can record a reason for overriding a recommendation. Overrides are reviewed monthly. 

## **6. Results** 

### **6.1 What the Evidence Supports** 

|**Claim**|**Evidence**|**Where to**<br>**Look**|
|---|---|---|
|GoldenLink reduces incidents with a failed<br>destination|62.7% to 16.7% in the reference corridor; paired CI<br>excludes zero|Section 6.3|
|GoldenLink halves the time to hospital<br>acceptance|10.6 to 4.8 minutes (median); paired CI excludes zero|Section 6.3|
|GoldenLink modestly increases on-time<br>handover|+2.3 points (CI +1.3 to +3.4) in the reference corridor|Section 6.3|
|Fleet size matters more than coordination<br>for handover time|On-time handover rises from 38.3% (3 ambulances) to<br>50.0% (8) under B4|Section 6.6|
|Freshness checks protect against stale<br>hospital data|Failed destinations stay at 14.3% for B2 to B4 across stale<br>shares of 10% to 40%|Section 6.6|
|The system is reproducible|Fixed seed; one command regenerates every table and<br>figure|Section 4.4|



### **6.2 Evaluation Design** 

**Configurations.** The five configurations are cumulative, so each adds one capability to the one before it. 

|**Config**|**Adds**|**Hospital Choice**|**Failure Handling**|
|---|---|---|---|
|B0|Baseline: nearest ambulance and nearest<br>hospital|Nearest first, with no capability<br>check|Phone detection, 5 to 10<br>minutes|
|B1|Highway Chainage Locator and<br>RescueGraph|Declared capability, ranked by<br>estimated arrival|Phone detection|
|B2|Readiness freshness, learned acceptance and<br>chain-based ranking|Chain ranked by on-time<br>probability|Phone detection|
|B3|Parallel Rescue, with a pre-computed<br>backup|Primary chain plus backup<br>hospital|Button detection, 2 to 4<br>minutes|
|B4|RescuePulse automated monitoring (full<br>system)|As B3|Automated detection, 1 to<br>3 minutes|



**Assumptions.** Every assumption is a named, configurable parameter. 

GoldenLink: Coordination Before Arrival — README 

Page 20 of 28 

|**Parameter**|**Value**|**Basis**|
|---|---|---|
|Target time T|40 minutes from report to handover|Pilot target basis in the idea<br>submission|
|Road speed|36 km/h mean, log-normal traffic noise with σ = 0.25<br>and correlation ρ = 0.5|Assumption for a mixed urban<br>and rural corridor|
|Verification and dispatch|2 minutes and 1 minute|Assumption|
|On-scene time and<br>bedside handover|8 minutes and 2 minutes|Assumption|
|Incomplete location|15% of incidents without the locator (+3 to 6 minutes);<br>4% with the locator (+2 to 4 minutes)|Assumption|
|Ambulance failure|5% of assignments|Assumption|
|Incidents needing trauma<br>capability|60%|Assumption|
|Stale hospital status|20% of hospitals per incident; 30% of stale statuses<br>misstate trauma capability|Assumption|
|Hospital response|Phone median 2 minutes, app median 0.5 minutes, log-<br>normal spread 0.5|Assumption|
|Non-response|10% of requests; timeouts of 5, 4 or 3 minutes by<br>detection mode|Assumption|
|Learned acceptance|40 historical cases per hospital with a Beta(1,1) prior|Assumption|
|Monte Carlo scenarios|500 per planning run|Implementation setting|
|Horizon|Incidents unresolved at 120 minutes are censored|Implementation setting|



**Corridor.** Four hospitals sit at chainages −12 km (H2, district, no trauma), 9 km (H4, rural, no trauma), 28 km (H1, trauma centre) and 40 km (H3, multispecialty trauma, busy). Incidents occur uniformly between 0 and 20 km. Five ambulance bases are spaced from −25 km to 45 km. 

**Method.** Each incident draws its random variables once, and all five configurations use the same draws. Differences between configurations are therefore paired. Confidence intervals come from 2,000 bootstrap resamples of incidents. Sensitivity sweeps use the first 300 incidents of the same seeded stream. 

### **6.3 Main Results** 

|**Config**|**Median**<br>**Handover**<br>**(min), 95% CI**|**On-Time**<br>**Handover (%),**<br>**95% CI**|**Median**<br>**Acceptance**<br>**(min), 95% CI**|**Failed**<br>**Destinations**<br>**(%), 95% CI**|**90th**<br>**Pct.**<br>**(min)**|**Completed**<br>**(%)**|
|---|---|---|---|---|---|---|
|**B0**|45.9 (44.6–47.2)|34.2 (31.4–37.2)|10.6 (10.1–10.9)|62.7 (59.8–65.7)|79.9|96.9|
|**B1**|45.4 (44.2–46.9)|36.0 (33.1–39.0)|4.6 (4.6–4.7)|22.5 (19.8–25.0)|79.5|96.8|



GoldenLink: Coordination Before Arrival — README 

Page 21 of 28 

|**Config**|**Median**<br>**Handover**|**On-Time**<br>**Handover (%),**|**Median**<br>**Acceptance**|**Failed**<br>**Destinations**|**90th**<br>**Pct.**|**Completed**<br>**(%)**|
|---|---|---|---|---|---|---|
||**(min), 95% CI**|**95% CI**|**(min), 95% CI**|**(%), 95% CI**|**(min)**||
|**B2**|45.2 (44.2–46.5)|36.0 (33.1–39.0)|4.8 (4.7–4.8)|16.8 (14.6–19.1)|78.8|96.9|
|**B3**|45.0 (44.0–46.1)|36.1 (33.2–39.1)|4.8 (4.7–4.8)|16.8 (14.6–19.1)|77.9|96.9|
|**B4**|44.9 (43.7–45.9)|36.5 (33.5–39.5)|4.8 (4.7–4.8)|16.7 (14.4–19.0)|77.6|96.9|



### **Paired differences against the baseline (B0), 95% CI** 

|**Config**|**Δ Median Handover**<br>**(min)**|**Δ On-Time**<br>**(points)**|**Δ Median Acceptance**<br>**(min)**|**Δ Failed Destinations**<br>**(points)**|
|---|---|---|---|---|
|**B1**|−0.5 (−0.9 to 0.0)|+1.8 (+0.9 to<br>+2.8)|−5.9 (−6.3 to −5.4)|−40.2 (−43.3 to −37.1)|
|**B2**|−0.7 (−1.1 to −0.2)|+1.8 (+0.9 to<br>+2.8)|−5.8 (−6.2 to −5.3)|−45.9 (−49.1 to −42.6)|
|**B3**|−0.9 (−1.5 to −0.4)|+1.9 (+1.0 to<br>+2.9)|−5.8 (−6.2 to −5.3)|−45.9 (−49.1 to −42.6)|
|**B4**|−1.0 (−1.7 to −0.5)|+2.3 (+1.3 to<br>+3.4)|−5.8 (−6.2 to −5.3)|−46.0 (−49.2 to −42.7)|



Figure 8: Time to handover by configuration (1,000 seeded incidents). The dashed line marks the 40-minute target. 

**Reading the results.** Most of the improvement in destination reliability and acceptance time comes from B1 and B2: the chain-based ranking and readiness checks. The contingency and monitoring layers (B3 and B4) mainly reduce the tail of the distribution and add a smaller gain to on-time handover. The gains in B3 and B4 over B2 are modest and their intervals overlap, so they should be read as directional. The table makes the tradeoff visible: a 46-point reduction in failed destinations yields about a 1-minute reduction in median handover time, because transport and on-scene time dominate the timeline. 

### **6.4 Pilot Targets Compared with the Model** 

Figure 9: Pilot-aligned outcomes with 95% bootstrap confidence intervals. 

|**Metric Panel**|**B0**|**B1**|**B2**|**B3**|**B4**|
|---|---|---|---|---|---|
|Median time to hospital acceptance (min)|10.6|4.6|4.8|4.8|4.8|
|Incidents with a failed destination (%)|62.7|22.5|16.8|16.8|16.7|
|Acceptance before ambulance reaches hospital (%)|97.0|97.0|97.0|97.0|97.0|
|Handover within 40 minutes (%)|34.2|36.0|36.0|36.1|36.5|



Figure 10: Cumulative change in median time to handover as each capability is added, from B0 to B4. 

GoldenLink: Coordination Before Arrival — README 

Page 22 of 28 

|**Config**|**Component Added**|**Cumulative Change**|
|---|---|---|
|**B0**|Baseline: nearest ambulance, nearest hospital|45.9 min|
|**B1**|+ Highway Chainage Locator and RescueGraph (declared)|−0.5 min|
|**B2**|+ Readiness freshness, learned acceptance, chain-based|−0.7 min|
|**B3**|+ Parallel Rescue contingency (manual status)|−0.9 min|
|**B4**|+ RescuePulse automated monitoring (full system)|−0.9 min|



|**Pilot Target (Idea Submission)**|**Model Result (B4 Against B0)**|**Assessment**|
|---|---|---|
|20% lower median time from report to|10.6 to 4.8 minutes, a 55%|Exceeded in the model|
|hospital acceptance|reduction (50% to 58%)||
|25% fewer avoidable refusals, diversions<br>or destination changes|62.7% to 16.7% of incidents, a 73%<br>relative reduction|Exceeded in the model|
|At least 90% of cases with acceptance|97.0% in all configurations|Met by the baseline too; this scenario|
|before ambulance arrival||does not discriminate|
|95% successful access to consented,<br>verified profiles|Not simulated|Requires a field test|



The pre-arrival target is not a useful test in this corridor, because the baseline already meets it. A pilot should measure it under degraded connectivity, where acceptance is more likely to lag behind the ambulance. 

### **6.5 Interpretation** 

- **Destination reliability is the main gain.** Refusals and changed destinations fall by 46 points, and acceptance arrives about 5.8 minutes sooner. 

- **Travel time dominates handover time.** Coordination does not shorten the road. Median handover falls by about 1 minute, and on-time handover rises by 2.3 points. 

- **Fleet size is the largest lever.** Going from 3 to 8 ambulance bases raises on-time handover from 38.3% to 50.0% under B4. Coordination and fleet placement are complementary, and both should be funded. 

- **Readiness freshness protects against stale data.** When the share of stale statuses rises from 10% to 40%, B1 (declared status only) rises from 19.3% to 26.0% failed destinations. B2 to B4 stay at 14.3%. 

- **Monitoring reduces the tail.** Compared with B2, B4 cuts the 90th percentile handover time from 78.8 to 77.6 minutes and raises on-time handover slightly. 

### **6.6 Sensitivity Analysis** 

Figure 11: On-time handover under three key uncertainties. Solid lines mark the baseline (B0) and the full system (B4). 

GoldenLink: Coordination Before Arrival — README 

Page 23 of 28 

|**Parameter (Values Tested)**|**B0 On-Time**<br>**(%)**|**B4 On-Time**<br>**(%)**|**Failed Destinations (%), B1 / B2**<br>**to B4**|
|---|---|---|---|
|Ambulance failure probability: 2%, 5%,<br>10%, 20%|38.3, 37.3, 36.3,<br>32.0|39.7, 39.7, 38.7,<br>34.7|Unchanged by ambulance failure|
|Stale hospital status share: 10%, 20%,|37.3 at each|39.7 at each|19.3, 21.3, 26.0 / 14.3 at each|
|40%|value|value|value|
|Ambulance fleet size: 3, 5, 8 bases|37.3, 37.3, 48.0|38.3, 39.7, 50.0|19.0, 21.3, 25.3 / 15.7 to 19.7|



_The sweeps use 300 incidents per value, so they differ slightly from the main run of 1,000 incidents, as expected from sampling variation._ 

### **6.7 Limitations and Threats to Validity** 

**Model, not field data.** The results come from a reference corridor model. Absolute times depend on the chosen geography, speeds and response distributions, and will change in a real corridor. 

**Hospital behaviour is simulated.** Acceptance and response rates are assumptions. Any advantage shows that the mechanism works under those assumptions, not that real hospitals behave this way. 

**Traffic is assumed.** Travel times use log-normal noise around a mean speed, not measured traffic. Estimates are least reliable during congestion. 

**Single corridor.** The demonstration and the reference evaluation cover one 20 km stretch. Generalising to other corridors requires their own geometry, fleet and facility data. 

**Re-planning.** Plans are ranked on the chain they will try. After several sequential failures, the model does not re-plan from scratch, and a second simultaneous failure is not pre-planned. 

**Post-pickup failures.** An ambulance that fails after pickup is recorded but not handled by the model. 

**Alert thresholds.** Alert thresholds are defaults and have not been validated with operators. 

**Mock integrations.** The SMS gateway is a mock. Live SMS delivery requires an agreement with a gateway provider. 

**Learned acceptance needs history.** Hospitals with few past cases show a low-data warning and wider intervals. 

**No clinical outcomes.** Nothing here measures mortality, morbidity or clinical quality. 

**Synthetic Pune data.** All hospital data, incidents and historical trust records in the prototype are synthetic (seed 42). 

**No access controls in the prototype.** There is no authentication or role-based access control, no encrypted emergency medical profile and no live SMS gateway. 

**No test suite or licence yet.** No automated JUnit test suite or LICENSE file is included. 

**Storage and sync.** Backend H2 storage is in memory and resets on restart; frontend state persists per browser in localStorage. Cross-tab sync works on the same browser and device; multi-device live sync would require subscribing the frontend to `/api/events` . 

GoldenLink: Coordination Before Arrival — README 

Page 24 of 28 

### **6.8 Reproducibility** 

Seed 42; 1,000 incidents per configuration; 2,000 bootstrap resamples; 300 incidents per sensitivity value. Outputs: `incidents.csv` , `summary.csv` , `paired_vs_B0.csv` , `sensitivity.csv` , `run_metadata.json` (all parameters) and the figures. The Spring Boot simulation module must reproduce these results within the tolerance set in its regression tests. The Python harness is the reference for the published figures. 

## **7. Demo and Pitch Links** 

|**Item**|**Status / Details**|
|---|---|
|Demo video|Not supplied with this README.|
|Pitch deck|Submit the separate pitch-deck file, if required by the organiser.|
|Idea submission, Card 01|Submitted through the competition platform.|
|Live prototype|Static deployment on Vercel (zero build); see the repository for configuration.|
|Source code|https://github.com/jaymatere08/GoldenLink|



## **8. Roadmap, Pilot and Risks** 

### **8.1 Roadmap** 

|**Stage**|**What Happens**|**What It Needs**|
|---|---|---|
|**1. Prototype**<br>**(complete)**|End-to-end workflow and reference<br>evaluation; automated tests still to be<br>added|Project team|
|**2. Validation**|Calibrate the corridor against partner<br>data; 1,000 or more seeded runs per<br>configuration; sensitivity analysis|Domain review of parameters|
|**3. Controlled**<br>**pilot**|One highway corridor; matched incidents<br>compared with the baseline|A district or highway-response authority as sponsor; 2 to 3<br>participating hospitals; one ambulance operator; an<br>approved data exchange; clinical, legal and security review|
|**4. Scale**|More corridors, then a district and a state,<br>through the same adapter interfaces|Integration agreements; funding for hosting, SMS and<br>mapping|



Figure 12: Indicative roadmap from prototype to scale-up. Durations depend on approvals and partner onboarding. 

|**Phase**|**Indicative Window (Months)**|
|---|---|
|Prototype completion and internal testing|M0–M3|
|Simulation calibration and peer review|M2–M5|



GoldenLink: Coordination Before Arrival — README 

Page 25 of 28 

|**Phase**|**Indicative Window (Months)**|
|---|---|
|Stakeholder workshops (112, EMS, hospitals)|M3–M6|
|Approvals: MoU, ethics, data-protection review|M5–M10|
|Integration: hospitals, ambulance operator, data exchange|M9–M14|
|Controlled pilot on one highway corridor|M14–M20|
|Evaluation and independent report|M20–M24|
|Scale-up plan: district, then state|M22–M30|



**Our ask.** A pilot sponsor, and two or three hospitals willing to share readiness data and test the acceptance workflow on one corridor. 

### **8.2 Risk Register** 

|**Risk**|**Likelihood**|**Impact**|**Mitigation**|
|---|---|---|---|
|Approval and data-sharing<br>delays|High|High|Start with a sponsor letter and a data-protection impact<br>assessment; use synthetic data until approved|
|Hospital adoption and<br>readiness data quality|Medium|High|Start with 2 to 3 hospitals; keep manual confirmation; show<br>data age prominently|
|Ambulance operator<br>integration|Medium|High|Begin with a status feed the operator already produces; use<br>the button-based mode first|
|Mobile connectivity on<br>highways|High|Medium|Offline reporting; SMS fallback; the locator works without<br>GPS|
|Routing data quality|Medium|Medium|Validate routed distances against field measurements before<br>each release|
|Privacy and misuse of<br>medical data|Low|High|Role-based access, logging, encryption, minimisation; no<br>medical data in the prototype|
|Over-reliance on automated<br>plans|Medium|High|Human control at every critical step; explainable estimates;<br>operator training and override logging|
|Funding for scale-up|Medium|Medium|Costs are staged; the prototype cost is under INR 50,000|



## **9. Team** 

Delulu Dynamics, Pune Institute of Computer Technology (PICT), Pune, Maharashtra 

|**Member**|**Role**|**Contribution**|
|---|---|---|
|Diksha Jadhav|Team member|Project development and documentation|
|Jay Matere|Team member|Project development and documentation|



GoldenLink: Coordination Before Arrival — README 

Page 26 of 28 

## **10. References** 

1. Ministry of Road Transport and Highways, Road Accidents in India 2024, Executive Summary and Section 1. https://morth.gov.in/backend/documents/uploaded/Road%20Accidents%20in%20India%20-%202024.pdf 

2. Ministry of Road Transport and Highways, Road Accidents in India 2021, Table 1.6 (historical severity series). https://morth.gov.in/backend/documents/uploaded/1755600426_RA_2021_Compressed.pdf 

3. Dataful, compilation of MoRTH road-accident reports, protective-gear and annual fatality data. Figures should be checked against official tables before publication. 

4. GoldenLink Project Concept, version 2.0. Internal project description of the proposed workflow, features and prototype boundaries. 

5. Press Information Bureau, Ministry of Road Transport and Highways, written reply on PM-RAHAT, 11 March 2026. https://pib.gov.in/PressReleseDetailm.aspx?PRID=2238637 

6. Press Information Bureau, Ministry of Road Transport and Highways, cashless treatment of road accident victims. https://www.pib.gov.in/PressReleseDetailm.aspx?PRID=2220125 

7. Notification S.O. 2015(E), 5 May 2025, Prime Minister Road Accident Victims' Hospitalisation and Assured Treatment Scheme, as described in the PIB release [5]. 

8. National Health Authority, Ayushman Bharat Digital Mission, Health Facility Registry. https://facility.abdm.gov.in 

9. National Health Authority, Health Facility Registry: SOP for verifiers. https://abdm.gov.in 

10. AIKosh, National hospital directory with geocodes and additional parameters. https://aikosh.indiaai.gov.in 

11. Geofabrik, OpenStreetMap data extract for India (ODbL). https://download.geofabrik.de/asia/india.html 

12. OpenStreetMap Wiki, India Health Facilities Import. 

- https://wiki.openstreetmap.org/wiki/India_Health_Facilities_Import 

13. Digital Personal Data Protection Act, 2023 (India). 

14. Motor Vehicles Act, 1988, Section 162, as referenced in MoRTH and PIB releases [5, 6]. 

15. Project OSRM public driving API, router.project-osrm.org/route/v1/driving, with OpenStreetMap data (ODbL). 

16. Esri World Topo Map and OpenStreetMap France raster tiles, used as keyless basemaps in the prototype. 

## **Appendix A. Glossary** 

|**Term**|**Meaning**|
|---|---|
|**ABDM**|Ayushman Bharat Digital Mission|
|**B0 to B4**|Evaluation configurations, from baseline to full system|
|**CI**|Confidence interval (95% unless stated)|
|**Chain**|An ambulance together with an ordered list of hospitals to try|
|**Common random numbers**|Using identical random draws for every configuration, so that comparisons are paired|
|**DPDP Act**|Digital Personal Data Protection Act, 2023|
|**eDAR**|Electronic Detailed Accident Report (MoRTH)|
|**ERSS**|Emergency Response Support System (112)|
|**Failed destination**|A hospital refusal, or a change of destination after selection|



GoldenLink: Coordination Before Arrival — README 

Page 27 of 28 

|**Term**|**Meaning**|
|---|---|
|**H2**|Embedded in-memory Java database used by the optional backend|
|**HFR**|Health Facility Registry|
|**MoRTH**|Ministry of Road Transport and Highways|
|**NH, SH**|National Highway, State Highway|
|**ODbL**|Open Database License (OpenStreetMap data)|
|**OSRM**|Open Source Routing Machine, the public driving-route API used for ETAs|
|**PM-RAHAT**|Prime Minister's Road Accident Victims' Hospitalisation and Assured Treatment Scheme|
|**RescuePulse**|GoldenLink's rule-based monitoring engine|
|**SSE**|Server-Sent Events, used for live updates from the backend|
|**TMS**|Transaction Management System (National Health Authority)|



GoldenLink: Coordination Before Arrival — README 

Page 28 of 28 

