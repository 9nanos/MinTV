#!/usr/bin/env bash
# Cold start (am start -W TotalTime) and D-pad frame stats of ab/A-signed.apk vs ab/B-signed.apk
# on the same seeded data. Rounds alternate A, B so drift hits both. Writes ab/results.txt and
# ab/summary.txt. Emulator gfxinfo uses a software GPU, so treat cold start as the main metric.
set -uo pipefail
qa=tv.mintv.app.qa
rounds="${AB_ROUNDS:-2}"
adb root; sleep 5; adb wait-for-device
adb install ab/seeder-app.apk
adb install ab/seeder-test.apk
adb shell am instrument -w -r -e performanceProbe true -e perfLabel seed \
  -e class "tv.own.owntv.performance.PerformanceJourneyTest#seedControlledLibrary" \
  "$qa.test/androidx.test.runner.AndroidJUnitRunner" | tail -2
adb shell am force-stop $qa
adb shell "cd /data/data && tar -czf /data/local/tmp/seed.tgz --exclude=$qa/code_cache --exclude=$qa/cache $qa"
adb uninstall $qa.test >/dev/null
results=ab/results.txt; : > $results; : > ab/timeline.txt
prep() {
  adb uninstall $qa >/dev/null 2>&1
  adb install ab/$1-signed.apk >/dev/null
  uid=$(adb shell stat -c %u /data/data/$qa | tr -d '\r')
  adb shell "cd /data/data && tar -xzf /data/local/tmp/seed.tgz && chown -R $uid:$uid /data/data/$qa && restorecon -R /data/data/$qa"
  comp=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $qa | tail -1 | tr -d '\r')
  adb shell am start -W -n $comp >/dev/null; sleep 15; adb shell am force-stop $qa
  adb shell cmd package compile -m speed-profile -f $qa | tr -d '\r'
}
measure() {
  local v=$1 round=$2 times=()
  for i in 1 2 3 4 5 6 7 8; do
    adb shell am force-stop $qa; sleep 2; adb logcat -c
    t=$(adb shell am start -W -n $comp | grep TotalTime | awk '{print $2}' | tr -d '\r'); times+=("$t"); sleep 6
    # OwnTVPerf startup timeline (ms since Application.onCreate) of this cold start, one line per start.
    echo "$v $(adb logcat -d -s OwnTVPerf:D | grep -oE '[a-z-]+ @-?[0-9]+ms' | tr '\n' ' ')" >> ab/timeline.txt
  done
  adb shell dumpsys gfxinfo $qa reset >/dev/null
  for k in DOWN DOWN RIGHT RIGHT RIGHT LEFT LEFT UP UP RIGHT DOWN RIGHT RIGHT UP RIGHT DOWN DOWN UP UP LEFT LEFT LEFT; do
    adb shell input keyevent KEYCODE_DPAD_$k; sleep 0.7
  done
  g=$(adb shell dumpsys gfxinfo $qa | grep -E "Total frames rendered|Janky frames:|50th|90th|95th|99th" | head -6 | tr -s ' ' | tr '\n' ';' | tr -d '\r')
  echo "$v round$round coldstart_ms=${times[*]} | $g" | tee -a $results
}
for round in $(seq 1 "$rounds"); do for v in A B; do prep $v; measure $v $round; done; done
python3 tools/performance/summarize-ab.py $results ab/timeline.txt | tee ab/summary.txt
# A2d: what the main thread runs during a cold start, for the last installed variant (B). The app
# logs main-thread messages of 16 ms or more under OwnTVMain when launched with owntv.traceMain.
echo "Main-thread trace, B, 3 cold starts (ms since process start):" | tee ab/maintrace.txt
for i in 1 2 3; do
  adb shell am force-stop $qa; sleep 2; adb logcat -c
  adb shell am start -W --ez owntv.traceMain true -n $comp | grep TotalTime | tee -a ab/maintrace.txt
  sleep 8
  adb logcat -d -s OwnTVMain:D OwnTVPerf:D | grep -E 'OwnTV' | sed -E 's/^.*(OwnTV[A-Za-z]+)/\1/' | tee -a ab/maintrace.txt
done
# A2d: one Perfetto-traced cold start of B, summarised in the log (ab/trace-summary.txt).
bash tools/performance/trace-start.sh || true
# D-pad scrolling on TV, Movies and Series under Perfetto, B (installed now) then A (UI-thread time per frame).
bash tools/performance/trace-scroll.sh B || true
prep A >/dev/null 2>&1 && bash tools/performance/trace-scroll.sh A || true
