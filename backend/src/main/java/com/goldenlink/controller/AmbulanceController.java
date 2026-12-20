package com.goldenlink.controller;

import com.goldenlink.model.Ambulance;
import com.goldenlink.repository.AmbulanceRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ambulances")
public class AmbulanceController {
    private final AmbulanceRepository ambulanceRepository;

    public AmbulanceController(AmbulanceRepository ambulanceRepository) {
        this.ambulanceRepository = ambulanceRepository;
    }

    @GetMapping
    public List<Ambulance> listAmbulances() {
        return ambulanceRepository.findAll();
    }

    @PostMapping("/{id}/gps")
    public ResponseEntity<Ambulance> updateGps(@PathVariable String id, @RequestBody Map<String, Double> fix) {
        return ambulanceRepository.findById(id).map(a -> {
            if (fix.containsKey("latitude")) a.setLatitude(fix.get("latitude"));
            if (fix.containsKey("longitude")) a.setLongitude(fix.get("longitude"));
            a.setLastGpsAt(Instant.now());
            return ResponseEntity.ok(ambulanceRepository.save(a));
        }).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<Ambulance> updateStatus(@PathVariable String id, @RequestBody Map<String, String> body) {
        return ambulanceRepository.findById(id).map(a -> {
            if (body.containsKey("status")) a.setStatus(body.get("status"));
            return ResponseEntity.ok(ambulanceRepository.save(a));
        }).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
