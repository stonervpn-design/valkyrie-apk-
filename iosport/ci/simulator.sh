#!/bin/bash
# Builds the KMP iOS app for the iPhone simulator, boots it, launches the app, and saves build/ci/simulator.png.
# Needs no Apple account and no secrets.
set -euo pipefail
# shellcheck source=ci/common.sh
. "$(dirname "$0")/common.sh"

ensure_gradlew
if [ -f "$IOS_DIR/Podfile" ] && [ ! -d "$IOS_DIR/Pods" ]; then
  (cd "$IOS_DIR" && pod install)
fi
detect_xcode_container
check_ios_project

phone="$(pick_iphone_simulator)"

work="$(mktemp -d "$TEMP/kmp-sim-$RUN.XXXXXX")"
probe="$TEMP/kmp-sim-probe-$RUN.png"
cleanup() {
  rm -f "$probe"
  xcrun simctl shutdown "$phone" 2>/dev/null || true
  rm -rf "${work:?}"
}
trap cleanup EXIT

mkdir -p "$OUT_DIR"
echo "Building $IOS_SCHEME for simulator $phone"
xcodebuild build "$XCODE_FLAG" "$XCODE_PATH" -scheme "$IOS_SCHEME" \
  -configuration Debug -sdk iphonesimulator \
  -destination "id=$phone" \
  -derivedDataPath "$work/derived" \
  CODE_SIGNING_ALLOWED=NO

app_path="$(find_app_bundle "$work/derived/Build/Products/Debug-iphonesimulator")"
if [ -z "$app_path" ]; then
  stop "Simulator build produced no .app" "Expected an .app bundle under $work/derived/Build/Products/Debug-iphonesimulator."
fi

app_id="$(plutil -extract CFBundleIdentifier raw "$app_path/Info.plist")"
exec_name="$(plutil -extract CFBundleExecutable raw "$app_path/Info.plist" 2>/dev/null || echo "$IOS_SCHEME")"
echo "Booting simulator $phone and launching $app_id"
xcrun simctl boot "$phone" 2>/dev/null || true
xcrun simctl bootstatus "$phone" -b
xcrun simctl status_bar "$phone" override \
  --time "9:41" \
  --batteryState charged \
  --batteryLevel 100 \
  --wifiBars 3 \
  --cellularBars 4 2>/dev/null || true
xcrun simctl install "$phone" "$app_path"
xcrun simctl launch "$phone" "$app_id"

if [ -n "${CI_SCREENSHOT_WAIT:-}" ]; then
  sleep "$CI_SCREENSHOT_WAIT"
else
  # Wait for Compose Multiplatform to render past the plain launch screen (up to ~34s on cold runners).
  rendered=0
  sleep 4
  for attempt in 1 2 3 4 5 6 7 8 9 10; do
    xcrun simctl io "$phone" screenshot --type=png "$probe" >/dev/null 2>&1 || true
    if [ -s "$probe" ] && python3 - "$probe" <<'PY'
import struct, sys, zlib
with open(sys.argv[1], 'rb') as f:
    data = f.read()
if data[:8] != b'\x89PNG\r\n\x1a\n':
    sys.exit(1)
pos = 8
w = h = bit_depth = color_type = 0
idat = bytearray()
while pos + 8 <= len(data):
    length, ctype = struct.unpack('>I4s', data[pos:pos+8])
    chunk = data[pos+8:pos+8+length]
    pos += 12 + length
    if ctype == b'IHDR':
        w, h, bit_depth, color_type = struct.unpack('>IIBB', chunk[:10])
    elif ctype == b'IDAT':
        idat.extend(chunk)
    elif ctype == b'IEND':
        break
if bit_depth != 8 or color_type not in (2, 6) or w < 10 or h < 10:
    sys.exit(0)
bpp = 3 if color_type == 2 else 4
stride = w * bpp
raw = zlib.decompress(bytes(idat))
prev = bytearray(stride)
colors = set()
y_start, y_end = int(h * 0.20), int(h * 0.80)
x_step = max(1, w // 40)
y_step = max(1, (y_end - y_start) // 40)
def paeth(a, b, c):
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    return a if pa <= pb and pa <= pc else (b if pb <= pc else c)
offset = 0
for y in range(h):
    ftype = raw[offset]; offset += 1
    row = bytearray(raw[offset:offset+stride]); offset += stride
    if ftype == 1:
        for i in range(bpp, stride): row[i] = (row[i] + row[i - bpp]) & 0xFF
    elif ftype == 2:
        for i in range(stride): row[i] = (row[i] + prev[i]) & 0xFF
    elif ftype == 3:
        for i in range(stride):
            left = row[i - bpp] if i >= bpp else 0
            row[i] = (row[i] + ((left + prev[i]) >> 1)) & 0xFF
    elif ftype == 4:
        for i in range(stride):
            left = row[i - bpp] if i >= bpp else 0
            up = prev[i]
            up_left = prev[i - bpp] if i >= bpp else 0
            row[i] = (row[i] + paeth(left, up, up_left)) & 0xFF
    if y_start <= y < y_end and (y - y_start) % y_step == 0:
        for x in range(int(w * 0.1), int(w * 0.9), x_step):
            idx = x * bpp
            colors.add((row[idx], row[idx + 1], row[idx + 2]))
            if len(colors) >= 5:
                sys.exit(0)
    prev = row
sys.exit(1)
PY
    then
      echo "First rendered Compose frame detected on check $attempt."
      rendered=1
      break
    fi
    echo "Waiting for Compose first frame (check $attempt/10)..."
    sleep 3
  done
  if [ "$rendered" = 1 ]; then
    sleep 2
  else
    echo "Warning: screenshot still looked uniform after waiting; checking app logs."
    xcrun simctl spawn "$phone" log show --last 2m --predicate "process == \"$exec_name\"" --style compact 2>/dev/null | tail -n 30 || true
  fi
fi

xcrun simctl io "$phone" screenshot --type=png "$OUT_DIR/simulator.png"

if [ ! -s "$OUT_DIR/simulator.png" ]; then
  stop "Simulator screenshot is empty" "xcrun simctl io screenshot did not write $OUT_DIR/simulator.png."
fi
ls -lh "$OUT_DIR/simulator.png"
sips -g pixelWidth -g pixelHeight "$OUT_DIR/simulator.png" 2>/dev/null || true
