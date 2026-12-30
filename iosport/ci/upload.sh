#!/bin/bash
# Uploads build/ci/App.ipa to TestFlight using an App Store Connect API key.
set -euo pipefail
# shellcheck source=ci/common.sh
. "$(dirname "$0")/common.sh"
umask 077

: "${APP_STORE_KEY:?Run ci/secrets.sh upload to see what is missing}" "${APP_STORE_KEY_ID:?}" "${APP_STORE_ISSUER_ID:?}"
if [ "${SIGN_METHOD:-app-store-connect}" != app-store-connect ]; then
  stop "This profile isn't for the App Store" "It's for $SIGN_METHOD. TestFlight only takes an app signed with a profile of type \"App Store Connect\"."
fi
if [ ! -f "$OUT_DIR/App.ipa" ]; then
  stop "$OUT_DIR/App.ipa not found" "Run ci/archive.sh before ci/upload.sh."
fi

key_id="$(printf '%s' "$APP_STORE_KEY_ID" | tr -d '[:space:]')"
issuer_id="$(printf '%s' "$APP_STORE_ISSUER_ID" | tr -d '[:space:]')"
key_pem="$(printf '%s' "$APP_STORE_KEY" | tr -d '\r')"

case "$key_pem" in
  *"BEGIN PRIVATE KEY"*) ;;
  *) stop "APP_STORE_KEY isn't a raw .p8 private key" "Paste or pipe the raw AuthKey_XXXXXXXXXX.p8 file contents (starting with -----BEGIN PRIVATE KEY-----), not base64." ;;
esac

folder="$(mktemp -d "$TEMP/key.XXXXXX")"
trap 'rm -rf "${folder:?}"' EXIT
printf '%s\n' "$key_pem" > "$folder/AuthKey_$key_id.p8"
API_PRIVATE_KEYS_DIR="$folder" xcrun altool --upload-package "$OUT_DIR/App.ipa" --api-key "$key_id" --api-issuer "$issuer_id"
