package com.goldenlink.routing;

import java.util.List;

/**
 * A route: free-flow seconds, metres, geometry, and per-point cumulative seconds (for driving the fleet).
 */
public record RouteResult(double freeFlowSeconds, double meters, List<double[]> geometry, double[] cumFreeSec,
                          List<Integer> edges) {
    public static RouteResult empty(double lat, double lon) {
        return new RouteResult(0, 0, List.of(new double[]{lat, lon}), new double[]{0}, List.of());
    }
}
