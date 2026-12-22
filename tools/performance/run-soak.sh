#!/usr/bin/env bash
# Long-running memory soak on one disposable emulator. Never auto-select a physical target.
set -euo pipefail
serial="${ANDROID_SERIAL:?Set ANDROID_SERIAL to a disposable emulator serial}"
[[ "$serial" == emulator-* ]] || { echo 'Physical device refused'; exit 1; }
[ "$(adb -s "$serial" shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || exit 1
minutes="${SOAK_MINUTES:-30}"
[[ "$minutes" =~ ^[0-9]{1,3}$ ]] || { echo 'SOAK_MINUTES must be a number'; exit 1; }
out="${1:-soak-evidence}"
mkdir -p "$out"
qa=tv.mintv.app.qa
class=tv.own.owntv.performance.PerformanceJourneyTest
adb -s "$serial" shell am instrument -w -r -e performanceProbe true -e class "$class#seedControlledLibrary" "$qa.test/androidx.test.runner.AndroidJUnitRunner" > "$out/seed.txt" 2>&1
grep -q 'OK (1 test)' "$out/seed.txt" || { tail -c 5000 "$out/seed.txt"; exit 1; }
adb -s "$serial" shell am force-stop "$qa"
status=0
adb -s "$serial" shell am instrument -w -r -e performanceProbe true -e soakMinutes "$minutes" -e class "$class#soak" "$qa.test/androidx.test.runner.AndroidJUnitRunner" > "$out/soak.txt" 2>&1 || status=$?
grep -q 'OK (1 test)' "$out/soak.txt" || { tail -c 5000 "$out/soak.txt"; status=1; }
adb -s "$serial" pull "/sdcard/Android/data/$qa/files/performance/soak.json" "$out/soak.json" >/dev/null || true
adb -s "$serial" shell dumpsys meminfo "$qa" > "$out/meminfo-end.txt" || true
sed -n '1,45p' "$out/meminfo-end.txt" || true
[ -f "$out/soak.json" ] || exit 1
summary=0
python3 "$(dirname "$0")/summarize-soak.py" "$out/soak.json" | tee "$out/summary.txt" || summary=$?
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  { echo '### Memory soak'; echo '```'; cat "$out/summary.txt"; echo '```'; } >> "$GITHUB_STEP_SUMMARY"
fi
[ "$status" = 0 ] || exit "$status"
exit "$summary"
