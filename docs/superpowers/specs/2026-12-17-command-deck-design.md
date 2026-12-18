# Command Deck — Valkyrie Companion Design

**Date:** 2026-12-17
**Status:** Approved (user: "just cook")

## Intent / Why

The APK already ships ~75 capability screens (NFC, Sub-GHz/automotive, Wi-Fi,
BLE, network, NetHunter bridge, crypto, ops). The breadth is there; what's
missing is a layer that makes it **ultimate but easy**: define a target once,
see the attacks valid for it as clickable buttons, tap to run, watch output in
one place, and have findings roll into the engagement report automatically.
Today every tool is an island reached by scrolling a tool list, each wanting
its target re-typed, each with its own output, and the report is a hand-fed
Markdown builder.

The win is an **orchestration spine**, not another radio. New capabilities
(Phase 3) plug into the same spine instead of becoming screen #76.

## Goals

- One **Targets registry**: enter a target once (typed + validated), persist it,
  reuse everywhere, tag to an engagement.
- A **Command Deck**: pick the active target → only the tools valid for its type
  show as big buttons → tap launches the tool pre-filled with the target.
- A generic **findings store** that any tool can push to, and a report that
  renders it (the existing typed `EngagementReport` keeps working).
- Zero rewrite of the 75 existing screens. Wired tools opt in with ~2 small edits.

## Non-goals / Anti-goals

- Not rewriting existing screens or their logic. A screen that isn't wired yet
  still launches from the Deck; it just doesn't auto-prefill/report yet.
- Not introducing Hilt/Room/a JSON lib. Match the app's existing manual-DI +
  SharedPreferences + hand-rolled-string-encoding conventions.
- Not building playbooks or new capabilities in Phase 1 (Phases 2/3 below).
- No auto-merge to `main`; GitHub (`stonervpn-design/valkyrie-apk-`, single-hop
  `origin`) stays the source of truth — push the feature branch, open a PR.

## Constraints (from the codebase)

- Kotlin + Compose Material3; tab nav via `enum Tab` in `MainActivity`; tool
  dispatch is string-id based in `Tools.kt` (`data class Tool(id,name,desc,icon)`,
  `tools` list, `groups`, `ToolsScreen(fle, openTarget, onOpenTarget, onClose)`).
- `MainActivity` holds `toolsTarget: String?`; `onOpenTarget(id)` sets it.
- Persistence = `SharedPreferences` with hand-rolled encoding (e.g. `putStringSet`
  with `\u0001` delimiters). No JSON dependency available.
- Pure-Kotlin logic lives in `Foo.kt`, UI in `FooScreen.kt`, JUnit tests in
  `app/src/test/java/com/valkyrie/companion/FooTest.kt` (run via
  `:app:testDebugUnitTest`). `EngagementReport` is a pure Markdown builder taking
  typed lists — there is no generic findings store yet.
- Screens such as `LanScanScreen(onClose)` take minimal params → prefill is read
  from a global active target, not threaded through every signature.

## Approaches considered

- **A — Registry + adapter (CHOSEN).** Extend the existing `Tool` registry with
  target-type metadata; a pure `ToolTargeting` map says which tool ids apply to
  which target types. Command Deck renders buttons from it. A global `TargetStore`
  holds the active target; wired screens read it. Additive, no rewrites, every
  future tool auto-appears once it declares its types.
- **B — Monolithic console** reimplementing top tools inline. Rejected:
  duplicates logic, diverges from the 75 screens, unmaintainable.
- **C — Deep-link routing** only (launch existing screen with target prefilled,
  no shared output/report). Rejected: still screen-hopping, loses the unified
  output + auto-report that is half the value.

## Design (Phase 1 — the spine)

### Pure-Kotlin core (TDD'd in `app/src/test`)

- `TargetType` enum: `IPV4, CIDR, HOST, URL, WIFI, BLE_MAC, NFC_UID, SUBGHZ, CAR`.
- `Target(id, label, type, value, meta: Map<String,String>)` + a pure string
  codec (`encode`/`decode`) and per-type `normalize`/`validate`.
- `Finding(id, tsMs, targetId?, source, severity, title, detail)` + `Severity`
  enum + pure codec.
- `ToolTargeting`: pure `Map<String, Set<TargetType>>` + `toolsForTarget(type)`
  returning the ordered `Tool`s whose ids apply — this is the button filter.
- Report: add `EngagementReport.buildFromFindings(title, whenMs, targets,
  findings)` (pure Markdown) alongside the existing `build(...)`. Existing tests
  stay green.

### Android-thin stores (not unit-tested; wrap the codecs)

- `TargetStore` (SharedPreferences): CRUD targets, get/set **active** target.
- `FindingsStore` (SharedPreferences): `add`, `list`, `clear`.

### UI

- `TargetsScreen`: type picker + value field with per-type validation, label,
  add/edit/delete, "set active". (`targets` tool id.)
- `CommandDeckScreen`: shows active target (or a "pick a target" prompt) →
  grid of big buttons = `toolsForTarget(activeType)` → tapping calls
  `onOpenTarget(id)`; the launched tool reads `TargetStore.active` to prefill.
  A disabled "Run playbook" affordance marks the Phase-2 seam. (`deck` tool id.)
- Registration: a new first group `"⌘ Command Deck"` with ids `["deck","targets"]`
  in `Tools.kt` `groups`, plus the two `Tool` entries and dispatch arms in
  `ToolsScreen`. (Promotion to a top-level `Tab` is deferred — reversible to add
  later.)

### Wiring the first tools (opt-in, ~2 edits each)

Wired in Phase 1 (clear target fit): `lanscan`, `nettools`, `http`, `subnet`
(network/url), `wifiaudit`, `valkyriewps`, `wpsbrute` (wifi), `bleexplore`,
`bletrack` (ble), `tagid` (nfc). Each wired screen: (1) seed its input state
from `TargetStore.active` on entry; (2) push a `Finding` to `FindingsStore` when
it produces a result. Unwired tools still launch from the Deck.

## Phase 2 (next)

Playbooks/chains (sequenced buttons, e.g. "Wi-Fi full audit: scan→capture→
crack→report") + a **loot vault** (handshakes/hashes/dumps/creds, searchable,
with a crack queue that offloads to PC/JARVIS or cracks on-device).

## Phase 3 (new capabilities, each plugging into the spine)

OTG BadUSB/HID runner; payload generator + LAN host; target OSINT/recon.
Stretch: MITM intercept proxy; malicious-QR builder/analyzer.

## What's left to the builder

Compose layout details, exact validation regexes per target type, button
iconography (reuse each tool's existing `icon`), and which existing input field
on each wired screen maps to the target value.
