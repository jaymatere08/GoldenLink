package com.goldenlink.planner;

import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.core.Geo;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.goldenhour.GoldenHourService;
import com.goldenlink.hospital.Hospital;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import com.goldenlink.readiness.HospitalStats;
import com.goldenlink.readiness.ReadinessService;
import com.goldenlink.routing.RoutingService;
import org.apache.commons.math3.distribution.BetaDistribution;
import org.apache.commons.math3.random.MersenneTwister;
import org.apache.commons.math3.random.RandomGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Plan Reliability Engine (S5–S8).
 *
 * For each candidate (ambulance, hospital) pair, a seeded Monte Carlo (Commons Math MersenneTwister,
 * common random numbers across pairs) samples:
 *   leg to scene   ~ T₁ · LogNormal(−σ²/2, σ = 0.22)
 *   scene dwell    ~ D  · LogNormal(−σ²/2, σ = 0.30)
 *   leg to hospital~ T₂ · LogNormal(−σ²/2, σ = 0.22)
 *   ambulance ok   ~ Bernoulli(r_amb)
 *   hospital ok    ~ Bernoulli(p · P_cap),  p ~ Beta(α, β)   (Behavioural Readiness Score)
 * reliability = P(ok_amb ∧ ok_hosp ∧ handover ≤ max(target, 40 min))
 * pGoldenMet  = P(ok_amb ∧ ok_hosp ∧ handover ≤ profile target)
 * score       = w_rel · reliability + w_eta · (min ETA₉₀ / ETA₉₀),   w_eta = f(u) from Golden-Hour.
 */
@Service
public class PlannerService {
    private final RoutingService routing;
    private final ReadinessService readiness;
    private final FleetService fleet;
    private final HospitalRegistry hospitals;
    private final SimClock clock;
    private final GoldenHourService golden;
    private final World world;

    @Value("${goldenlink.planner.samples}")
    private int samples;
    @Value("${goldenlink.planner.reliability-target-s}")
    private double reliabilityTarget;

    public PlannerService(RoutingService routing, ReadinessService readiness, FleetService fleet,
                          HospitalRegistry hospitals, SimClock clock, GoldenHourService golden, World world) {
        this.routing = routing;
        this.readiness = readiness;
        this.fleet = fleet;
        this.hospitals = hospitals;
        this.clock = clock;
        this.golden = golden;
        this.world = world;
    }

    // ------------------------------------------------------------------ candidate generation
    private List<Ambulance> candidateAmbulances(Incident inc) {
        Ambulance current = inc.active != null ? fleet.get(inc.active.ambulanceId) : null;
        if (inc.state == Incident.State.ON_SCENE || inc.state == Incident.State.TRANSPORTING
                || inc.state == Incident.State.AT_HOSPITAL) {
            return current != null && current.telemetryOk ? List.of(current) : List.of();
        }
        List<Ambulance> free = new ArrayList<>(fleet.all().stream().filter(Ambulance::isFree).toList());
        free.sort(Comparator.comparingDouble(a -> routing.freeSecondsTo(a.node, inc.node)));
        List<Ambulance> out = new ArrayList<>(free.subList(0, Math.min(6, free.size())));
        if (current != null && current.telemetryOk && current.status != Ambulance.Status.OFFLINE && !out.contains(current))
            out.add(0, current);
        return out;
    }

    private List<Hospital> candidateHospitals(Incident inc) {
        List<Hospital> capable = new ArrayList<>(hospitals.all().stream()
                .filter(h -> inc.capabilities.stream().allMatch(h::has)).toList());
        if (capable.size() < 3) {
            for (Hospital h : hospitals.all()) if (h.has("TRAUMA") && !capable.contains(h)) capable.add(h);
        }
        int from = inc.state == Incident.State.TRANSPORTING && inc.active != null
                ? fleet.get(inc.active.ambulanceId).node : inc.node;
        capable.sort(Comparator.comparingDouble(h -> routing.freeSeconds(from, h.node)));
        List<Hospital> out = new ArrayList<>(capable.subList(0, Math.min(7, capable.size())));
        if (inc.active != null) {
            Hospital cur = hospitals.get(inc.active.hospitalId);
            if (!out.contains(cur)) out.add(0, cur);
        }
        return out;
    }

