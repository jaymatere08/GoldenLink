package com.goldenlink.routing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.goldenlink.core.Geo;
import jakarta.annotation.PostConstruct;
import org.jgrapht.graph.DirectedWeightedPseudograph;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;

/**
 * Real Pune road network (OpenStreetMap, ODbL) loaded into a JGraphT directed weighted pseudograph.
 * Vertices are junction indices, edges are Integer edge indices; weight = free-flow seconds.
 */
@Component
public class RoadGraph {
    private static final Logger log = LoggerFactory.getLogger(RoadGraph.class);

    @Value("${goldenlink.data-dir}")
    private String dataDir;

    public double[] lat, lon;
    public int[] eFrom, eTo, eCls, eName;
    public double[] eLen, eFreeSec;
    public double[][] eGeom;
    public String[] names, classes;
    public double[] classSpeedKmh;
    public DirectedWeightedPseudograph<Integer, Integer> graph;
    /** Ambulances under siren run ~30% faster than general traffic free-flow. */
    public static final double EMERGENCY_FACTOR = 1.3;

    @PostConstruct
    void load() throws Exception {
        JsonNode root = new ObjectMapper().readTree(new File(dataDir, "pune_graph.json"));
        JsonNode cls = root.get("classes"), spd = root.get("speedKmh"), nm = root.get("names");
        classes = new String[cls.size()];
        classSpeedKmh = new double[cls.size()];
        for (int i = 0; i < cls.size(); i++) { classes[i] = cls.get(i).asText(); classSpeedKmh[i] = spd.get(i).asDouble(); }
        names = new String[nm.size()];
        for (int i = 0; i < nm.size(); i++) names[i] = nm.get(i).asText();

        JsonNode nodes = root.get("nodes");
        int n = nodes.size();
        lat = new double[n]; lon = new double[n];
        graph = new DirectedWeightedPseudograph<>(Integer.class);
        for (int i = 0; i < n; i++) {
            lat[i] = nodes.get(i).get(0).asDouble();
            lon[i] = nodes.get(i).get(1).asDouble();
            graph.addVertex(i);
        }
        JsonNode edges = root.get("edges");
        int m = edges.size();
        eFrom = new int[m]; eTo = new int[m]; eCls = new int[m]; eName = new int[m];
        eLen = new double[m]; eFreeSec = new double[m]; eGeom = new double[m][];
        for (int i = 0; i < m; i++) {
            JsonNode e = edges.get(i);
            eFrom[i] = e.get(0).asInt(); eTo[i] = e.get(1).asInt();
            eLen[i] = e.get(2).asDouble(); eCls[i] = e.get(3).asInt(); eName[i] = e.get(4).asInt();
            JsonNode g = e.get(5);
            double[] flat = new double[g.size()];
            for (int k = 0; k < flat.length; k++) flat[k] = g.get(k).asDouble();
            eGeom[i] = flat;
            eFreeSec[i] = eLen[i] / (classSpeedKmh[eCls[i]] * EMERGENCY_FACTOR / 3.6);
            Integer edge = i;
            graph.addEdge(eFrom[i], eTo[i], edge);
            graph.setEdgeWeight(edge, eFreeSec[i]);
        }
        log.info("Pune road graph loaded: {} junctions, {} directed edges", n, m);
    }

    public int nodeCount() { return lat.length; }

    /** Nearest junction by linear scan (85k nodes, ~0.2 ms). PostGIS KNN replaces this in Phase 6. */
    public int nearestNode(double la, double lo) {
        int best = 0; double bd = Double.MAX_VALUE;
        double cos = Math.cos(Math.toRadians(la));
        for (int i = 0; i < lat.length; i++) {
            double dy = lat[i] - la, dx = (lon[i] - lo) * cos;
            double d = dy * dy + dx * dx;
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    public double distanceToNode(int node, double la, double lo) {
        return Geo.haversine(lat[node], lon[node], la, lo);
    }
}
