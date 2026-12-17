#!/usr/bin/env bash
# Temporary: records the ART profile of the production shell journeys on a disposable emulator.
set -uo pipefail
qa=tv.mintv.app.qa
adb root; sleep 5; adb wait-for-device
adb install app/build/outputs/apk/qa/debug/app-qa-debug.apk
adb install app/build/outputs/apk/androidTest/qa/debug/app-qa-debug-androidTest.apk
( while true; do adb shell "killall -s SIGUSR1 $qa" >/dev/null 2>&1; sleep 3; done ) &
pinger=$!
run() { adb shell am instrument -w -r -e performanceProbe true -e perfLabel "$2" -e class "tv.own.owntv.performance.PerformanceJourneyTest#$1" "$qa.test/androidx.test.runner.AndroidJUnitRunner" | tail -3; }
run seedControlledLibrary seed
run repeatedProductionNavigation journey-1
run capturePopulatedNativeShell populated-native
run captureNativeSportHubRoutes native-sport-hub
run repeatedProductionNavigation journey-2
kill $pinger
adb shell ls -l /data/misc/profiles/cur/0/$qa/ /data/misc/profiles/ref/$qa/
adb shell pm dump-profiles --dump-classes-and-methods $qa
adb shell ls -l /data/misc/profman/
f=/data/misc/profman/$qa-primary.prof.txt
adb shell wc -l $f
for c in MinTvContentHome SmartHomeContent NativeTopNavigation MinTvSportRows SettingsStage OwnTVShell; do echo "$c $(adb shell grep -c /$c $f)"; done
echo '=====PROFILE-BEGIN====='
adb shell cat $f | gzip -9 | base64 -w 0
echo
echo '=====PROFILE-END====='
