package com.goldenlink.api;

import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.deconfliction.JointSuggestion;
import com.goldenlink.goldenhour.UrgencyProfile;
import com.goldenlink.hospital.Hospital;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import com.goldenlink.incident.IncidentService;
import com.goldenlink.location.LocationService;
import com.goldenlink.plan.PlanManager;
import com.goldenlink.routing.RoutingService;
import com.goldenlink.sim.ScenarioService;
import com.goldenlink.sim.WorldEngine;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** REST API for the control room, hospital dashboard, crew app and simulation console. */
@RestController
@RequestMapping("/api")
public class ApiController {
    private final World world;
    private final SnapshotService snapshots;
    private final IncidentService incidents;
    private final PlanManager plans;
    private final FleetService fleet;
    private final HospitalRegistry hospitals;
    private final LocationService location;
    private final RoutingService routing;
    private final WorldEngine engine;
    private final ScenarioService scenarios;
    private final SimClock clock;

    public ApiController(World world, SnapshotService snapshots, IncidentService incidents, PlanManager plans,
                         FleetService fleet, HospitalRegistry hospitals, LocationService location, RoutingService routing,
                         WorldEngine engine, ScenarioService scenarios, SimClock clock) {
        this.world = world;
        this.snapshots = snapshots;
        this.incidents = incidents;
        this.plans = plans;
        this.fleet = fleet;
        this.hospitals = hospitals;
        this.location = location;
        this.routing = routing;
        this.engine = engine;
        this.scenarios = scenarios;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ read
    @GetMapping("/world")
    public Map<String, Object> world() {
        synchronized (world) { return snapshots.build(); }
    }

    @GetMapping("/meta")
    public Map<String, Object> meta() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("corridors", location.corridors());
        List<Map<String, Object>> profiles = new ArrayList<>();
        for (UrgencyProfile p : UrgencyProfile.values())
            profiles.add(Map.of("id", p.name(), "targetSeconds", p.targetSeconds, "label", p.label, "rationale", p.rationale));
        m.put("profiles", profiles);
        m.put("capabilities", List.of("TRAUMA", "CT", "NEURO", "CARDIAC", "BURNS", "ORTHO", "PAEDS", "ICU"));
        m.put("bbox", List.of(18.40, 73.70, 18.72, 74.05));
        m.put("dataNotice", "Roads: OpenStreetMap (ODbL). Hospitals, fleet and 12-month request history are synthetic.");
        return m;
    }

    // ------------------------------------------------------------------ incidents
    @PostMapping("/reports")
    public Incident report(@RequestBody IncidentService.ReportRequest r) {
        synchronized (world) { return incidents.report(r); }
    }

    @PostMapping("/incidents/{id}/claim")
    public Incident claim(@PathVariable String id, @RequestBody Map<String, String> body) {
        synchronized (world) { return incidents.claim(id, body.getOrDefault("operator", "Operator 1")); }
    }

    public record VerifyRequest(String operator, String profile, List<String> capabilities, Integer victims) {}

    @PostMapping("/incidents/{id}/verify")
    public Incident verify(@PathVariable String id, @RequestBody VerifyRequest v) {
        synchronized (world) {
            return incidents.verify(id, v.operator() == null ? "Operator 1" : v.operator(), v.profile(), v.capabilities(), v.victims());
        }
    }

    @PostMapping("/incidents/{id}/replan")
    public Incident replan(@PathVariable String id) {
        synchronized (world) { return incidents.replan(id, "Operator"); }
    }

    public record ConfirmRequest(String planId, Boolean force, String operator) {}

    @PostMapping("/incidents/{id}/confirm")
    public Map<String, Object> confirm(@PathVariable String id, @RequestBody ConfirmRequest c) {
        synchronized (world) {
            Incident inc = incidents.get(id);
            return plans.confirm(inc, c.planId(), Boolean.TRUE.equals(c.force()),
                    c.operator() == null ? (inc.operator == null ? "Operator" : inc.operator) : c.operator());
        }
    }

    @PostMapping("/incidents/{id}/accept-suggestion")
    public Map<String, Object> acceptSuggestion(@PathVariable String id) {
        synchronized (world) {
            Incident inc = incidents.get(id);
            JointSuggestion js = world.suggestions.get(id);
            if (js == null) return Map.of("ok", false, "reason", "No suggestion for " + id);
            JointSuggestion.Row row = js.suggested.stream().filter(r -> r.incidentId().equals(id)).findFirst().orElse(null);
            if (row == null) return Map.of("ok", false, "reason", "Suggestion has no row for " + id);
            inc.log(clock.now(), "JOINT_ASSIGNMENT_ACCEPTED", inc.operator == null ? "Operator" : inc.operator,
                    "Accepted suggested " + row.ambulanceId() + " → " + row.hospitalName());
            return plans.confirm(inc, row.planId(), true, inc.operator == null ? "Operator" : inc.operator);
        }
    }

    @PostMapping("/incidents/{id}/close")
    public Incident close(@PathVariable String id) {
        synchronized (world) { return incidents.close(id, "Operator"); }
    }

    // ------------------------------------------------------------------ hospitals
    @PostMapping("/hospitals/{hid}/requests/{rid}/respond")
    public Map<String, Object> respond(@PathVariable String hid, @PathVariable String rid, @RequestBody Map<String, Boolean> body) {
        synchronized (world) {
            HospitalRequest r = world.requests.get(rid);
            if (r == null || !r.hospitalId.equals(hid)) return Map.of("ok", false, "reason", "Unknown request");
            if (!r.status.equals("PENDING")) return Map.of("ok", false, "reason", "Already " + r.status);
            engine.respond(r, Boolean.TRUE.equals(body.get("accept")), hospitals.get(hid).name + " (dashboard)");
            return Map.of("ok", true, "status", r.status);
        }
    }

