package com.goldenlink.controller;

import com.goldenlink.model.Hospital;
import com.goldenlink.model.HospitalTrustScore;
import com.goldenlink.repository.HospitalRepository;
import com.goldenlink.repository.HospitalTrustScoreRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/hospitals")
public class HospitalController {
    private final HospitalRepository hospitalRepository;
    private final HospitalTrustScoreRepository trustScoreRepository;

    public HospitalController(HospitalRepository hospitalRepository,
                              HospitalTrustScoreRepository trustScoreRepository) {
        this.hospitalRepository = hospitalRepository;
        this.trustScoreRepository = trustScoreRepository;
    }

    @GetMapping
    public List<Hospital> listHospitals() {
        return hospitalRepository.findAll();
    }

    @GetMapping("/trust-scores")
    public List<HospitalTrustScore> listTrustScores() {
        return trustScoreRepository.findAllByOrderByTrustScoreDesc();
    }

    @GetMapping("/{id}/trust-score")
    public ResponseEntity<HospitalTrustScore> getTrustScore(@PathVariable String id) {
        return trustScoreRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}/readiness")
    public ResponseEntity<Hospital> updateReadiness(@PathVariable String id, @RequestBody Map<String, Boolean> caps) {
        return hospitalRepository.findById(id).map(h -> {
            if (caps.containsKey("trauma")) h.setTraumaReady(Boolean.TRUE.equals(caps.get("trauma")));
            if (caps.containsKey("ct")) h.setCtReady(Boolean.TRUE.equals(caps.get("ct")));
            if (caps.containsKey("blood")) h.setBloodBankReady(Boolean.TRUE.equals(caps.get("blood")));
            if (caps.containsKey("neuro")) h.setNeuroReady(Boolean.TRUE.equals(caps.get("neuro")));
            if (caps.containsKey("icu")) h.setIcuReady(Boolean.TRUE.equals(caps.get("icu")));
            h.setLastConfirmedAt(Instant.now());
            return ResponseEntity.ok(hospitalRepository.save(h));
        }).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
