"""Compute GoldenLink hospital trust scores from historical case data.

Reads data/hospital_history.csv and writes:
  - data/hospital_trust_scores.json
  - data/hospital_trust_scores.csv

Formula (0-100 scale, transparent weighted components):
  - Acceptance rate            : 30%
  - Acknowledgement speed      : 20%  (<=15s -> 1.0, >=90s -> 0.0)
  - Readiness freshness rate   : 20%
  - Handover completion rate   : 20%  (among accepted cases)
  - On-time handover (<=40 min): 10%  (among completed handovers)

Applies mild Bayesian smoothing (prior weight = 5 cases, prior mean = 0.70)
so hospitals with fewer historical records are not unfairly skewed.
All calculations run over synthetic prototype data.
"""
from __future__ import annotations

import csv
import json
from collections import defaultdict
from pathlib import Path
from statistics import mean

ROOT = Path(__file__).resolve().parent.parent
DATA_DIR = ROOT / "data"
IN_CSV = DATA_DIR / "hospital_history.csv"
OUT_JSON = DATA_DIR / "hospital_trust_scores.json"
OUT_CSV = DATA_DIR / "hospital_trust_scores.csv"

WEIGHTS = {
    "acceptance_rate": 0.30,
    "ack_speed_score": 0.20,
    "readiness_freshness_rate": 0.20,
    "handover_completion_rate": 0.20,
    "ontime_handover_rate": 0.10,
}

PRIOR_WEIGHT = 5
PRIOR_MEAN = 0.70


def clamp(x: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return max(lo, min(hi, x))


def smooth(successes: float, total: int) -> float:
    return (successes + PRIOR_WEIGHT * PRIOR_MEAN) / (total + PRIOR_WEIGHT)


def tier_for(score: float) -> str:
    if score >= 80:
        return "High"
    if score >= 65:
        return "Medium"
    return "Needs review"


def main() -> None:
    grouped: dict[str, list[dict[str, str]]] = defaultdict(list)
    with IN_CSV.open("r", newline="", encoding="utf-8") as f:
        for row in csv.DictReader(f):
            grouped[row["hospital_id"]].append(row)

    results = []
    for hid in sorted(grouped.keys()):
        rows = grouped[hid]
        name = rows[0]["hospital_name"]
        n = len(rows)

        accepted_rows = [r for r in rows if r["accepted"] == "true"]
        fresh_rows = [r for r in rows if r["readiness_was_fresh"] == "true"]
        completed_rows = [r for r in accepted_rows if r["handover_completed"] == "true"]
        ontime_rows = [r for r in completed_rows if int(r["handover_time_min"]) <= 40]
        avg_ack = mean(int(r["ack_time_sec"]) for r in rows)
        avg_handover = (
            mean(int(r["handover_time_min"]) for r in completed_rows) if completed_rows else 45.0
        )

        acc_rate_raw = len(accepted_rows) / n
        fresh_rate_raw = len(fresh_rows) / n
        hand_rate_raw = len(completed_rows) / len(accepted_rows) if accepted_rows else 0.0
        ontime_raw = len(ontime_rows) / len(completed_rows) if completed_rows else 0.0
        ack_speed = clamp(1.0 - (avg_ack - 15.0) / 75.0)

        acc_rate = smooth(len(accepted_rows), n)
        fresh_rate = smooth(len(fresh_rows), n)
        hand_rate = smooth(len(completed_rows), len(accepted_rows))
        ontime_rate = smooth(len(ontime_rows), len(completed_rows))

        score = round(
            100.0
            * (
                WEIGHTS["acceptance_rate"] * acc_rate
                + WEIGHTS["ack_speed_score"] * ack_speed
                + WEIGHTS["readiness_freshness_rate"] * fresh_rate
                + WEIGHTS["handover_completion_rate"] * hand_rate
                + WEIGHTS["ontime_handover_rate"] * ontime_rate
            ),
            1,
        )

        results.append(
            {
                "hospital_id": hid,
                "hospital_name": name,
                "cases_evaluated": n,
                "acceptance_rate": round(acc_rate_raw, 3),
                "avg_ack_time_sec": round(avg_ack, 1),
                "ack_speed_score": round(ack_speed, 3),
                "readiness_freshness_rate": round(fresh_rate_raw, 3),
                "handover_completion_rate": round(hand_rate_raw, 3),
                "ontime_handover_rate": round(ontime_raw, 3),
                "avg_handover_min": round(avg_handover, 1),
                "trust_score": score,
                "trust_tier": tier_for(score),
                "data_note": "Computed from synthetic history dataset (seed 42)",
            }
        )

    results.sort(key=lambda r: r["trust_score"], reverse=True)

    payload = {
        "model": "GoldenLink Trust Score v1 (weighted historical reliability)",
        "data_source": "data/hospital_history.csv (synthetic, seed 42)",
        "weights": WEIGHTS,
        "smoothing": {"prior_weight": PRIOR_WEIGHT, "prior_mean": PRIOR_MEAN},
        "hospitals": results,
    }

    with OUT_JSON.open("w", encoding="utf-8") as f:
        json.dump(payload, f, indent=2)

    with OUT_CSV.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=list(results[0].keys()))
        writer.writeheader()
        writer.writerows(results)

    print("GoldenLink Hospital Trust Scores (from synthetic history):")
    print("-" * 92)
    print(f"{'ID':<4} {'Hospital':<44} {'Cases':>5} {'Acc%':>6} {'Ack(s)':>7} {'Fresh%':>7} {'Score':>6}  Tier")
    print("-" * 92)
    for r in results:
        print(
            f"{r['hospital_id']:<4} {r['hospital_name']:<44} {r['cases_evaluated']:>5} "
            f"{r['acceptance_rate']*100:>5.1f}% {r['avg_ack_time_sec']:>7.1f} "
            f"{r['readiness_freshness_rate']*100:>6.1f}% {r['trust_score']:>6.1f}  {r['trust_tier']}"
        )
    print("-" * 92)
    print(f"Saved: {OUT_JSON}")
    print(f"Saved: {OUT_CSV}")


if __name__ == "__main__":
    main()
