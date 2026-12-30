# Valkyrie — iOS port design

**Date:** 2026-12-30
**Status:** Approved by owner ("just cook"). Phase 0 GREEN on 2026-12-30: CI builds an unsigned .ipa + the Compose UI renders on the iOS simulator. Not yet on the physical iPad (needs sideload).

## Intent / why

The Valkyrie companion app is Android-only. The owner wants the **whole app** on
iOS too, so an iPad can run it. "Whole app" is taken as *everything the iOS
sandbox permits*; the few capabilities iOS forbids outright are called out below
and ship hidden on iOS rather than as dead buttons.

## What the app is today

Native Android: Kotlin + Jetpack Compose (289 files, ~40k lines, ~220 screens),
an embedded Python runtime (Chaquopy, ~40 arke/keeloq decoder modules behind a
single bridge file), and a C/C++ NDK layer (DST40/80, AUT64, Hitag2,
crapto1/mfkey, iClass) exposed through **46 JNI entry points**. It reaches the
Flipper over **USB CDC** and **BLE**. Only ~113 of 289 Kotlin files touch
Android platform APIs; ~206 are platform-clean Compose/logic.

## Goals

- One shared codebase so future Flipper features land on Android + iOS at once.
- The iPad runs the BLE-reachable + pure-compute feature set with the real UI.
- A build/deploy loop that works from the owner's **Windows** machine.

## Non-goals

- App Store publication (sideload is fine for now).
- Rewriting the app natively in Swift (would mean maintaining two apps forever).

## Anti-goals (would make this a failure even if it "works")

- Dead/placeholder tiles on iOS for things the OS blocks — hide them instead.
- A second diverging codebase. The Android and iOS UIs must stay one source.

## Constraints

- **Build host:** iOS binaries compile only on macOS/Xcode. No Mac on the box →
  cloud-Mac CI (GitHub Actions `macos-26`) + sideload from Windows.
- **Toolchain alignment:** `macos-26` ships Xcode ≤ 26.6. Kotlin 2.5.x needs
  Xcode 27 → pin **Kotlin 2.4.21** (supported to Xcode 26.4, which is installed)
  + Compose Multiplatform 1.13.0. 2.4.21 also matches the Android app.
- **iOS-forbidden capabilities** (ship hidden on iOS):
  - USB-host to Flipper → **BLE only** on iOS (no USB serial for sandboxed apps).
  - Raw BLE advertising (BLE Spam) → iOS rewrites advert payloads.
  - WiFi scanning (Band Analyzer / LAN activity map) → no public scan API.
  - GPU cracks via OpenCL → iOS has no OpenCL (CPU fallback only).
  - Chaquopy (embedded Python) → no iOS equivalent; decoders move to Kotlin/C.
  - Long foreground-service cracks → iOS kills long background work.

## Approaches considered

- **A — Native SwiftUI rewrite.** Best iOS citizen, cleanest App Store path, but
  it is a second ~40k-line app maintained forever. Rejected: the cost is the
  product's whole future velocity.
- **B — Compose Multiplatform + Kotlin Multiplatform (chosen).** The UI is
  already Compose, so the ~206 clean files move to `commonMain` nearly as-is; the
  ~113 platform files split `expect`/`actual` (Android keeps today's code, iOS
  gets CoreBluetooth/CoreNFC); the C core compiles once, binding via JNI on
  Android and cinterop on iOS; the Python decoders port to Kotlin in `commonMain`
  (retiring Chaquopy). One codebase, bounded platform surface.
- **C — Flutter/React Native rewrite.** Reuses nothing and still must bridge the
  C and rewrite the Python. Rejected: pure loss vs. B.

**Decision: B.**

## Phasing

0. **Pipeline spike (now).** Standalone CMP project in `iosport/`, one shared
   Compose status screen, GitHub Actions `macos-26` → unsigned `.ipa` + simulator
   screenshot. Sideload to the iPad. *De-risks the single biggest unknown — can
   we get our own code onto that iPad — before migrating 40k lines.* The Android
   app is untouched and keeps building.
1. **Shared core.** Move platform-clean logic/UI into `shared/commonMain`.
2. **Platform layer.** `expect`/`actual` for BLE (CoreBluetooth), NFC (CoreNFC),
   storage, etc. iOS `actual`s for forbidden features report "unsupported" and
   the tiles hide.
3. **Crypto + decoders.** C core via cinterop; port the ~40 Python modules to
   Kotlin in `commonMain`.
4. **Feature parity + polish** across the permitted tile set.

## Build / sideload pipeline

`.github/workflows/ios.yml` (repo root) runs on `macos-26`, builds from
`iosport/`, pins Xcode 26.4, runs shared sim tests, captures a simulator
screenshot, and uploads `unsigned-ipa`. The owner installs it on the iPad with
Sideloadly/AltStore + a free Apple ID (7-day cert). TestFlight/App Store later
needs a paid Apple Developer account and signing secrets (the template's
`sign`/`secrets` jobs, dropped from the spike workflow, can be restored).

## Left to the builder

- Confirm `macos-26` first-run green; adjust Xcode pin / runner if Kotlin/Native
  flags an Xcode mismatch.
- Phase-1+ module split order (suggest: data/logic → crypto → per-feature UI).
- Decide the iOS NFC scope (CoreNFC reads NDEF; low-level MIFARE is limited vs.
  Android) when phase 3 reaches the Chameleon/NFC tiles.
