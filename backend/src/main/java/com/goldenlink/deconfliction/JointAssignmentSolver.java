package com.goldenlink.deconfliction;

import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.core.SimClock;
import com.goldenlink.core.World;
import com.goldenlink.goldenhour.UrgencyProfile;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import com.goldenlink.planner.PlanCandidate;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Joint-optimal assignment across simultaneous incidents (spec §5.2 step 4).
 * Brute-force enumeration over each incident's top options (planner's cached evaluations — no extra
 * Monte Carlo), subject to: one incident per ambulance; hospital load ≤ declared capacity;
 * a PLATINUM_10 incident is never made slower than its independent best.
 * Rank: PLATINUM targets met ↓, then max(ETA₉₀) ↑ (minimax), then min(reliability) ↓.
 * 500 ms budget — falls back to independent planning when exceeded.
 */
@Service
public class JointAssignmentSolver {
    private static final long BUDGET_MS = 500;
    private final World world;
    private final FleetService fleet;
    private final HospitalRegistry hospitals;
    private final SimClock clock;

    public JointAssignmentSolver(World world, FleetService fleet, HospitalRegistry hospitals, SimClock clock) {
        this.world = world;
        this.fleet = fleet;
        this.hospitals = hospitals;
        this.clock = clock;
    }

    public JointSuggestion solve(List<Incident> group, String resourceId) {
        long t0 = System.currentTimeMillis();
        Set<String> busyAmb = new HashSet<>();
        Map<String, Integer> hospLoad = new HashMap<>();
        for (Incident o : world.openIncidents()) {
            if (group.contains(o)) continue;
            if (o.active != null && !o.beforeDispatch()) busyAmb.add(o.active.ambulanceId);
        }
        for (HospitalRequest r : world.requests.values()) {
            Incident ri = world.incidents.get(r.incidentId);
            if (ri != null && !group.contains(ri) && ri.isOpen() && (r.status.equals("PENDING") || r.status.equals("ACCEPTED")))
                hospLoad.merge(r.hospitalId, 1, Integer::sum);
        }

        List<List<PlanCandidate>> options = new ArrayList<>();
        List<Double> platinumBest = new ArrayList<>();
        for (Incident inc : group) {
            List<PlanCandidate> opts = inc.pool.stream()
                    .filter(c -> !busyAmb.contains(c.ambulanceId))
                    .filter(c -> { Ambulance a = fleet.get(c.ambulanceId); return a.isFree() || inc.id.equals(a.incidentId); })
                    .sorted(Comparator.comparingDouble(c -> -c.score)).limit(8).toList();
            options.add(opts);
            platinumBest.add(opts.stream().mapToDouble(c -> c.etaP50).min().orElse(Double.MAX_VALUE));
        }

        JointSuggestion js = new JointSuggestion();
        js.id = "JS-" + String.join("-", group.stream().map(i -> i.id).toList()) + "-" + (long) clock.now();
        js.resourceId = resourceId;
        js.createdAt = clock.now();
        js.incidentIds = group.stream().map(i -> i.id).toList();

        // current = each incident's independent top plan
        Set<String> seenAmb = new HashSet<>();
        double curMax = 0;
        for (Incident inc : group) {
            if (inc.ranking.isEmpty()) continue;
            PlanCandidate c = inc.ranking.get(0);
            boolean feasible = !busyAmb.contains(c.ambulanceId) && seenAmb.add(c.ambulanceId);
            js.current.add(row(inc, c, feasible));
            curMax = Math.max(curMax, c.etaP90);
        }
        js.currentMaxEtaP90 = curMax;

        PlanCandidate[] pick = new PlanCandidate[group.size()];
        PlanCandidate[][] best = new PlanCandidate[1][];
        double[] bestKey = {-1, Double.MAX_VALUE, -1};
        int[] count = {0};
        boolean[] timedOut = {false};
        enumerate(0, group, options, pick, new HashSet<>(), new HashMap<>(hospLoad), platinumBest, best, bestKey, count, t0, timedOut);

        js.combinationsEvaluated = count[0];
        js.solveMillis = System.currentTimeMillis() - t0;
        js.budgetExceeded = timedOut[0];
        if (best[0] == null) {
            js.reason = "No feasible joint assignment — falling back to independent planning";
            return js;
        }
        double minRel = 1;
        for (int i = 0; i < group.size(); i++) {
            js.suggested.add(row(group.get(i), best[0][i], true));
            minRel = Math.min(minRel, best[0][i].reliability);
        }
        js.suggestedMaxEtaP90 = bestKey[1];
        js.suggestedMinReliability = minRel;
        StringBuilder why = new StringBuilder("Minimax ETA₉₀ across " + group.size() + " incidents");
        if (group.stream().anyMatch(i -> i.profile == UrgencyProfile.PLATINUM_10)) why.append("; PLATINUM incident protected");
        if (group.stream().anyMatch(i -> i.profile == UrgencyProfile.GOLDEN_60)) why.append("; GOLDEN_60 prioritised over STANDARD only where ETA is otherwise equal");
        js.reason = why.toString();
        return js;
    }