    // ------------------------------------------------------------------ evaluation
    public PlanCandidate evaluate(Incident inc, Ambulance a, Hospital h, long seed) {
        double now = clock.now();
        double elapsed = now - inc.createdAt;
        double cong = routing.congestion(clock.hourOfDay());
        boolean isCurrentAmb = inc.active != null && a.id.equals(inc.active.ambulanceId) && inc.id.equals(a.incidentId);
        boolean isCurrentHosp = inc.active != null && h.id.equals(inc.active.hospitalId);

        double t1, dwell, t2, ambAvail;
        double lastMile = inc.lastMileSeconds();   // road → exact pin, and back with the patient
        switch (inc.state) {
            case ON_SCENE -> {
                t1 = 0; dwell = Math.max(0, a.dwellUntil - now);
                t2 = lastMile + routing.freeSeconds(inc.node, h.node) * cong; ambAvail = 1.0;
            }
            case TRANSPORTING, AT_HOSPITAL -> {
                t1 = 0; dwell = 0;
                t2 = isCurrentHosp ? a.estimatedRemaining(now) : routing.freeSeconds(a.node, h.node) * cong;
                ambAvail = 1.0;
            }
            default -> {
                if (isCurrentAmb && a.routePts != null) { t1 = a.estimatedRemaining(now); ambAvail = (1 + a.reliability) / 2; }
                else { t1 = 60 + routing.freeSecondsTo(a.node, inc.node) * cong; ambAvail = a.reliability; }
                t1 += lastMile;
                dwell = 360;
                t2 = lastMile + routing.freeSeconds(inc.node, h.node) * cong;
            }
        }

        HospitalStats st = readiness.stats(h, inc.capabilities);
        double pCap = st.pCap();
        long load = world.requests.values().stream()
                .filter(r -> r.hospitalId.equals(h.id) && !r.incidentId.equals(inc.id)
                        && (r.status.equals("ACCEPTED") || r.status.equals("PENDING"))).count();
        if (load >= h.simultaneousCapacity) pCap *= 0.45;
        Double fixedAccept = null;
        HospitalRequest req = inc.requestId != null ? world.requests.get(inc.requestId) : null;
        if (req != null && req.hospitalId.equals(h.id)) {
            if (req.status.equals("ACCEPTED")) fixedAccept = 1.0;
            if (req.status.equals("DECLINED")) fixedAccept = 0.0;
        }

        RandomGenerator rng = new MersenneTwister(seed);
        BetaDistribution beta = new BetaDistribution(rng, st.alpha(), st.beta());
        double target = inc.target();
        double relTarget = Math.max(target, reliabilityTarget);
        double s1 = 0.22, s2 = 0.30;
        double[] totals = new double[samples];
        int okRel = 0, okGolden = 0;
        for (int i = 0; i < samples; i++) {
            double l1 = t1 * Math.exp(rng.nextGaussian() * s1 - s1 * s1 / 2);
            double d = dwell * Math.exp(rng.nextGaussian() * s2 - s2 * s2 / 2);
            double l2 = t2 * Math.exp(rng.nextGaussian() * s1 - s1 * s1 / 2);
            double total = elapsed + l1 + d + l2 + 90; // +90 s handover
            totals[i] = total;
            boolean ambOk = rng.nextDouble() < ambAvail;
            double p = fixedAccept != null ? fixedAccept : beta.sample() * pCap;
            boolean hospOk = rng.nextDouble() < p;
            if (ambOk && hospOk && total <= relTarget) okRel++;
            if (ambOk && hospOk && total <= target) okGolden++;
        }
        Arrays.sort(totals);

        PlanCandidate c = new PlanCandidate();
        c.id = inc.id + "-R" + inc.planRound + "-" + a.id + "-" + h.id;
        c.ambulanceId = a.id;
        c.ambulanceType = a.type;
        c.hospitalId = h.id;
        c.hospitalName = h.name;
        c.reliability = (double) okRel / samples;
        c.pGoldenMet = (double) okGolden / samples;
        c.etaP10 = totals[(int) (samples * 0.10)];
        c.etaP50 = totals[samples / 2];
        c.etaP90 = totals[(int) (samples * 0.90)];
        c.legToSceneS = t1;
        c.dwellS = dwell;
        c.legToHospitalS = t2;
        c.pAccept = fixedAccept != null ? fixedAccept : st.pAccept();
        c.pCap = pCap;
        c.ambReliability = ambAvail;
        c.confidence = st.confidence();
        c.reconfirmCt = st.reconfirmCt();
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("alpha", Geo.round(st.alpha(), 1));
        ev.put("beta", Geo.round(st.beta(), 1));
        ev.put("ci90", List.of(Geo.round(st.ci05(), 3), Geo.round(st.ci95(), 3)));
        ev.put("band", st.band());
        ev.put("medianResponseS", Math.round(st.medianResponseS()));
        ev.put("declaredAgeMin", Math.round(st.declaredAgeMin()));
        ev.put("hospitalLoad", load);
        ev.put("congestion", cong);
        ev.put("samples", samples);
        ev.put("seed", seed);
        if (fixedAccept != null) ev.put("hospitalAnswer", fixedAccept == 1.0 ? "ACCEPTED" : "DECLINED");
        if (!st.missingCaps().isEmpty()) ev.put("missingCaps", st.missingCaps());
        c.evidence = ev;
        if (!st.missingCaps().isEmpty()) c.flags.add("MISSING_" + String.join("_", st.missingCaps()));
        if (c.reconfirmCt) c.flags.add("CT_RECONFIRM");
        return c;
    }

