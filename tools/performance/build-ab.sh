#!/usr/bin/env bash
# Build release APKs for B (the checked-out commit) and A (the baseline ref), plus the
# debug seeder from B. Signs both with a throwaway key so they install on an emulator.
set -euo pipefail
baseline="${1:-main}"
root="$(git rev-parse --show-toplevel)"; cd "$root"
head_sha="$(git rev-parse HEAD)"
base_sha="$(git rev-parse --verify "origin/$baseline^{commit}" 2>/dev/null || git rev-parse --verify "$baseline^{commit}")"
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
git checkout -q --detach "$head_sha"
key="$(mktemp -d)/ab.jks"
keytool -genkeypair -keystore "$key" -storepass abtest -keypass abtest -alias ab -keyalg RSA \
  -keysize 2048 -validity 1 -dname 'CN=AB' >/dev/null 2>&1
signer="$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -n 1)"
for v in A B; do
  "$signer" sign --ks "$key" --ks-pass pass:abtest --out "$out/$v-signed.apk" "$out/$v.apk"
done
echo "A=$base_sha B=$head_sha"
