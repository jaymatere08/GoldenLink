package com.goldenlink.readiness;

import com.goldenlink.core.SimClock;
import com.goldenlink.hospital.Hospital;
import com.goldenlink.hospital.HospitalRegistry;
import jakarta.annotation.PostConstruct;
import org.apache.commons.math3.distribution.BetaDistribution;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Hospital Readiness Passport + Behavioural Readiness Score.
 *
 * For each (hospital, capability, time band) we build a Beta(α, β) posterior from the synthetic
 * 12-month request history with exponential recency weighting w = 0.5^(age/halfLife):
 *   α = 1 + m·p̄ + Σ w·[accepted]          (empirical-Bayes shrink to hospital-wide rate p̄, m = 8)
 *   β = 1 + m·(1−p̄) + Σ w·[declined] + 0.5·Σ w·[no response]
 * P_accept = α/(α+β); 90% credible interval from the Beta inverse CDF.
 * P_cap    = declared ? 0.55 + 0.45·exp(−ageMin/120) : 0.05     (declared-status freshness)
 * P_ready  = P_accept × Π P_cap(required caps)
 * Median response = recency-weighted median of response_seconds.
 * Live outcomes from the simulator are added through {@link #learn} (LearningService behaviour).
 */
@Service
public class ReadinessService {
    private static final Logger log = LoggerFactory.getLogger(ReadinessService.class);
    private static final double M_PRIOR = 8;

    @Value("${goldenlink.data-dir}")
    private String dataDir;
    @Value("${goldenlink.readiness.half-life-days}")
    private double halfLifeDays;

    private final HospitalRegistry hospitals;
    private final SimClock clock;

    /** key: hospital|cap|band -> [wAcc, wDec, wSilent, n] */
    private final Map<String, double[]> evidence = new HashMap<>();
    /** key: hospital -> [wAcc, wDec, wSilent, n] */
    private final Map<String, double[]> overall = new HashMap<>();
    /** key: hospital -> weighted response samples [seconds, weight] */
    private final Map<String, List<double[]>> responses = new HashMap<>();
    private final Map<String, Double> medianCache = new HashMap<>();
    private int historyRows;

    public ReadinessService(HospitalRegistry hospitals, SimClock clock) {
        this.hospitals = hospitals;
        this.clock = clock;
    }

    public static String band(double hour) {
        if (hour < 6) return "NIGHT";
        if (hour >= 18) return "EVENING";
        return "DAY";
    }

    @PostConstruct
    void load() throws Exception {
        List<String> lines = Files.readAllLines(Path.of(dataDir, "hospital_history.csv"), StandardCharsets.UTF_8);
        LocalDateTime ref = LocalDateTime.parse(lines.get(lines.size() - 1).split(",")[2]);
        for (String line : lines.subList(1, lines.size())) {
            String[] p = line.split(",", -1);
            String hid = p[1];
            double ageDays = Duration.between(LocalDateTime.parse(p[2]), ref).toHours() / 24.0;
            double w = Math.pow(0.5, ageDays / halfLifeDays);
            int hour = Integer.parseInt(p[3]);
            String cap = p[5], outcome = p[6];
            addEvidence(hid, cap, band(hour), outcome, w);
            if (!p[7].isEmpty()) responses.computeIfAbsent(hid, k -> new ArrayList<>()).add(new double[]{Double.parseDouble(p[7]), w});
            historyRows++;
        }
        log.info("Readiness: {} historic requests loaded (half-life {} d)", historyRows, halfLifeDays);
    }

    private void addEvidence(String hid, String cap, String band, String outcome, double w) {
        double[] e = evidence.computeIfAbsent(hid + "|" + cap + "|" + band, k -> new double[4]);
        double[] o = overall.computeIfAbsent(hid, k -> new double[4]);
        int idx = switch (outcome) { case "ACCEPTED" -> 0; case "DECLINED" -> 1; default -> 2; };
        e[idx] += w; e[3] += 1;
        o[idx] += w; o[3] += 1;
    }

    /** Learning loop: a live outcome counts as a fresh (weight 1) observation. */
    public synchronized void learn(String hid, String cap, String outcome, double responseSeconds) {
        addEvidence(hid, cap, band(clock.hourOfDay()), outcome, 1.0);
        if (responseSeconds > 0) responses.computeIfAbsent(hid, k -> new ArrayList<>()).add(new double[]{responseSeconds, 1.0});
        medianCache.remove(hid);
    }

    public int historyRows() { return historyRows; }

    public HospitalStats stats(Hospital h, List<String> requiredCaps) {
        return stats(h, requiredCaps, clock.hourOfDay(), (clock.now() - h.declaredUpdatedAt) / 60.0);
    }

    /** Same evidence for an explicit hour of day and declared-status age (used by the digital twin). */
    public synchronized HospitalStats stats(Hospital h, List<String> requiredCaps, double hour, double ageMin) {
        String band = band(hour);
        String cap = requiredCaps.isEmpty() ? "TRAUMA" : requiredCaps.get(0);
        double[] o = overall.getOrDefault(h.id, new double[4]);
        double pBar = (o[0] + 1) / (o[0] + o[1] + 0.5 * o[2] + 2);
        double[] e = evidence.getOrDefault(h.id + "|" + cap + "|" + band, new double[4]);
        double alpha = 1 + M_PRIOR * pBar + e[0];
        double beta = 1 + M_PRIOR * (1 - pBar) + e[1] + 0.5 * e[2];
        BetaDistribution bd = new BetaDistribution(alpha, beta);
        double pAccept = alpha / (alpha + beta);

        double pCap = 1;
        List<String> missing = new ArrayList<>();
        for (String c : requiredCaps) {
            if (!h.has(c)) { pCap *= 0.0; missing.add(c); continue; }
            pCap *= h.declaredOk(c) ? 0.55 + 0.45 * Math.exp(-ageMin / 120.0) : 0.05;
        }
        if (requiredCaps.isEmpty()) pCap = h.declared.values().stream().anyMatch(b -> b) ? 0.55 + 0.45 * Math.exp(-ageMin / 120.0) : 0.05;
        double nEff = alpha + beta;
        String confidence = nEff > 80 ? "HIGH" : nEff > 25 ? "MEDIUM" : "LOW";
        boolean reconfirmCt = requiredCaps.contains("CT") && ageMin > 60;
        double total = o[0] + o[1] + o[2];
        return new HospitalStats(h.id, cap, band, alpha, beta, pAccept,
                bd.inverseCumulativeProbability(0.05), bd.inverseCumulativeProbability(0.95),
                pCap, pAccept * pCap, medianResponse(h.id), total > 0 ? o[2] / total : 0,
                e[3], nEff, confidence, ageMin, reconfirmCt, missing);
    }

    private double medianResponse(String hid) {
        return medianCache.computeIfAbsent(hid, k -> {
            List<double[]> r = new ArrayList<>(responses.getOrDefault(k, List.of()));
            if (r.isEmpty()) return 180.0;
            r.sort(Comparator.comparingDouble(a -> a[0]));
            double tot = r.stream().mapToDouble(a -> a[1]).sum(), acc = 0;
            for (double[] a : r) { acc += a[1]; if (acc >= tot / 2) return a[0]; }
            return r.get(r.size() - 1)[0];
        });
    }

    /** Hour-of-day acceptance profile (for the hospital readiness chart). */
    public synchronized Map<String, Object> profile(Hospital h) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String b : List.of("NIGHT", "DAY", "EVENING")) {
            double acc = 0, dec = 0, sil = 0, n = 0;
            for (String c : h.capabilities) {
                double[] e = evidence.getOrDefault(h.id + "|" + c + "|" + b, new double[4]);
                acc += e[0]; dec += e[1]; sil += e[2]; n += e[3];
            }
            out.put(b, Map.of("pAccept", (acc + 1) / (acc + dec + sil + 2), "requests", n));
        }
        return out;
    }
}
