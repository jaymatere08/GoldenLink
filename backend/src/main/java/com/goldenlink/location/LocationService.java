package com.goldenlink.location;

import com.goldenlink.core.Geo;
import com.goldenlink.routing.RoadGraph;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Chainage Locator + GPS snap. Chainage "NH48 km 12.4" is linearly interpolated between the two
 * surrounding 1 km markers; GPS fixes are snapped to the nearest routable junction.
 */
@Service
public class LocationService {
    @Value("${goldenlink.data-dir}")
    private String dataDir;
    private final RoadGraph rg;
    private final Map<String, List<ChainageMarker>> corridors = new LinkedHashMap<>();

    public LocationService(RoadGraph rg) { this.rg = rg; }

    public record ChainageMarker(String corridor, String label, double km, double lat, double lon) {}

    public record LocationResult(double lat, double lon, int node, String source, double accuracyM,
                                 double snapDistanceM, String chainageLabel, List<String> flags) {}

    @PostConstruct
    void load() throws Exception {
        List<String> lines = Files.readAllLines(Path.of(dataDir, "chainage_markers.csv"), StandardCharsets.UTF_8);
        for (String line : lines.subList(1, lines.size())) {
            String[] p = line.split(",");
            ChainageMarker m = new ChainageMarker(p[0], p[1], Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]));
            corridors.computeIfAbsent(m.corridor(), k -> new ArrayList<>()).add(m);
        }
    }

    public Map<String, List<ChainageMarker>> corridors() { return corridors; }

    public double[] nodePos(int node) { return new double[]{rg.lat[node], rg.lon[node]}; }

    public LocationResult fromGps(double lat, double lon, double accuracyM) {
        int node = rg.nearestNode(lat, lon);
        double snap = rg.distanceToNode(node, lat, lon);
        List<String> flags = new ArrayList<>();
        if (accuracyM > 100) flags.add("LOW_GPS_ACCURACY");
        if (snap > 400) flags.add("FAR_FROM_MAIN_ROAD");
        String ch = nearestChainage(lat, lon);
        return new LocationResult(lat, lon, node, "GPS", Math.max(accuracyM, 15) + snap * 0.3, snap, ch, flags);
    }

    public LocationResult fromChainage(String corridor, double km) {
        List<ChainageMarker> ms = corridors.get(corridor);
        if (ms == null || ms.isEmpty()) throw new IllegalArgumentException("Unknown corridor " + corridor);
        double maxKm = ms.get(ms.size() - 1).km();
        double k = Math.max(0, Math.min(maxKm, km));
        ChainageMarker a = ms.get(0), b = ms.get(ms.size() - 1);
        for (int i = 0; i < ms.size() - 1; i++) {
            if (ms.get(i).km() <= k && ms.get(i + 1).km() >= k) { a = ms.get(i); b = ms.get(i + 1); break; }
        }
        double t = b.km() == a.km() ? 0 : (k - a.km()) / (b.km() - a.km());
        double lat = a.lat() + t * (b.lat() - a.lat());
        double lon = a.lon() + t * (b.lon() - a.lon());
        int node = rg.nearestNode(lat, lon);
        List<String> flags = new ArrayList<>();
        flags.add("CHAINAGE_INTERPOLATED");
        if (km != k) flags.add("CHAINAGE_CLAMPED");
        String label = String.format("%s km %.1f", corridor, k);
        return new LocationResult(lat, lon, node, "CHAINAGE", 150, rg.distanceToNode(node, lat, lon), label, flags);
    }

    private String nearestChainage(double lat, double lon) {
        String best = null; double bd = 600;
        for (var e : corridors.entrySet()) {
            for (ChainageMarker m : e.getValue()) {
                double d = Geo.haversine(lat, lon, m.lat(), m.lon());
                if (d < bd) { bd = d; best = String.format("%s ~km %.0f", e.getKey(), m.km()); }
            }
        }
        return best;
    }
}
