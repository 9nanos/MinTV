"""Summarise a cold-start Perfetto trace (tools/performance/trace-start.sh): the app's main thread
and RenderThread slices, the slice tree of the longest frame, and what state the main thread was in
during that frame (running, sleeping/waiting, runnable)."""
import sys
from perfetto.trace_processor import TraceProcessor

trace, pkg = sys.argv[1], sys.argv[2]
tp = TraceProcessor(trace=trace)


def q(sql):
    return list(tp.query(sql))


threads = q(f"""
select utid, thread.name as tname, thread.tid as tid, process.pid as pid, upid from thread join process using(upid)
where process.name like '{pkg}%' and (thread.tid = process.pid or thread.name = 'RenderThread')""")
if not threads:
    print("app process not in trace"); sys.exit(0)
main = next((t for t in threads if t.tid == t.pid), None)
utids = ",".join(str(t.utid) for t in threads)
start = q(f"select min(ts) as t from slice join thread_track tt on slice.track_id = tt.id where tt.utid in ({utids})")[0].t
ms = lambda ns: f"{ns / 1e6:7.1f}"

print("== Top slices (main thread and RenderThread, depth <= 4, by total) ==")
for r in q(f"""
select thread.name as tname, slice.name as name, count(*) as n, sum(dur) as total, max(dur) as mx
from slice join thread_track tt on slice.track_id = tt.id join thread using(utid)
where tt.utid in ({utids}) and depth <= 4 group by 1, 2 order by total desc limit 45"""):
    print(f"{ms(r.total)} ms total {ms(r.mx)} max n={r.n:4d}  [{r.tname}] {r.name[:110]}")

# Roadmap A2g: every shader program Skia compiles on a cache miss, named by the draw op it was compiled for
# (the nearest ancestor slice that is an op, e.g. FillRectOp, AAConvexPathOp, DrawAtlasPathOp). The first
# frame of a fresh install compiles one program per new kind of draw; fewer names here means fewer programs.
SHADER_SLICE = "shader_compile"


def shader_program(ancestors):
    """The op a shader_compile slice belongs to, from its ancestors' names (outermost first)."""
    for name in reversed(ancestors):
        if name and name.endswith("Op") and name != SHADER_SLICE:
            return name
    return next((n for n in reversed(ancestors) if n and n not in (SHADER_SLICE, "cache_miss")), "?")


compiles = q(f"""
select slice.id as id, slice.ts as ts, slice.dur as dur from slice join thread_track tt on slice.track_id = tt.id
join thread using(utid) where tt.utid in ({utids}) and thread.name = 'RenderThread' and slice.name = '{SHADER_SLICE}'
order by slice.ts""")
programs = {}
for c in compiles:
    names = [a.name for a in q(f"select name from ancestor_slice({c.id}) order by depth")]
    entry = programs.setdefault(shader_program(names), [0, 0, c.ts])
    entry[0] += 1
    entry[1] += c.dur
print(f"\n== {SHADER_SLICE} on RenderThread: {len(compiles)} slices, {ms(sum(c.dur for c in compiles))} ms, "
      f"{len(programs)} programs (A2g) ==")
for name, (n, total, first) in sorted(programs.items(), key=lambda kv: kv[1][2]):
    print(f"{ms(total)} ms n={n:3d} first @{ms(first - start)} ms  {name}")

if main:
    frames = q(f"""
select slice.id as id, slice.ts as ts, slice.dur as dur, slice.name as name from slice join thread_track tt on slice.track_id = tt.id
where tt.utid = {main.utid} and depth = 0 order by dur desc limit 3""")
    for f in frames:
        print(f"\n== Long main-thread slice @{ms(f.ts - start)} ms +{ms(f.dur)} ms: {f.name[:80]} ==")
        for r in q(f"""
select s.depth as depth, s.name as name, s.ts as ts, s.dur as dur from descendant_slice({f.id}) s
where s.dur >= 3000000 order by s.ts limit 120"""):
            print(f"{'  ' * r.depth}@{ms(r.ts - start)} +{ms(r.dur)} {r.name[:100]}")
        print("-- main thread state in this slice --")
        for r in q(f"""
select state, io_wait, blocked_function, sum(max(0, min(ts + dur, {f.ts + f.dur}) - max(ts, {f.ts}))) as d
from thread_state where utid = {main.utid} and ts < {f.ts + f.dur} and ts + dur > {f.ts}
group by 1, 2, 3 order by d desc limit 8"""):
            print(f"  {r.state} io={r.io_wait} fn={r.blocked_function}: {ms(r.d)} ms")
        print("-- RenderThread slices overlapping it (>= 3 ms) --")
        for r in q(f"""
select slice.name as name, slice.ts as ts, slice.dur as dur, depth from slice join thread_track tt on slice.track_id = tt.id
join thread using(utid) where tt.utid in ({utids}) and thread.name = 'RenderThread' and slice.dur >= 3000000
and slice.ts < {f.ts + f.dur} and slice.ts + slice.dur > {f.ts} order by slice.ts limit 60"""):
            print(f"{'  ' * r.depth}@{ms(r.ts - start)} +{ms(r.dur)} {r.name[:100]}")
tp.close()
