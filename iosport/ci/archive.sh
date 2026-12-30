#!/bin/bash
# Archives, signs, and exports build/ci/App.ipa and build/ci/dSYMs.zip. Run ci/sign-in.sh first.
# Patches manual signing strictly onto the app target so SwiftPM packages and CocoaPods bundles build cleanly.
set -euo pipefail
# shellcheck source=ci/common.sh
. "$(dirname "$0")/common.sh"
: "${SIGN_IDENTITY:?Run ci/sign-in.sh first}" "${SIGN_TEAM:?}" "${SIGN_PROFILE:?}" "${SIGN_BUNDLE_ID:?}" "${SIGN_METHOD:?}"

ensure_gradlew
if [ -f "$IOS_DIR/Podfile" ] && [ ! -d "$IOS_DIR/Pods" ]; then
  (cd "$IOS_DIR" && pod install)
fi
detect_xcode_container
check_ios_project

pbxproj="${XCODE_PROJ:-$IOS_DIR/iosApp.xcodeproj}/project.pbxproj"
if [ ! -f "$pbxproj" ]; then
  stop "Missing $pbxproj" "Expected Xcode project at $pbxproj."
fi

work="$(mktemp -d "$TEMP/kmp-archive-$RUN.XXXXXX")"
cp "$pbxproj" "$work/project.pbxproj.bak"
info_plist_file=""
restore() {
  if [ -f "$work/project.pbxproj.bak" ]; then
    cp "$work/project.pbxproj.bak" "$pbxproj"
  fi
  if [ -n "$info_plist_file" ] && [ -f "$work/Info.plist.bak" ]; then
    cp "$work/Info.plist.bak" "$info_plist_file"
  fi
  rm -rf "${work:?}"
}
trap restore EXIT

build_number="${CI_BUILD_NUMBER:-${GITHUB_RUN_NUMBER:-1}.${GITHUB_RUN_ATTEMPT:-1}}"
if [[ ! "$build_number" =~ ^[0-9]+(\.[0-9]+){0,2}$ ]]; then
  stop "Invalid build number: $build_number" "Apple's CFBundleVersion must be 1 to 3 period-separated non-negative integers (for example, 42 or 12.1)."
fi
marketing_version="${CI_MARKETING_VERSION:-}"

python3 - "$pbxproj" "$IOS_SCHEME" "$SIGN_IDENTITY" "$SIGN_TEAM" "$SIGN_PROFILE" "$SIGN_BUNDLE_ID" "$build_number" "$marketing_version" > "$work/info_plist_rel" <<'PY'
import json, re, subprocess, sys

pbx_path, scheme, identity, team, profile, bundle_id, build_num, mkt_ver = sys.argv[1:9]
proj = json.loads(subprocess.check_output(["plutil", "-convert", "json", "-o", "-", pbx_path]).decode())
objs = proj["objects"]

target = None
for obj in objs.values():
    if obj.get("isa") == "PBXNativeTarget" and obj.get("name") == scheme:
        target = obj
        break
if target is None:
    for obj in objs.values():
        if obj.get("isa") == "PBXNativeTarget" and obj.get("productType") == "com.apple.product-type.application":
            target = obj
            break
if target is None:
    sys.exit(f"Could not find iOS application target {scheme!r} in {pbx_path}")

def q(val):
    return '"' + val.replace('\\', '\\\\').replace('"', '\\"') + '"'

cfg_ids = objs[target["buildConfigurationList"]]["buildConfigurations"]
settings = {
    "CODE_SIGN_STYLE": "Manual",
    "CODE_SIGN_IDENTITY": q(identity),
    '"CODE_SIGN_IDENTITY[sdk=iphoneos*]"': q(identity),
    "DEVELOPMENT_TEAM": q(team),
    "PROVISIONING_PROFILE_SPECIFIER": q(profile),
    "PRODUCT_BUNDLE_IDENTIFIER": q(bundle_id),
    "CURRENT_PROJECT_VERSION": q(build_num),
}
if mkt_ver:
    settings["MARKETING_VERSION"] = q(mkt_ver)

remove_keys = (
    "PROVISIONING_PROFILE",
    '"PROVISIONING_PROFILE[sdk=iphoneos*]"',
    '"PROVISIONING_PROFILE_SPECIFIER[sdk=iphoneos*]"',
)

info_plist_rel = ""
for cid in cfg_ids:
    ip = objs.get(cid, {}).get("buildSettings", {}).get("INFOPLIST_FILE", "")
    if isinstance(ip, str) and ip and "$(" not in ip:
        info_plist_rel = ip
        if objs.get(cid, {}).get("name") == "Release":
            break

