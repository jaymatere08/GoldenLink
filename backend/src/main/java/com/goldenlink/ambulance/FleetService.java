package com.goldenlink.ambulance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.goldenlink.core.SimClock;
import com.goldenlink.routing.RoadGraph;
import com.goldenlink.routing.RouteResult;
import com.goldenlink.routing.RoutingService;
import jakarta.annotation.PostConstruct;
import org.apache.commons.math3.random.MersenneTwister;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.*;

/** Fleet registry + GPS fleet simulator (drives ambulances along real road geometry). */
@Service
public class FleetService {
    @Value("${goldenlink.data-dir}")
    private String dataDir;
    private final RoadGraph rg;
    private final RoutingService routing;
    private final SimClock clock;
    private final Map<String, Ambulance> byId = new LinkedHashMap<>();
    private final MersenneTwister rng = new MersenneTwister(4242);

    public FleetService(RoadGraph rg, RoutingService routing, SimClock clock) {
        this.rg = rg;
        this.routing = routing;
        this.clock = clock;
    }

    @PostConstruct
    void load() throws Exception {
        for (JsonNode n : new ObjectMapper().readTree(new File(dataDir, "ambulances.json"))) {
            Ambulance a = new Ambulance();
            a.id = n.get("id").asText();
            a.type = n.get("type").asText();
            a.base = n.get("base").asText();
            a.crew = n.get("crew").asText();
            a.reliability = n.get("reliability").asDouble();
            a.baseNode = rg.nearestNode(n.get("lat").asDouble(), n.get("lon").asDouble());
            a.node = a.baseNode;
            a.lat = a.baseLat = rg.lat[a.node];
            a.lon = a.baseLon = rg.lon[a.node];
            a.reportedLat = a.lat;
            a.reportedLon = a.lon;
            byId.put(a.id, a);
        }
    }

    public Collection<Ambulance> all() { return byId.values(); }
    public Ambulance get(String id) { return byId.get(id); }

    public void reset() {
        for (Ambulance a : byId.values()) {
            a.status = Ambulance.Status.AVAILABLE;
            a.incidentId = null;
            a.telemetryOk = true;
            a.node = a.baseNode;
            a.lat = a.reportedLat = a.baseLat;
            a.lon = a.reportedLon = a.baseLon;
            a.routePts = null;
            a.dwellUntil = -1;
            a.gpsMode = false;
            a.lastTelemetryAt = clock.now();
        }
    }

    /** Start driving to a node. Hidden speed factor ~ LogNormal(0, 0.18): some trips run late. */
    public void driveTo(Ambulance a, int dest, String kind) {
        RouteResult r = routing.route(a.node, dest);
        double cong = routing.congestion(clock.hourOfDay());
        a.routePts = r.geometry();
        a.routeCum = Arrays.stream(r.cumFreeSec()).map(x -> x * cong).toArray();
        a.routeEdges = r.edges();
        a.routeTotal = r.freeFlowSeconds() * cong;
        a.progress = 0;
        a.routeStartedAt = clock.now();
        a.routeKind = kind;
        a.speedFactor = Math.exp(rng.nextGaussian() * 0.18 - 0.03);
    }

    /** Advance one ambulance by dt simulated seconds. Returns true when it reached its destination. */
    public boolean move(Ambulance a, double dt) {
        double now = clock.now();
        if (a.gpsMode) {
            // device-driven: fresh while the phone keeps reporting in real time (sim speed independent)
            if (System.currentTimeMillis() - a.lastTelemetryWall < 20_000) a.lastTelemetryAt = now;
            return false;
        }
        if (a.telemetryOk) {
            a.lastTelemetryAt = now;
        }
        if (a.routePts == null || !a.telemetryOk) return false;
        a.progress = Math.min(a.routeTotal, a.progress + dt * a.speedFactor);
        int i = Arrays.binarySearch(a.routeCum, a.progress);
        if (i < 0) i = -i - 2;
        i = Math.max(0, Math.min(a.routePts.size() - 1, i));
        double[] p = a.routePts.get(i);
        if (i < a.routePts.size() - 1) {
            double[] q = a.routePts.get(i + 1);
            double span = a.routeCum[i + 1] - a.routeCum[i];
            double t = span <= 0 ? 0 : (a.progress - a.routeCum[i]) / span;
            a.lat = p[0] + t * (q[0] - p[0]);
            a.lon = p[1] + t * (q[1] - p[1]);
        } else {
            a.lat = p[0];
            a.lon = p[1];
        }
        a.reportedLat = a.lat;
        a.reportedLon = a.lon;
        if (a.progress >= a.routeTotal - 1e-6) {
            a.node = rg.nearestNode(a.lat, a.lon);
            a.routePts = null;
            return true;
        }
        // keep a routable "current node" for replanning (nearest point of the route ahead)
        if (((int) a.progress) % 15 == 0) a.node = rg.nearestNode(a.lat, a.lon);
        return false;
    }

    /** Remaining route geometry from the current position (for map drawing). */
    public List<double[]> remainingGeometry(Ambulance a) {
        if (a.routePts == null) return List.of();
        int i = Arrays.binarySearch(a.routeCum, a.progress);
        if (i < 0) i = -i - 2;
        i = Math.max(0, i);
        List<double[]> out = new ArrayList<>();
        out.add(new double[]{a.lat, a.lon});
        out.addAll(a.routePts.subList(Math.min(i + 1, a.routePts.size()), a.routePts.size()));
        return out;
    }

    public int snapNode(double lat, double lon) { return rg.nearestNode(lat, lon); }

    /** Index of the route point closest to a position (for GPS-driven progress). */
    public int nearestRouteIndex(Ambulance a, double lat, double lon) {
        int best = 0; double bd = Double.MAX_VALUE;
        for (int i = 0; i < a.routePts.size(); i++) {
            double[] p = a.routePts.get(i);
            double d = (p[0] - lat) * (p[0] - lat) + (p[1] - lon) * (p[1] - lon);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    public double sampleDwell() {
        return 360 * Math.exp(rng.nextGaussian() * 0.3);
    }
}
