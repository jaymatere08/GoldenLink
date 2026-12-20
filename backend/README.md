# GoldenLink Backend (Spring Boot Prototype)

Java 17 / Spring Boot 3.3 backend with an embedded H2 database, RescueGraph planner, RescuePulse alerts service, CSV timeline export, and Server-Sent Events (`/api/events`) for real-time updates across separate role pages.

> Note: The standalone frontend pages (`index.html`, `reporter.html`, `control-room.html`, `hospital.html`, `ambulance.html`) communicate live in-browser via `BroadcastChannel` + `localStorage` even without the backend running. When this backend runs on port `8080`, the pages automatically detect `/api/health` and mirror key actions to H2.

## Key REST Endpoints
- `GET /api/health` — Service & DB status
- `GET /api/dashboard/summary` — KPI summary counts
- `GET /api/events` — Live SSE event stream
- `GET /api/hospitals` — List hospitals
- `PUT /api/hospitals/{id}/readiness` — Update hospital capability readiness
- `GET /api/hospitals/trust-scores` — Ranked trust scores from synthetic history
- `GET /api/hospitals/{id}/trust-score` — Single hospital trust score
- `GET /api/ambulances` — List ambulances
- `POST /api/ambulances/{id}/gps` — Update ambulance GPS fix
- `PUT /api/ambulances/{id}/status` — Update ambulance availability status
- `GET /api/incidents` — List incidents
- `POST /api/incidents` — Create incident report
- `POST /api/incidents/{id}/verify` — Claim and verify incident
- `POST /api/incidents/{id}/plan` — Run RescueGraph server-side ranking
- `GET /api/incidents/{id}/plans` — Fetch ranked plans
- `POST /api/incidents/{id}/confirm-plan` — Confirm active plan & assign ambulance
- `POST /api/incidents/{id}/hospital-response` — Record hospital accept/decline (raises critical alert on decline)
- `POST /api/incidents/{id}/switch-backup` — Approve switch to backup plan
- `POST /api/incidents/{id}/handover` — Mark two-party handover completed
- `POST /api/incidents/{id}/close` — Close incident & release ambulance
- `GET /api/alerts` — List RescuePulse alerts
- `POST /api/alerts/{id}/ack` · `/resolve` · `/ack-all` — Alert lifecycle actions
- `GET /api/timeline` · `GET /api/timeline/export.csv` — Append-only timeline + CSV export

## Run (requires Maven + JDK 17)
```bash
cd backend
mvn spring-boot:run
```
H2 Console: `http://localhost:8080/h2-console` (JDBC URL: `jdbc:h2:mem:goldenlinkdb`, user: `sa`, blank password).
