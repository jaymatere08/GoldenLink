package com.goldenlink.hospital;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.goldenlink.routing.RoadGraph;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.*;

/** Loads the synthetic Pune hospital set (fictional names in real localities). */
@Component
public class HospitalRegistry {
    @Value("${goldenlink.data-dir}")
    private String dataDir;
    private final RoadGraph rg;
    private final Map<String, Hospital> byId = new LinkedHashMap<>();

    public HospitalRegistry(RoadGraph rg) { this.rg = rg; }

    @PostConstruct
    void load() throws Exception {
        for (JsonNode n : new ObjectMapper().readTree(new File(dataDir, "hospitals.json"))) {
            Hospital h = new Hospital();
            h.id = n.get("id").asText();
            h.name = n.get("name").asText();
            h.locality = n.get("locality").asText();
            h.level = n.get("level").asText();
            h.phone = n.get("phone").asText();
            h.lat = n.get("lat").asDouble();
            h.lon = n.get("lon").asDouble();
            h.beds = n.get("beds").asInt();
            h.simultaneousCapacity = n.get("simultaneousCapacity").asInt();
            h.capabilities = new ArrayList<>();
            n.get("capabilities").forEach(c -> h.capabilities.add(c.asText()));
            n.get("declared").fields().forEachRemaining(e -> h.declared.put(e.getKey(), e.getValue().asBoolean()));
            h.declaredUpdatedAt = -60.0 * n.get("declaredUpdatedMinutesAgo").asDouble();
            h.node = rg.nearestNode(h.lat, h.lon);
            byId.put(h.id, h);
        }
    }

    public Collection<Hospital> all() { return byId.values(); }
    public Hospital get(String id) { return byId.get(id); }
}
