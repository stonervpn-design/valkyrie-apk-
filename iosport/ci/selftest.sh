#!/bin/bash
# Offline self-test for the scripts in ci/ and the Xcode project files. Needs no Xcode or Gradle build.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

pass=0
fail() { echo "FAIL: $*" >&2; exit 1; }
ok() { pass=$((pass + 1)); echo "ok $pass - $1"; }

# 1. Shell syntax check on every script.
for f in ci/*.sh; do
  bash -n "$f" || fail "bash -n failed on $f"
done
ok "bash -n passed on all ci/*.sh scripts"

# 2. Validate workflows, Gradle wrapper pin, and Xcode project XML files.
python3 - <<'PY'
import xml.etree.ElementTree as ET
for p in ("iosApp/iosApp/Info.plist", "iosApp/iosApp.xcodeproj/xcshareddata/xcschemes/iosApp.xcscheme"):
    ET.parse(p)
PY
ok "Info.plist and iosApp.xcscheme parse as valid XML"

grep -q 'gradle-9.8.1-bin.zip' gradle/wrapper/gradle-wrapper.properties || fail "Expected Gradle 9.8.1 in gradle-wrapper.properties"
grep -q 'dce76f55f8e251a3a1f130eb120f30b3d271de2b76c9b0729d316b5a1b6dc01f' gradle/wrapper/gradle-wrapper.properties || fail "Unexpected Gradle 9.8.1 SHA-256"
grep -q 'ci/xcode.sh 27.0' .github/workflows/ios.yml || fail "Expected ci/xcode.sh 27.0 in ios.yml"
ok "Gradle 9.8.1 wrapper pin and Xcode 27.0 workflow pin verified"

if command -v plutil >/dev/null 2>&1; then
  plutil -lint iosApp/iosApp/Info.plist >/dev/null
  plutil -lint iosApp/iosApp.xcodeproj/project.pbxproj >/dev/null
  grep -q 'UIApplicationSceneManifest' iosApp/iosApp/Info.plist || fail "Missing UIApplicationSceneManifest"
  grep -q 'ENABLE_USER_SCRIPT_SANDBOXING = NO;' iosApp/iosApp.xcodeproj/project.pbxproj || fail "Missing ENABLE_USER_SCRIPT_SANDBOXING = NO"
  grep -q '/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home' iosApp/iosApp.xcodeproj/project.pbxproj || fail "Missing Homebrew JDK fallback in project.pbxproj"
  ok "plutil -lint passed on Info.plist and project.pbxproj"
fi

# 3. Missing secrets check.
out="$(ci/secrets.sh 2>&1 || true)"
case "$out" in
  *"CERTIFICATE_P12, CERTIFICATE_PASSWORD, PROVISIONING_PROFILE"*) ok "ci/secrets.sh lists missing signing secrets" ;;
  *) fail "Unexpected ci/secrets.sh output: $out" ;;
esac

out="$(ci/secrets.sh upload 2>&1 || true)"
case "$out" in
  *"APP_STORE_KEY, APP_STORE_KEY_ID, APP_STORE_ISSUER_ID"*) ok "ci/secrets.sh upload lists missing TestFlight secrets" ;;
  *) fail "Unexpected ci/secrets.sh upload output: $out" ;;
esac

# 4. Bundle ID detection (normal and Windows CRLF + comment).
bid="$(bash -c '. ci/common.sh; bundle_id')"
[ "$bid" = "com.example.kmpios" ] || fail "Expected bundle_id com.example.kmpios, got '$bid'"
ok "bundle_id reads com.example.kmpios from Config.xcconfig"

work="$(mktemp -d "${TMPDIR:-/tmp}/kmp-selftest.XXXXXX")"
trap 'rm -rf "${work:?}"' EXIT

mkdir -p "$work/crlf/Configuration"
printf 'BUNDLE_ID = com.example.win // trailing comment\r\n' > "$work/crlf/Configuration/Config.xcconfig"
bid_crlf="$(CI_IOS_DIR="$work/crlf" bash -c '. ci/common.sh; bundle_id')"
[ "$bid_crlf" = "com.example.win" ] || fail "Expected com.example.win from CRLF Config.xcconfig, got '$bid_crlf'"
ok "bundle_id strips CRLF and inline comments from Config.xcconfig"

# 5. SDK-aware simulator picker (with mocked xcrun).
mkdir -p "$work/bin"
cat > "$work/bin/xcrun" <<'SH'
#!/bin/sh
if [ "$1" = "--sdk" ] && [ "$3" = "--show-sdk-version" ]; then
  printf '%s\n' "${FAKE_SDK_VER:-27.0}"
  exit 0
fi
cat <<'EOF'
== Devices ==
-- iOS 27.0 --
    iPhone 17 (11111111-1111-1111-1111-111111111111) (Shutdown)
-- iOS 27.1 --
    iPhone Duo (22222222-2222-2222-2222-222222222222) (Shutdown)
-- iOS 27.2 --
    iPhone 18 Pro (33333333-3333-3333-3333-333333333333) (Shutdown)
-- watchOS 27.2 --
    Apple Watch Series 12 (44444444-4444-4444-4444-444444444444) (Shutdown)
EOF
SH
chmod +x "$work/bin/xcrun"

sim270="$(PATH="$work/bin:$PATH" FAKE_SDK_VER=27.0 bash -c '. ci/common.sh; pick_iphone_simulator')"
[ "$sim270" = "11111111-1111-1111-1111-111111111111" ] || fail "Expected iOS 27.0 simulator for SDK 27.0, got '$sim270'"
ok "pick_iphone_simulator selects iOS 27.0 simulator under Xcode 27.0 SDK"

sim273="$(PATH="$work/bin:$PATH" FAKE_SDK_VER=27.3 bash -c '. ci/common.sh; pick_iphone_simulator')"
[ "$sim273" = "33333333-3333-3333-3333-333333333333" ] || fail "Expected iOS 27.2 simulator for SDK 27.3, got '$sim273'"
ok "pick_iphone_simulator selects newest <= SDK simulator under Xcode 27.3 SDK"

cat > "$work/bin/xcrun" <<'SH'
#!/bin/sh
if [ "$1" = "--sdk" ] && [ "$3" = "--show-sdk-version" ]; then
  printf '27.1\n'
  exit 0
fi
cat <<'EOF'
== Devices ==
-- iOS 27.1 --
    iPhone Duo (22222222-2222-2222-2222-222222222222) (Shutdown)
-- watchOS 27.2 --
    Apple Watch Series 12 (44444444-4444-4444-4444-444444444444) (Shutdown)
EOF
SH
chmod +x "$work/bin/xcrun"

sim_duo="$(PATH="$work/bin:$PATH" bash -c '. ci/common.sh; pick_iphone_simulator')"
[ "$sim_duo" = "22222222-2222-2222-2222-222222222222" ] || fail "Expected non-numbered iPhone Duo before watchOS, got '$sim_duo'"
ok "pick_iphone_simulator preserves non-numbered iPhones before watchOS"

# 6. Upload validation checks (wrong method and non-PEM key).
mkdir -p "$work/out"
: > "$work/out/App.ipa"
bad_method="$(CI_OUT_DIR="$work/out" SIGN_METHOD="release-testing" APP_STORE_KEY="k" APP_STORE_KEY_ID="1234567890" APP_STORE_ISSUER_ID="0000" ci/upload.sh 2>&1 || true)"
case "$bad_method" in
  *"This profile isn't for the App Store"*) ok "ci/upload.sh rejects non-App-Store signing method" ;;
  *) fail "Expected ci/upload.sh to reject release-testing, got: $bad_method" ;;
esac

bad_key="$(CI_OUT_DIR="$work/out" SIGN_METHOD="app-store-connect" APP_STORE_KEY="not-a-pem" APP_STORE_KEY_ID="1234567890" APP_STORE_ISSUER_ID="0000" ci/upload.sh 2>&1 || true)"
case "$bad_key" in
  *"APP_STORE_KEY isn't a raw .p8 private key"*) ok "ci/upload.sh rejects base64 or invalid APP_STORE_KEY" ;;
  *) fail "Expected ci/upload.sh to reject non-PEM key, got: $bad_key" ;;
esac

# 7. Xcode selection (finished vs RC vs Beta) and pbxproj patcher on macOS where plutil exists.
if command -v plutil >/dev/null 2>&1; then
  make_fake_xcode() {
    local dir="$work/apps/$1" ver="$2"
    mkdir -p "$dir/Contents/Developer"
    plutil -create xml1 "$dir/Contents/version.plist"
    plutil -insert CFBundleShortVersionString -string "$ver" "$dir/Contents/version.plist"
  }

  make_fake_xcode "Xcode_27.app" "27.0"
  make_fake_xcode "Xcode_27.2.app" "27.2"
  make_fake_xcode "Xcode_27.3_Release_Candidate.app" "27.3"
  make_fake_xcode "Xcode_28.0_Beta.app" "28.0"

  out270="$(CI_APPLICATIONS="$work/apps" ci/xcode.sh 27.0)"
  case "$out270" in
    *"Xcode 27.0"*"Xcode_27.app"*) ok "ci/xcode.sh 27.0 picks finished Xcode_27.app" ;;
    *) fail "Expected Xcode 27.0, got: $out270" ;;
  esac

  out27="$(CI_APPLICATIONS="$work/apps" ci/xcode.sh 27)"
  case "$out27" in
    *"Xcode 27.2"*) ok "ci/xcode.sh 27 picks finished 27.2 over RC" ;;
    *) fail "Expected Xcode 27.2, got: $out27" ;;
  esac

  out273="$(CI_APPLICATIONS="$work/apps" ci/xcode.sh 27.3)"
  case "$out273" in
    *"Xcode 27.3"*) ok "ci/xcode.sh 27.3 picks 27.3 RC when no finished 27.3 is installed" ;;
    *) fail "Expected Xcode 27.3 RC, got: $out273" ;;
  esac

  make_fake_xcode "Xcode_27.3.app" "27.3"
  out273_final="$(CI_APPLICATIONS="$work/apps" ci/xcode.sh 27.3)"
  case "$out273_final" in
    *"Xcode_27.3.app"*) ok "ci/xcode.sh 27.3 prefers finished 27.3 when present" ;;
    *) fail "Expected finished Xcode_27.3.app, got: $out273_final" ;;
  esac

  # 8. Target-only project.pbxproj patcher dry-run and 4-part CFBundleVersion refusal.
  mkdir -p "$work/proj/iosApp/iosApp.xcodeproj" "$work/proj/iosApp/iosApp"
  cp iosApp/iosApp.xcodeproj/project.pbxproj "$work/proj/iosApp/iosApp.xcodeproj/project.pbxproj"
  cp iosApp/iosApp/Info.plist "$work/proj/iosApp/iosApp/Info.plist"
  cp gradlew "$work/proj/gradlew"

  bad_bn="$(
    cd "$work/proj"
    CI_PATCH_ONLY=1 SIGN_IDENTITY="DEADBEEF" SIGN_TEAM="TEAM123456" \
      SIGN_PROFILE="00000000-1111-2222-3333-444444444444" \
      SIGN_BUNDLE_ID="com.example.patched" SIGN_METHOD="app-store-connect" \
      CI_BUILD_NUMBER="1.0.0.1" "$ROOT/ci/archive.sh" 2>&1 || true
  )"
  case "$bad_bn" in
    *"Invalid build number: 1.0.0.1"*) ok "ci/archive.sh rejects 4-part CFBundleVersion" ;;
    *) fail "Expected archive.sh to reject 1.0.0.1, got: $bad_bn" ;;
  esac

  (
    cd "$work/proj"
    CI_PATCH_ONLY=1 SIGN_IDENTITY="DEADBEEF" SIGN_TEAM="TEAM123456" \
      SIGN_PROFILE="00000000-1111-2222-3333-444444444444" \
      SIGN_BUNDLE_ID="com.example.patched" SIGN_METHOD="app-store-connect" \
      CI_BUILD_NUMBER="42" "$ROOT/ci/archive.sh"
  )
  grep -q 'PROVISIONING_PROFILE_SPECIFIER = "00000000-1111-2222-3333-444444444444";' "$work/proj/iosApp/iosApp.xcodeproj/project.pbxproj" \
    || fail "archive.sh did not patch PROVISIONING_PROFILE_SPECIFIER"
  plutil -lint "$work/proj/iosApp/iosApp.xcodeproj/project.pbxproj" >/dev/null
  ok "ci/archive.sh target-only pbxproj patcher produces valid pbxproj"

  # 9. App bundle finder with spaced name and Tests skipping.
  mkdir -p "$work/products/iosAppTests.app" "$work/products/KMP iOS.app"
  found="$(bash -c ". ci/common.sh; find_app_bundle '$work/products'")"
  [ "$found" = "$work/products/KMP iOS.app" ] || fail "Expected KMP iOS.app, got '$found'"
  ok "find_app_bundle finds spaced KMP iOS.app and skips Tests"
fi

echo "All $pass checks passed."