text = open(pbx_path, "r", encoding="utf-8").read()
for cid in cfg_ids:
    pat = re.compile(rf'({re.escape(cid)}(?:\s*/\*[^*]*\*/)?\s*=\s*\{{.*?buildSettings\s*=\s*\{{)(.*?)(\n\s*\}};)', re.S)
    m = pat.search(text)
    if not m:
        sys.exit(f"Could not locate buildSettings block for configuration {cid}")
    body = m.group(2)
    for rk in remove_keys:
        bare = rk.strip('"')
        rm_pat = re.compile(rf'^[ \t]*(?:"{re.escape(bare)}"|{re.escape(bare)})\s*=\s*[^;]*;\r?\n?', re.M)
        body = rm_pat.sub("", body)
    for k, v in settings.items():
        bare = k.strip('"')
        line_pat = re.compile(rf'(^[ \t]*)(?:"{re.escape(bare)}"|{re.escape(bare)})\s*=\s*[^;]*;', re.M)
        if line_pat.search(body):
            body = line_pat.sub(lambda mm, kk=k, vv=v: f"{mm.group(1)}{kk} = {vv};", body, count=1)
        else:
            body += f"\n\t\t\t\t{k} = {v};"
    text = text[:m.start(2)] + body + text[m.end(2):]

open(pbx_path, "w", encoding="utf-8").write(text)
subprocess.check_call(["plutil", "-lint", pbx_path], stdout=subprocess.DEVNULL)
print(info_plist_rel, end="")
PY
info_plist_rel="$(cat "$work/info_plist_rel")"

if [ -n "$info_plist_rel" ] && [ -f "$IOS_DIR/$info_plist_rel" ]; then
  candidate="$IOS_DIR/$info_plist_rel"
  cur_ver="$(plutil -extract CFBundleVersion raw "$candidate" 2>/dev/null || true)"
  cur_short="$(plutil -extract CFBundleShortVersionString raw "$candidate" 2>/dev/null || true)"
  need_plist_patch=0
  if [ -n "$cur_ver" ] && [[ "$cur_ver" != *'$('* ]]; then need_plist_patch=1; fi
  if [ -n "$marketing_version" ] && [ -n "$cur_short" ] && [[ "$cur_short" != *'$('* ]]; then need_plist_patch=1; fi
  if [ "$need_plist_patch" = 1 ]; then
    info_plist_file="$candidate"
    cp "$info_plist_file" "$work/Info.plist.bak"
    if [ -n "$cur_ver" ] && [[ "$cur_ver" != *'$('* ]]; then
      plutil -replace CFBundleVersion -string "$build_number" "$info_plist_file"
    fi
    if [ -n "$marketing_version" ] && [ -n "$cur_short" ] && [[ "$cur_short" != *'$('* ]]; then
      plutil -replace CFBundleShortVersionString -string "$marketing_version" "$info_plist_file"
    fi
  fi
fi

if [ "${CI_PATCH_ONLY:-}" = 1 ]; then
  trap 'rm -rf "${work:?}"' EXIT
  exit 0
fi

mkdir -p "$OUT_DIR"

xcodebuild archive "$XCODE_FLAG" "$XCODE_PATH" -scheme "$IOS_SCHEME" \
  -configuration Release -destination 'generic/platform=iOS' \
  -archivePath "$work/App.xcarchive" -derivedDataPath "$work/derived-data"

options="$work/export.plist"
plutil -create xml1 "$options"
plutil -insert method -string "$SIGN_METHOD" "$options"
plutil -insert teamID -string "$SIGN_TEAM" "$options"
plutil -insert signingStyle -string manual "$options"
plutil -insert signingCertificate -string "$SIGN_IDENTITY" "$options"
plutil -insert provisioningProfiles -dictionary "$options"
plutil -insert "provisioningProfiles.${SIGN_BUNDLE_ID//./\\.}" -string "$SIGN_PROFILE" "$options"

xcodebuild -exportArchive -archivePath "$work/App.xcarchive" -exportPath "$work/out" -exportOptionsPlist "$options"

ipa_file="$(find "$work/out" -maxdepth 1 -name '*.ipa' | head -1)"
if [ -z "$ipa_file" ]; then
  stop "Export produced no .ipa" "xcodebuild -exportArchive finished without creating an .ipa file."
fi
mv -f "$ipa_file" "$OUT_DIR/App.ipa"
mkdir -p "$work/App.xcarchive/dSYMs"
ditto -c -k --keepParent "$work/App.xcarchive/dSYMs" "$OUT_DIR/dSYMs.zip"
ls -lh "$OUT_DIR"