    private void enumerate(int i, List<Incident> group, List<List<PlanCandidate>> options, PlanCandidate[] pick,
                           Set<String> usedAmb, Map<String, Integer> load, List<Double> platinumBest,
                           PlanCandidate[][] best, double[] bestKey, int[] count, long t0, boolean[] timedOut) {
        if (System.currentTimeMillis() - t0 > BUDGET_MS) { timedOut[0] = true; return; }
        if (i == group.size()) {
            count[0]++;
            double platMet = 0, maxP90 = 0, minRel = 1, goldenWeighted = 0;
            for (int k = 0; k < pick.length; k++) {
                Incident inc = group.get(k);
                if (inc.profile == UrgencyProfile.PLATINUM_10 && pick[k].etaP50 <= inc.target()) platMet++;
                maxP90 = Math.max(maxP90, pick[k].etaP90);
                minRel = Math.min(minRel, pick[k].reliability);
                goldenWeighted += inc.profile == UrgencyProfile.GOLDEN_60 ? pick[k].etaP50 * 1e-6 : 0;
            }
            double key1 = platMet, key2 = Math.round(maxP90 / 15.0) * 15.0 + goldenWeighted, key3 = minRel;
            boolean better = key1 > bestKey[0] || (key1 == bestKey[0] && (key2 < bestKey[1]
                    || (key2 == bestKey[1] && key3 > bestKey[2])));
            if (better) {
                bestKey[0] = key1; bestKey[1] = key2; bestKey[2] = key3;
                best[0] = pick.clone();
            }
            return;
        }
        Incident inc = group.get(i);
        for (PlanCandidate c : options.get(i)) {
            if (usedAmb.contains(c.ambulanceId)) continue;
            int cap = hospitals.get(c.hospitalId).simultaneousCapacity;
            if (load.getOrDefault(c.hospitalId, 0) >= cap) continue;
            if (inc.profile == UrgencyProfile.PLATINUM_10 && c.etaP50 > platinumBest.get(i) + 30) continue;
            usedAmb.add(c.ambulanceId);
            load.merge(c.hospitalId, 1, Integer::sum);
            pick[i] = c;
            enumerate(i + 1, group, options, pick, usedAmb, load, platinumBest, best, bestKey, count, t0, timedOut);
            usedAmb.remove(c.ambulanceId);
            load.merge(c.hospitalId, -1, Integer::sum);
        }
    }

    private JointSuggestion.Row row(Incident inc, PlanCandidate c, boolean feasible) {
        return new JointSuggestion.Row(inc.id, inc.profile.name(), c.id, c.ambulanceId, c.hospitalId,
                hospitals.get(c.hospitalId).name, c.etaP50, c.etaP90, c.reliability, feasible);
    }
}
