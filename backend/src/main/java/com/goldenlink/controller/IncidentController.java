package com.goldenlink.controller;

import com.goldenlink.model.DispatchPlan;
import com.goldenlink.model.Incident;
import com.goldenlink.repository.DispatchPlanRepository;
import com.goldenlink.repository.IncidentRepository;
import com.goldenlink.service.CoordinationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {
    private final IncidentRepository incidentRepository;
    private final DispatchPlanRepository planRepository;
    private final CoordinationService coordinationService;

    public IncidentController(IncidentRepository incidentRepository,
                              DispatchPlanRepository planRepository,
                              CoordinationService coordinationService) {
        this.incidentRepository = incidentRepository;
        this.planRepository = planRepository;
        this.coordinationService = coordinationService;
    }

    @GetMapping
    public List<Incident> listIncidents() {
        return incidentRepository.findAllByOrderByCreatedAtDesc();
    }

    @GetMapping("/{id}/plans")
    public List<DispatchPlan> listPlans(@PathVariable String id) {
        return planRepository.findByIncidentIdOrderByScoreDesc(id);
    }

    @PostMapping
    public Incident createIncident(@RequestBody Incident incident) {
        return coordinationService.createIncident(incident);
    }

    @PostMapping("/{id}/verify")
    public ResponseEntity<Incident> verifyIncident(@PathVariable String id, @RequestParam(required = false) String operator) {
        try { return ResponseEntity.ok(coordinationService.verifyIncident(id, operator)); }
        catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/{id}/plan")
    public ResponseEntity<List<DispatchPlan>> planIncident(@PathVariable String id) {
        try { return ResponseEntity.ok(coordinationService.planIncident(id)); }
        catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/{id}/confirm-plan")
    public ResponseEntity<Incident> confirmPlan(@PathVariable String id, @RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(coordinationService.confirmPlan(id, body.get("ambulanceId"), body.get("hospitalId")));
        } catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/{id}/hospital-response")
    public ResponseEntity<Incident> hospitalResponse(@PathVariable String id, @RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(coordinationService.recordHospitalResponse(
                    id, body.get("hospitalId"), body.get("state"), body.get("reason")));
        } catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/{id}/switch-backup")
    public ResponseEntity<Incident> switchBackup(@PathVariable String id, @RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(coordinationService.switchBackup(id, body.get("ambulanceId"), body.get("hospitalId")));
        } catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/{id}/handover")
    public ResponseEntity<Incident> handover(@PathVariable String id) {
        try { return ResponseEntity.ok(coordinationService.completeHandover(id)); }
        catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/{id}/close")
    public ResponseEntity<Incident> closeIncident(@PathVariable String id) {
        try { return ResponseEntity.ok(coordinationService.closeIncident(id)); }
        catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }
}
