package com.goldenlink.incident;

import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.goldenhour.UrgencyProfile;
import com.goldenlink.location.LocationService;
import com.goldenlink.location.LocationService.LocationResult;
import com.goldenlink.planner.PlannerService;
import org.springframework.stereotype.Service;

import java.util.*;

/** Incident lifecycle: report (S1–S3), claim/verify (S4), replan, closure (S13). */
@Service
public class IncidentService {
    private final World world;
    private final LocationService location;
    private final PlannerService planner;
    private final FleetService fleet;
    private final SimClock clock;

    public IncidentService(World world, LocationService location, PlannerService planner, FleetService fleet, SimClock clock) {
        this.world = world;
        this.location = location;
        this.planner = planner;
        this.fleet = fleet;
        this.clock = clock;
    }

    public record ReportRequest(Double lat, Double lon, Double accuracyM, String corridor, Double km,
                                String description, Integer victims, String reporterKey, Double queuedSeconds,
                                String profile, List<String> capabilities) {}

    public Incident report(ReportRequest r) {
        if (r.reporterKey() != null && !world.reporterKeys.add(r.reporterKey())) {
            return world.incidents.values().stream().filter(i -> r.reporterKey().equals(i.reporterKey)).findFirst().orElse(null);
        }
        LocationResult loc = r.corridor() != null && r.km() != null
                ? location.fromChainage(r.corridor(), r.km())
                : location.fromGps(r.lat(), r.lon(), r.accuracyM() == null ? 25 : r.accuracyM());
        Incident inc = new Incident();
        inc.seq = ++world.seq;
        inc.id = String.format("GL-%04d", inc.seq);
        double now = clock.now();
        inc.createdAt = now;
        inc.description = r.description() == null ? "Road traffic collision" : r.description();
        inc.victims = r.victims() == null ? 1 : r.victims();
        inc.reporterKey = r.reporterKey();
        inc.lat = loc.lat();
        inc.lon = loc.lon();
        inc.node = loc.node();
        double[] road = location.nodePos(loc.node());
        inc.roadLat = road[0]; inc.roadLon = road[1];
        inc.accuracyM = loc.accuracyM();
        inc.snapDistanceM = loc.snapDistanceM();
        inc.locationSource = loc.source();
        inc.chainageLabel = loc.chainageLabel();
        inc.locationFlags = loc.flags();
        if (r.profile() != null) inc.profile = UrgencyProfile.valueOf(r.profile());
        if (r.capabilities() != null && !r.capabilities().isEmpty()) inc.capabilities = new ArrayList<>(r.capabilities());
        world.incidents.put(inc.id, inc);
        if (r.queuedSeconds() != null && r.queuedSeconds() > 0)
            inc.log(now, "REPORT_QUEUED_OFFLINE", "Reporter PWA", "Captured offline " + Math.round(r.queuedSeconds()) + " s before delivery (idempotency key " + r.reporterKey() + ")");
        inc.log(now, "REPORTED", "Reporter", inc.description + " · " + inc.victims + " victim(s)");
        inc.log(now, "LOCATED", "ChainageLocator", (loc.source().equals("CHAINAGE") ? loc.chainageLabel() : "GPS fix")
                + " · ±" + Math.round(loc.accuracyM()) + " m · snapped " + Math.round(loc.snapDistanceM()) + " m to road");
        planner.plan(inc, "PROVISIONAL");
        inc.log(now, "GOLDEN_HOUR_STARTED", "System", inc.profile.name() + " countdown " + inc.profile.targetSeconds / 60 + ":00");
        if (!inc.ranking.isEmpty()) {
            var p = inc.ranking.get(0);
            inc.log(now, "PLAN_PROVISIONAL", "Planner", p.ambulanceId + " + " + p.hospitalName + String.format(" · reliability %.2f", p.reliability));
        }
        return inc;
    }

    public Incident get(String id) {
        Incident inc = world.incidents.get(id);
        if (inc == null) throw new NoSuchElementException("Unknown incident " + id);
        return inc;
    }

