package com.goldenlink.service;

import com.goldenlink.model.Ambulance;
import com.goldenlink.model.DispatchPlan;
import com.goldenlink.model.Hospital;
import com.goldenlink.model.HospitalTrustScore;
import com.goldenlink.model.Incident;
import com.goldenlink.repository.AmbulanceRepository;
import com.goldenlink.repository.DispatchPlanRepository;
import com.goldenlink.repository.HospitalRepository;
import com.goldenlink.repository.HospitalTrustScoreRepository;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Server-side RescueGraph planner combining ETA, capabilities, and hospital trust scores. */
@Service
public class RescueGraphService {
    private final AmbulanceRepository ambulanceRepository;
    private final HospitalRepository hospitalRepository;
    private final HospitalTrustScoreRepository trustScoreRepository;
    private final DispatchPlanRepository planRepository;

    public RescueGraphService(AmbulanceRepository ambulanceRepository,
                              HospitalRepository hospitalRepository,
                              HospitalTrustScoreRepository trustScoreRepository,
                              DispatchPlanRepository planRepository) {
        this.ambulanceRepository = ambulanceRepository;
        this.hospitalRepository = hospitalRepository;
        this.trustScoreRepository = trustScoreRepository;
        this.planRepository = planRepository;
    }

    public List<DispatchPlan> generatePlans(Incident inc) {
        List<Ambulance> ambs = ambulanceRepository.findAll().stream()
                .filter(a -> "available".equalsIgnoreCase(a.getStatus()))
                .toList();
        List<Hospital> hospitals = hospitalRepository.findAll();

        List<DispatchPlan> candidates = new ArrayList<>();
        for (Ambulance a : ambs) {
            for (Hospital h : hospitals) {
                double tScene = etaMin(a.getLatitude(), a.getLongitude(), inc.getLatitude(), inc.getLongitude(), inc.getHighwayCode() != null);
                double tHosp = etaMin(inc.getLatitude(), inc.getLongitude(), h.getLatitude(), h.getLongitude(), inc.getHighwayCode() != null);
                double trust = trustScoreRepository.findById(h.getId())
                        .map(HospitalTrustScore::getTrustScore)
                        .orElse(70.0);

                double capScore = capabilityMatch(inc, h);
                double etaScore = clamp01(1.0 - (tScene + tHosp) / 45.0);
                double score = Math.round((40.0 * etaScore + 35.0 * capScore + 25.0 * (trust / 100.0)) * 10.0) / 10.0;

                DispatchPlan p = new DispatchPlan();
                p.setId("P-" + UUID.randomUUID().toString().substring(0, 6));
                p.setIncidentId(inc.getId());
                p.setAmbulanceId(a.getId());
                p.setHospitalId(h.getId());
                p.setEtaSceneMin(round1(tScene));
                p.setEtaHospitalMin(round1(tHosp));
                p.setTrustScore(trust);
                p.setScore(score);
                p.setRole("proposed");
                p.setCreatedAt(Instant.now());
                candidates.add(p);
            }
        }

        candidates.sort(Comparator.comparingDouble(DispatchPlan::getScore).reversed());
        List<DispatchPlan> top = candidates.stream().limit(3).toList();
        return planRepository.saveAll(top);
    }

    private double capabilityMatch(Incident inc, Hospital h) {
        int needed = 1;
        int matched = h.isTraumaReady() ? 1 : 0;
        if ("yes".equalsIgnoreCase(inc.getUnconscious())) {
            needed += 2;
            if (h.isCtReady()) matched++;
            if (h.isIcuReady()) matched++;
        }
        if (inc.getVictims() >= 2) {
            needed++;
            if (h.isBloodBankReady()) matched++;
        }
        return (double) matched / needed;
    }

    private double etaMin(double lat1, double lon1, double lat2, double lon2, boolean highway) {
        double km = haversineKm(lat1, lon1, lat2, lon2) * 1.3;
        return (km / (highway ? 50.0 : 30.0)) * 60.0;
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    private double clamp01(double v) { return Math.max(0.0, Math.min(1.0, v)); }
    private double round1(double v) { return Math.round(v * 10.0) / 10.0; }
}
