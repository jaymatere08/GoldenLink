package com.goldenlink.sim;

import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.api.SnapshotService;
import com.goldenlink.core.Geo;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.deconfliction.Conflict;
import com.goldenlink.deconfliction.ConflictDetector;
import com.goldenlink.deconfliction.JointAssignmentSolver;
import com.goldenlink.deconfliction.JointSuggestion;
import com.goldenlink.goldenhour.GoldenHourService;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import com.goldenlink.planner.PlanCandidate;
import com.goldenlink.planner.PlannerService;
import com.goldenlink.pulse.RescuePulseEngine;
import com.goldenlink.readiness.ReadinessService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * The world tick (GoldenHourTick + RescuePulse tick + fleet & hospital simulators).
 * Real-time cadence 250 ms; simulated dt = 0.25 s × speed, sub-stepped at ≤ 2 s.
 */
@Service
public class WorldEngine {
    private static final Logger log = LoggerFactory.getLogger(WorldEngine.class);
    private final World world;
    private final SimClock clock;
    private final FleetService fleet;
    private final HospitalRegistry hospitals;
    private final PlannerService planner;
    private final GoldenHourService golden;
    private final RescuePulseEngine pulse;
    private final ConflictDetector detector;
    private final JointAssignmentSolver solver;
    private final ReadinessService readiness;
    private final SnapshotService snapshots;
    private final SimpMessagingTemplate ws;
    private String conflictSignature = "";
    private long ticks;

    public WorldEngine(World world, SimClock clock, FleetService fleet, HospitalRegistry hospitals, PlannerService planner,
                       GoldenHourService golden, RescuePulseEngine pulse, ConflictDetector detector,
                       JointAssignmentSolver solver, ReadinessService readiness, SnapshotService snapshots,
                       SimpMessagingTemplate ws) {
        this.world = world;
        this.clock = clock;
        this.fleet = fleet;
        this.hospitals = hospitals;
        this.planner = planner;
        this.golden = golden;
        this.pulse = pulse;
        this.detector = detector;
        this.solver = solver;
        this.readiness = readiness;
        this.snapshots = snapshots;
        this.ws = ws;
    }

    @Scheduled(fixedRate = 250)
    public void tick() {
        try {
            String json;
            synchronized (world) {
                if (!clock.paused()) {
                    double dt = 0.25 * clock.speed();
                    while (dt > 1e-9) {
                        double s = Math.min(2.0, dt);
                        step(s);
                        dt -= s;
                    }
                }
                ticks++;
                json = (ticks % 2 == 0) ? snapshots.json() : null;
            }
            if (json != null) ws.convertAndSend("/topic/world", json);
        } catch (Exception e) {
            log.error("tick failed", e);
        }
    }