    public Incident claim(String id, String operator) {
        Incident inc = get(id);
        if (inc.operator != null && !inc.operator.equals(operator))
            throw new IllegalStateException("Already claimed by " + inc.operator);
        inc.operator = operator;
        if (inc.state == Incident.State.REPORTED) inc.state = Incident.State.CLAIMED;
        inc.log(clock.now(), "CLAIMED", operator, "Incident claimed");
        return inc;
    }

    public Incident verify(String id, String operator, String profile, List<String> caps, Integer victims) {
        Incident inc = get(id);
        if (inc.operator == null) claim(id, operator);
        UrgencyProfile old = inc.profile;
        inc.profile = UrgencyProfile.valueOf(profile);
        if (caps != null && !caps.isEmpty()) inc.capabilities = new ArrayList<>(caps);
        if (victims != null) inc.victims = victims;
        if (inc.beforeDispatch()) inc.state = Incident.State.VERIFIED;
        inc.log(clock.now(), "VERIFIED", operator, "Urgency " + inc.profile.name() + " · needs " + String.join(", ", inc.capabilities));
        if (old != inc.profile)
            inc.log(clock.now(), "GOLDEN_HOUR_PROFILE", operator, "Countdown target " + old.targetSeconds / 60 + " → " + inc.profile.targetSeconds / 60 + " min");
        inc.r13Fired = inc.r14Fired = false;
        inc.eventReplans++;
        planner.plan(inc, "VERIFIED");
        return inc;
    }

    public Incident replan(String id, String actor) {
        Incident inc = get(id);
        inc.eventReplans++;
        planner.plan(inc, "MANUAL");
        inc.log(clock.now(), "REPLANNED", actor, "Manual replan · " + inc.ranking.size() + " options");
        return inc;
    }

    public Incident close(String id, String actor) {
        Incident inc = get(id);
        release(inc);
        inc.state = Incident.State.CLOSED;
        inc.closedAt = clock.now();
        world.suggestions.remove(inc.id);
        inc.log(clock.now(), "CLOSED", actor, "Incident closed · all resource claims released");
        return inc;
    }

    private void release(Incident inc) {
        if (inc.active == null) return;
        Ambulance a = fleet.get(inc.active.ambulanceId);
        if (inc.id.equals(a.incidentId)) {
            a.incidentId = null;
            if (a.telemetryOk && a.status != Ambulance.Status.OFFLINE && a.status != Ambulance.Status.RETURNING) {
                a.status = Ambulance.Status.RETURNING;
                fleet.driveTo(a, a.baseNode, "TO_BASE");
            }
        }
    }

    /** Operator confirms a silent ambulance is unavailable → plan disrupted → contingency ready. */
    public Incident ambulanceUnavailable(String ambId, String actor) {
        Ambulance a = fleet.get(ambId);
        a.status = Ambulance.Status.OFFLINE;
        a.routePts = null;
        String incId = a.incidentId;
        a.incidentId = null;
        if (incId == null) return null;
        Incident inc = get(incId);
        inc.disrupted = true;
        inc.disruptionReason = "Ambulance " + ambId + " unavailable";
        if (inc.state == Incident.State.ON_SCENE || inc.state == Incident.State.TRANSPORTING) {
            // patient is with the broken-down unit: pick-up point moves to its last known position
            inc.node = a.node;
            inc.lat = a.reportedLat;
            inc.lon = a.reportedLon;
            double[] road = location.nodePos(a.node);
            inc.roadLat = road[0]; inc.roadLon = road[1];
            inc.snapDistanceM = 0;
            inc.state = Incident.State.VERIFIED;
        }
        inc.log(clock.now(), "PLAN_DISRUPTED", actor, "Ambulance " + ambId + " confirmed unavailable · claim released");
        inc.eventReplans++;
        planner.plan(inc, "DISRUPTED");
        return inc;
    }
}
