package com.goldenlink.pulse;

import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.deconfliction.Conflict;
import com.goldenlink.goldenhour.GoldenHourService;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * RescuePulse — stateless rule evaluation each tick; alerts open, escalate, and auto-resolve when
 * the condition clears. R7 and R9 thresholds are scaled by the Golden-Hour urgency multiplier u.
 */
@Service
public class RescuePulseEngine {
    private final World world;
    private final FleetService fleet;
    private final HospitalRegistry hospitals;
    private final GoldenHourService golden;
    private final SimClock clock;
    private Set<String> raised = new HashSet<>();

    public RescuePulseEngine(World world, FleetService fleet, HospitalRegistry hospitals, GoldenHourService golden, SimClock clock) {
        this.world = world;
        this.fleet = fleet;
        this.hospitals = hospitals;
        this.golden = golden;
        this.clock = clock;
    }

    private void raise(String key, String rule, String sev, String inc, String title, String msg, String action) {
        raised.add(key);
        double now = clock.now();
        Alert a = world.alerts.get(key);
        if (a == null || a.status.equals("RESOLVED")) {
            world.alerts.put(key, new Alert(key, rule, sev, inc, title, msg, action, now));
            Incident i = inc == null ? null : world.incidents.get(inc);
            if (i != null) i.log(now, "ALERT_" + rule, "RescuePulse", sev + ": " + title);
        } else {
            if (!a.severity.equals(sev) && sev.equals("CRITICAL")) {
                a.severity = sev;
                Incident i = inc == null ? null : world.incidents.get(inc);
                if (i != null) i.log(now, "ALERT_ESCALATED", "RescuePulse", rule + " → CRITICAL: " + title);
            }
            a.message = msg;
            a.title = title;
            a.updatedAt = now;
        }
    }

