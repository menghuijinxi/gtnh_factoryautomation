"""Summarize recorded client frame intervals; discard each phase's first 5 seconds."""
import csv
import json
import math
import statistics
import sys
from pathlib import Path

source = Path(sys.argv[1] if len(sys.argv) > 1 else "build/diagnostics/frame-time")
groups = {}
with (source / "frames.csv").open(encoding="utf-8") as f:
    for row in csv.DictReader(f):
        if not row.get("frame_ms") or any(v is None or v == "" for v in row.values()):
            continue
        groups.setdefault(row["phase"], []).append(row)
result = {}
for phase, rows in groups.items():
    start = int(rows[0]["nano_time"])
    rows = [r for r in rows if int(r["nano_time"]) - start >= 5_000_000_000]
    if len(rows) < 30:
        continue
    rows.sort(key=lambda r: float(r["frame_ms"]), reverse=True)
    times = [float(r["frame_ms"]) for r in rows]
    tail = rows[:max(1, math.ceil(len(rows) * .01))]
    mean = lambda key, rs=rows: statistics.mean(float(r[key]) for r in rs)
    seconds = sum(times) / 1000
    metrics = [k for k in rows[0] if k.endswith("_ms") and k != "frame_ms"]
    counts = [k for k in rows[0] if k.endswith("_count")]
    result[phase] = {
        "frames": len(rows), "seconds": round(seconds, 2),
        "average_fps": round(1000 / statistics.mean(times), 2),
        "one_percent_low": round(1000 / mean("frame_ms", tail), 2),
        "p99_ms": round(sorted(times)[min(len(times)-1, math.ceil(len(times)*.99)-1)], 3),
        "max_ms": round(max(times), 3),
        "over_33ms": sum(t > 33.333 for t in times),
        "over_50ms": sum(t > 50 for t in times),
        "average_ms": {k: round(mean(k), 4) for k in metrics},
        "slowest_one_percent_ms": {k: round(mean(k, tail), 4) for k in metrics},
        "counts_per_second": {k: round(sum(float(r[k]) for r in rows) / seconds, 2) for k in counts},
        "slowest_frames": [{k: r[k] for k in ["nano_time", "frame_ms", "x", "z", "yaw", "pitch"] + metrics if k in r} for r in rows[:12]],
    }
(source / "summary.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
for phase, r in result.items():
    print(f"{phase:24s} {r['seconds']:6.1f}s {r['frames']:6d} frames avg {r['average_fps']:7.1f} low {r['one_percent_low']:6.1f} P99 {r['p99_ms']:6.1f}ms max {r['max_ms']:6.1f}ms")
    hot = sorted(r["slowest_one_percent_ms"].items(), key=lambda x:x[1], reverse=True)
    print("  slow frames:", ", ".join(f"{k}={v:.2f}" for k,v in hot[:9]))
