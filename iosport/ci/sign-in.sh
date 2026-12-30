#!/bin/bash
# Prepares signing: verifies secrets, creates a 6-hour keychain just for this run, and installs the profile.
# Decoded temp files are removed on exit; ci/clean.sh removes the keychain and installed profile after the job.
set -euo pipefail
# shellcheck source=ci/common.sh
. "$(dirname "$0")/common.sh"
umask 077

profile="$TEMP/ios-build-$RUN.mobileprovision"
plist="$TEMP/ios-build-$RUN.plist"
certificate="$TEMP/ios-build-$RUN.p12"

cleanup() {
  rm -f "$profile" "$plist" "$certificate"
  unlock_list
}
trap cleanup EXIT

"$(dirname "$0")/secrets.sh"

printf '%s' "$PROVISIONING_PROFILE" | tr -d '[:space:]' | base64 -D > "$profile" 2>/dev/null || true
if ! /usr/bin/openssl smime -inform der -verify -noverify -in "$profile" -out "$plist" 2>/dev/null || ! plutil -lint "$plist" >/dev/null; then
  stop "PROVISIONING_PROFILE isn't a profile" "It has to be the .mobileprovision file from Apple, as base64: \`base64 < profile.mobileprovision | gh secret set PROVISIONING_PROFILE\`"
fi
read_profile() { local value; if value="$(plutil -extract "$1" raw "$plist" 2>/dev/null)"; then printf '%s' "$value"; fi; }
uuid="$(read_profile UUID)" name="$(read_profile Name)" team="$(read_profile TeamIdentifier.0)" ends="$(read_profile ExpirationDate)"
app="$(read_profile Entitlements.application-identifier)" app="${app#*.}"
if [ -z "$uuid" ] || [ -z "$team" ] || [ -z "$ends" ] || [ -z "$app" ]; then
  stop "PROVISIONING_PROFILE is missing required fields" "Could not read UUID, TeamIdentifier, ExpirationDate, or application-identifier from the decoded profile."
fi
if [ "$(date -u +%Y-%m-%dT%H:%M:%SZ)" \> "$ends" ]; then
  stop "The profile has expired" "\"$name\" ended on ${ends%T*}. Open it at https://developer.apple.com/account/resources/profiles, save it again, download it, and replace the secret PROVISIONING_PROFILE."
fi
if [ "$(read_profile IsXcodeManaged)" = true ]; then
  stop "Xcode manages this profile" "Xcode made \"$name\" for itself and refuses it in manual CI signing. Create your own profile at https://developer.apple.com/account/resources/profiles, type \"App Store Connect\", and replace PROVISIONING_PROFILE."
fi
ours="$(bundle_id)"
if [ -z "$ours" ]; then
  stop "Could not find your app's bundle ID" "Set BUNDLE_ID in iosApp/Configuration/Config.xcconfig, set PRODUCT_BUNDLE_IDENTIFIER in project.pbxproj, or pass CI_BUNDLE_ID."
fi
# shellcheck disable=SC2254
case "$ours" in
  $app) ;;
  *) stop "The profile is for another app" "It's for $app, and this app is $ours. Update BUNDLE_ID in iosApp/Configuration/Config.xcconfig, or make a profile for $ours at https://developer.apple.com/account/resources/profiles." ;;
esac

ent_file="$(app_entitlements_file || true)"
if [ -n "$ent_file" ]; then
  app_aps="$(plutil -extract aps-environment raw "$ent_file" 2>/dev/null || true)"
  if [ -n "$app_aps" ] && [ -z "$(read_profile Entitlements.aps-environment)" ]; then
    stop "The profile is missing Push Notifications" "$ent_file requests the aps-environment entitlement, but provisioning profile \"$name\" does not include it. Enable Push Notifications on your App ID at https://developer.apple.com/account/resources/identifiers, regenerate the profile, and replace PROVISIONING_PROFILE."
  fi
fi

if [ "$(read_profile ProvisionsAllDevices)" = true ]; then method=enterprise
elif [ "$(read_profile Entitlements.get-task-allow)" = true ]; then method=debugging
elif [ -n "$(read_profile ProvisionedDevices)" ]; then method=release-testing
else method='app-store-connect'; fi

password="$(/usr/bin/openssl rand -hex 24)"
if [ -e "$KEYCHAIN" ]; then security delete-keychain "$KEYCHAIN"; fi
security create-keychain -p "$password" "$KEYCHAIN"
security set-keychain-settings -u -t 21600 "$KEYCHAIN"
security unlock-keychain -p "$password" "$KEYCHAIN"
lock_list
others=()
while IFS= read -r line; do
  if [ -n "$line" ] && [ "$line" != "$KEYCHAIN" ]; then others+=("$line"); fi
done < <(listed_keychains)
security list-keychains -d user -s "$KEYCHAIN" ${others[@]+"${others[@]}"}
unlock_list

printf '%s' "$CERTIFICATE_P12" | tr -d '[:space:]' | base64 -D > "$certificate" 2>/dev/null || true
if ! said="$(security import "$certificate" -k "$KEYCHAIN" -f pkcs12 -P "$CERTIFICATE_PASSWORD" -T /usr/bin/codesign -T /usr/bin/security -T /usr/bin/productsign 2>&1)"; then
  stop "macOS can't open the certificate" "It says: $said

One of these three:

- CERTIFICATE_PASSWORD isn't the password of that .p12.
- CERTIFICATE_P12 isn't the whole file as base64.
- OpenSSL 3 or newer made the file without \`-legacy\`, and macOS calls that a wrong password. Export it again with \`openssl pkcs12 -export -legacy\`."
fi

identities="$(security find-identity -p codesigning "$KEYCHAIN" | sed -n 's/^ *[0-9]*) \([0-9A-F]\{40\}\) .*/\1/p' | sort -u)"
if [ -z "$identities" ]; then
  stop "The private key is missing" "The .p12 only holds the certificate. Export both the certificate and its private key together into the .p12."
fi
security set-key-partition-list -S apple-tool:,apple:,codesign: -s -k "$password" "$KEYCHAIN" >/dev/null

identity='' number=0
while allowed="$(plutil -extract "DeveloperCertificates.$number" raw "$plist" 2>/dev/null)"; do
  hash="$(printf '%s' "$allowed" | base64 -D | shasum | cut -d' ' -f1 | tr a-f A-F)"
  case "$identities" in *"$hash"*) identity="$hash"; break ;; esac
  number=$((number + 1))
done
if [ -z "$identity" ]; then
  stop "The certificate and the profile don't belong together" "The profile \"$name\" was made for another certificate. Open it at https://developer.apple.com/account/resources/profiles, tick the certificate you use here, save it, download it, and replace PROVISIONING_PROFILE."
fi

mkdir -p "$PROFILES" "$KEEP"
if [ ! -e "$PROFILES/$uuid.mobileprovision" ]; then
  echo "$uuid" > "$KEEP/profile-$RUN"
  cp "$profile" "$PROFILES/$uuid.mobileprovision"
fi

tell SIGN_IDENTITY "$identity"
tell SIGN_TEAM "$team"
tell SIGN_PROFILE "$uuid"
tell SIGN_BUNDLE_ID "$ours"
tell SIGN_METHOD "$method"
echo "Ready to sign $ours with \"$name\", good until ${ends%T*}, for $method."
