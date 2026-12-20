#!/usr/bin/env python3
"""Summarise a soak run (PerformanceJourneyTest#soak) against the Chromecast budget.

Budget (docs/performance/chromecast-budget.md): PSS < 250 MB while browsing, < 350 MB while
playing, Java heap < 96 MB. A leak is a line that keeps rising: browsing PSS (sampled after a GC,
once per cycle) that grows more than LEAK_GROWTH_MB from the start to the end AND keeps rising at
more than LEAK_SLOPE_MB_PER_10MIN, or a thread count that grows by more than LEAK_THREADS.

The emulator is not a Chromecast: absolute numbers are indicative, the trend is what counts.
Exit code 1 on a budget breach, a leak or a run that could not finish.
"""
import json
import statistics
import sys

BROWSE_PSS_MB = 250
PLAY_PSS_MB = 350
JAVA_HEAP_MB = 96
LEAK_GROWTH_MB = 30
LEAK_SLOPE_MB_PER_10MIN = 5
LEAK_THREADS = 20


def mb(kib):
    return kib / 1024


def slope_per_10min(rows, key):
    """Least-squares slope of rows[key] (KiB) over t_s, in MB per 10 minutes."""
    if len(rows) < 3:
        return 0.0
    xs = [r["t_s"] for r in rows]
    ys = [mb(r[key]) for r in rows]
    mx, my = statistics.fmean(xs), statistics.fmean(ys)
    den = sum((x - mx) ** 2 for x in xs)
    return 0.0 if den == 0 else sum((x - mx) * (y - my) for x, y in zip(xs, ys)) / den * 600


def edge(rows, key, last):
    part = rows[-3:] if last else rows[:3]
    return statistics.median(mb(r[key]) for r in part) if part else 0.0


def main(path):
    data = json.load(open(path))
    samples = data["samples"]
    failures = data.get("failures", [])
    # The first cycle warms caches up; the trend starts from the second.
    browse = [r for r in samples if r["phase"] == "browsing" and r["cycle"] >= 2]
    play = [r for r in samples if r["phase"] == "playing" and r["cycle"] >= 2]
    problems = []
    lines = [f"Soak: {data['minutes']} min, {max((r['cycle'] for r in samples), default=0)} cycles, {len(failures)} stuck cycles"]
    for name, rows, budget in (("browsing", browse, BROWSE_PSS_MB), ("playing", play, PLAY_PSS_MB)):
        if not rows:
            lines.append(f"{name}: no samples")
            continue
        peak = max(mb(r["pss_kib"]) for r in rows)
        start, end = edge(rows, "pss_kib", False), edge(rows, "pss_kib", True)
        slope = slope_per_10min(rows, "pss_kib")
        lines.append(f"{name}: PSS start {start:.0f} MB, end {end:.0f} MB, peak {peak:.0f} MB (budget {budget}), trend {slope:+.1f} MB/10 min")
        if peak > budget:
            problems.append(f"{name} PSS peak {peak:.0f} MB over the {budget} MB budget")
    heap_rows = [r for r in samples if r.get("java_heap_kib", -1) >= 0 and r["cycle"] >= 2]
    if heap_rows:
        heap_peak = max(mb(r["java_heap_kib"]) for r in heap_rows)
        lines.append(f"Java heap: peak {heap_peak:.0f} MB (budget {JAVA_HEAP_MB}), trend {slope_per_10min(heap_rows, 'java_heap_kib'):+.1f} MB/10 min")
        if heap_peak > JAVA_HEAP_MB:
            problems.append(f"Java heap peak {heap_peak:.0f} MB over the {JAVA_HEAP_MB} MB budget")
    if browse:
        growth = edge(browse, "pss_kib", True) - edge(browse, "pss_kib", False)
        if growth > LEAK_GROWTH_MB and slope_per_10min(browse, "pss_kib") > LEAK_SLOPE_MB_PER_10MIN:
            problems.append(f"browsing PSS grew {growth:.0f} MB and is still rising: likely a leak")
        threads = [r["threads"] for r in browse if r.get("threads", -1) >= 0]
        if threads:
            lines.append(f"Threads: start {threads[0]}, end {threads[-1]}, max {max(threads)}")
            if threads[-1] - threads[0] > LEAK_THREADS:
                problems.append(f"thread count grew by {threads[-1] - threads[0]}: likely a thread leak")
    if len(failures) >= 3:
        problems.append("the run stopped after three stuck cycles")
    for f in failures:
        lines.append(f"stuck cycle {f['cycle']}: {f['error']}")
    lines.append("RESULT: " + ("FAIL - " + "; ".join(problems) if problems else "PASS"))
    print("\n".join(lines))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
