package com.goldenlink.ambulance;

import java.util.List;

public class Ambulance {
    public enum Status { AVAILABLE, DISPATCHED, ON_SCENE, TRANSPORTING, AT_HOSPITAL, RETURNING, OFFLINE }

    public String id, type, base, crew;
    public double reliability;
    public double lat, lon, baseLat, baseLon;
    public int node, baseNode;
    public Status status = Status.AVAILABLE;
    public String incidentId;

    /** Telemetry: when false the unit has gone silent (breakdown) — it stops moving and stops reporting. */
    public boolean telemetryOk = true;
    /** Real device GPS is driving this unit (crew app shares location); the simulator stands aside. */
    public boolean gpsMode;
    public transient long lastTelemetryWall;
    public double gpsAccuracyM;
    public double lastTelemetryAt;
    public double reportedLat, reportedLon;

    // Active route (driven by the simulator)
    public List<double[]> routePts;
    public double[] routeCum;      // planned seconds at each point (free-flow × congestion)
    public List<Integer> routeEdges;
    public double routeTotal, progress, routeStartedAt;
    /** Hidden truth: actual/planned speed ratio for this trip (log-normal). */
    public transient double speedFactor = 1;
    public String routeKind;       // TO_SCENE, TO_HOSPITAL, TO_BASE
    public double dwellUntil = -1;

    public boolean isFree() {
        return telemetryOk && (status == Status.AVAILABLE || status == Status.RETURNING);
    }

    /** System's estimate of remaining seconds, using observed pace (not the hidden speed factor). */
    public double estimatedRemaining(double now) {
        if (routePts == null) return 0;
        double remaining = routeTotal - progress;
        double elapsed = now - routeStartedAt;
        if (elapsed > 30 && progress > 1) {
            double observed = Math.max(0.4, Math.min(2.5, progress / elapsed));
            return remaining / observed;
        }
        return remaining;
    }
}