    // ------------------------------------------------------------------ ranking
    /** Full replan for an incident: evaluates the candidate pool, ranks, picks contingencies. */
    public void plan(Incident inc, String reason) {
        inc.planRound++;
        long seed = inc.seq * 1_000_003L + inc.planRound;
        List<PlanCandidate> pool = new ArrayList<>();
        for (Ambulance a : candidateAmbulances(inc))
            for (Hospital h : candidateHospitals(inc))
                pool.add(evaluate(inc, a, h, seed));
        rank(inc, pool);
        inc.pool = pool;
        inc.ranking = new ArrayList<>(pool.subList(0, Math.min(10, pool.size())));
        for (int i = 0; i < inc.ranking.size(); i++) inc.ranking.get(i).rank = i + 1;
        if (inc.active != null) {
            for (PlanCandidate c : pool) {
                if (c.ambulanceId.equals(inc.active.ambulanceId) && c.hospitalId.equals(inc.active.hospitalId)) {
                    inc.currentReliability = c.reliability;
                    inc.projectedHandover = c.etaP50;
                }
            }
        }
        selectContingencies(inc);
        attachGeometry(inc);
        inc.lastPlannedAt = clock.now();
    }

    public void rank(Incident inc, List<PlanCandidate> pool) {
        if (pool.isEmpty()) return;
        double u = inc.urgency;
        double wEta = golden.etaWeight(u), wRel = 1 - wEta;
        double minP90 = pool.stream().mapToDouble(c -> c.etaP90).min().orElse(1);
        for (PlanCandidate c : pool) {
            double etaScore = minP90 / Math.max(1, c.etaP90);
            c.score = wRel * c.reliability + wEta * etaScore;
            c.evidence.put("wEta", Geo.round(wEta, 2));
            c.evidence.put("wRel", Geo.round(wRel, 2));
            c.evidence.put("u", Geo.round(u, 2));
        }
        if (inc.fractionRemaining <= 0) {
            // Countdown exceeded: fastest arrival first, reliability as tiebreaker only.
            pool.sort(Comparator.comparingDouble((PlanCandidate c) -> Math.round(c.etaP50 / 30.0))
                    .thenComparing(c -> -c.reliability));
        } else {
            pool.sort(Comparator.comparingDouble((PlanCandidate c) -> -c.score));
        }
    }

