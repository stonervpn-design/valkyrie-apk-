# Valkyrie — iOS (Compose Multiplatform)

This folder is the **iOS port** of the Valkyrie companion app, phase 0: a
Kotlin Multiplatform + Compose Multiplatform project that builds an iOS app from
the same Kotlin/Compose source the Android app uses.

Right now it is a **pipeline spike**: one shared Compose screen (an iOS-port
status board) that proves the whole build-and-deploy chain works from a Windows
machine with no Mac. The real app code migrates into `shared/` once the pipeline
is green and installed on the iPad.

## How it builds without a Mac

`../.github/workflows/ios.yml` runs on a GitHub-hosted **macOS** runner and:

1. runs the shared Kotlin tests inside an iPhone simulator,
2. builds the Compose UI for the simulator and saves a **screenshot**,
3. builds an **unsigned** `App-unsigned.ipa` for a real device.

Download `unsigned-ipa` from the run and install it on the iPad with
**Sideloadly** or **AltStore** (Windows), signing with a free Apple ID. Free
signatures expire after ~7 days.

## Versions (pinned deliberately)

| Component | Version | Why |
|-----------|---------|-----|
| Kotlin | 2.4.21 | Aligns with Xcode 26.4 (on `macos-26`); matches the Android app |
| Compose Multiplatform | 1.13.0 | Latest; pairs with Kotlin 2.4.21 |
| Android Gradle Plugin | 9.4.1 | Matches the Android app |
| Gradle | 9.8.1 | Matches the Android app |

> Kotlin 2.5.x needs Xcode 27, which GitHub's `macos-26` image does not carry
> yet — hence 2.4.21.

## Layout

- `shared/` — common Compose UI + logic (`commonMain`), plus `androidMain` /
  `iosMain` / `jvmMain` platform code (`expect`/`actual`).
- `iosApp/` — the SwiftUI shell that hosts the Compose UI; bundle id and app
  name come from `iosApp/Configuration/Config.xcconfig`.
- `androidApp/` — thin Android host for the shared module (proves parity).
- `ci/` — Mac build scripts used by the workflow.

## Provenance

The KMP + CI scaffolding is derived from the MIT-licensed
[`kotlin-multiplatform-ios-without-a-mac`](https://github.com/Meridian-15/kotlin-multiplatform-ios-without-a-mac)
template (see `LICENSE`), rebranded for Valkyrie and pinned to Kotlin 2.4.21.
