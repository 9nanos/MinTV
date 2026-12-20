#!/usr/bin/env bash
# D-pad scrolling on TV (channel grid), Movies and Series under Perfetto, for the installed variant.
# Usage: trace-scroll.sh <label>. Writes ab/scroll-<label>-<screen>.pftrace, a screenshot per screen
# and a summary of the UI thread's own time per frame (tools/performance/summarize-scroll.py).
set -uo pipefail
label="${1:-B}"
qa=tv.mintv.app.qa
comp=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $qa | tail -1 | tr -d '\r')
key() { for k in "$@"; do adb shell input keyevent "KEYCODE_$k"; sleep 0.5; done; }
burst() { local k=$1 n=$2; for _ in $(seq 1 "$n"); do adb shell input keyevent "KEYCODE_$k"; sleep 0.18; done; }
cat > /tmp/scroll.cfg <<CFG
buffers { size_kb: 131072 fill_policy: RING_BUFFER }
data_sources { config { name: "linux.process_stats" process_stats_config { scan_all_processes_on_start: true } } }
data_sources { config { name: "linux.ftrace" ftrace_config {
  ftrace_events: "sched/sched_switch" ftrace_events: "sched/sched_wakeup"
  atrace_categories: "view" atrace_categories: "gfx" atrace_categories: "input" atrace_apps: "*"
} } }
duration_ms: 14000
CFG
adb push /tmp/scroll.cfg /data/local/tmp/scroll.cfg >/dev/null
trace() { # <screen> <keys to scroll...>
  local screen=$1; shift
  adb shell 'cat /data/local/tmp/scroll.cfg | perfetto --txt -c - -o /data/misc/perfetto-traces/scroll.pftrace -d' >/dev/null
  sleep 1
  "$@"
  sleep 14
  adb pull /data/misc/perfetto-traces/scroll.pftrace "ab/scroll-$label-$screen.pftrace" >/dev/null 2>&1
  adb exec-out screencap -p > "ab/scroll-$label-$screen.png" 2>/dev/null
}
adb shell am force-stop $qa; sleep 2
adb shell am start -W -n "$comp" >/dev/null; sleep 8
# Home tab has focus at launch. Focus never activates a tab: OK opens it, ▼ enters the page.
key DPAD_RIGHT DPAD_CENTER; sleep 3; key DPAD_DOWN; sleep 2
trace tv bash -c "$(declare -f burst); burst DPAD_DOWN 25; burst DPAD_UP 10"
key BACK; sleep 1; key DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; sleep 3; key DPAD_DOWN; sleep 2
trace movies bash -c "$(declare -f burst); burst DPAD_DOWN 15; burst DPAD_RIGHT 12; burst DPAD_DOWN 10"
key BACK; sleep 1; key DPAD_RIGHT DPAD_CENTER; sleep 3; key DPAD_DOWN; sleep 2
trace series bash -c "$(declare -f burst); burst DPAD_DOWN 15; burst DPAD_RIGHT 12; burst DPAD_DOWN 10"
for s in tv movies series; do
  [ -s "ab/scroll-$label-$s.pftrace" ] && python3 tools/performance/summarize-scroll.py "ab/scroll-$label-$s.pftrace" $qa "$label $s"
done | tee -a ab/scroll-summary.txt
