package com.goldenlink.core;

import com.goldenlink.deconfliction.Conflict;
import com.goldenlink.deconfliction.JointSuggestion;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import com.goldenlink.pulse.Alert;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * In-memory world state (Phase 1–3). All mutation happens while holding this object's monitor,
 * which gives the atomic plan-switch / single-active-assignment (D7) guarantee in-process.
 * Phase 6 moves this to PostgreSQL rows with SELECT … FOR UPDATE.
 */
@Component
public class World {
    public final Map<String, Incident> incidents = new LinkedHashMap<>();
    public final Map<String, HospitalRequest> requests = new LinkedHashMap<>();
    public final Map<String, Alert> alerts = new LinkedHashMap<>();
    public final Set<String> reporterKeys = new HashSet<>();
    public List<Conflict> conflicts = new ArrayList<>();
    public final Map<String, JointSuggestion> suggestions = new LinkedHashMap<>();
    public boolean autoRespond = true;
    public int seq = 40;
    public int doubleDispatchPrevented = 0;

    public void reset() {
        incidents.clear();
        requests.clear();
        alerts.clear();
        reporterKeys.clear();
        conflicts = new ArrayList<>();
        suggestions.clear();
        seq = 40;
        doubleDispatchPrevented = 0;
    }

    public List<Incident> openIncidents() {
        return incidents.values().stream().filter(Incident::isOpen).toList();
    }
}
