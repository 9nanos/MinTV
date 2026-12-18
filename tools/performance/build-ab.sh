#!/usr/bin/env bash
# Build release APKs for B (the checked-out commit, or $2) and A (the baseline ref), plus the
# debug seeder from B. Signs both with a throwaway key so they install on an emulator.
set -euo pipefail
baseline="${1:-main}" candidate="${2:-}"
root="$(git rev-parse --show-toplevel)"; cd "$root"
resolve() { git rev-parse --verify -q "origin/$1^{commit}" || git rev-parse --verify "$1^{commit}"; }
start_sha="$(git rev-parse HEAD)"
head_sha="$start_sha"; [[ -n "$candidate" ]] && head_sha="$(resolve "$candidate")"
base_sha="$(resolve "$baseline")"
gradle_args=(-Pmintv.upgradeTestAbi=x86_64 --max-workers=4 --console=plain -q)
mkdir -p ab; out="$(cd ab && pwd)"
build() { # $1 = A|B, $2 = sha
  git checkout -q --detach "$2"
  rm -rf .gradle-cache/OwnTV_Core
  bash tools/prepare-core.sh
  ./gradlew :app:assembleQaRelease "${gradle_args[@]}"
  cp app/build/outputs/apk/qa/release/*-unsigned.apk "$out/$1.apk"
  echo "$2" > "$out/$1.sha"
}
build B "$head_sha"
./gradlew :app:assembleQaDebug :app:assembleQaDebugAndroidTest "${gradle_args[@]}"
cp app/build/outputs/apk/qa/debug/app-qa-debug.apk "$out/seeder-app.apk"
cp app/build/outputs/apk/androidTest/qa/debug/app-qa-debug-androidTest.apk "$out/seeder-test.apk"
build A "$base_sha"
git checkout -q --detach "$start_sha" # the measuring scripts come from the dispatched ref
key="$(mktemp -d)/ab.jks"
keytool -genkeypair -keystore "$key" -storepass abtest -keypass abtest -alias ab -keyalg RSA \
  -keysize 2048 -validity 1 -dname 'CN=AB' >/dev/null 2>&1
signer="$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -n 1)"
for v in A B; do
  "$signer" sign --ks "$key" --ks-pass pass:abtest --out "$out/$v-signed.apk" "$out/$v.apk"
done
echo "A=$base_sha B=$head_sha"
