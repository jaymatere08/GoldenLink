package com.goldenlink.goldenhour;

import org.springframework.stereotype.Service;

/**
 * Golden-Hour Countdown maths (spec §4.3).
 *  u = 1.0                                   if f > 0.6
 *  u = 1.0 + 1.5·(0.6 − f)/0.3               if 0.3 < f ≤ 0.6   (1.0 → 2.5)
 *  u = 2.5 + 2.5·(0.3 − f)/0.3, capped 5.0   if f ≤ 0.3         (2.5 → 5.0)
 * Thresholds: R9 reliability drop 15%/u, R7 ETA drift 20%/u or 3 min/u.
 * Scoring weights follow the spec table: ETA weight 0.3 at u=1, 0.5 at u=2.5, 0.7 at u=5.
 */
@Service
public class GoldenHourService {
    public static final double BASE_RELIABILITY_DROP = 0.15;
    public static final double BASE_ETA_DRIFT_PCT = 0.20;
    public static final double BASE_ETA_DRIFT_S = 180;

    public double fractionRemaining(double elapsed, double target) {
        return (target - elapsed) / target;
    }

    public double urgency(double f) {
        if (f > 0.6) return 1.0;
        if (f > 0.3) return 1.0 + 1.5 * (0.6 - f) / 0.3;
        return Math.min(5.0, 2.5 + 2.5 * (0.3 - f) / 0.3);
    }

    public double etaWeight(double u) {
        if (u <= 2.5) return 0.3 + 0.2 * (u - 1.0) / 1.5;
        return Math.min(0.7, 0.5 + 0.2 * (u - 2.5) / 2.5);
    }

    public String zone(double f) {
        if (f <= 0.1) return "FLASH";
        if (f < 0.3) return "RED";
        if (f <= 0.6) return "AMBER";
        return "GREEN";
    }

    public double reliabilityDropThreshold(double u) { return BASE_RELIABILITY_DROP / u; }
    public double etaDriftPct(double u) { return BASE_ETA_DRIFT_PCT / u; }
    public double etaDriftSeconds(double u) { return BASE_ETA_DRIFT_S / u; }
}
