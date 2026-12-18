#!/usr/bin/env python3
"""Summarise tools/performance/profile-ab.sh output: cold-start median per variant and B vs A."""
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