    /** Advance the world by dt simulated seconds (also used for fast-forward). */
    public void step(double dt) {
        clock.advance(dt);
        double now = clock.now();

        // ---- fleet
        for (Ambulance a : fleet.all()) {
            boolean arrived = fleet.move(a, dt);
            if (arrived) onArrival(a);
        }
        // ---- incidents: dwell → transport, arrival → handover
        for (Incident inc : world.openIncidents()) {
            Ambulance a = inc.active == null ? null : fleet.get(inc.active.ambulanceId);
            if (inc.state == Incident.State.ON_SCENE && a != null && inc.id.equals(a.incidentId) && now >= a.dwellUntil) {
                HospitalRequest r = inc.requestId == null ? null : world.requests.get(inc.requestId);
                if (r == null || !r.status.equals("DECLINED")) {
                    inc.state = Incident.State.TRANSPORTING;
                    inc.transportAt = now;
                    a.status = Ambulance.Status.TRANSPORTING;
                    fleet.driveTo(a, hospitals.get(inc.active.hospitalId).node, "TO_HOSPITAL");
                    inc.log(now, "TRANSPORTING", a.id, "Patient loaded · en route to " + inc.active.hospitalName);
                }
            }
            if (inc.state == Incident.State.AT_HOSPITAL && now >= inc.arrivedAt + 90) {
                inc.state = Incident.State.HANDOVER;
                inc.handoverAt = now;
                double total = now - inc.createdAt;
                inc.goldenMet = total <= inc.target();
                inc.log(now, "HANDOVER", "Both", String.format("Patient handed over · %s target %s",
                        inc.profile.label, inc.goldenMet ? "met" : "missed"),
                        Map.of("totalMin", Geo.round(total / 60, 1), "goldenMet", inc.goldenMet));
                if (a != null && inc.id.equals(a.incidentId)) {
                    a.incidentId = null;
                    a.status = Ambulance.Status.RETURNING;
                    fleet.driveTo(a, a.baseNode, "TO_BASE");
                }
            }
            if (inc.state == Incident.State.HANDOVER && now >= inc.handoverAt + 240) {
                inc.state = Incident.State.CLOSED;
                inc.closedAt = now;
                world.suggestions.remove(inc.id);
                inc.log(now, "CLOSED", "System", "Auto-closed after handover · claims released");
            }
        }
        // ---- hospital responder simulator
        for (HospitalRequest r : world.requests.values()) {
            if (r.status.equals("PENDING") && world.autoRespond && r.simRespondAt >= 0 && now >= r.simRespondAt)
                respond(r, r.simAccept, "Hospital (simulated)");
        }
        // ---- golden hour tick + urgency replans + reliability checks
        for (Incident inc : world.openIncidents()) {
            if (inc.state.ordinal() >= Incident.State.HANDOVER.ordinal()) continue;
            double elapsed = now - inc.createdAt;
            double f = golden.fractionRemaining(elapsed, inc.target());
            boolean wasExceeded = inc.fractionRemaining <= 0;
            inc.fractionRemaining = f;
            inc.urgency = golden.urgency(f);
            inc.zone = golden.zone(f);
            if (f < 0.3 && !inc.r13Fired) { inc.r13Fired = true; inc.log(now, "GOLDEN_HOUR_30", "System", String.format("30%% remaining · thresholds tightened (u = %.1f×)", inc.urgency)); }
            if (f < 0.1 && !inc.r14Fired) { inc.r14Fired = true; inc.log(now, "GOLDEN_HOUR_10", "System", "10% remaining · prioritise fastest arrival"); }
            if (f <= 0 && !wasExceeded) {
                inc.exceededAt = now;
                inc.log(now, "GOLDEN_HOUR_EXCEEDED", "System", "Target exceeded · plans re-ranked purely by ETA",
                        Map.of("state", inc.state.name(), "plan", inc.active == null ? "none" : inc.active.id));
                planner.plan(inc, "EXCEEDED");
            }
            if (inc.urgency > 2.0 && inc.state.ordinal() < Incident.State.AT_HOSPITAL.ordinal()
                    && now - inc.lastUrgencyReplanAt >= 60) {
                urgencyReplan(inc);
            } else if (inc.beforeDispatch() && now - inc.lastPlannedAt >= 45) {
                planner.plan(inc, "REFRESH");
            } else if (inc.active != null && inc.inTransit() && now - inc.lastReliabilityCheckAt >= 30) {
                inc.lastReliabilityCheckAt = now;
                PlanCandidate c = planner.reevaluateActive(inc);
                if (c != null) { inc.currentReliability = c.reliability; inc.projectedHandover = c.etaP50; }
            }
        }
        // ---- deconfliction
        List<Conflict> conflicts = detector.detectAll();
        world.conflicts = conflicts;
        runSolverIfNeeded(conflicts);
        // ---- RescuePulse
        pulse.evaluate(conflicts);
    }

    private void urgencyReplan(Incident inc) {
        double now = clock.now();
        inc.lastUrgencyReplanAt = now;
        inc.urgencyReplans++;
        planner.plan(inc, "URGENCY");
        PlanCandidate ref = inc.active;
        double refEta = ref != null ? inc.projectedHandover : (inc.ranking.isEmpty() ? 0 : inc.ranking.get(0).etaP50);
        double refRel = ref != null ? inc.currentReliability : (inc.ranking.isEmpty() ? 0 : inc.ranking.get(0).reliability);
        int found = 0;
        for (PlanCandidate c : inc.ranking) {
            boolean same = ref != null && c.ambulanceId.equals(ref.ambulanceId) && c.hospitalId.equals(ref.hospitalId);
            if (!same && c.etaP50 < refEta - 120 && c.reliability >= refRel - 0.10) {
                c.flags.add("FASTER_OPTION");
                found++;
            }
        }
        inc.log(now, "URGENCY_REPLAN", "GoldenHour", String.format("u = %.1f× · %d faster option(s)", inc.urgency, found));
    }

    private void runSolverIfNeeded(List<Conflict> conflicts) {
        List<Conflict> serious = conflicts.stream().filter(c -> !c.severity().equals("INFO") && c.planRank() == 1).toList();
        String sig = serious.stream().map(c -> c.id() + c.severity()).sorted().reduce("", String::concat);
        if (sig.equals(conflictSignature)) return;
        conflictSignature = sig;
        if (serious.isEmpty()) {
            world.suggestions.entrySet().removeIf(e -> world.incidents.get(e.getKey()) == null || !world.incidents.get(e.getKey()).beforeDispatch());
            return;
        }
        Set<Incident> group = new LinkedHashSet<>();
        for (Conflict c : serious) {
            group.add(world.incidents.get(c.incidentId()));
            for (String o : c.otherIncidents()) {
                Incident oi = world.incidents.get(o);
                if (oi != null && oi.beforeDispatch()) group.add(oi);
            }
        }
        List<Incident> g = new ArrayList<>(group).subList(0, Math.min(5, group.size()));
        JointSuggestion js = solver.solve(g, serious.get(0).resourceId());
        for (String id : js.incidentIds) world.suggestions.put(id, js);
        for (Incident i : g)
            i.log(clock.now(), "CONFLICT_DETECTED", "ResourceArbitrator", serious.stream()
                    .filter(c -> c.incidentId().equals(i.id)).map(Conflict::message).findFirst().orElse("Shared resource with #" + String.join(", #", js.incidentIds)));
    }

