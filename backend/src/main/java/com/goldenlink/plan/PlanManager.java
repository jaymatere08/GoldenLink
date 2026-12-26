package com.goldenlink.plan;

import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.core.Geo;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.deconfliction.Conflict;
import com.goldenlink.deconfliction.ConflictDetector;
import com.goldenlink.deconfliction.JointAssignmentSolver;
import com.goldenlink.deconfliction.JointSuggestion;
import com.goldenlink.hospital.Hospital;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import com.goldenlink.planner.PlanCandidate;
import com.goldenlink.planner.PlannerService;
import com.goldenlink.readiness.HospitalStats;
import com.goldenlink.readiness.ReadinessService;
import com.goldenlink.routing.RoutingService;
import org.apache.commons.math3.distribution.BetaDistribution;
import org.apache.commons.math3.random.MersenneTwister;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * S9 / S11 — confirm and atomic switch. Callers hold the World monitor, so the check-then-assign
 * of the single-active-assignment guard (D7) cannot interleave with another confirmation.
 */
@Service
public class PlanManager {
    private final World world;
    private final FleetService fleet;
    private final HospitalRegistry hospitals;
    private final PlannerService planner;
    private final ConflictDetector detector;
    private final JointAssignmentSolver solver;
    private final ReadinessService readiness;
    private final RoutingService routing;
    private final SimClock clock;
    private final MersenneTwister rng = new MersenneTwister(777);

    public PlanManager(World world, FleetService fleet, HospitalRegistry hospitals, PlannerService planner,
                       ConflictDetector detector, JointAssignmentSolver solver, ReadinessService readiness,
                       RoutingService routing, SimClock clock) {
        this.world = world;
        this.fleet = fleet;
        this.hospitals = hospitals;
        this.planner = planner;
        this.detector = detector;
        this.solver = solver;
        this.readiness = readiness;
        this.routing = routing;
        this.clock = clock;
    }

    public PlanCandidate find(Incident inc, String planId) {
        List<PlanCandidate> all = new ArrayList<>(inc.pool);
        all.addAll(inc.ranking);
        if (inc.backupAmbulanceFail != null) all.add(inc.backupAmbulanceFail);
        if (inc.backupHospitalDecline != null) all.add(inc.backupHospitalDecline);
        return all.stream().filter(c -> c.id.equals(planId)).findFirst().orElse(null);
    }

    public Map<String, Object> confirm(Incident inc, String planId, boolean force, String actor) {
        Map<String, Object> res = new LinkedHashMap<>();
        PlanCandidate plan = find(inc, planId);
        if (plan == null) { res.put("ok", false); res.put("reason", "Plan no longer exists — replan"); return res; }
        if (!inc.isOpen()) { res.put("ok", false); res.put("reason", "Incident closed"); return res; }
        Ambulance a = fleet.get(plan.ambulanceId);

        // ---- D7 hard guard: ambulance must be free or already ours
        boolean ours = inc.id.equals(a.incidentId);
        if (!ours && !a.isFree()) {
            world.doubleDispatchPrevented++;
            inc.log(clock.now(), "CONFIRM_REJECTED", actor, "Ambulance " + a.id + " is assigned to #" + a.incidentId + " (D7)");
            res.put("ok", false);
            res.put("reason", "Ambulance " + a.id + " is already dispatched to #" + a.incidentId);
            res.put("suggestion", suggestionFor(inc, a.id));
            return res;
        }
        // ---- pre-confirmation conflict check (soft, advisory)
        if (!force) {
            List<Conflict> cs = detector.detect(inc, plan, plan.rank, detector.registry()).stream()
                    .filter(c -> !c.severity().equals("INFO")).toList();
            if (!cs.isEmpty()) {
                res.put("ok", false);
                res.put("warning", true);
                res.put("conflicts", cs);
                res.put("suggestion", suggestionFor(inc, plan.ambulanceId));
                return res;
            }
        }
        apply(inc, plan, actor);
        res.put("ok", true);
        res.put("incident", inc.id);
        return res;
    }

    private JointSuggestion suggestionFor(Incident inc, String resourceId) {
        List<Incident> group = new ArrayList<>();
        group.add(inc);
        for (Incident o : world.openIncidents())
            if (o != inc && o.beforeDispatch() && !o.ranking.isEmpty()) group.add(o);
        JointSuggestion js = solver.solve(group.subList(0, Math.min(5, group.size())), resourceId);
        for (String id : js.incidentIds) world.suggestions.put(id, js);
        inc.log(clock.now(), "JOINT_ASSIGNMENT_SUGGESTED", "ResourceArbitrator", js.reason,
                Map.of("evaluated", js.combinationsEvaluated, "ms", js.solveMillis));
        return js;
    }