    public void evaluate(List<Conflict> conflicts) {
        raised = new HashSet<>();
        double now = clock.now();
        for (Incident inc : world.openIncidents()) {
            boolean live = inc.state.ordinal() < Incident.State.HANDOVER.ordinal();
            // R2 not dispatched
            if (inc.beforeDispatch()) {
                double waiting = now - inc.createdAt;
                if (waiting > 120)
                    raise("R2-" + inc.id, "R2", waiting > 300 ? "CRITICAL" : "WARNING", inc.id,
                            "No ambulance dispatched", "Waiting " + Math.round(waiting / 60) + " min since report",
                            inc.ranking.isEmpty() ? "No viable plan — widen the search / call neighbouring district" : "Confirm the top-ranked plan");
            }
            // R1 telemetry stale
            if (inc.active != null && inc.inTransit()) {
                Ambulance a = fleet.get(inc.active.ambulanceId);
                if (inc.id.equals(a.incidentId)) {
                    double age = now - a.lastTelemetryAt;
                    if (age > 60)
                        raise("R1-" + inc.id + "-" + a.id, "R1", age > 150 ? "CRITICAL" : "WARNING", inc.id,
                                "Telemetry stale · " + a.id, "No position from " + a.id + " for " + Math.round(age) + " s",
                                "Call the crew. If unreachable, confirm unavailable → switch to contingency");
                }
            }
            // R4 hospital silent / R5 declined
            HospitalRequest r = inc.requestId == null ? null : world.requests.get(inc.requestId);
            if (r != null && live) {
                String hn = hospitals.get(r.hospitalId).name;
                double age = now - r.sentAt;
                if (r.status.equals("PENDING") && age > 180)
                    raise("R4-" + r.id, "R4", age > 300 ? "CRITICAL" : "WARNING", inc.id, "Hospital silent · " + hn,
                            "No response for " + Math.round(age / 60) + " min", "Phone the hospital or switch to the hospital-decline contingency");
                if (r.status.equals("DECLINED") && inc.active != null && inc.active.hospitalId.equals(r.hospitalId))
                    raise("R5-" + r.id, "R5", "CRITICAL", inc.id, "Hospital declined · " + hn,
                            "Request declined — patient has no confirmed destination", "Switch to the hospital-decline contingency now");
            }
            if (inc.active != null && inc.inTransit() && !inc.disrupted) {
                double u = inc.urgency;
                // R7 ETA drift
                double drift = inc.projectedHandover - inc.etaAtConfirm;
                double remainingAtConfirm = Math.max(60, inc.etaAtConfirm - (inc.active.etaP50 - inc.active.legToSceneS - inc.active.dwellS - inc.active.legToHospitalS));
                double thr = Math.min(golden.etaDriftPct(u) * remainingAtConfirm, golden.etaDriftSeconds(u));
                if (drift > thr)
                    raise("R7-" + inc.id, "R7", "WARNING", inc.id, String.format("ETA drift +%.1f min", drift / 60),
                            String.format("Projected handover slipped beyond tolerance (%.1f min at u=%.1f×)", thr / 60, u),
                            "Review faster alternatives");
                // R9 reliability drop
                double drop = inc.reliabilityAtConfirm - inc.currentReliability;
                double rthr = golden.reliabilityDropThreshold(u);
                if (drop > rthr)
                    raise("R9-" + inc.id, "R9", drop > 2 * rthr ? "CRITICAL" : "WARNING", inc.id,
                            String.format("Reliability −%.0f%%", drop * 100),
                            String.format("Plan reliability %.2f → %.2f (threshold %.0f%% at u=%.1f×)", inc.reliabilityAtConfirm, inc.currentReliability, rthr * 100, u),
                            "Replan and compare contingencies");
            }
            // R13–R15 Golden hour
            if (live) {
                double f = inc.fractionRemaining;
                if (f <= 0)
                    raise("R15-" + inc.id, "R15", "CRITICAL", inc.id, "Golden-hour target exceeded",
                            "Fastest arrival is now the priority — plans re-ranked by ETA", "Escalate to supervisor");
                else if (f < 0.1)
                    raise("R14-" + inc.id, "R14", "CRITICAL", inc.id, "Golden hour 10% remaining",
                            "Prioritise fastest arrival", "Consider a wider candidate radius");
                else if (f < 0.3)
                    raise("R13-" + inc.id, "R13", "WARNING", inc.id, "Golden hour 30% remaining",
                            String.format("Thresholds tightened (u = %.1f×); urgency auto-replan every 60 s", inc.urgency),
                            "Review FASTER OPTION alternatives");
            }
            // R1 for an ambulance confirmed unavailable is resolved by the plan switch (disrupted)
            if (inc.disrupted)
                raise("DIS-" + inc.id, "R0", "CRITICAL", inc.id, "Plan disrupted", inc.disruptionReason, "Confirm the contingency plan");
        }

        // R16 resource contention
        Map<String, List<String>> primaryAmb = new HashMap<>();
        for (Incident inc : world.openIncidents())
            if (inc.beforeDispatch() && !inc.ranking.isEmpty())
                primaryAmb.computeIfAbsent(inc.ranking.get(0).ambulanceId, k -> new ArrayList<>()).add(inc.id);
        for (var e : primaryAmb.entrySet())
            if (e.getValue().size() > 1)
                raise("R16-" + e.getKey(), "R16", "WARNING", e.getValue().get(0), "Ambulance contention · " + e.getKey(),
                        "#" + String.join(", #", e.getValue()) + " all rank " + e.getKey() + " first", "Review the joint assignment suggestion");
        for (Conflict c : conflicts)
            if (c.severity().equals("CRITICAL") && c.planRank() == 1 && c.type().equals("AMBULANCE_CONTENTION"))
                raise("R16-" + c.resourceId(), "R16", "CRITICAL", c.incidentId(), "Ambulance contention · " + c.resourceId(), c.message(),
                        "Accept the suggested swap");

        // R17 hospital overload
        Map<String, List<HospitalRequest>> byHosp = new HashMap<>();
        for (HospitalRequest r : world.requests.values()) {
            Incident i = world.incidents.get(r.incidentId);
            if (i != null && i.isOpen() && i.state.ordinal() < Incident.State.HANDOVER.ordinal()
                    && (r.status.equals("PENDING") || r.status.equals("ACCEPTED") || r.status.equals("DECLINED")))
                byHosp.computeIfAbsent(r.hospitalId, k -> new ArrayList<>()).add(r);
        }
        for (var e : byHosp.entrySet()) {
            List<HospitalRequest> rs = e.getValue();
            long open = rs.stream().filter(r -> !r.status.equals("DECLINED")).count();
            boolean declinedOne = rs.stream().anyMatch(r -> r.status.equals("DECLINED"));
            boolean pending = rs.stream().anyMatch(r -> r.status.equals("PENDING"));
            if (open >= 2 || (declinedOne && pending && rs.size() >= 2))
                raise("R17-" + e.getKey(), "R17", declinedOne && pending ? "CRITICAL" : "WARNING", rs.get(0).incidentId,
                        "Hospital overload risk · " + hospitals.get(e.getKey()).name,
                        rs.size() + " concurrent requests (#" + String.join(", #", rs.stream().map(r -> r.incidentId).distinct().toList()) + ")",
                        "Diversify hospital targets");
        }

        // auto-resolve
        for (Alert a : world.alerts.values())
            if (!a.status.equals("RESOLVED") && !raised.contains(a.key)) {
                a.status = "RESOLVED";
                a.resolvedAt = now;
            }
    }
}
