"""Score a completed independent review without counting missing data as a pass."""
import argparse
import json
import math
from pathlib import Path


def targets(values):
    if not isinstance(values, list) or any(not isinstance(value, str) or not value.strip() for value in values):
        raise ValueError("Target lists must contain nonempty string identifiers")
    if len(set(values)) != len(values):
        raise ValueError("Duplicate target identifier")
    return set(values)


def score(data):
    k = data["k"]
    if type(k) is not int or k < 1:
        raise ValueError("k must be a positive integer")
    totals = dict(tp=0, fp=0, fn=0, hits=0, ranked_cases=0)
    manual = assisted = 0
    revisions = set()
    pending = []
    seen = set()
    for case in data["cases"]:
        name = case["id"]
        if name in seen:
            raise ValueError(f"Duplicate case: {name}")
        seen.add(name)
        if not (
            case["reviewer"] and case["evidence"] and case["gold_frozen_before_results"] is True
            and case["adjudication_complete"] is True and case["revision"] and data["devsphere_revision"]
            and all(case[key] is not None for key in ("expected_structure", "predicted_structure", "expected_tests", "ranked_tests"))
        ):
            pending.append(name)
            continue
        expected = targets(case["expected_structure"])
        predicted = targets(case["predicted_structure"])
        expected_tests = targets(case["expected_tests"])
        targets(case["ranked_tests"])
        if not expected or not expected_tests:
            raise ValueError(f"{name}: include eligible structure and test ground truth")
        totals["tp"] += len(expected & predicted)
        totals["fp"] += len(predicted - expected)
        totals["fn"] += len(expected - predicted)
        totals["hits"] += bool(expected_tests.intersection(case["ranked_tests"][:k]))
        totals["ranked_cases"] += 1
        revisions.add(case["revision"])
        times = [case["manual_seconds"], case["assisted_seconds"]]
        if case["comparable_timing"] is not True or None in times:
            pending.append(f"{name} (timing)")
            continue
        if any(type(value) not in (int, float) or not math.isfinite(value) or value <= 0 for value in times):
            raise ValueError(f"{name}: times must be finite and positive")
        manual += times[0]
        assisted += times[1]
    tp, fp, fn = (totals[key] for key in ("tp", "fp", "fn"))
    metrics = {
        "structure_precision": tp / (tp + fp) if tp + fp else None,
        "structure_recall": tp / (tp + fn) if tp + fn else None,
        f"test_hit_at_{k}": totals["hits"] / totals["ranked_cases"] if totals["ranked_cases"] else None,
        "time_reduction": 1 - assisted / manual if manual else None,
    }
    thresholds = dict(zip(metrics, (0.90, 0.90, 0.80, 0.50)))
    eligible = not pending and len(revisions) >= 2
    return {
        "status": "pending" if not eligible else "met_on_reviewed_sample" if all(
            value is not None and value >= thresholds[key] for key, value in metrics.items()
        ) else "not_met_on_reviewed_sample",
        "distinct_revisions": len(revisions),
        "pending": pending,
        "counts": totals,
        "seconds": {"manual": manual, "assisted": assisted},
        "metrics": metrics,
        "thresholds": thresholds,
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    try:
        print(json.dumps(score(json.loads(parser.parse_args().input.read_text(encoding="utf-8"))), indent=2))
    except (OSError, ValueError, KeyError, TypeError) as error:
        parser.exit(2, f"Invalid evaluation input: {error}\n")
