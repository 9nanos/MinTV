#!/usr/bin/env bash
# Temporary A/B: cold start and D-pad frame stats of two release APKs on the same seeded data.
set -uo pipefail
qa=tv.mintv.app.qa
adb root; sleep 5; adb wait-for-device
adb install app/build/outputs/apk/qa/debug/app-qa-debug.apk
adb install app/build/outputs/apk/androidTest/qa/debug/app-qa-debug-androidTest.apk
adb shell am instrument -w -r -e performanceProbe true -e perfLabel seed -e class "tv.own.owntv.performance.PerformanceJourneyTest#seedControlledLibrary" "$qa.test/androidx.test.runner.AndroidJUnitRunner" | tail -2
adb shell am force-stop $qa
adb shell "cd /data/data && tar -czf /data/local/tmp/seed.tgz --exclude=$qa/code_cache --exclude=$qa/cache $qa"
adb uninstall $qa.test >/dev/null
results=ab-results.txt; : > $results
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
    adb shell am force-stop $qa; sleep 2
    t=$(adb shell am start -W -n $comp | grep TotalTime | awk '{print $2}' | tr -d '\r'); times+=("$t"); sleep 6
  done
  adb shell dumpsys gfxinfo $qa reset >/dev/null; sleep 20
  idle=$(adb shell dumpsys gfxinfo $qa | grep -m1 "Total frames rendered" | tr -d '\r')
  adb shell dumpsys gfxinfo $qa reset >/dev/null
  for k in DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_LEFT DPAD_UP DPAD_UP DPAD_RIGHT DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_UP DPAD_RIGHT DPAD_DOWN DPAD_DOWN DPAD_UP DPAD_UP DPAD_LEFT DPAD_LEFT DPAD_LEFT; do
    adb shell input keyevent KEYCODE_$k; sleep 0.7
  done
  g=$(adb shell dumpsys gfxinfo $qa | grep -E "Total frames rendered|Janky frames:|50th|90th|95th|99th" | head -6 | tr -s ' ' | tr '\n' ';' | tr -d '\r')
  echo "$v round$round coldstart_ms=${times[*]} | idle20s $idle | $g" | tee -a $results
}
for round in 1 2; do for v in A B; do prep $v; measure $v $round; done; done
python3 - $results <<'PY'
import sys,re,statistics as st
rows=[l for l in open(sys.argv[1]) if l.strip()]
for v in 'AB':
    ts=[int(x) for l in rows if l.startswith(v+' ') for x in re.search(r'coldstart_ms=([0-9 ]+)',l).group(1).split()]
    jank=[re.search(r'Janky frames: (\d+)',l) for l in rows if l.startswith(v+' ')]
    p90=[re.search(r'90th percentile: (\d+)ms',l) for l in rows if l.startswith(v+' ')]
    print(v,'cold start median',st.median(ts),'mean',round(st.mean(ts)),'n',len(ts),'janky',[j.group(1) for j in jank if j],'p90',[p.group(1) for p in p90 if p])
PY
