#!/usr/bin/env python3
"""Summarise tools/performance/profile-ab.sh output: cold-start median per variant and B vs A,
plus (optional second file) the median OwnTVPerf startup timeline per stamp."""
import re
import statistics as st
import sys

rows = [line for line in open(sys.argv[1]) if line.strip()]
med = {}
for v in "AB":
    ts = [int(x) for line in rows if line.startswith(v + " ")
          for x in re.search(r"coldstart_ms=([0-9 ]+)", line).group(1).split()]
    if not ts:
        print(v, "no samples")
        continue
    jank = [m.group(1) for line in rows if line.startswith(v + " ")
            for m in [re.search(r"Janky frames: (\d+)", line)] if m]
    med[v] = st.median(ts)
    q = st.quantiles(ts, n=4) if len(ts) > 1 else [ts[0]] * 3
    print(f"{v} cold start median {med[v]:.0f} ms (IQR {q[0]:.0f}-{q[2]:.0f}) mean {st.mean(ts):.0f} n {len(ts)} janky {jank}")
if "A" in med and "B" in med:
    d = med["B"] - med["A"]
    print(f"B - A: {d:+.0f} ms ({100 * d / med['A']:+.1f} %)")

if len(sys.argv) > 2:
    stamps = {}  # label -> variant -> [ms]
    order = []
    for line in open(sys.argv[2]):
        if not line.strip():
            continue
        v = line[0]
        for label, ms in re.findall(r"([a-z-]+) @(-?\d+)ms", line):
            if label not in stamps:
                order.append(label)
            stamps.setdefault(label, {}).setdefault(v, []).append(int(ms))
    if order:
        print("OwnTVPerf timeline, median ms since Application.onCreate (n per variant):")
        for label in sorted(order, key=lambda k: st.median(sum(stamps[k].values(), []))):
            cells = []
            for v in "AB":
                xs = stamps[label].get(v)
                cells.append(f"{v} {st.median(xs):6.0f} (n {len(xs):2d})" if xs else f"{v}      - (n  0)")
            print(f"  {label:26s} " + "  ".join(cells))