    /** Real GPS fix from the crew app. Updates position, route progress and detects arrival (< 120 m). */
    public void telemetry(Ambulance a, double lat, double lon, double accuracyM) {
        a.gpsMode = true;
        a.telemetryOk = true;
        a.lastTelemetryWall = System.currentTimeMillis();
        a.lastTelemetryAt = clock.now();
        a.gpsAccuracyM = accuracyM;
        a.lat = a.reportedLat = lat;
        a.lon = a.reportedLon = lon;
        a.node = fleet.snapNode(lat, lon);
        if (a.status == Ambulance.Status.OFFLINE) a.status = Ambulance.Status.AVAILABLE;
        if (a.routePts != null) {
            int i = fleet.nearestRouteIndex(a, lat, lon);
            a.progress = Math.max(a.progress, a.routeCum[i]);
            double[] end = a.routePts.get(a.routePts.size() - 1);
            if (Geo.haversine(lat, lon, end[0], end[1]) < 120) {
                a.routePts = null;
                onArrival(a);
            }
        }
    }

    /** Crew app "next step" button: arrived on scene / patient loaded / arrived at hospital / handover. */
    public String crewAdvance(Ambulance a) {
        double now = clock.now();
        Incident inc = a.incidentId == null ? null : world.incidents.get(a.incidentId);
        switch (a.status) {
            case DISPATCHED, TRANSPORTING, RETURNING -> {
                if (a.routePts != null) {
                    double[] end = a.routePts.get(a.routePts.size() - 1);
                    a.lat = a.reportedLat = end[0];
                    a.lon = a.reportedLon = end[1];
                    a.node = fleet.snapNode(end[0], end[1]);
                    a.routePts = null;
                }
                onArrival(a);
            }
            case ON_SCENE -> a.dwellUntil = now;
            case AT_HOSPITAL -> { if (inc != null) inc.arrivedAt = now - 90; }
            default -> { return "Nothing to advance"; }
        }
        if (inc != null) inc.log(now, "CREW_UPDATE", a.id, "Crew confirmed: " + a.status.name().replace('_', ' ').toLowerCase());
        return a.status.name();
    }

    private void onArrival(Ambulance a) {
        double now = clock.now();
        Incident inc = a.incidentId == null ? null : world.incidents.get(a.incidentId);
        switch (a.routeKind) {
            case "TO_SCENE" -> {
                if (inc == null) { a.status = Ambulance.Status.AVAILABLE; return; }
                a.status = Ambulance.Status.ON_SCENE;
                a.dwellUntil = now + fleet.sampleDwell();
                inc.state = Incident.State.ON_SCENE;
                inc.onSceneAt = now;
                inc.log(now, "ON_SCENE", a.id, "Crew on scene at " + mmss(now - inc.createdAt));
            }
            case "TO_HOSPITAL" -> {
                if (inc == null) { a.status = Ambulance.Status.AVAILABLE; return; }
                a.status = Ambulance.Status.AT_HOSPITAL;
                inc.state = Incident.State.AT_HOSPITAL;
                inc.arrivedAt = now;
                double rem = inc.target() - (now - inc.createdAt);
                inc.log(now, "ARRIVED", a.id, "Arrived at " + inc.active.hospitalName + " · countdown "
                        + (rem >= 0 ? mmss(rem) + " remaining" : "+" + mmss(-rem) + " exceeded"));
            }
            default -> {
                a.status = Ambulance.Status.AVAILABLE;
                a.node = a.baseNode;
            }
        }
    }

    public void respond(HospitalRequest r, boolean accept, String actor) {
        double now = clock.now();
        r.status = accept ? "ACCEPTED" : "DECLINED";
        r.respondedAt = now;
        r.respondedBy = actor;
        readiness.learn(r.hospitalId, r.capabilities.isEmpty() ? "TRAUMA" : r.capabilities.get(0), r.status, now - r.sentAt);
        Incident inc = world.incidents.get(r.incidentId);
        if (inc == null || !r.id.equals(inc.requestId)) return;
        String hn = hospitals.get(r.hospitalId).name;
        inc.log(now, accept ? "HOSPITAL_ACCEPTED" : "HOSPITAL_DECLINED", hn,
                (accept ? "Accepted" : "Declined") + " after " + Math.round(now - r.sentAt) + " s"
                        + (accept && r.reconfirmCt ? " · CT reconfirmed" : ""));
        if (!accept) {
            inc.disrupted = true;
            inc.disruptionReason = hn + " declined";
            inc.eventReplans++;
            planner.plan(inc, "DECLINED");
        } else {
            planner.plan(inc, "ACCEPTED");
        }
    }

    private static String mmss(double s) {
        long v = Math.round(Math.abs(s));
        return String.format("%02d:%02d", v / 60, v % 60);
    }
}
