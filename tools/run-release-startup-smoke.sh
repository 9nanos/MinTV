#!/usr/bin/env bash
# Release-build startup gate on a fresh disposable CI emulator only. Every other device test runs a
# debug build, which R8 never touches; 0.21.0-beta.1 passed all of them and still died at launch on
# a TV with a VerifyError in R8-optimized code. This launches the actual shrunk/optimized QA release
# APK, signed with a throwaway key made here (never a real signing key), and fails on any ART
# verification failure in our code or a crash.
set -euo pipefail
[ "${GITHUB_ACTIONS:-}" = true ] || { echo 'CI emulator required'; exit 1; }
[[ "$(adb get-serialno)" == emulator-* ]] && [ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || { echo 'Physical devices refused'; exit 1; }
qa=tv.mintv.app.qa
out=startup-evidence/release
mkdir -p "$out"
# This disposable emulator held only the debug QA app and its tests from the previous step. Keep
# their screenshots first: uninstalling removes the app's files, and the Home comparison needs them.
adb pull "/sdcard/Android/data/$qa/files/startup-screenshots" startup-evidence/screenshots >/dev/null
adb uninstall "$qa.test" >/dev/null 2>&1 || true
adb uninstall "$qa" >/dev/null 2>&1 || true

./gradlew :app:assembleQaRelease -Pmintv.upgradeTestAbi=x86_64 --max-workers=4 --console=plain > "$out/gradle.txt" 2>&1 \
  || { tail -n 60 "$out/gradle.txt"; exit 1; }
unsigned=$(ls app/build/outputs/apk/qa/release/*-unsigned.apk)
key=$(mktemp -d)/throwaway.jks
keytool -genkeypair -keystore "$key" -storepass smoke-only -keypass smoke-only -alias smoke -keyalg RSA -keysize 2048 \
  -validity 1 -dname 'CN=Disposable CI release smoke' >/dev/null 2>&1
apksigner=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -n 1)
"$apksigner" sign --ks "$key" --ks-pass pass:smoke-only --out "$out/qa-release-smoke.apk" "$unsigned"
adb install -r "$out/qa-release-smoke.apk"

ours='tv\.own|tv\.mintv|owntv'
check() {
  local stage="$1"
  adb logcat -d > "$out/logcat-$stage.txt" || true
  adb logcat -d -b crash > "$out/crash-$stage.txt" || true
  local bad
  bad=$(grep -E 'VerifyError|Verification error|Verification failed|failed compile-time verification|Rejecting class' "$out/logcat-$stage.txt" | grep -E "$ours" || true)
  bad+=$(grep -A30 'FATAL EXCEPTION' "$out/crash-$stage.txt" | grep -E "$ours|Process: $qa" || true)
  if [ -n "$bad" ]; then
    printf '::error title=Release build failed at %s::%s\n' "$stage" "$(printf '%s' "$bad" | head -c 12000 | python3 -c 'import sys;print(sys.stdin.read().replace("%","%25").replace("\r","%0D").replace("\n","%0A"))')"
    exit 1
  fi
}

# Verify every class of the installed APK ahead of time: ART reports hard verifier failures here,
# whether or not a screen below happens to load the class.
adb logcat -c
adb shell cmd package compile -m speed -f "$qa" | tee "$out/compile.txt"
grep -q Success "$out/compile.txt" || { echo 'AOT compile of the release APK did not succeed'; exit 1; }
check compile

# Then actually run it: cold start, move around the top bar and into the pages, recreate, start again.
adb logcat -c
adb shell monkey -p "$qa" -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null
resumed() { adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -q "$qa"; }
for _ in $(seq 1 60); do resumed && break; sleep 1; done
resumed || { echo 'Release build never reached a resumed activity'; check launch; exit 1; }
sleep 8
for key in DPAD_DOWN DPAD_UP DPAD_RIGHT DPAD_DOWN DPAD_UP DPAD_RIGHT DPAD_DOWN DPAD_UP DPAD_RIGHT DPAD_DOWN DPAD_UP DPAD_LEFT DPAD_LEFT DPAD_LEFT; do
  adb shell input keyevent "KEYCODE_$key"; sleep 1
done
adb shell am force-stop "$qa"
adb shell monkey -p "$qa" -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null
for _ in $(seq 1 60); do resumed && break; sleep 1; done
sleep 8
resumed || { echo 'Release build did not survive a second cold start'; check relaunch; exit 1; }
[ -n "$(adb shell pidof "$qa" | tr -d '\r')" ] || { echo 'Release process is gone'; check relaunch; exit 1; }
adb exec-out screencap -p > "$out/release-home.png" || true
check run
echo 'PASS: R8 release build verified ahead of time and started twice with D-pad navigation; no verifier failure or crash.'
