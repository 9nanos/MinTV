#!/usr/bin/env bash
# Opt-in synthetic QA data on one disposable emulator. Never auto-select a physical target.
set -euo pipefail
serial="${ANDROID_SERIAL:?Set ANDROID_SERIAL to a disposable emulator serial}"
[[ "$serial" == emulator-* ]] || { echo 'Physical device refused'; exit 1; }
[ "$(adb -s "$serial" shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || exit 1
out="${1:-performance-evidence}"
mkdir -p "$out"
qa=tv.mintv.app.qa
run() {
  local method="$1" label="$2" class="${3:-tv.own.owntv.performance.PerformanceJourneyTest}"
  adb -s "$serial" shell am instrument -w -r -e performanceProbe true -e perfLabel "$label" -e class "$class#$method" "$qa.test/androidx.test.runner.AndroidJUnitRunner" > "$out/$label.txt" 2>&1
  python3 - "$out/$label.txt" <<'PY'
import pathlib,sys
s=pathlib.Path(sys.argv[1]).read_text()
if 'OK (1 test)' not in s or 'FAILURES' in s or 'INSTRUMENTATION_FAILED' in s or 'INSTRUMENTATION_STATUS_CODE: -3' in s:
    i=s.find('Error in ')
    if i >= 0: print(s[i:i+8000])  # the failure message (diagnostics), before its long stack trace
    print(s[-5000:]); raise SystemExit(1)
PY
}
# The caller installs a fixture-signed build only in its own disposable emulator. No installer here.
run seedControlledLibrary seed
for label in journey-1 journey-2; do
  adb -s "$serial" shell am force-stop "$qa"
  run repeatedProductionNavigation "$label"
  adb -s "$serial" pull "/sdcard/Android/data/$qa/files/performance/$label.json" "$out/$label.json" >/dev/null
  echo "PASS $label (synthetic production-shell navigation)"
done
# Every instrumentation case is executed by CI's guarded runner, including native evidence
# and the isolated visible-row probe. Keep these after the matched journey measurements.
run captureNativeProductionScreens native-production
adb -s "$serial" pull "/sdcard/Android/data/$qa/files/performance/native" "$out/native" >/dev/null
run visibleSportRowProbe visible-sport-row
adb -s "$serial" pull "/sdcard/Android/data/$qa/files/performance/visible-sport-row.json" "$out/visible-sport-row.json" >/dev/null
echo "PASS native screenshots and visible Sport row probe"

# Populated visual/remote scenarios are deliberately AFTER all identical-data timings.
run capturePopulatedNativeShell populated-native
adb -s "$serial" pull "/sdcard/Android/data/$qa/files/performance/native" "$out/populated-native" >/dev/null
echo "PASS populated actual MainActivity and remote return journeys"
run captureNativeSportHubRoutes native-sport-hub
adb -s "$serial" pull "/sdcard/Android/data/$qa/files/performance/native" "$out/native-sport-hub" >/dev/null
echo "PASS actual native Sport hub routes and exact Back focus"

# Real display clock: complements the Compose-test/idling measurements above.
run visibleRowsUseRealFrameClock real-focus tv.own.owntv.performance.NativeRemoteLatencyTest
adb -s "$serial" pull "/sdcard/Android/data/$qa/files/performance/real-focus.json" "$out/real-focus.json" >/dev/null
echo "PASS real-clock visible remote focus probe"

# Channel-change time over local loopback video (isolated CH+ presses). The engine's own first-frame
# lines carry "zap key press to first frame"; keep them next to the app-side numbers.
adb -s "$serial" logcat -c
if ! run zapTiming zap; then echo "zap timing failed (non-blocking)"; exit 0; fi
adb -s "$serial" pull "/sdcard/Android/data/$qa/files/performance/zap.json" "$out/zap.json" >/dev/null
grep -h "ZAP step" "$out/zap.txt" | sed 's/^INSTRUMENTATION_STATUS: stream=//' || true
adb -s "$serial" logcat -d -s OwnTV-LivePreviewEngine:I | grep -E "first frame|first position" | sed 's/^.*OwnTV-LivePreviewEngine: //' | tee "$out/zap-engine.txt" || true
echo "PASS zap timing"