    /** Parallel Rescue (S8): median-based fallbacks for "ambulance fails" and "hospital declines". */
    private void selectContingencies(Incident inc) {
        PlanCandidate primary = inc.active != null ? inc.active : (inc.ranking.isEmpty() ? null : inc.ranking.get(0));
        inc.backupAmbulanceFail = null;
        inc.backupHospitalDecline = null;
        if (primary == null) return;
        Set<String> othersPrimary = new HashSet<>();
        for (Incident o : world.openIncidents()) {
            if (o == inc) continue;
            if (o.active != null) othersPrimary.add(o.active.ambulanceId);
            else if (!o.ranking.isEmpty()) othersPrimary.add(o.ranking.get(0).ambulanceId);
        }
        inc.backupAmbulanceFail = pick(inc.pool.stream()
                .filter(c -> !c.ambulanceId.equals(primary.ambulanceId)).toList(), primary, othersPrimary, primary.hospitalId, true);
        inc.backupHospitalDecline = pick(inc.pool.stream()
                .filter(c -> c.ambulanceId.equals(primary.ambulanceId) && !c.hospitalId.equals(primary.hospitalId)).toList(),
                primary, othersPrimary, null, false);
    }

    private PlanCandidate pick(List<PlanCandidate> opts, PlanCandidate primary, Set<String> avoid, String preferHosp, boolean avoidAmb) {
        if (opts.isEmpty()) return null;
        double floor = primary.reliability - 0.15;
        List<PlanCandidate> ok = opts.stream().filter(c -> c.reliability >= floor).toList();
        List<PlanCandidate> base = ok.isEmpty() ? opts : ok;
        if (avoidAmb) {
            List<PlanCandidate> unclaimed = base.stream().filter(c -> !avoid.contains(c.ambulanceId)).toList();
            if (!unclaimed.isEmpty()) base = unclaimed;
        }
        if (preferHosp != null) {
            List<PlanCandidate> same = base.stream().filter(c -> c.hospitalId.equals(preferHosp)).toList();
            if (!same.isEmpty()) base = same;
        }
        return base.stream().min(Comparator.comparingDouble(c -> c.etaP50)).orElse(null);
    }

    private void attachGeometry(Incident inc) {
        Set<PlanCandidate> need = new LinkedHashSet<>(inc.ranking.subList(0, Math.min(3, inc.ranking.size())));
        if (inc.backupAmbulanceFail != null) need.add(inc.backupAmbulanceFail);
        if (inc.backupHospitalDecline != null) need.add(inc.backupHospitalDecline);
        for (PlanCandidate c : need) {
            Ambulance a = fleet.get(c.ambulanceId);
            Hospital h = hospitals.get(c.hospitalId);
            boolean transporting = inc.state == Incident.State.TRANSPORTING;
            boolean enRouteActive = inc.active != null && c.ambulanceId.equals(inc.active.ambulanceId) && !inc.beforeDispatch();
            if (!enRouteActive && (inc.beforeDispatch() || inc.state == Incident.State.DISPATCHED))
                c.geomToScene = routing.routeTo(a.node, inc.node).geometry();
            c.geomToHospital = transporting ? routing.route(a.node, h.node).geometry() : routing.route(inc.node, h.node).geometry();
        }
    }

    /** Re-evaluate only the active plan (cheap, for RescuePulse R9 checks). */
    public PlanCandidate reevaluateActive(Incident inc) {
        if (inc.active == null) return null;
        Ambulance a = fleet.get(inc.active.ambulanceId);
        Hospital h = hospitals.get(inc.active.hospitalId);
        return evaluate(inc, a, h, inc.seq * 1_000_003L + 999);
    }
}
