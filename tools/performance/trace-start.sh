#!/usr/bin/env bash
# One cold start of the installed app under Perfetto (atrace view/gfx/dalvik + app sections, sched),
# then a summary of the main thread and RenderThread: what the longest frame spends its time on.
# Run after profile-ab.sh (the last installed variant, normally B). Needs a rooted emulator.
set -uo pipefail
qa=tv.mintv.app.qa
out=ab/start.pftrace
comp=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $qa | tail -1 | tr -d '\r')
cat > /tmp/perfetto.cfg <<CFG
buffers { size_kb: 131072 fill_policy: RING_BUFFER }
data_sources { config { name: "linux.process_stats" process_stats_config { scan_all_processes_on_start: true } } }
data_sources { config { name: "linux.ftrace" ftrace_config {
  ftrace_events: "sched/sched_switch" ftrace_events: "sched/sched_wakeup" ftrace_events: "task/task_newtask" ftrace_events: "task/task_rename"
  atrace_categories: "view" atrace_categories: "gfx" atrace_categories: "dalvik" atrace_categories: "am"
  atrace_categories: "wm" atrace_categories: "input"
  atrace_apps: "*"
} } }
duration_ms: 8000
CFG
adb push /tmp/perfetto.cfg /data/local/tmp/perfetto.cfg >/dev/null
adb shell am force-stop $qa; sleep 2
adb shell 'cat /data/local/tmp/perfetto.cfg | perfetto --txt -c - -o /data/misc/perfetto-traces/start.pftrace -d' | tail -1
sleep 1
adb shell am start -W -n $comp | grep TotalTime
sleep 9
adb pull /data/misc/perfetto-traces/start.pftrace $out >/dev/null || { echo "no trace"; exit 0; }
python3 -m pip install --quiet --user perfetto >/dev/null 2>&1 || pip install --quiet perfetto >/dev/null 2>&1
python3 tools/performance/summarize-trace.py $out $qa | tee ab/trace-summary.txt
