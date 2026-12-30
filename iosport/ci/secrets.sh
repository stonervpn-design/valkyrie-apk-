#!/bin/bash
# Checks that signing (and optionally TestFlight) secrets are present before waiting for a Mac.
#   ci/secrets.sh           what signing needs
#   ci/secrets.sh upload    what TestFlight needs, too
set -euo pipefail
# shellcheck source=ci/common.sh
. "$(dirname "$0")/common.sh"

missing='' how=''
need() {
  if [ -n "${!1:-}" ]; then return; fi
  missing="$missing${missing:+, }$1"
  how="$how
- **$1**: $2"
}
need CERTIFICATE_P12 "your \"Apple Distribution\" certificate together with its private key, as base64: \`base64 < certificate.p12 | gh secret set CERTIFICATE_P12\`"
need CERTIFICATE_PASSWORD "the password you gave the .p12: \`gh secret set CERTIFICATE_PASSWORD\`"
need PROVISIONING_PROFILE "the App Store Connect provisioning profile for this app, as base64: \`base64 < profile.mobileprovision | gh secret set PROVISIONING_PROFILE\`"
if [ "${1:-}" = upload ]; then
  need APP_STORE_KEY "the raw contents of your App Store Connect API key (.p8) with the role \"App Manager\": \`gh secret set APP_STORE_KEY < AuthKey_XXXXXXXXXX.p8\`"
  need APP_STORE_KEY_ID "the ten characters in that file's name: \`gh secret set APP_STORE_KEY_ID\`"
  need APP_STORE_ISSUER_ID "the Issuer ID shown above the list of keys in App Store Connect: \`gh secret set APP_STORE_ISSUER_ID\`"
fi
if [ -n "$missing" ]; then
  stop "Can't sign yet, because these secrets are missing: $missing" "Your code isn't the problem. This repository doesn't have these secrets yet, or this run isn't allowed to see them (a pull request from a fork never is).
$how

Set them with the GitHub CLI (\`gh\`), or paste each value on GitHub under Settings, Secrets and variables, Actions. The README explains how to create each one without a Mac."
fi
echo "All the secrets are there."
