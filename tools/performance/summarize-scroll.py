"""Per-frame UI-thread cost of a D-pad scroll trace (tools/performance/trace-scroll.sh).

For every Choreographer#doFrame on the app's main thread: wall time, and the time the thread was
actually Running inside it (the part that is our code on the UI thread, not the wait for RenderThread,
which the emulator's software GPU inflates). Prints percentiles and the slices that cost the most."""
import statistics as st
import sys
from perfetto.trace_processor import TraceProcessor

trace, pkg, label = sys.argv[1], sys.argv[2], sys.argv[3]
tp = TraceProcessor(trace=trace)
q = lambda sql: list(tp.query(sql))
main = q(f"""select thread.utid as utid from thread join process using(upid)
where process.name like '{pkg}%' and thread.tid = process.pid""")
if not main:
    print(f"{label}: app not in trace"); sys.exit(0)
u = main[0].utid
frames = q(f"""
select s.id as id, s.ts as ts, s.dur as dur,
  (select coalesce(sum(max(0, min(t.ts + t.dur, s.ts + s.dur) - max(t.ts, s.ts))), 0) from thread_state t
   where t.utid = {u} and t.state = 'Running' and t.ts < s.ts + s.dur and t.ts + t.dur > s.ts) as run
from slice s join thread_track tt on s.track_id = tt.id
where tt.utid = {u} and s.depth = 0 and s.name like 'Choreographer#doFrame%'""")
if not frames:
    print(f"{label}: no frames"); sys.exit(0)
run = sorted(f.run / 1e6 for f in frames)
wall = sorted(f.dur / 1e6 for f in frames)
pct = lambda xs, p: xs[min(len(xs) - 1, int(p * len(xs)))]
print(f"== {label}: {len(frames)} frames | UI-thread running ms p50 {pct(run, .5):.1f} p90 {pct(run, .9):.1f} "
      f"max {run[-1]:.1f} sum {sum(run):.0f} | >16ms {sum(r > 16 for r in run)} >33ms {sum(r > 33 for r in run)} "
      f"| wall p50 {pct(wall, .5):.1f} p90 {pct(wall, .9):.1f}")
for r in q(f"""
select s.name as name, count(*) as n, sum(s.dur) as total, max(s.dur) as mx
from slice s join thread_track tt on s.track_id = tt.id
where tt.utid = {u} and s.depth between 1 and 6 and s.name not in ('traversal', 'draw', 'postAndWait', 'measure', 'layout')
group by 1 order by total desc limit 18"""):
    print(f"   {r.total / 1e6:7.1f} ms total {r.mx / 1e6:6.1f} max n={r.n:4d}  {r.name[:100]}")
tp.close()