    @PostMapping("/hospitals/{hid}/declared")
    public Map<String, Object> declared(@PathVariable String hid, @RequestBody Map<String, Object> body) {
        synchronized (world) {
            Hospital h = hospitals.get(hid);
            String cap = String.valueOf(body.get("capability"));
            if (cap != null && !cap.equals("null")) h.declared.put(cap, Boolean.TRUE.equals(body.get("available")));
            h.declaredUpdatedAt = clock.now();
            return Map.of("ok", true, "declared", h.declared);
        }
    }

    // ------------------------------------------------------------------ ambulances
    @PostMapping("/ambulances/{id}/fail")
    public Map<String, Object> fail(@PathVariable String id) {
        synchronized (world) {
            Ambulance a = fleet.get(id);
            a.telemetryOk = false;
            Incident inc = a.incidentId == null ? null : world.incidents.get(a.incidentId);
            if (inc != null) inc.log(clock.now(), "TELEMETRY_LAST", a.id, "Last telemetry received");
            return Map.of("ok", true);
        }
    }

    @PostMapping("/ambulances/{id}/unavailable")
    public Map<String, Object> unavailable(@PathVariable String id) {
        synchronized (world) {
            Incident inc = incidents.ambulanceUnavailable(id, "Operator");
            return Map.of("ok", true, "incident", inc == null ? "" : inc.id);
        }
    }

    @PostMapping("/ambulances/{id}/telemetry")
    public Map<String, Object> telemetry(@PathVariable String id, @RequestBody Map<String, Number> b) {
        synchronized (world) {
            Ambulance a = fleet.get(id);
            if (a == null) throw new NoSuchElementException("Unknown ambulance " + id);
            engine.telemetry(a, b.get("lat").doubleValue(), b.get("lon").doubleValue(),
                    b.getOrDefault("accuracy", 20).doubleValue());
            return Map.of("ok", true, "status", a.status);
        }
    }

    @PostMapping("/ambulances/{id}/telemetry/stop")
    public Map<String, Object> telemetryStop(@PathVariable String id) {
        synchronized (world) { fleet.get(id).gpsMode = false; return Map.of("ok", true); }
    }

    @PostMapping("/ambulances/{id}/advance")
    public Map<String, Object> advance(@PathVariable String id) {
        synchronized (world) { return Map.of("ok", true, "status", engine.crewAdvance(fleet.get(id))); }
    }

    @PostMapping("/ambulances/{id}/restore")
    public Map<String, Object> restore(@PathVariable String id) {
        synchronized (world) {
            Ambulance a = fleet.get(id);
            a.telemetryOk = true;
            if (a.status == Ambulance.Status.OFFLINE) {
                a.status = Ambulance.Status.RETURNING;
                fleet.driveTo(a, a.baseNode, "TO_BASE");
            }
            return Map.of("ok", true);
        }
    }

    // ------------------------------------------------------------------ roads & sim
    @PostMapping("/roads/close")
    public Map<String, Object> closeRoad(@RequestBody Map<String, Double> b) {
        synchronized (world) {
            int n = routing.closeAround(b.get("lat"), b.get("lon"), b.getOrDefault("radiusM", 350.0));
            for (Incident inc : world.openIncidents()) if (inc.state.ordinal() < Incident.State.HANDOVER.ordinal()) incidents.replan(inc.id, "RoadClosure");
            return Map.of("ok", true, "edges", n);
        }
    }

    @PostMapping("/roads/open-all")
    public Map<String, Object> openAll() {
        synchronized (world) { routing.openAll(); return Map.of("ok", true); }
    }

    @PostMapping("/sim/speed")
    public Map<String, Object> speed(@RequestBody Map<String, Object> b) {
        if (b.containsKey("speed")) clock.setSpeed(((Number) b.get("speed")).doubleValue());
        if (b.containsKey("paused")) clock.setPaused(Boolean.TRUE.equals(b.get("paused")));
        return Map.of("speed", clock.speed(), "paused", clock.paused());
    }

    @PostMapping("/sim/autorespond")
    public Map<String, Object> autorespond(@RequestBody Map<String, Boolean> b) {
        synchronized (world) { world.autoRespond = Boolean.TRUE.equals(b.get("enabled")); return Map.of("autoRespond", world.autoRespond); }
    }

    @PostMapping("/sim/fastforward")
    public Map<String, Object> fastForward(@RequestBody Map<String, Number> b) {
        double s = Math.min(3600, b.getOrDefault("seconds", 60).doubleValue());
        synchronized (world) {
            while (s > 0) { double d = Math.min(2, s); engine.step(d); s -= d; }
            return Map.of("t", clock.now());
        }
    }

    @PostMapping("/sim/scenario/{name}")
    public Map<String, Object> scenario(@PathVariable String name) {
        synchronized (world) { return scenarios.run(name); }
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class, NoSuchElementException.class})
    public ResponseEntity<Map<String, Object>> bad(RuntimeException e) {
        if (!(e instanceof NoSuchElementException)) org.slf4j.LoggerFactory.getLogger(ApiController.class).warn("Request rejected: {}", e.toString(), e);
        return ResponseEntity.badRequest().body(Map.of("ok", false, "reason", String.valueOf(e.getMessage())));
    }
}
