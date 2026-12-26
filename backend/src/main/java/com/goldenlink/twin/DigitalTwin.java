package com.goldenlink.twin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.goldenlink.ambulance.Ambulance;
import com.goldenlink.ambulance.FleetService;
import com.goldenlink.goldenhour.GoldenHourService;
import com.goldenlink.goldenhour.UrgencyProfile;
import com.goldenlink.hospital.Hospital;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.readiness.HospitalStats;
import com.goldenlink.readiness.ReadinessService;
import com.goldenlink.routing.RoadGraph;
import com.goldenlink.routing.RoutingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Digital twin: seeded evaluation of configurations B0–B7 on the real Pune road graph.
 *
 * A hidden-truth world is drawn once per crash (travel-time noise, traffic shocks, hospital answers from
 * the generator's true acceptance rates, stale declared status, silent hospitals, ambulance breakdowns,
 * reply times). Every configuration faces exactly the same truth (common random numbers), so the
 * differences come from the policy alone.
 *
 * Workload S: single crashes across Pune. Workload M: pile-ups of three crashes within 1.5 km,
 * planned at the same moment. B6 is B5 on workload M; B7 adds the joint solver.
 *
 * Run: java -jar app.jar --goldenlink.twin.run=true --server.port=8099
 */
@Component
@ConditionalOnProperty(name = "goldenlink.twin.run", havingValue = "true")
public class DigitalTwin implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DigitalTwin.class);

    enum Cfg { B0, B1, B2, B3, B4, B5, B7 }

    /** Generator truth (tools/build_dataset.py HOSPITALS): base acceptance, median reply seconds. */
    private static final Map<String, double[]> TRUTH = new HashMap<>();
    static {
        double[][] t = {{0.86, 95}, {0.78, 140}, {0.72, 160}, {0.81, 120}, {0.69, 210}, {0.83, 110}, {0.66, 240},
                {0.84, 100}, {0.74, 150}, {0.62, 260}, {0.60, 280}, {0.77, 135}, {0.80, 125}, {0.79, 130},
                {0.65, 230}, {0.85, 105}, {0.68, 200}, {0.76, 145}, {0.82, 115}, {0.71, 175}, {0.64, 250}, {0.75, 165}};
        for (int i = 0; i < t.length; i++) TRUTH.put(String.format("H%02d", i + 1), t[i]);
    }

    private final RoadGraph rg;
    private final RoutingService routing;
    private final ReadinessService readiness;
    private final HospitalRegistry hospitals;
    private final FleetService fleet;
    private final GoldenHourService golden;
    private final ApplicationContext ctx;

    @Value("${goldenlink.twin.single:1000}") private int nSingle;
    @Value("${goldenlink.twin.clusters:300}") private int nClusters;
    @Value("${goldenlink.twin.seed:20261226}") private long baseSeed;
    @Value("${goldenlink.twin.samples:400}") private int samples;
    @Value("${goldenlink.twin.out:../data/twin}") private String outDir;

    public DigitalTwin(RoadGraph rg, RoutingService routing, ReadinessService readiness, HospitalRegistry hospitals,
                       FleetService fleet, GoldenHourService golden, ApplicationContext ctx) {
        this.rg = rg; this.routing = routing; this.readiness = readiness; this.hospitals = hospitals;
        this.fleet = fleet; this.golden = golden; this.ctx = ctx;
    }

    // =================================================================== model
    static final class Crash {
        int id, cluster = -1, idx;
        int node;
        double snapM, hour;
        boolean weekend;
        UrgencyProfile prof;
        List<String> caps;
        Set<String> busy = new HashSet<>();
        long seed;
        double shock;
        double lastMile() { return Math.min(snapM, 800) / 2.8; }
    }

    static final class Cand {
        Ambulance a; Hospital h;
        double rel, p50, p90, score;
    }

    static final class Outcome {
        String cfg, workload, prof, amb, hosp;
        int crash, cluster;
        double handover, onScene;
        boolean met, deadEnd, doubleDispatch, noAccept;
        int ops, requests, ambFail, declines;
    }

    /** Independent stream per (crash, key): SplittableRandom mixes the seed, so nearby keys are uncorrelated. */
    private SplittableRandom rnd(Crash c, String key) {
        long h = c.seed * 0x9E3779B97F4A7C15L ^ (key.hashCode() * 0xC2B2AE3D27D4EB4FL);
        SplittableRandom r = new SplittableRandom(h);
        r.nextLong();
        return r;
    }
    private double U(Crash c, String key) { return rnd(c, key).nextDouble(); }
    private double G(Crash c, String key) { return rnd(c, key).nextGaussian(); }
    private double cong(Crash c) { return routing.congestion(c.hour); }
    private static double ln(double sigma, double z) { return Math.exp(z * sigma - sigma * sigma / 2); }
    private static double ageMin(Hospital h) { return -h.declaredUpdatedAt / 60.0; }

    // ------------------------------------------------------------- hidden truth
    private double legScene(Crash c, Ambulance a) {
        return routing.freeSecondsTo(a.baseNode, c.node) * cong(c) * c.shock * ln(0.22, G(c, "s" + a.id)) + c.lastMile();
    }

    private double legHosp(Crash c, Hospital h, int from) {
        double lm = from == c.node ? c.lastMile() : 0;
        return routing.freeSeconds(from, h.node) * cong(c) * c.shock * ln(0.22, G(c, "h" + h.id + "@" + from)) + lm;
    }

    private double dwell(Crash c) { return 360 * ln(0.30, G(c, "dwell")); }

    private boolean fails(Crash c, Ambulance a) { return U(c, "fail" + a.id) < 1 - a.reliability; }

    private boolean truthAccept(Crash c, Hospital h, Map<String, Integer> load) {
        double[] t = TRUTH.get(h.id);
        double p = t[0];
        if (!c.caps.stream().allMatch(h::has)) p *= 0.25;
        if (c.hour >= 18) p -= 0.07;
        if (c.hour < 6) p -= 0.10;
        if (c.weekend) p -= 0.04;
        p += switch (h.id) { case "H06", "H14" -> 0.10; case "H10", "H11" -> -0.06; default -> 0; };
        p = Math.min(0.98, Math.max(0.03, p));
        if (U(c, "acc" + h.id) >= p) return false;
        // declared "available" may be stale: real downtime grows with the age of the last update
        double pDown = 0.03 + 0.20 * (1 - Math.exp(-ageMin(h) / 120.0));
        if (U(c, "down" + h.id) < pDown) return false;
        if (load.getOrDefault(h.id, 0) >= h.simultaneousCapacity && U(c, "load" + h.id) < 0.55) return false;
        return true;
    }

    private boolean silent(Crash c, Hospital h) { return U(c, "sil" + h.id) < 0.03; }

    private double reply(Crash c, Hospital h) {
        return TRUTH.get(h.id)[1] * (c.hour < 6 ? 1.3 : 1.0) * Math.exp(0.55 * G(c, "resp" + h.id));
    }

    // ------------------------------------------------------------- candidate sets
    private List<Ambulance> nearestFree(Crash c, Set<String> exclude, int k) {
        List<Ambulance> free = new ArrayList<>(fleet.all().stream()
                .filter(a -> !exclude.contains(a.id) && !c.busy.contains(a.id))
                .filter(a -> Double.isFinite(routing.freeSecondsTo(a.baseNode, c.node))).toList());
        free.sort(Comparator.comparingDouble(a -> routing.freeSecondsTo(a.baseNode, c.node)));
        return free.subList(0, Math.min(k, free.size()));
    }

    private List<Hospital> capable(Crash c, int from, Set<String> exclude, int k) {
        List<Hospital> cap = new ArrayList<>(hospitals.all().stream()
                .filter(h -> !exclude.contains(h.id) && c.caps.stream().allMatch(h::has)).toList());
        if (cap.size() < 3)
            for (Hospital h : hospitals.all()) if (h.has("TRAUMA") && !cap.contains(h) && !exclude.contains(h.id)) cap.add(h);
        cap.removeIf(h -> !Double.isFinite(routing.freeSeconds(from, h.node)));
        cap.sort(Comparator.comparingDouble(h -> routing.freeSeconds(from, h.node)));
        return cap.subList(0, Math.min(k, cap.size()));
    }

    // ------------------------------------------------------------- planner (system view, no hidden truth)
    /**
     * Rank (ambulance, hospital) options. fixedAmb != null → the ambulance is already committed and
     * {@code pre} is its expected remaining time until it can leave the scene.
     */
    private List<Cand> plan(Crash c, Cfg cfg, double elapsed, Set<String> exAmb, Set<String> exHosp,
                            Map<String, Integer> load, Ambulance fixedAmb, double pre, int round) {
        List<Ambulance> ambs = fixedAmb != null ? List.of(fixedAmb) : nearestFree(c, exAmb, 6);
        List<Hospital> hs = capable(c, c.node, exHosp, 7);
        List<Cand> out = new ArrayList<>();
        double cg = cong(c);
        double target = c.prof.targetSeconds;
        double relTarget = cfg.ordinal() >= Cfg.B5.ordinal() ? Math.max(target, 2400) : 2400;
        SplittableRandom rng = new SplittableRandom(c.seed * 0x9E3779B97F4A7C15L + round * 104_729L);
        int n = samples;
        double[] z1 = new double[n], z2 = new double[n], z3 = new double[n], ua = new double[n], uh = new double[n];
        for (int i = 0; i < n; i++) {
            z1[i] = rng.nextGaussian(); z2[i] = rng.nextGaussian(); z3[i] = rng.nextGaussian();
            ua[i] = rng.nextDouble(); uh[i] = rng.nextDouble();
        }
        for (Ambulance a : ambs) {
            double t1, dw, ambAvail;
            if (fixedAmb != null) { t1 = 0; dw = pre; ambAvail = 1; }
            else { t1 = 60 + routing.freeSecondsTo(a.baseNode, c.node) * cg + c.lastMile(); dw = 360; ambAvail = a.reliability; }
            for (Hospital h : hs) {
                double t2 = c.lastMile() + routing.freeSeconds(c.node, h.node) * cg;
                Cand k = new Cand();
                k.a = a; k.h = h;
                if (cfg == Cfg.B1 || cfg == Cfg.B0) {
                    if (!c.caps.stream().allMatch(h::declaredOk)) continue;
                    k.p50 = k.p90 = elapsed + t1 + dw + t2 + 90;
                    k.rel = 1;
                    k.score = -k.p50;
                } else {
                    HospitalStats st = readiness.stats(h, c.caps, c.hour, ageMin(h));
                    double pCap = st.pCap();
                    if (load.getOrDefault(h.id, 0) >= h.simultaneousCapacity) pCap *= 0.45;
                    double pOk = st.pAccept() * pCap;
                    double[] tot = new double[n];
                    int ok = 0;
                    for (int i = 0; i < n; i++) {
                        double total = elapsed + t1 * ln(0.22, z1[i]) + dw * ln(0.30, z2[i]) + t2 * ln(0.22, z3[i]) + 90;
                        tot[i] = total;
                        if (ua[i] < ambAvail && uh[i] < pOk && total <= relTarget) ok++;
                    }
                    Arrays.sort(tot);
                    k.rel = (double) ok / n;
                    k.p50 = tot[n / 2];
                    k.p90 = tot[(int) (n * 0.9)];
                }
                out.add(k);
            }
        }
        if (out.isEmpty() || cfg == Cfg.B1) { out.sort(Comparator.comparingDouble(k -> -k.score)); return out; }
        double u = 1, f = 1;
        if (cfg.ordinal() >= Cfg.B5.ordinal()) { f = (target - elapsed) / target; u = golden.urgency(f); }
        double wEta = golden.etaWeight(u), wRel = 1 - wEta;
        double minP90 = out.stream().mapToDouble(k -> k.p90).min().orElse(1);
        for (Cand k : out) k.score = wRel * k.rel + wEta * minP90 / Math.max(1, k.p90);
        if (cfg.ordinal() >= Cfg.B5.ordinal() && f <= 0)
            out.sort(Comparator.comparingDouble((Cand k) -> Math.round(k.p50 / 30.0)).thenComparing(k -> -k.rel));
        else out.sort(Comparator.comparingDouble(k -> -k.score));
        return out;
    }

    /** Parallel Rescue: fastest option within 0.15 reliability of the primary, matching a predicate. */
    private Cand backup(List<Cand> pool, Cand primary, java.util.function.Predicate<Cand> p, Set<String> avoidAmb) {
        List<Cand> opts = pool.stream().filter(p).toList();
        if (opts.isEmpty()) return null;
        List<Cand> ok = opts.stream().filter(k -> k.rel >= primary.rel - 0.15).toList();
        List<Cand> base = ok.isEmpty() ? opts : ok;
        List<Cand> free = base.stream().filter(k -> !avoidAmb.contains(k.a.id)).toList();
        if (!free.isEmpty()) base = free;
        return base.stream().min(Comparator.comparingDouble(k -> k.p50)).orElse(null);
    }

    // ------------------------------------------------------------- one incident under one configuration
    /**
     * @param snapshot ambulances the planner believes are taken at planning time
     * @param taken    ambulances really committed so far (shared within a pile-up)
     * @param load     accepted patients per hospital (shared within a pile-up)
     * @param forced   joint-solver assignment (B7 pile-ups), or null
     */
    private Outcome simulate(Crash c, Cfg cfg, String workload, Set<String> snapshot, Set<String> taken,
                             Map<String, Integer> load, Map<String, Integer> snapLoad, Cand forced, Set<String> otherPrimaries) {
        Outcome o = new Outcome();
        o.cfg = cfg.name(); o.workload = workload; o.crash = c.id; o.cluster = c.cluster; o.prof = c.prof.name();
        boolean pre = cfg.ordinal() >= Cfg.B1.ordinal();
        boolean parallel = cfg.ordinal() >= Cfg.B3.ordinal();
        boolean pulse = cfg.ordinal() >= Cfg.B4.ordinal();
        int round = 0;
        double T = 60;                                   // operator verifies + dispatches at 60 s
        o.ops = 1;

        // ---- primary choice (from the planner's snapshot)
        Ambulance amb;
        Hospital hosp = null;
        List<Cand> pool = List.of();
        Cand primary = null;
        if (cfg == Cfg.B0) {
            List<Ambulance> near = nearestFree(c, snapshot, 1);
            if (near.isEmpty()) return null;
            amb = near.get(0);
        } else {
            pool = plan(c, cfg, T, snapshot, Set.of(), snapLoad, null, 0, round++);
            if (pool.isEmpty()) return null;
            primary = forced != null ? forced : pool.get(0);
            amb = primary.a; hosp = primary.h;
        }
        // ---- double dispatch: another crash already holds this ambulance
        if (taken.contains(amb.id)) {
            o.doubleDispatch = true;
            T += 150 * Math.exp(0.4 * G(c, "dd"));        // crew radios "already on a job"
            o.ops++;
            Set<String> ex = new HashSet<>(taken);
            if (cfg == Cfg.B0) {
                List<Ambulance> near = nearestFree(c, ex, 1);
                if (near.isEmpty()) return null;
                amb = near.get(0);
            } else {
                pool = plan(c, cfg, T, ex, Set.of(), load, null, 0, round++);
                if (pool.isEmpty()) return null;
                primary = pool.get(0); amb = primary.a; hosp = primary.h;
            }
        }
        taken.add(amb.id);
        final Ambulance primaryAmb = amb;
        final Hospital primaryHosp = hosp;
        Cand backupAmb = null, backupHosp = null;
        if (parallel && primary != null) {
            Cand pr = primary;
            Set<String> avoid = otherPrimaries == null ? Set.of() : otherPrimaries;
            backupAmb = backup(pool, pr, k -> k.a != primaryAmb, avoid);
            backupHosp = backup(pool, pr, k -> k.a == primaryAmb && k.h != primaryHosp, Set.of());
        }

        // ---- hospital requests go out at dispatch (B1+); Parallel Rescue pre-alerts the backup hospital
        double dispatchAt = T;

        // ---- drive to scene, with possible breakdowns
        Set<String> failed = new HashSet<>();
        double onScene = -1;
        double tAmb = T;
        for (int k = 0; k < 4 && onScene < 0; k++) {
            double leg = legScene(c, amb);
            if (!failed.contains(amb.id) && fails(c, amb)) {
                failed.add(amb.id);
                o.ambFail++;
                double failAt = tAmb + U(c, "ff" + amb.id) * leg;
                double detect = failAt + (pulse ? 45 + 45 * U(c, "det" + k) : 300 * Math.exp(0.4 * G(c, "crew" + k)));
                o.ops++;
                Set<String> ex = new HashSet<>(taken); ex.addAll(failed);
                if (otherPrimaries != null) ex.addAll(otherPrimaries);   // deconfliction: respect other crashes' claims
                Ambulance next = null;
                if (parallel && backupAmb != null && !ex.contains(backupAmb.a.id) && k == 0) {
                    next = backupAmb.a; tAmb = detect;     // ready backup: one-click switch
                } else if (cfg == Cfg.B0) {
                    List<Ambulance> near = nearestFree(c, ex, 1);
                    if (!near.isEmpty()) next = near.get(0);
                    tAmb = detect + 60;
                } else {
                    List<Cand> rp = plan(c, cfg, detect + 60, ex, Set.of(), load, null, 0, round++);
                    if (!rp.isEmpty()) next = rp.get(0).a;
                    tAmb = detect + 60;
                }
                if (next == null) return null;
                amb = next;
                taken.add(amb.id);
            } else {
                onScene = tAmb + leg;
            }
        }
        if (onScene < 0) return null;
        o.onScene = onScene;
        o.amb = amb.id;
        double ready = onScene + dwell(c);

        // ---- hospital
        Hospital dest = null;
        double leave = ready;
        if (pre) {
            Set<String> declined = new HashSet<>();
            Hospital cur = hosp;
            double sentAt = dispatchAt;
            Hospital pre2 = parallel && backupHosp != null ? backupHosp.h : null;
            double pre2At = dispatchAt;
            boolean pre2Used = false;
            o.requests = 1 + (pre2 != null ? 1 : 0);
            for (int k = 0; k < 6 && cur != null; k++) {
                double tAns; boolean ok;
                if (silent(c, cur)) {
                    if (pulse) { tAns = sentAt + 180; ok = truthAccept(c, cur, load); o.ops++; }   // R4 → phone call
                    else { tAns = sentAt + 300; ok = false; }                                      // wait for timeout
                } else {
                    tAns = sentAt + reply(c, cur);
                    ok = truthAccept(c, cur, load);
                }
                if (ok) { dest = cur; leave = Math.max(ready, tAns); break; }
                o.declines++;
                declined.add(cur.id);
                if (pre2 != null && !pre2Used && !declined.contains(pre2.id)) {
                    pre2Used = true;
                    cur = pre2;
                    sentAt = pre2At;                      // already asked at dispatch
                    o.ops++;
                    continue;
                }
                double rpAt = tAns + 45;                  // operator re-plans the hospital
                double expReady = Math.max(rpAt, onScene + 360);
                List<Cand> rp = plan(c, cfg, rpAt, Set.of(), declined, load, amb, Math.max(0, expReady - rpAt), round++);
                cur = rp.isEmpty() ? null : rp.get(0).h;
                sentAt = rpAt;
                o.ops++; o.requests++;
            }
            if (dest == null) o.noAccept = true;
        }
        double handover;
        if (dest != null) {
            handover = leave + legHosp(c, dest, c.node) + 90;
            load.merge(dest.id, 1, Integer::sum);
        } else {
            // B0, or nobody said yes: drive to the nearest capable hospital and ask at the door
            int from = c.node;
            double t = ready;
            Set<String> tried = new HashSet<>();
            handover = -1;
            for (int k = 0; k < 4; k++) {
                List<Hospital> near = capable(c, from, tried, 1);
                if (near.isEmpty()) break;
                Hospital h = near.get(0);
                t += legHosp(c, h, from);
                if (truthAccept(c, h, load) || k == 3) {
                    handover = t + 90; dest = h;
                    load.merge(h.id, 1, Integer::sum);
                    break;
                }
                o.deadEnd = true;                         // turned away at the door
                o.ops++;
                t += 300;
                tried.add(h.id);
                from = h.node;
            }
            if (handover < 0) return null;
        }
        if (o.noAccept) o.deadEnd = true;
        o.hosp = dest.id;
        o.handover = handover;
        o.met = handover <= c.prof.targetSeconds;
        return o;
    }

    // ------------------------------------------------------------- joint solver for pile-ups (B7)
    private Cand[] joint(List<Crash> group, Cfg cfg, Map<String, Integer> load) {
        List<List<Cand>> opts = new ArrayList<>();
        double[] platBest = new double[group.size()];
        for (int i = 0; i < group.size(); i++) {
            Crash c = group.get(i);
            List<Cand> pool = plan(c, cfg, 60, Set.of(), Set.of(), load, null, 0, 0);
            opts.add(pool.subList(0, Math.min(8, pool.size())));
            platBest[i] = pool.isEmpty() ? 1e9 : pool.get(0).p50;
        }
        Cand[] best = null;
        double[] bestKey = null;
        int[] idx = new int[group.size()];
        Cand[] pick = new Cand[group.size()];
        while (true) {
            boolean valid = true;
            Set<String> used = new HashSet<>();
            Map<String, Integer> hl = new HashMap<>(load);
            double over = 0, maxP90 = 0, minRel = 1, platLate = 0;
            for (int i = 0; i < group.size() && valid; i++) {
                if (opts.get(i).isEmpty()) { valid = false; break; }
                Cand k = opts.get(i).get(idx[i]);
                pick[i] = k;
                if (!used.add(k.a.id)) valid = false;
                int l = hl.merge(k.h.id, 1, Integer::sum);
                if (l > k.h.simultaneousCapacity) over++;
                maxP90 = Math.max(maxP90, k.p90);
                minRel = Math.min(minRel, k.rel);
                if (group.get(i).prof == UrgencyProfile.PLATINUM_10 && k.p50 > platBest[i] + 30) platLate++;
            }
            if (valid) {
                double[] key = {platLate, over, maxP90, -minRel};
                if (bestKey == null || Arrays.compare(key, bestKey) < 0) { bestKey = key; best = pick.clone(); }
            }
            int j = 0;
            while (j < idx.length) {
                idx[j]++;
                if (idx[j] < Math.max(1, opts.get(j).size())) break;
                idx[j] = 0; j++;
            }
            if (j == idx.length) break;
        }
        return best;
    }

    // =================================================================== workloads
    private int[] mainNodes;

    private void indexMainRoads() {
        Set<String> main = Set.of("motorway", "trunk", "primary", "secondary", "tertiary",
                "motorway_link", "trunk_link", "primary_link");
        List<Integer> ns = new ArrayList<>();
        for (int e = 0; e < rg.eFrom.length; e++) if (main.contains(rg.classes[rg.eCls[e]])) ns.add(rg.eFrom[e]);
        mainNodes = ns.stream().mapToInt(Integer::intValue).toArray();
    }

    private static final double[] HOUR_W = {2, 1.5, 1.2, 1, 1, 1.4, 2.4, 3.5, 4.5, 5, 4.6, 4, 3.8, 3.6, 3.8, 4,
            4.6, 5.2, 5.8, 6, 5.4, 4.6, 3.6, 2.6};

    private double sampleHour(Random r) {
        double tot = Arrays.stream(HOUR_W).sum(), x = r.nextDouble() * tot;
        for (int h = 0; h < 24; h++) { x -= HOUR_W[h]; if (x <= 0) return h + r.nextDouble(); }
        return 12;
    }

    private UrgencyProfile sampleProfile(Random r) {
        double x = r.nextDouble();
        return x < 0.20 ? UrgencyProfile.PLATINUM_10 : x < 0.65 ? UrgencyProfile.GOLDEN_60 : UrgencyProfile.STANDARD;
    }

    private List<String> sampleCaps(UrgencyProfile p, Random r) {
        List<String> caps = new ArrayList<>(List.of("TRAUMA"));
        double x = r.nextDouble();
        switch (p) {
            case PLATINUM_10 -> { if (x < 0.5) caps.add("ICU"); }
            case GOLDEN_60 -> { if (x < 0.4) caps.add("CT"); else if (x < 0.65) caps.add("NEURO"); else if (x < 0.9) caps.add("ORTHO"); }
            default -> { if (x < 0.4) caps.add("ORTHO"); }
        }
        return caps;
    }

    private boolean reachable(int node) {
        for (Hospital h : hospitals.all()) if (!Double.isFinite(routing.freeSeconds(node, h.node))) return false;
        int ok = 0;
        for (Ambulance a : fleet.all()) if (Double.isFinite(routing.freeSecondsTo(a.baseNode, node))) ok++;
        return ok >= 12;
    }

    private Crash newCrash(int id, Random r, int node) {
        Crash c = new Crash();
        c.id = id;
        c.seed = baseSeed * 7_919L + id;
        c.node = node;
        c.snapM = Math.min(400, 25 * Math.exp(0.8 * r.nextGaussian()));
        c.hour = sampleHour(r);
        c.weekend = r.nextDouble() < 2.0 / 7;
        c.prof = sampleProfile(r);
        c.caps = sampleCaps(c.prof, r);
        c.shock = r.nextDouble() < 0.08 ? 1.5 : 1.0;
        return c;
    }

    private int sampleNode(Random r) {
        while (true) {
            int n = r.nextDouble() < 0.75 ? mainNodes[r.nextInt(mainNodes.length)] : r.nextInt(rg.nodeCount());
            if (reachable(n)) return n;
        }
    }

    private void markBusy(Crash c, Random r, int max) {
        List<Ambulance> all = new ArrayList<>(fleet.all());
        Collections.shuffle(all, r);
        int k = r.nextInt(max + 1);
        for (int i = 0; i < k; i++) c.busy.add(all.get(i).id);
    }

    // =================================================================== run
    @Override
    public void run(ApplicationArguments args) throws Exception {
        long t0 = System.currentTimeMillis();
        indexMainRoads();
        Random r = new Random(baseSeed);
        List<Outcome> all = new ArrayList<>();

        // ---- workload S: single crashes
        for (int i = 0; i < nSingle; i++) {
            Crash c = newCrash(i, r, sampleNode(r));
            markBusy(c, r, 5);
            for (Cfg cfg : Cfg.values()) {
                Outcome o = simulate(c, cfg, "S", new HashSet<>(), new HashSet<>(), new HashMap<>(), new HashMap<>(), null, null);
                if (o != null) all.add(o);
            }
            if (i % 100 == 0) log.info("twin S {}/{} ({} s)", i, nSingle, (System.currentTimeMillis() - t0) / 1000);
        }

        // ---- workload M: pile-ups of three crashes within 1.5 km, reported together
        for (int k = 0; k < nClusters; k++) {
            int seedNode = mainNodes[r.nextInt(mainNodes.length)];
            if (!reachable(seedNode)) { k--; continue; }
            List<Crash> group = new ArrayList<>();
            List<UrgencyProfile> profs = new ArrayList<>(List.of(UrgencyProfile.PLATINUM_10, UrgencyProfile.GOLDEN_60, UrgencyProfile.STANDARD));
            Collections.shuffle(profs, r);
            Crash first = newCrash(100_000 + k * 3, r, seedNode);
            Set<String> busy = new HashSet<>();
            markBusy(first, r, 3);
            busy.addAll(first.busy);
            for (int j = 0; j < 3; j++) {
                int node = seedNode;
                if (j > 0) {
                    for (int tries = 0; tries < 400; tries++) {
                        int n = mainNodes[r.nextInt(mainNodes.length)];
                        if (com.goldenlink.core.Geo.haversine(rg.lat[n], rg.lon[n], rg.lat[seedNode], rg.lon[seedNode]) < 1500
                                && n != seedNode && reachable(n)) { node = n; break; }
                    }
                }
                Crash c = j == 0 ? first : newCrash(100_000 + k * 3 + j, r, node);
                c.cluster = k; c.idx = j;
                c.hour = first.hour; c.weekend = first.weekend; c.shock = first.shock;
                c.prof = profs.get(j);
                c.caps = sampleCaps(c.prof, r);
                c.busy = busy;
                group.add(c);
            }
            for (Cfg cfg : Cfg.values()) {
                Set<String> taken = new HashSet<>();
                Map<String, Integer> load = new HashMap<>();
                Cand[] forced = cfg == Cfg.B7 ? joint(group, Cfg.B5, load) : null;
                Set<String> prim = new HashSet<>();
                if (forced != null) for (Cand f : forced) prim.add(f.a.id);
                for (int j = 0; j < group.size(); j++) {
                    Crash c = group.get(j);
                    Set<String> others = new HashSet<>(prim);
                    if (forced != null) others.remove(forced[j].a.id);
                    Cfg run = cfg == Cfg.B7 ? Cfg.B5 : cfg;
                    Outcome o = simulate(c, run, "M", cfg == Cfg.B7 ? taken : new HashSet<>(), taken, load, new HashMap<>(),
                            forced != null ? forced[j] : null, forced != null ? others : null);
                    if (o != null) { o.cfg = cfg == Cfg.B5 ? "B6" : cfg.name(); all.add(o); }
                }
            }
            if (k % 50 == 0) log.info("twin M {}/{} ({} s)", k, nClusters, (System.currentTimeMillis() - t0) / 1000);
        }

        File dir = new File(outDir);
        dir.mkdirs();
        try (PrintWriter w = new PrintWriter(new File(dir, "twin_outcomes.csv"), StandardCharsets.UTF_8)) {
            w.println("workload,cfg,crash,cluster,profile,ambulance,hospital,on_scene_s,handover_s,met,dead_end,double_dispatch,no_accept,ops,requests,amb_fail,declines");
            for (Outcome o : all)
                w.printf(Locale.ROOT, "%s,%s,%d,%d,%s,%s,%s,%.0f,%.0f,%b,%b,%b,%b,%d,%d,%d,%d%n", o.workload, o.cfg, o.crash, o.cluster,
                        o.prof, o.amb, o.hosp, o.onScene, o.handover, o.met, o.deadEnd, o.doubleDispatch, o.noAccept,
                        o.ops, o.requests, o.ambFail, o.declines);
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("seed", baseSeed);
        meta.put("singleCrashes", nSingle);
        meta.put("pileUps", nClusters);
        meta.put("samples", samples);
        meta.put("roadNodes", rg.nodeCount());
        meta.put("seconds", (System.currentTimeMillis() - t0) / 1000.0);
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(new File(dir, "twin_meta.json"), meta);
        log.info("twin done: {} outcomes in {} s → {}", all.size(), meta.get("seconds"), dir.getAbsolutePath());
        System.exit(SpringApplication.exit(ctx, () -> 0));
    }
}
