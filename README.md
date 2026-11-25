# Valkyrie Companion

Android companion app for the [Valkyrie](https://github.com/stonervpn-design/valkyrie-fw) Flipper Zero firmware. It pairs with the device over BLE/USB and adds phone-side radios, compute, and storage that the Flipper can't do alone — GPU-accelerated cracking, Python tooling, large captures, mapping, and a richer UI.

- **Package:** `com.valkyrie.companion`
- **Version:** 2.1 (`versionCode` 2)
- **Min / target SDK:** 26 / 37
- **UI:** Jetpack Compose + Material 3
- **Python runtime:** Chaquopy 3.12 (vendored yt-dlp and cracking scripts)
- **Native:** C/C++ (`cham`, `pandora`, `valkyriegpu`) via the NDK

> Private repository. For personal, authorized security research and testing only.

## Features

**Flipper link**
- BLE + USB serial RPC to the Valkyrie/Flipper (`FlipperIo`, `FlipperBle`, `FlipperUsb`)
- Remote control, keyboard, file manager, Sub-GHz TX, firmware update

**Sub-GHz / automotive**
- Car-fob analysis and cloning (`CarCloneScreen`, `FobScreen`)
- GPU-accelerated PSA / Pandora / KeeLoq / Hitag2 cracking (`GpuCrackBackend`, `PsaCrack`, `PandoraCracker`, `NativeSolver`)
- Captured-signal library (Fiat, Renault, etc.)

**NFC / RFID**
- Chameleon Ultra ops over BLE (`ChameleonOps`, `ChameleonProto`)
- Mifare / DESFire / NTAG / FeliCa / NFC-V tooling
- EMV and ePassport (BAC) reading
- HCE relay and tag library/maker

**WiFi auditing**
- Marauder control (BLE + USB), Pixiewps, WPS brute force, WPA handshake capture & crack
- Evil Twin, captive portal, deauth watch, wardrive, LAN/subnet scan
- Pwnagotchi face + handshake manager

**BLE**
- BLE spam, tracker/fox-hunt, GATT client, advertiser, Meta Glasses hunt

**NetHunter integration**
- Bettercap, HID, console, and pentest tiles bridged to a NetHunter chroot

**Extras**
- Glitch Arena (on-device pwnagotchi game, `GlitchHunt` / ember sprites)
- Philips Hue control, GPS, capture-to-sound, backups, TOTP, hashing, password gen

## Project layout

```
app/
  src/main/
    java/com/valkyrie/companion/   # ~184 Kotlin sources (screens + backends)
      ui/                          # Compose theme + shared components
    cpp/                           # native: cham, pandora, valkyriegpu
    assets/ember/                  # Glitch Arena sprites
    python/                        # Chaquopy scripts + vendored yt-dlp
    res/
  libs/                            # local test jars (junit, hamcrest, json)
docs/
  DEVICE-TEST-CHECKLIST.md
hosttest/                          # JVM host tests for native/crypto logic
```

## Building

Requires JDK 21, the Android SDK (compileSdk 37 + NDK), and network access to Google/Maven
(the Chaquopy 3.12 runtime downloads on first build).

```bash
./gradlew assembleDebug        # debug APK
./gradlew assembleRelease      # signed release APK
```

Notes:
- `gradle.properties` sets `javax.net.ssl.trustStoreType=Windows-ROOT` so Gradle's Maven
  fetches succeed behind a proxy whose cert only the Windows store trusts. Remove or adjust
  on non-Windows build hosts.
- Release signing credentials are configured in `app/build.gradle.kts`; the keystore file
  itself lives outside the tree and is not committed.
- `local.properties` (SDK path) is gitignored — create your own.

## Related

- **Firmware:** [`valkyrie-fw`](https://github.com/stonervpn-design/valkyrie-fw) — the Flipper Zero firmware this app pairs with.
