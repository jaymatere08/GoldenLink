package com.goldenlink.service;

import com.goldenlink.model.Ambulance;
import com.goldenlink.model.DispatchPlan;
import com.goldenlink.model.Incident;
import com.goldenlink.model.TimelineEvent;
import com.goldenlink.repository.AmbulanceRepository;
import com.goldenlink.repository.IncidentRepository;
import com.goldenlink.repository.TimelineEventRepository;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class CoordinationService {
    private final IncidentRepository incidentRepository;
    private final AmbulanceRepository ambulanceRepository;
    private final TimelineEventRepository timelineRepository;
    private final RescueGraphService rescueGraphService;
    private final RescuePulseService rescuePulseService;
    private final LiveEventService liveEventService;
    private final AtomicInteger counter = new AtomicInteger(100);

    public CoordinationService(IncidentRepository incidentRepository,
                               AmbulanceRepository ambulanceRepository,
                               TimelineEventRepository timelineRepository,
                               RescueGraphService rescueGraphService,
                               RescuePulseService rescuePulseService,
                               LiveEventService liveEventService) {
        this.incidentRepository = incidentRepository;
        this.ambulanceRepository = ambulanceRepository;
        this.timelineRepository = timelineRepository;
        this.rescueGraphService = rescueGraphService;
        this.rescuePulseService = rescuePulseService;
        this.liveEventService = liveEventService;
    }

    public Incident createIncident(Incident incoming) {
        if (incoming.getId() == null || incoming.getId().isBlank()) {
            incoming.setId("INC-" + counter.incrementAndGet());
        }
        incoming.setStatus("REPORTED");
        incoming.setCreatedAt(Instant.now());
        Incident saved = incidentRepository.save(incoming);
        timelineRepository.save(new TimelineEvent(
                saved.getId(), "reporter",
                "Report received (" + saved.getVictims() + " victim(s), unconscious: " + saved.getUnconscious() + ")."
        ));
        liveEventService.broadcast("incident", Map.of("id", saved.getId(), "status", saved.getStatus()));
        return saved;
    }

    public Incident verifyIncident(String id, String operatorName) {
        Incident inc = requireIncident(id);
        inc.setStatus("VERIFIED");
        inc.setClaimedBy(operatorName == null || operatorName.isBlank() ? "Operator (demo)" : operatorName);
        Incident saved = incidentRepository.save(inc);
        timelineRepository.save(new TimelineEvent(id, "operator", "Claimed and verified by " + inc.getClaimedBy()));
        liveEventService.broadcast("incident", Map.of("id", id, "status", "VERIFIED"));
        return saved;
    }

    public List<DispatchPlan> planIncident(String id) {
        Incident inc = requireIncident(id);
        List<DispatchPlan> plans = rescueGraphService.generatePlans(inc);
        inc.setStatus("PLANNED");
        incidentRepository.save(inc);
        timelineRepository.save(new TimelineEvent(id, "system", "RescueGraph ranked " + plans.size() + " candidate plan(s)."));
        liveEventService.broadcast("incident", Map.of("id", id, "status", "PLANNED"));
        return plans;
    }

    public Incident confirmPlan(String id, String ambulanceId, String hospitalId) {
        Incident inc = requireIncident(id);
        inc.setAssignedAmbulanceId(ambulanceId);
        inc.setAssignedHospitalId(hospitalId);
        inc.setStatus("CONFIRMED");
        incidentRepository.save(inc);
        ambulanceRepository.findById(ambulanceId).ifPresent(a -> {
            a.setStatus("assigned");
            a.setAssignedIncidentId(id);
            ambulanceRepository.save(a);
        });
        timelineRepository.save(new TimelineEvent(id, "operator", "Confirmed plan " + ambulanceId + " -> " + hospitalId));
        liveEventService.broadcast("incident", Map.of("id", id, "status", "CONFIRMED"));
        return inc;
    }

    public Incident recordHospitalResponse(String id, String hospitalId, String state, String reason) {
        Incident inc = requireIncident(id);
        timelineRepository.save(new TimelineEvent(id, "hospital", hospitalId + " " + state.toUpperCase() + (reason != null && !reason.isBlank() ? " (" + reason + ")" : "")));
        if ("declined".equalsIgnoreCase(state)) {
            rescuePulseService.raise(id, "Decline", "critical", hospitalId + " declined", reason, "Review backup plan and approve switch.");
        }
        liveEventService.broadcast("hospital_response", Map.of("id", id, "hospitalId", hospitalId, "state", state));
        return inc;
    }

    public Incident switchBackup(String id, String ambulanceId, String hospitalId) {
        Incident inc = requireIncident(id);
        inc.setAssignedAmbulanceId(ambulanceId);
        inc.setAssignedHospitalId(hospitalId);
        inc.setStatus("DISPATCHED");
        incidentRepository.save(inc);
        timelineRepository.save(new TimelineEvent(id, "operator", "Switched to backup " + ambulanceId + " -> " + hospitalId));
        liveEventService.broadcast("incident", Map.of("id", id, "status", "DISPATCHED"));
        return inc;
    }

    public Incident completeHandover(String id) {
        Incident inc = requireIncident(id);
        inc.setStatus("HANDED_OVER");
        incidentRepository.save(inc);
        timelineRepository.save(new TimelineEvent(id, "system", "Two-party handover confirmed."));
        liveEventService.broadcast("incident", Map.of("id", id, "status", "HANDED_OVER"));
        return inc;
    }

    public Incident closeIncident(String id) {
        Incident inc = requireIncident(id);
        inc.setStatus("CLOSED");
        if (inc.getAssignedAmbulanceId() != null) {
            ambulanceRepository.findById(inc.getAssignedAmbulanceId()).ifPresent((Ambulance a) -> {
                a.setStatus("available");
                a.setAssignedIncidentId(null);
                ambulanceRepository.save(a);
            });
        }
        Incident saved = incidentRepository.save(inc);
        timelineRepository.save(new TimelineEvent(id, "operator", "Incident closed"));
        liveEventService.broadcast("incident", Map.of("id", id, "status", "CLOSED"));
        return saved;
    }

    private Incident requireIncident(String id) {
        return incidentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Incident not found: " + id));
    }
}
