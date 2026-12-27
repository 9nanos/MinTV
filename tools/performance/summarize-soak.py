#!/usr/bin/env python3
"""Summarise a soak run (PerformanceJourneyTest#soak) against the Chromecast budget.

Budget (docs/performance/chromecast-budget.md): PSS < 250 MB while browsing, < 350 MB while
playing, Java heap < 96 MB. A leak is a line that keeps rising: browsing PSS (sampled after a GC,
once per cycle) that grows more than LEAK_GROWTH_MB from the start to the end AND keeps rising at
more than LEAK_SLOPE_MB_PER_10MIN, or a thread count that grows by more than LEAK_THREADS.

The emulator is not a Chromecast: absolute numbers are indicative, the trend is what counts.
On the emulator (default) a budget breach is a warning; pass --device for a real Chromecast run,
where it fails. Exit code 1 on a leak, a run that could not finish, or (with --device) a breach.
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


def main(path, device=False):
    data = json.load(open(path))
    samples = data["samples"]
    failures = data.get("failures", [])
    # The first cycle warms caches up; the trend starts from the second.
    browse = [r for r in samples if r["phase"] == "browsing" and r["cycle"] >= 2]
    play = [r for r in samples if r["phase"] == "playing" and r["cycle"] >= 2]
    problems = []
    warnings = []
    over_budget = problems if device else warnings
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
            over_budget.append(f"{name} PSS peak {peak:.0f} MB over the {budget} MB budget")
    heap_rows = [r for r in samples if r.get("java_heap_kib", -1) >= 0 and r["cycle"] >= 2]
    if heap_rows:
        heap_peak = max(mb(r["java_heap_kib"]) for r in heap_rows)
        lines.append(f"Java heap: peak {heap_peak:.0f} MB (budget {JAVA_HEAP_MB}), trend {slope_per_10min(heap_rows, 'java_heap_kib'):+.1f} MB/10 min")
        if heap_peak > JAVA_HEAP_MB:
            over_budget.append(f"Java heap peak {heap_peak:.0f} MB over the {JAVA_HEAP_MB} MB budget")
    if browse:
        growth = edge(browse, "pss_kib", True) - edge(browse, "pss_kib", False)
        if growth > LEAK_GROWTH_MB and slope_per_10min(browse, "pss_kib") > LEAK_SLOPE_MB_PER_10MIN:
            problems.append(f"browsing PSS grew {growth:.0f} MB and is still rising: likely a leak")
        parts = []
        for key, label in (("java_heap_kib", "java"), ("native_heap_kib", "native"), ("graphics_kib", "graphics"),
                           ("code_kib", "code"), ("private_other_kib", "other"), ("system_kib", "system")):
            rows = [r for r in browse if r.get(key, -1) >= 0]
            if rows:
                parts.append(f"{label} {edge(rows, key, False):.0f}->{edge(rows, key, True):.0f}")
        if parts:
            lines.append("browsing parts (MB, start->end): " + ", ".join(parts))
        threads = [r["threads"] for r in browse if r.get("threads", -1) >= 0]
        if threads:
            lines.append(f"Threads: start {threads[0]}, end {threads[-1]}, max {max(threads)}")
            binder = sum(v for n, v in (data.get("threads_end") or {}).items() if n.startswith("binder:")) - \
                sum(v for n, v in (data.get("threads_cycle2") or {}).items() if n.startswith("binder:"))
            if threads[-1] - threads[0] - max(binder, 0) > LEAK_THREADS:
                problems.append(f"thread count grew by {threads[-1] - threads[0]}: likely a thread leak")
    start_names, end_names = data.get("threads_cycle2") or {}, data.get("threads_end") or {}
    grown = sorted(((end_names.get(n, 0) - start_names.get(n, 0), n) for n in set(start_names) | set(end_names)), reverse=True)
    # Binder threads are the system's own pool (max 16 per process): growth up to that cap is not a leak.
    grown = [f"{n} {d:+d}" for d, n in grown if d > 0 and not n.startswith("binder:")]
    if grown:
        lines.append("Thread groups that grew since cycle 2: " + ", ".join(grown[:10]))
    # B38: a channel that does not play again after the set woke or the network came back is a state the
    # viewer cannot leave by waiting; any one of them fails the run.
    for step, label in (("woke", "sleep and wake"), ("network-back", "network drop")):
        ok = sum(1 for r in samples if r["phase"] == step)
        stuck = sum(1 for f in failures if f.get("step") == step)
        if ok or stuck:
            lines.append(f"After {label}: played again {ok} times, stuck {stuck} times")
        if stuck:
            problems.append(f"the channel stayed stopped after {label} ({stuck} times)")
    # Native heap holds the decoded images, bounded by the image cache. Native minus that cache is what can
    # leak; printed per cycle so a run's log shows whether it levels off.
    nat = [r for r in browse if r.get("image_cache_kib", -1) >= 0]
    if nat:
        lines.append("Native heap minus image cache per browsing cycle (MB): " +
                     " ".join(str((r["native_heap_kib"] - r["image_cache_kib"]) // 1024) for r in nat))
        lines.append("mpv loaded per browsing cycle: " + "".join("M" if r.get("mpv_loaded") else "." for r in nat))
        lines.append("Image cache per browsing cycle (MB): " + " ".join(str(r["image_cache_kib"] // 1024) for r in nat))
    if len(failures) >= 3:
        problems.append("the run stopped after three stuck cycles")
    for f in failures:
        lines.append(f"stuck cycle {f['cycle']}: {f['error']}")
    for w in warnings:
        lines.append("WARNING (emulator, not a Chromecast): " + w)
    lines.append("RESULT: " + ("FAIL - " + "; ".join(problems) if problems else "PASS"))
    print("\n".join(lines))
    return 1 if problems else 0


if __name__ == "__main__":
    args = [a for a in sys.argv[1:] if a != "--device"]
    sys.exit(main(args[0], device="--device" in sys.argv[1:]))
