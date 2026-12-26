package com.goldenlink.sim;

import com.goldenlink.ambulance.FleetService;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.incident.Incident;
import com.goldenlink.incident.IncidentService;
import com.goldenlink.routing.RoutingService;
import org.springframework.stereotype.Service;

import java.util.*;

/** Seeded demo scenarios for the Pune control room (spec §6–7). */
@Service
public class ScenarioService {
    private final World world;
    private final IncidentService incidents;
    private final FleetService fleet;
    private final RoutingService routing;
    private final SimClock clock;

    public ScenarioService(World world, IncidentService incidents, FleetService fleet, RoutingService routing, SimClock clock) {
        this.world = world;
        this.incidents = incidents;
        this.fleet = fleet;
        this.routing = routing;
        this.clock = clock;
    }

    public Map<String, Object> run(String name) {
        switch (name) {
            case "reset" -> reset();
            case "demo" -> {
                reset();
                incidents.report(new IncidentService.ReportRequest(null, null, null, "NH48", 14.2,
                        "Car vs truck, driver trapped — Katraj–Dehu Road Bypass near Warje", 2,
                        UUID.randomUUID().toString(), 70.0, null, null));
            }
            case "pileup" -> {
                reset();
                Incident a = incidents.report(new IncidentService.ReportRequest(null, null, null, "NH48", 16.0,
                        "Multi-vehicle collision, bus involved — NH48 bypass near Chandani Chowk", 4,
                        UUID.randomUUID().toString(), null, null, null));
                incidents.verify(a.id, "Operator 1", "GOLDEN_60", List.of("TRAUMA", "CT"), 4);
                Incident b = incidents.report(new IncidentService.ReportRequest(null, null, null, "NH48", 18.5,
                        "Two-wheeler skid, rider conscious — 2.5 km ahead of pile-up", 1,
                        UUID.randomUUID().toString(), null, null, null));
                incidents.claim(b.id, "Operator 2");
                Incident c = incidents.report(new IncidentService.ReportRequest(null, null, null, "NH48", 13.0,
                        "Pedestrian struck, not breathing — CPR in progress", 1,
                        UUID.randomUUID().toString(), null, null, null));
                incidents.verify(c.id, "Operator 3", "PLATINUM_10", List.of("TRAUMA"), 1);
            }
            case "single-solapur" -> {
                reset();
                incidents.report(new IncidentService.ReportRequest(null, null, null, "NH65", 6.0,
                        "Tanker overturned on Solapur Road near Hadapsar", 3,
                        UUID.randomUUID().toString(), null, null, null));
            }
            default -> throw new IllegalArgumentException("Unknown scenario " + name);
        }
        return Map.of("ok", true, "scenario", name, "incidents", world.incidents.keySet());
    }

    private void reset() {
        world.reset();
        fleet.reset();
        routing.openAll();
    }
}
