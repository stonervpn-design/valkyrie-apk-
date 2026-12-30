#!/bin/bash
# Leaves the Mac as it was. Runs before a build (to clear crashed leftovers) and after it.
#   ci/clean.sh before     only what's old
#   ci/clean.sh after      what this run made, too
set -euo pipefail
# shellcheck source=ci/common.sh
. "$(dirname "$0")/common.sh"
trap unlock_list EXIT
when="${1:-after}"

take_profile() {
  local uuid
  uuid="$(cat "$1")"
  if [[ "$uuid" =~ ^[0-9A-Za-z-]+$ ]]; then
    rm -f "${PROFILES:?}/${uuid:?}.mobileprovision"
    echo "Removed the profile $uuid"
  fi
  rm -f "${1:?}"
}

if [ "$when" = after ]; then
  if [ -e "$KEYCHAIN" ]; then
    lock_list
    if security delete-keychain "$KEYCHAIN" 2>/dev/null; then
      echo "Removed the keychain of this run"
    else
      rm -f "${KEYCHAIN:?}"
    fi
    unlock_list
  fi
  if [ -e "$KEEP/profile-$RUN" ]; then take_profile "$KEEP/profile-$RUN"; fi
  for ending in p12 plist mobileprovision; do rm -f "${TEMP:?}/ios-build-${RUN:?}.$ending"; done
fi

if [ -d "$KEEP" ]; then
  while IFS= read -r note; do take_profile "$note"; done < <(find "$KEEP" -maxdepth 1 -name 'profile-*' -mmin +360)
fi

lock_list
stay=() gone=0
while IFS= read -r line; do
  case "$line" in
    '') ;;
    */ios-build-*.keychain-db)
      if [ -e "$line" ] && [ -z "$(find "$line" -mmin +360)" ]; then stay+=("$line"); else rm -f "${line:?}"; gone=1; fi ;;
    *) stay+=("$line") ;;
  esac
done < <(listed_keychains)
if [ "$gone" = 1 ]; then
  security list-keychains -d user -s ${stay[@]+"${stay[@]}"}
  echo "Took old keychains of ours off the list"
fi
unlock_list
df -h "$HOME" | awk 'NR == 2 {print $4 " free on this Mac"}'
