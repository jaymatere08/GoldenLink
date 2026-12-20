package com.goldenlink.controller;

import com.goldenlink.repository.AlertRepository;
import com.goldenlink.repository.AmbulanceRepository;
import com.goldenlink.repository.HospitalRepository;
import com.goldenlink.repository.IncidentRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {
    private final IncidentRepository incidentRepository;
    private final AmbulanceRepository ambulanceRepository;
    private final HospitalRepository hospitalRepository;
    private final AlertRepository alertRepository;

    public DashboardController(IncidentRepository incidentRepository,
                               AmbulanceRepository ambulanceRepository,
                               HospitalRepository hospitalRepository,
                               AlertRepository alertRepository) {
        this.incidentRepository = incidentRepository;
        this.ambulanceRepository = ambulanceRepository;
        this.hospitalRepository = hospitalRepository;
        this.alertRepository = alertRepository;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        long openIncidents = incidentRepository.findAll().stream()
                .filter(i -> !"CLOSED".equals(i.getStatus()) && !"CANCELLED".equals(i.getStatus()))
                .count();
        long availableAmbulances = ambulanceRepository.findAll().stream()
                .filter(a -> "available".equalsIgnoreCase(a.getStatus()))
                .count();
        return Map.of(
                "openIncidents", openIncidents,
                "availableAmbulances", availableAmbulances,
                "totalHospitals", hospitalRepository.count(),
                "openAlerts", alertRepository.findByResolvedFalse().size()
        );
    }
}
