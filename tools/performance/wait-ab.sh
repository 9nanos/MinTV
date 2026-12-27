#!/usr/bin/env bash
# Waits after the start, for the installed variant: from the remote's key press to the content of
# TV, the Guide, search hits and a film's details page, each in its own fresh process (first visit).
# The app logs "OwnTVPerf: wait-<screen> <ms>ms" once per screen (app/.../perf/WaitTiming.kt).
# Usage: wait-ab.sh <label> [repeats]. Appends "<label> <screen> <ms>" lines to ab/waits.txt.
set -uo pipefail
label="${1:-B}" repeats="${2:-4}"
qa=tv.mintv.app.qa
comp=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $qa | tail -1 | tr -d '\r')
key() { for k in "$@"; do adb shell input keyevent "KEYCODE_$k"; sleep 0.5; done; }
burst() { local k=$1 n=$2; for _ in $(seq 1 "$n"); do adb shell input keyevent "KEYCODE_$k"; sleep 0.18; done; }
fresh() { # a cold process on Home; the Home tab has focus at launch
  adb shell am force-stop $qa; sleep 2
  adb shell am start -W -n "$comp" >/dev/null; sleep 8
  adb logcat -c
}
read_wait() { # <screen>
  local ms
  ms=$(adb logcat -d -s OwnTVPerf:D | grep -oE "wait-$1 [0-9]+ms" | head -1 | grep -oE '[0-9]+')
  echo "$label $1 ${ms:--}" | tee -a ab/waits.txt
  adb logcat -d -s OwnTVPerf:D | grep -oE "wait-mark [a-z-]+ [0-9]+ms" | sed "s/^/$label $1 /" | tee -a ab/wait-marks.txt
}
for _ in $(seq 1 "$repeats"); do
  # Header: Home, TV, Sport, Movies, Series, Profile, EPG refresh, Guide, Search. Focus never opens a tab.
  fresh; burst DPAD_RIGHT 1; sleep 0.5; key DPAD_CENTER; sleep 6; read_wait tv
  fresh; burst DPAD_RIGHT 7; sleep 0.5; key DPAD_CENTER; sleep 8; read_wait guide
  # Movies: OK opens the tab, ▼ enters the first row, OK opens the film's details page.
  fresh; burst DPAD_RIGHT 3; sleep 0.5; key DPAD_CENTER; sleep 4; key DPAD_DOWN; sleep 2
  adb logcat -c; key DPAD_CENTER; sleep 5; read_wait details
  # Search: two letters into the focused field ("sv" finds SVT1 in the synthetic catalog).
  # OK opens Search, ▼ enters the field and OK starts typing there.
  fresh; burst DPAD_RIGHT 8; sleep 0.5; key DPAD_CENTER; sleep 3; key DPAD_DOWN; sleep 1; key DPAD_CENTER; sleep 2
  adb logcat -c; adb shell input text sv; sleep 5; read_wait search
done
