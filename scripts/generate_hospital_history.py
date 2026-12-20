"""Generate a synthetic hospital history dataset for GoldenLink (Pune).

All records are explicitly synthetic (seeded, reproducible) for hackathon
demonstration and trust-score calculation. Not real clinical data.
"""
from __future__ import annotations

import csv
import random
from datetime import date, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA_DIR = ROOT / "data"
OUT_CSV = DATA_DIR / "hospital_history.csv"

HOSPITALS = [
    ("H1", "Sassoon General Hospital, Pune", 0.92, 34, 0.92, 0.95, 33),
    ("H2", "Ruby Hall Clinic", 0.90, 29, 0.80, 0.94, 31),
    ("H3", "Jehangir Hospital", 0.58, 52, 0.72, 0.86, 38),
    ("H4", "Deenanath Mangeshkar Hospital", 0.95, 25, 0.95, 0.97, 29),
    ("H5", "Sahyadri Hospital, Deccan", 0.62, 58, 0.55, 0.84, 41),
    ("H6", "Aditya Birla Memorial Hospital, Chinchwad", 0.85, 39, 0.62, 0.91, 35),
]

SEVERITIES = ["low", "medium", "high", "critical"]
DECLINE_REASONS = [
    "No trauma bay free",
    "CT scanner maintenance",
    "No ICU bed available",
    "Specialist unavailable",
]


def main() -> None:
    rng = random.Random(42)
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    start_date = date(2026, 6, 1)
    rows = []
    case_num = 1001

    for hid, name, acc_p, ack_mu, fresh_p, hand_p, hand_mu in HOSPITALS:
        for _ in range(40):
            d = start_date + timedelta(days=rng.randint(0, 195))
            sev = rng.choices(SEVERITIES, weights=[10, 30, 40, 20])[0]
            fresh = rng.random() < fresh_p
            accepted = rng.random() < acc_p
            ack_sec = max(8, int(rng.gauss(ack_mu, 10)))
            if not accepted:
                ack_sec = max(15, int(rng.gauss(ack_mu + 12, 14)))
                reason = rng.choice(DECLINE_REASONS)
                handover_ok = ""
                handover_min = ""
            else:
                reason = ""
                handover_ok = rng.random() < hand_p
                handover_min = max(16, int(rng.gauss(hand_mu, 7))) if handover_ok else ""
            rows.append(
                {
                    "case_id": f"HIST-{case_num}",
                    "hospital_id": hid,
                    "hospital_name": name,
                    "incident_date": d.isoformat(),
                    "injury_severity": sev,
                    "accepted": str(accepted).lower(),
                    "decline_reason": reason,
                    "ack_time_sec": ack_sec,
                    "readiness_was_fresh": str(fresh).lower(),
                    "handover_completed": str(handover_ok).lower() if handover_ok != "" else "",
                    "handover_time_min": handover_min,
                    "data_source": "synthetic_seed_42",
                }
            )
            case_num += 1

    with OUT_CSV.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)

    print(f"Wrote {len(rows)} synthetic history rows to {OUT_CSV}")


if __name__ == "__main__":
    main()
