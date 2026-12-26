"""Summarise digital-twin outcomes (data/twin/twin_outcomes.csv) into data/twin/twin_results.json.

Paired bootstrap (resampling crashes, or whole pile-ups) gives 95% intervals for the
B0 -> full-system differences. Usage: python tools/twin_report.py
"""
import csv
import json
import random
import statistics
from collections import defaultdict
from pathlib import Path

DATA = Path(__file__).resolve().parent.parent / "data" / "twin"
rows = list(csv.DictReader(open(DATA / "twin_outcomes.csv", encoding="utf8")))
for r in rows:
    r["handover_min"] = float(r["handover_s"]) / 60
    r["on_scene_min"] = float(r["on_scene_s"]) / 60
    for k in ("met", "dead_end", "double_dispatch", "no_accept"):
        r[k] = r[k] == "true"
    r["ops"] = int(r["ops"])

by = defaultdict(list)
for r in rows:
    by[(r["workload"], r["cfg"])].append(r)


def pct(xs, p):
    xs = sorted(xs)
    return xs[min(len(xs) - 1, int(round(p * (len(xs) - 1))))]


def summary(rs, workload):
    h = [r["handover_min"] for r in rs]
    out = {
        "n": len(rs),
        "median_min": round(statistics.median(h), 1),
        "p90_min": round(pct(h, 0.90), 1),
        "p95_min": round(pct(h, 0.95), 1),
        "on_scene_median_min": round(statistics.median(r["on_scene_min"] for r in rs), 1),
        "met_target_pct": round(100 * sum(r["met"] for r in rs) / len(rs), 1),
        "dead_end_pct": round(100 * sum(r["dead_end"] for r in rs) / len(rs), 1),
        "ops_per_incident": round(sum(r["ops"] for r in rs) / len(rs), 2),
        "met_by_level_pct": {},
    }
    for prof in ("PLATINUM_10", "GOLDEN_60", "STANDARD"):
        sub = [r for r in rs if r["profile"] == prof]
        if sub:
            out["met_by_level_pct"][prof] = round(100 * sum(r["met"] for r in sub) / len(sub), 1)
    if workload == "M":
        clusters = defaultdict(list)
        for r in rs:
            clusters[r["cluster"]].append(r)
        out["double_dispatch_pct_of_pileups"] = round(
            100 * sum(any(x["double_dispatch"] for x in c) for c in clusters.values()) / len(clusters), 1)
        out["max_cross_incident_median_min"] = round(
            statistics.median(max(x["handover_min"] for x in c) for c in clusters.values()), 1)
    return out


results = {"configs": {}}
for (w, cfg), rs in sorted(by.items()):
    results["configs"].setdefault(w, {})[cfg] = summary(rs, w)


def paired(base_rows, full_rows, unit):
    """Bootstrap B0 vs full system over crashes (S) or pile-ups (M)."""
    def key(r):
        return r["cluster"] if unit == "cluster" else r["crash"]
    b, f = defaultdict(list), defaultdict(list)
    for r in base_rows:
        b[(r["workload"], key(r))].append(r)
    for r in full_rows:
        f[(r["workload"], key(r))].append(r)
    units = sorted(set(b) & set(f))
    rng = random.Random(7)

    def stats(sample):
        bb = [r for u in sample for r in b[u]]
        ff = [r for u in sample for r in f[u]]
        return (statistics.median(r["handover_min"] for r in bb), statistics.median(r["handover_min"] for r in ff),
                pct([r["handover_min"] for r in bb], 0.9), pct([r["handover_min"] for r in ff], 0.9),
                100 * sum(r["met"] for r in bb) / len(bb), 100 * sum(r["met"] for r in ff) / len(ff),
                100 * sum(r["dead_end"] for r in bb) / len(bb), 100 * sum(r["dead_end"] for r in ff) / len(ff))

    point = stats(units)
    boots = [stats([rng.choice(units) for _ in units]) for _ in range(1000)]

    def ci(i, j):
        d = sorted(x[j] - x[i] for x in boots)
        return [round(d[25], 1), round(d[974], 1)]

    return {
        "units": len(units),
        "median_min": [round(point[0], 1), round(point[1], 1)], "median_diff_ci95": ci(0, 1),
        "p90_min": [round(point[2], 1), round(point[3], 1)], "p90_diff_ci95": ci(2, 3),
        "met_pct": [round(point[4], 1), round(point[5], 1)], "met_diff_ci95": ci(4, 5),
        "dead_end_pct": [round(point[6], 1), round(point[7], 1)], "dead_end_diff_ci95": ci(6, 7),
    }


s_b0, s_b7 = by[("S", "B0")], by[("S", "B7")]
m_b0, m_b7 = by[("M", "B0")], by[("M", "B7")]
results["b0_vs_b7"] = {
    "single": paired(s_b0, s_b7, "crash"),
    "pileup": paired(m_b0, m_b7, "cluster"),
    "all": paired(s_b0 + m_b0, s_b7 + m_b7, "crash"),
}
results["b6_vs_b7_pileup"] = paired(by[("M", "B6")], m_b7, "cluster")
json.dump(results, open(DATA / "twin_results.json", "w", encoding="utf8"), indent=1)

print(f"{'wl':3}{'cfg':4}{'n':>6}{'med':>7}{'p90':>7}{'p95':>7}{'scene':>7}{'met%':>7}{'dead%':>7}{'ops':>6}  by level P/G/S   dd%  maxX")
for w in ("S", "M"):
    for cfg, s in results["configs"][w].items():
        lv = "/".join(f"{v:.0f}" for v in s["met_by_level_pct"].values())
        extra = f"  {s.get('double_dispatch_pct_of_pileups', '')}  {s.get('max_cross_incident_median_min', '')}"
        print(f"{w:3}{cfg:4}{s['n']:>6}{s['median_min']:>7}{s['p90_min']:>7}{s['p95_min']:>7}{s['on_scene_median_min']:>7}"
              f"{s['met_target_pct']:>7}{s['dead_end_pct']:>7}{s['ops_per_incident']:>6}  {lv:14}{extra}")
print(json.dumps({k: results[k] for k in ("b0_vs_b7", "b6_vs_b7_pileup")}, indent=1))
