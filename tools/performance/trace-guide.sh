#!/usr/bin/env bash
# Diagnosis: opening the Guide in a fresh process under Perfetto, then the main thread's longest frame.
set -uo pipefail
qa=tv.mintv.app.qa
comp=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $qa | tail -1 | tr -d '\r')
sed 's/duration_ms: 8000/duration_ms: 7000/' > /tmp/guide.cfg <<CFG
buffers { size_kb: 131072 fill_policy: RING_BUFFER }
data_sources { config { name: "linux.process_stats" process_stats_config { scan_all_processes_on_start: true } } }
data_sources { config { name: "linux.ftrace" ftrace_config {
  ftrace_events: "sched/sched_switch" ftrace_events: "sched/sched_wakeup"
  atrace_categories: "view" atrace_categories: "gfx" atrace_categories: "dalvik" atrace_categories: "input"
  atrace_apps: "*"
} } }
duration_ms: 8000
CFG
adb push /tmp/guide.cfg /data/local/tmp/guide.cfg >/dev/null
adb shell am force-stop $qa; sleep 2
adb shell am start -W -n "$comp" >/dev/null; sleep 8
for _ in 1 2 3 4 5 6 7; do adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 0.18; done; sleep 0.5
adb shell 'cat /data/local/tmp/guide.cfg | perfetto --txt -c - -o /data/misc/perfetto-traces/guide.pftrace -d' >/dev/null
sleep 1; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 7
adb pull /data/misc/perfetto-traces/guide.pftrace ab/guide.pftrace >/dev/null || { echo "no guide trace"; exit 0; }
python3 -m pip install --quiet --user perfetto >/dev/null 2>&1 || true
echo "Guide open trace (B):"; python3 tools/performance/summarize-trace.py ab/guide.pftrace $qa | sed 's/^/guide-trace /'
