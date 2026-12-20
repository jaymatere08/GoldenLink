package com.goldenlink.controller;

import com.goldenlink.model.Alert;
import com.goldenlink.repository.AlertRepository;
import com.goldenlink.service.RescuePulseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/alerts")
public class AlertController {
    private final AlertRepository alertRepository;
    private final RescuePulseService rescuePulseService;

    public AlertController(AlertRepository alertRepository, RescuePulseService rescuePulseService) {
        this.alertRepository = alertRepository;
        this.rescuePulseService = rescuePulseService;
    }

    @GetMapping
    public List<Alert> listAlerts() {
        return alertRepository.findAllByOrderByResolvedAscCreatedAtDesc();
    }

    @PostMapping("/{id}/ack")
    public ResponseEntity<Alert> acknowledge(@PathVariable String id) {
        try { return ResponseEntity.ok(rescuePulseService.acknowledge(id)); }
        catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/{id}/resolve")
    public ResponseEntity<Alert> resolve(@PathVariable String id) {
        try { return ResponseEntity.ok(rescuePulseService.resolve(id)); }
        catch (IllegalArgumentException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/ack-all")
    public Map<String, Integer> acknowledgeAll() {
        return Map.of("acknowledged", rescuePulseService.acknowledgeAll());
    }
}
