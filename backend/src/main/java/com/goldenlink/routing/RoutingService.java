package com.goldenlink.routing;

import com.goldenlink.core.Geo;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Routing core over the JGraphT-loaded Pune graph. Single-source Dijkstra trees (compact arrays) are cached per (node, direction, closure version):
 *  - forward tree from a scene gives scene → every hospital
 *  - reverse tree to a scene gives every ambulance → scene
 * Times returned in "real" seconds = free-flow × Pune time-of-day congestion factor.
 */
@Service
public class RoutingService {
    private final RoadGraph rg;
    private final Set<Integer> closed = new HashSet<>();
    private int closureVersion = 0;
    /** Compressed adjacency (forward and reverse) over edge ids, built once from the graph. */
    private final int[] fStart, fEdge, rStart, rEdge;

    /** One shortest-path tree: seconds per node + the edge that reached it (−1 at the root / unreachable). */
    private record Tree(double[] dist, int[] via) {}

    /** ~1 MB per tree on the 85k-junction Pune graph; boxed JGraphT trees were ~10 MB each. */
    private final Map<String, Tree> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Tree> e) { return size() > maxTrees; }
    };

    /** LRU capacity (goldenlink.routing.cache-trees); lower it on small hosts. */
    private final int maxTrees;

    public RoutingService(RoadGraph rg, @org.springframework.beans.factory.annotation.Value("${goldenlink.routing.cache-trees:160}") int maxTrees) {
        this.rg = rg;
        this.maxTrees = maxTrees;
        int n = rg.nodeCount(), m = rg.eFrom.length;
        fStart = new int[n + 1]; rStart = new int[n + 1];
        for (int e = 0; e < m; e++) { fStart[rg.eFrom[e] + 1]++; rStart[rg.eTo[e] + 1]++; }
        for (int i = 0; i < n; i++) { fStart[i + 1] += fStart[i]; rStart[i + 1] += rStart[i]; }
        fEdge = new int[m]; rEdge = new int[m];
        int[] fp = Arrays.copyOf(fStart, n), rp = Arrays.copyOf(rStart, n);
        for (int e = 0; e < m; e++) { fEdge[fp[rg.eFrom[e]]++] = e; rEdge[rp[rg.eTo[e]]++] = e; }
    }

    /** Pune congestion multiplier for an ambulance under siren, by hour of day (traffic yields partially). */
    public double congestion(double hour) {
        if (hour >= 9 && hour < 11.5) return 1.30;
        if (hour >= 17.5 && hour < 21) return 1.38;
        if (hour >= 6 && hour < 22) return 1.10;
        return 0.90;
    }

    private double weight(int e) { return closed.contains(e) ? rg.eFreeSec[e] * 8 : rg.eFreeSec[e]; }

    private synchronized Tree tree(int root, boolean forward) {
        String key = (forward ? "F" : "R") + root + "@" + closureVersion;
        Tree t = cache.get(key);
        if (t == null) { t = dijkstra(root, forward); cache.put(key, t); }
        return t;
    }

    /** Binary-heap Dijkstra with lazy deletion over primitive arrays. */
    private Tree dijkstra(int root, boolean forward) {
        int n = rg.nodeCount();
        double[] dist = new double[n];
        int[] via = new int[n];
        Arrays.fill(dist, Double.POSITIVE_INFINITY);
        Arrays.fill(via, -1);
        int[] start = forward ? fStart : rStart, adj = forward ? fEdge : rEdge;
        int cap = 1 << 16, size = 0;
        double[] hk = new double[cap]; int[] hv = new int[cap];
        dist[root] = 0; hk[0] = 0; hv[0] = root; size = 1;
        while (size > 0) {
            double d = hk[0]; int u = hv[0];
            size--;
            if (size > 0) {                                     // pop: move last to top, sift down
                double k = hk[size]; int v = hv[size]; int i = 0;
                while (true) {
                    int c = 2 * i + 1; if (c >= size) break;
                    if (c + 1 < size && hk[c + 1] < hk[c]) c++;
                    if (hk[c] >= k) break;
                    hk[i] = hk[c]; hv[i] = hv[c]; i = c;
                }
                hk[i] = k; hv[i] = v;
            }
            if (d > dist[u]) continue;
            for (int j = start[u]; j < start[u + 1]; j++) {
                int e = adj[j];
                int w = forward ? rg.eTo[e] : rg.eFrom[e];
                double nd = d + weight(e);
                if (nd < dist[w]) {
                    dist[w] = nd; via[w] = e;
                    if (size == cap) { cap <<= 1; hk = Arrays.copyOf(hk, cap); hv = Arrays.copyOf(hv, cap); }
                    int i = size++;                             // push: sift up
                    while (i > 0) {
                        int pnt = (i - 1) / 2;
                        if (hk[pnt] <= nd) break;
                        hk[i] = hk[pnt]; hv[i] = hv[pnt]; i = pnt;
                    }
                    hk[i] = nd; hv[i] = w;
                }
            }
        }
        return new Tree(dist, via);
    }

    /** Free-flow seconds from a → b. */
    public double freeSeconds(int a, int b) {
        if (a == b) return 0;
        return tree(a, true).dist[b];
    }

    /** Free-flow seconds from every node → scene, via reverse tree (one Dijkstra per scene). */
    public double freeSecondsTo(int from, int scene) {
        if (from == scene) return 0;
        return tree(scene, false).dist[from];
    }

    public RouteResult route(int a, int b) {
        if (a == b) return RouteResult.empty(rg.lat[a], rg.lon[a]);
        Tree t = tree(a, true);
        if (Double.isInfinite(t.dist[b])) return RouteResult.empty(rg.lat[a], rg.lon[a]);
        List<Integer> edges = new ArrayList<>();
        for (int v = b; v != a; v = rg.eFrom[t.via[v]]) edges.add(t.via[v]);
        Collections.reverse(edges);
        return build(edges);
    }

    /** Route a → scene using the scene's reverse tree (cheap when many origins share one scene). */
    public RouteResult routeTo(int from, int scene) {
        if (from == scene) return RouteResult.empty(rg.lat[from], rg.lon[from]);
        Tree t = tree(scene, false);
        if (Double.isInfinite(t.dist[from])) return RouteResult.empty(rg.lat[from], rg.lon[from]);
        List<Integer> edges = new ArrayList<>();
        for (int v = from; v != scene; v = rg.eTo[t.via[v]]) edges.add(t.via[v]);
        return build(edges);
    }

    private RouteResult build(List<Integer> edges) {
        List<double[]> pts = new ArrayList<>();
        List<Double> cum = new ArrayList<>();
        double t = 0, meters = 0;
        for (int e : edges) {
            double[] g = rg.eGeom[e];
            double w = weight(e);
            double len = Math.max(0.1, rg.eLen[e]);
            for (int k = 0; k < g.length; k += 2) {
                if (k == 0 && !pts.isEmpty()) continue;
                if (pts.isEmpty()) { pts.add(new double[]{g[0], g[1]}); cum.add(0.0); continue; }
                double[] prev = pts.get(pts.size() - 1);
                double d = Geo.haversine(prev[0], prev[1], g[k], g[k + 1]);
                t += w * (d / len);
                meters += d;
                pts.add(new double[]{g[k], g[k + 1]});
                cum.add(t);
            }
        }
        double[] c = new double[cum.size()];
        for (int i = 0; i < c.length; i++) c[i] = cum.get(i);
        return new RouteResult(t, meters, pts, c, edges);
    }

    /** Road closure: edges whose midpoint is within radius get an 8× penalty (effectively avoided). */
    public synchronized int closeAround(double la, double lo, double radiusM) {
        int count = 0;
        for (int e = 0; e < rg.eFrom.length; e++) {
            double[] g = rg.eGeom[e];
            int mid = (g.length / 4) * 2;
            if (Geo.haversine(g[mid], g[mid + 1], la, lo) <= radiusM && closed.add(e)) {
                count++;
            }
        }
        if (count > 0) { closureVersion++; cache.clear(); }
        return count;
    }

    public synchronized void openAll() {
        closed.clear();
        closureVersion++;
        cache.clear();
    }

    public synchronized List<double[]> closedSegments() {
        List<double[]> out = new ArrayList<>();
        for (int e : closed) {
            double[] g = rg.eGeom[e];
            out.add(new double[]{g[0], g[1], g[g.length - 2], g[g.length - 1]});
        }
        return out;
    }
}
