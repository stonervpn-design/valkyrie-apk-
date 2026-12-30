#!/bin/bash
# Runs the shared Kotlin tests natively inside an iPhone simulator via Gradle.
set -euo pipefail
# shellcheck source=ci/common.sh
. "$(dirname "$0")/common.sh"

ensure_gradlew
phone="$(pick_iphone_simulator)"
echo "Running ${SHARED_MODULE}:iosSimulatorArm64Test on simulator $phone"

status=0
./gradlew "${SHARED_MODULE}:iosSimulatorArm64Test" --device="$phone" --no-daemon --stacktrace || status=$?

module_dir="${SHARED_MODULE#:}"
module_dir="${module_dir//://}"
report_dir="$module_dir/build/reports/tests/iosSimulatorArm64Test"
if [ -d "$report_dir" ]; then
  rm -rf "$OUT_DIR/ios-test-reports"
  mkdir -p "$OUT_DIR/ios-test-reports"
  cp -R "$report_dir"/. "$OUT_DIR/ios-test-reports/"
  echo "Saved iOS simulator test report to $OUT_DIR/ios-test-reports"
elif [ "$status" -eq 0 ]; then
  echo "No iOS simulator test report was produced under $report_dir (the module may have no tests yet)."
fi

exit "$status"
