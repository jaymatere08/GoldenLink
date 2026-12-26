package com.goldenlink.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.core.Geo;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.hospital.Hospital;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import com.goldenlink.pulse.Alert;
import com.goldenlink.readiness.HospitalStats;
import com.goldenlink.readiness.ReadinessService;
import com.goldenlink.routing.RoutingService;
import org.springframework.stereotype.Service;

import java.util.*;

/** Builds the world snapshot pushed on /topic/world and served on GET /api/world. Caller holds the World lock. */
@Service
public class SnapshotService {
    private final World world;
    private final SimClock clock;
    private final FleetService fleet;
    private final HospitalRegistry hospitals;
    private final ReadinessService readiness;
    private final RoutingService routing;
    private final ObjectMapper mapper;

    public SnapshotService(World world, SimClock clock, FleetService fleet, HospitalRegistry hospitals,
                           ReadinessService readiness, RoutingService routing, ObjectMapper mapper) {
        this.world = world;
        this.clock = clock;
        this.fleet = fleet;
        this.hospitals = hospitals;
        this.readiness = readiness;
        this.routing = routing;
        this.mapper = mapper;
    }

    public String json() {
        try {
            return mapper.writeValueAsString(build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public Map<String, Object> build() {
        double now = clock.now();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("clock", Map.of("t", now, "label", clock.clockLabel(), "speed", clock.speed(), "paused", clock.paused(),
                "hour", Geo.round(clock.hourOfDay(), 2), "congestion", routing.congestion(clock.hourOfDay()),
                "band", ReadinessService.band(clock.hourOfDay())));
        out.put("autoRespond", world.autoRespond);

        List<Map<String, Object>> ambs = new ArrayList<>();
        for (Ambulance a : fleet.all()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.id);
            m.put("type", a.type);
            m.put("base", a.base);
            m.put("crew", a.crew);
            m.put("status", a.status);
            m.put("lat", a.telemetryOk ? a.lat : a.reportedLat);
            m.put("lon", a.telemetryOk ? a.lon : a.reportedLon);
            m.put("incidentId", a.incidentId);
            m.put("telemetryOk", a.telemetryOk);
            m.put("gpsMode", a.gpsMode);
            m.put("baseLat", a.baseLat);
            m.put("baseLon", a.baseLon);
            m.put("telemetryAgeS", Math.round(now - a.lastTelemetryAt));
            m.put("reliability", a.reliability);
            if (a.routePts != null) {
                m.put("routeKind", a.routeKind);
                m.put("etaS", Math.round(a.estimatedRemaining(now)));
                m.put("route", fleet.remainingGeometry(a));
            }
            ambs.add(m);
        }
        out.put("ambulances", ambs);

        List<Map<String, Object>> hs = new ArrayList<>();
        for (Hospital h : hospitals.all()) {
            HospitalStats st = readiness.stats(h, List.of("TRAUMA"));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", h.id);
            m.put("name", h.name);
            m.put("locality", h.locality);
            m.put("lat", h.lat);
            m.put("lon", h.lon);
            m.put("level", h.level);
            m.put("beds", h.beds);
            m.put("capacity", h.simultaneousCapacity);
            m.put("capabilities", h.capabilities);
            m.put("declared", h.declared);
            m.put("declaredAgeMin", Math.round((now - h.declaredUpdatedAt) / 60));
            m.put("pAccept", Geo.round(st.pAccept(), 3));
            m.put("ci", List.of(Geo.round(st.ci05(), 3), Geo.round(st.ci95(), 3)));
            m.put("alpha", Geo.round(st.alpha(), 1));
            m.put("beta", Geo.round(st.beta(), 1));
            m.put("pCap", Geo.round(st.pCap(), 3));
            m.put("pReady", Geo.round(st.pReady(), 3));
            m.put("medianResponseS", Math.round(st.medianResponseS()));
            m.put("confidence", st.confidence());
            m.put("profile", readiness.profile(h));
            m.put("activeCases", world.requests.values().stream().filter(r -> r.hospitalId.equals(h.id)
                    && (r.status.equals("ACCEPTED") || r.status.equals("PENDING"))
                    && world.incidents.get(r.incidentId).state.ordinal() < Incident.State.HANDOVER.ordinal()).count());
            hs.add(m);
        }
        out.put("hospitals", hs);

        List<Map<String, Object>> reqs = new ArrayList<>();
        for (HospitalRequest r : world.requests.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.id);
            m.put("incidentId", r.incidentId);
            m.put("hospitalId", r.hospitalId);
            m.put("status", r.status);
            m.put("capabilities", r.capabilities);
            m.put("sentAt", r.sentAt);
            m.put("respondedAt", r.respondedAt);
            m.put("respondedBy", r.respondedBy);
            m.put("reconfirmCt", r.reconfirmCt);
            reqs.add(m);
        }
        out.put("requests", reqs);

        List<Incident> incs = new ArrayList<>(world.incidents.values());
        Collections.reverse(incs);
        out.put("incidents", incs);
        List<Alert> alerts = new ArrayList<>(world.alerts.values());
        alerts.sort(Comparator.comparing((Alert a) -> a.status.equals("RESOLVED")).thenComparing(a -> -a.updatedAt));
        out.put("alerts", alerts.subList(0, Math.min(60, alerts.size())));
        out.put("conflicts", world.conflicts);
        out.put("suggestions", world.suggestions);
        out.put("closures", routing.closedSegments());

        long handed = world.incidents.values().stream().filter(i -> i.goldenMet != null).count();
        long met = world.incidents.values().stream().filter(i -> Boolean.TRUE.equals(i.goldenMet)).count();
        long busy = fleet.all().stream().filter(a -> a.incidentId != null).count();
        out.put("metrics", Map.of(
                "open", world.openIncidents().size(),
                "handovers", handed,
                "goldenHourMetRate", handed == 0 ? -1 : (double) met / handed,
                "doubleDispatchPrevented", world.doubleDispatchPrevented,
                "urgencyReplans", world.incidents.values().stream().mapToInt(i -> i.urgencyReplans).sum(),
                "eventReplans", world.incidents.values().stream().mapToInt(i -> i.eventReplans).sum(),
                "fleetBusy", busy,
                "fleetSize", fleet.all().size(),
                "historyRows", readiness.historyRows()));
        return out;
    }
}
