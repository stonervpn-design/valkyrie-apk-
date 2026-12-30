#!/bin/bash
# Picks the requested Xcode on this Mac without sudo and exports DEVELOPER_DIR.
#   ci/xcode.sh        newest finished Xcode
#   ci/xcode.sh 27     newest finished 27.x
#   ci/xcode.sh 27.3   finished 27.3 if installed, else 27.3 Release Candidate (never Beta)
set -euo pipefail
# shellcheck source=ci/common.sh
. "$(dirname "$0")/common.sh"

want="${1:-}" best='' best_version='' rc_best='' rc_version='' found=''

version_matches() {
  local ver="$1" target="$2"
  if [ -z "$target" ]; then return 0; fi
  case "$target" in
    *.*)
      [ "$ver" = "$target" ] || [ "${ver#"$target".}" != "$ver" ]
      ;;
    *)
      [ "${ver%%.*}" = "$target" ]
      ;;
  esac
}

for app in "${CI_APPLICATIONS:-/Applications}"/Xcode*.app; do
  [ -d "$app/Contents/Developer" ] || continue
  real="$(cd "$app" && pwd -P)"
  version="$(plutil -extract CFBundleShortVersionString raw "$real/Contents/version.plist" 2>/dev/null)" || continue
  base="${real##*/}"
  case "$base" in *[Bb]eta*) continue ;; esac
  case "$found " in *" $version "*) ;; *) found="$found $version" ;; esac
  if ! version_matches "$version" "$want"; then continue; fi

  case "$base" in
    *[Cc]andidate*)
      newest="$(printf '%s\n%s\n' "$rc_version" "$version" | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)"
      if [ "$newest" != "$rc_version" ]; then rc_best="$real" rc_version="$version"; fi
      ;;
    *)
      newest="$(printf '%s\n%s\n' "$best_version" "$version" | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)"
      if [ "$newest" != "$best_version" ]; then best="$real" best_version="$version"; fi
      ;;
  esac
done

if [ -z "$best" ] && [ -n "$rc_best" ]; then
  case "$want" in
    *.*) best="$rc_best"; best_version="$rc_version" ;;
    *) if [ "${CI_ALLOW_RC:-0}" = 1 ]; then best="$rc_best"; best_version="$rc_version"; fi ;;
  esac
fi

if [ -z "$best" ]; then
  stop "There's no Xcode${want:+ $want} on this Mac" "On it now:${found:- none}.
On GitHub Actions, Xcode 27.3 is on the \`xcode-27\` runner. On your own Mac, install it from https://developer.apple.com/download/applications/ and open it once."
fi
tell DEVELOPER_DIR "$best/Contents/Developer"
echo "Xcode $best_version, $best"
