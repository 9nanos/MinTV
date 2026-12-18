#!/usr/bin/env bash
# B17: the selected top tab survives a REAL process death, not just ActivityScenario.recreate()
# (which keeps the ViewModel and the process). Only on a fresh disposable CI emulator.
#
# Instrumentation cannot check this itself: `am instrument` runs inside the app process and
# force-stops the package (and so its task) when it starts and ends. So the synthetic data is
# seeded with the existing ProductionStartupTest fixtures, and the journey is then driven from
# the host like a person would: launcher intent, remote keys, Home button, the system killing the
# background process, launcher again. The tab state is read from the accessibility tree.
set -euo pipefail
[ "${GITHUB_ACTIONS:-}" = true ] || { echo 'CI emulator required'; exit 1; }
[[ "$(adb get-serialno)" == emulator-* ]] && [ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || { echo 'Physical devices refused'; exit 1; }
qa=tv.mintv.app.qa
[ -z "$(adb shell pm path "$qa" 2>/dev/null | tr -d '\r')" ] || { echo 'Existing QA installation refused'; exit 1; }
out=process-death-evidence
mkdir -p "$out"
exec > >(tee "$out/host.txt") 2>&1
step=0
capture() {
  result=$?
  trap - EXIT
  adb exec-out screencap -p > "$out/final.png" 2>/dev/null || true
  adb logcat -d -b crash > "$out/crash-logcat.txt" 2>/dev/null || true
  adb shell dumpsys activity activities > "$out/activities.txt" 2>/dev/null || true
  [ "$result" -eq 0 ] || echo "::error title=Process-death regression failed::See $out/host.txt"
  exit "$result"
}
trap capture EXIT

./gradlew :app:assembleQaDebug :app:assembleQaDebugAndroidTest -Pmintv.upgradeTestAbi=x86_64 --max-workers=4 --console=plain > "$out/gradle.txt" 2>&1 \
  || { tail -n 60 "$out/gradle.txt"; exit 1; }
adb install -r app/build/outputs/apk/qa/debug/app-qa-debug.apk
adb install -r app/build/outputs/apk/androidTest/qa/debug/app-qa-debug-androidTest.apk

# The same persisted synthetic data the production startup job uses (two profiles, so the
# "Who's watching?" gate also comes back after the kill, as it does for a real user).
seed() {
  adb shell am instrument -w -r -e disposableEmulator true -e class "tv.own.owntv.home.ProductionStartupTest#$1" \
    "$qa.test/androidx.test.runner.AndroidJUnitRunner" > "$out/$1.txt"
  grep -q 'OK (1 test)' "$out/$1.txt" || { tail -n 40 "$out/$1.txt"; exit 1; }
}
seed seedPersistedQaData
seed populatePremiumHomeFixture
adb shell am force-stop "$qa"

profile='Persisted QA profile'
home_label='Home'
tv_label='TV'

# Writes the current accessibility tree to $out/<name>.xml. Retried: a frame being drawn can make
# uiautomator miss its idle window.
dump() {
  local name="$1"
  for _ in $(seq 1 10); do
    if adb shell uiautomator dump /sdcard/b17.xml 2>&1 | grep -q 'dumped to'; then
      adb exec-out cat /sdcard/b17.xml > "$out/$name.xml" && return 0
    fi
    sleep 1
  done
  return 1
}
# has_text <name> <text>: some node on screen shows exactly <text>.
has_text() {
  python3 -I - "$out/$1.xml" "$2" <<'PY'
import sys, xml.etree.ElementTree as E
root = E.parse(sys.argv[1]).getroot()
raise SystemExit(0 if any(n.get('text') == sys.argv[2] or n.get('content-desc') == sys.argv[2] for n in root.iter('node')) else 1)
PY
}
# selected <name> <label>: prints true/false/missing for the top tab whose label is <label>. A tab is
# the node carrying `selected`, either labelled itself or through its (merged) text child.
selected() {
  python3 -I - "$out/$1.xml" "$2" <<'PY'
import sys, xml.etree.ElementTree as E
root = E.parse(sys.argv[1]).getroot()
label = sys.argv[2]
def labelled(n):
    return n.get('text') == label or n.get('content-desc') == label or \
        any(c.get('text') == label or c.get('content-desc') == label for c in n.iter('node'))
# The innermost focusable/clickable node that carries the label is the tab itself.
tabs = [n for n in root.iter('node') if (n.get('focusable') == 'true' or n.get('clickable') == 'true') and labelled(n)
        and not any(c is not n and (c.get('focusable') == 'true' or c.get('clickable') == 'true') and labelled(c) for c in n.iter('node'))]
print('missing' if not tabs else ('true' if any(t.get('selected') == 'true' for t in tabs) else 'false'))
PY
}
wait_for_text() {
  local name="$1" text="$2"
  for _ in $(seq 1 30); do
    dump "$name" && has_text "$name" "$text" && return 0
    sleep 2
  done
  echo "Timed out waiting for '$text' on screen"; return 1
}
wait_for_selected() {
  local name="$1" label="$2" want="$3" state=missing
  for _ in $(seq 1 15); do
    dump "$name" && state=$(selected "$name" "$label")
    [ "$state" = "$want" ] && return 0
    sleep 2
  done
  echo "Tab '$label' selected=$state, expected $want"; return 1
}
key() { adb shell input keyevent "KEYCODE_$1"; sleep 1; }
launch() { adb shell monkey -p "$qa" -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null; }
pid() { adb shell pidof "$qa" 2>/dev/null | tr -d '\r' || true; }
shot() { adb exec-out screencap -p > "$out/$1.png" || true; }
enter_profile() {
  wait_for_text "$1-gate" "$profile"
  key DPAD_CENTER
  wait_for_selected "$1-home" "$home_label" true
}

echo '1. Cold start from the launcher, choose the profile and open the TV tab with the remote.'
launch
enter_profile cold
key DPAD_RIGHT   # Launch rests on the Home tab in the top bar; the next tab is TV.
key DPAD_CENTER
wait_for_selected before-kill "$tv_label" true
wait_for_selected before-kill "$home_label" false
shot before-kill
before=$(pid)
[ -n "$before" ] || { echo 'App process not found'; exit 1; }

echo "2. Home button, then the system kills the background process (pid $before)."
key HOME
sleep 3   # onStop, and so onSaveInstanceState, has run.
adb shell am kill "$qa"
for _ in $(seq 1 10); do [ -z "$(pid)" ] && break; sleep 1; done
if [ -n "$(pid)" ]; then
  # Same signal the low-memory killer sends; run-as works because this is the debuggable QA build.
  echo 'am kill left the process running; sending SIGKILL as the app user'
  adb shell run-as "$qa" kill -9 "$(pid)" || true
  for _ in $(seq 1 10); do [ -z "$(pid)" ] && break; sleep 1; done
fi
[ -z "$(pid)" ] || { echo 'The app process could not be killed'; exit 1; }
# A force-stop would also remove the task; a process death must leave the activity record behind.
adb shell dumpsys activity activities | grep -q "$qa" || { echo 'The task was removed with the process'; exit 1; }

echo '3. Back from the launcher: the task is restored in a new process, through the profile gate.'
launch
enter_profile restored || true   # Home is not expected here; the next check says what is.
after=$(pid)
[ -n "$after" ] && [ "$after" != "$before" ] || { echo "No new process (before $before, after ${after:-none})"; exit 1; }
wait_for_selected restored "$tv_label" true
wait_for_selected restored "$home_label" false
shot restored
echo "PASS: the TV tab was selected again after real process death (pid $before -> $after)."