    private void apply(Incident inc, PlanCandidate plan, String actor) {
        double now = clock.now();
        boolean isSwitch = inc.active != null;
        PlanCandidate old = inc.active;
        Ambulance a = fleet.get(plan.ambulanceId);
        Hospital h = hospitals.get(plan.hospitalId);

        // release old ambulance if it changes
        if (old != null && !old.ambulanceId.equals(plan.ambulanceId)) {
            Ambulance oa = fleet.get(old.ambulanceId);
            if (inc.id.equals(oa.incidentId)) {
                oa.incidentId = null;
                if (oa.telemetryOk && oa.status != Ambulance.Status.OFFLINE) {
                    oa.status = Ambulance.Status.RETURNING;
                    fleet.driveTo(oa, oa.baseNode, "TO_BASE");
                }
            }
        }
        // cancel old hospital request if hospital changes
        if (old != null && !old.hospitalId.equals(plan.hospitalId) && inc.requestId != null) {
            HospitalRequest r = world.requests.get(inc.requestId);
            if (r != null && (r.status.equals("PENDING") || r.status.equals("ACCEPTED"))) r.status = "CANCELLED";
            inc.requestId = null;
        }

        // assign ambulance
        if (!inc.id.equals(a.incidentId) || a.status == Ambulance.Status.RETURNING || a.status == Ambulance.Status.AVAILABLE) {
            a.incidentId = inc.id;
            if (inc.state == Incident.State.TRANSPORTING) {
                a.status = Ambulance.Status.TRANSPORTING;
                fleet.driveTo(a, h.node, "TO_HOSPITAL");
            } else {
                a.status = Ambulance.Status.DISPATCHED;
                fleet.driveTo(a, inc.node, "TO_SCENE");
            }
        } else if (inc.state == Incident.State.TRANSPORTING && old != null && !old.hospitalId.equals(plan.hospitalId)) {
            fleet.driveTo(a, h.node, "TO_HOSPITAL"); // divert en route
        }

        // hospital request
        if (inc.requestId == null) {
            HospitalRequest r = new HospitalRequest();
            r.id = "REQ-" + inc.id + "-" + h.id + "-" + (long) now;
            r.incidentId = inc.id;
            r.hospitalId = h.id;
            r.capabilities = new ArrayList<>(inc.capabilities);
            r.sentAt = now;
            HospitalStats st = readiness.stats(h, inc.capabilities);
            r.reconfirmCt = st.reconfirmCt();
            double p = new BetaDistribution(rng, st.alpha(), st.beta()).sample() * st.pCap();
            r.simAccept = rng.nextDouble() < p;
            r.simRespondAt = rng.nextDouble() < Math.max(0.02, st.noResponseRate()) ? -1
                    : now + Math.max(20, st.medianResponseS() * Math.exp(rng.nextGaussian() * 0.5));
            world.requests.put(r.id, r);
            inc.requestId = r.id;
            inc.log(now, "HOSPITAL_REQUESTED", "System", "Request sent to " + h.name
                    + (r.reconfirmCt ? " (CT reconfirmation requested — declared status " + Math.round(st.declaredAgeMin()) + " min old)" : ""));
        }

        if (plan.geomToHospital == null) plan.geomToHospital = routing.route(inc.node, h.node).geometry();
        inc.active = plan;
        inc.reliabilityAtConfirm = plan.reliability;
        inc.currentReliability = plan.reliability;
        inc.etaAtConfirm = plan.etaP50;
        inc.projectedHandover = plan.etaP50;
        inc.disrupted = false;
        inc.disruptionReason = null;
        if (inc.beforeDispatch()) inc.state = Incident.State.DISPATCHED;
        world.suggestions.remove(inc.id);

        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("ambulance", a.id);
        ev.put("hospital", h.id);
        ev.put("reliability", Geo.round(plan.reliability, 3));
        ev.put("etaP50Min", Geo.round(plan.etaP50 / 60, 1));
        ev.put("u", Geo.round(inc.urgency, 2));
        ev.put("countdownRemainingS", Math.round(inc.target() - (now - inc.createdAt)));
        ev.put("fasterOption", plan.flags.contains("FASTER_OPTION"));
        inc.log(now, isSwitch ? "PLAN_SWITCHED" : "PLAN_CONFIRMED", actor,
                (isSwitch ? "Switched to " : "Dispatched ") + a.id + " → " + h.name, ev);
        planner.plan(inc, "CONFIRM");
    }
}
