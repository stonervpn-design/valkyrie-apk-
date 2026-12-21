# Command Deck Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a Command Deck spine (typed targets → clickable per-target tool buttons → unified launch → auto-fed findings/report) over the existing ~75 tool screens, without rewriting them.

**Architecture:** Registry + adapter (Approach A). Pure-Kotlin core (targets, findings, tool-targeting map, report builder) TDD'd under `app/src/test`; thin SharedPreferences stores; two new Compose screens; opt-in wiring of the first 10 tools via a global active target.

**Tech Stack:** Kotlin, Jetbrains Compose Material3, SharedPreferences (hand-rolled string encoding — no JSON lib), JUnit (`:app:testDebugUnitTest`), `:app:compilePersonalKotlin` for UI compile checks.

**Spec:** docs/superpowers/specs/2026-12-17-command-deck-design.md

## Global Constraints

- Package `com.valkyrie.companion`. No new Gradle deps (no Hilt/Room/JSON lib).
- Persistence via `SharedPreferences` + hand-rolled string encoding (`\u0001`/`\u001f` delimiters), mirroring `TotpScreen`.
- Pure logic in `Foo.kt` (no `android.*` imports), UI in `FooScreen.kt`, tests in `app/src/test/java/com/valkyrie/companion/FooTest.kt`.
- Existing `EngagementReportTest` and all current tests must stay green.
- GitHub `stonervpn-design/valkyrie-apk-` is source of truth; work on branch `feat/command-deck`, push, open PR to `main`. No force-push, no auto-merge.

## Review Focus

- Target value validation: malformed input (empty, bad CIDR prefix `/33`, non-hex NFC UID, URL without scheme) must be rejected or normalized, never stored raw to mislead a tool. Tests in Task 1.
- Codec round-trip with delimiter/newline/unicode in a target `label` or finding `detail` must not corrupt the store or bleed into adjacent records. Tests in Tasks 1 & 2.
- `toolsForTarget` for a type with no applicable tools returns empty (Deck shows an empty-state, not a crash). Test in Task 3.
- Active target cleared/deleted while a wired screen is open: screen must treat `null` as "no prefill", not crash. Covered by reading `TargetStore.active` defensively (Task 6).
- Report builder with zero findings and with findings lacking a `targetId` renders valid Markdown. Test in Task 4.

---

### Task 1: Target model + codec + validation

**Files:**
- Create: `app/src/main/java/com/valkyrie/companion/Target.kt`
- Test: `app/src/test/java/com/valkyrie/companion/TargetTest.kt`

**Interfaces:**
- Produces: `enum class TargetType { IPV4, CIDR, HOST, URL, WIFI, BLE_MAC, NFC_UID, SUBGHZ, CAR }`; `data class Target(val id: String, val label: String, val type: TargetType, val value: String, val meta: Map<String,String> = emptyMap())`; `object TargetCodec { fun encode(t: Target): String; fun decode(s: String): Target? }`; `object TargetValidator { fun normalize(type: TargetType, raw: String): String?  // null = invalid }`.

- [ ] **Step 1: Write failing tests** — `TargetTest`: codec round-trips a Target whose label/value contain spaces and a literal `\u0001`; `decode` of a corrupt string returns null; `normalize(IPV4,"10.0.0.1")`=="10.0.0.1", `normalize(IPV4,"999.1.1.1")`==null, `normalize(CIDR,"192.168.0.0/24")` ok and `/33`==null, `normalize(BLE_MAC,"aa:bb:cc:dd:ee:ff")`=="AA:BB:CC:DD:EE:FF", `normalize(NFC_UID,"04 A2 2E")`=="04A22E" and `"zz"`==null, `normalize(URL,"example.com")`=="http://example.com".
- [ ] **Step 2: Run tests, verify they fail** — `:app:testDebugUnitTest --tests "*TargetTest"` → FAIL (unresolved refs).
- [ ] **Step 3: Implement** `Target.kt` with the enum, data class, `TargetCodec` (choose a field delimiter not `\u0001`; escape value/label), and `TargetValidator.normalize` per type.
- [ ] **Step 4: Run tests, verify pass.**
- [ ] **Step 5: Commit** `feat(deck): target model, codec, validation`.

### Task 2: Finding model + codec

**Files:**
- Create: `app/src/main/java/com/valkyrie/companion/Finding.kt`
- Test: `app/src/test/java/com/valkyrie/companion/FindingTest.kt`

**Interfaces:**
- Produces: `enum class Severity { INFO, LOW, MEDIUM, HIGH, CRITICAL }`; `data class Finding(val id: String, val tsMs: Long, val targetId: String?, val source: String, val severity: Severity, val title: String, val detail: String)`; `object FindingCodec { fun encode(f: Finding): String; fun decode(s: String): Finding? }`.

- [ ] **Step 1: Write failing tests** — round-trip a Finding with `targetId=null` and one with multi-line `detail`; corrupt decode → null; severity survives.
- [ ] **Step 2: Run, verify fail.**
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, verify pass.**
- [ ] **Step 5: Commit** `feat(deck): finding model + codec`.

### Task 3: ToolTargeting map

**Files:**
- Create: `app/src/main/java/com/valkyrie/companion/ToolTargeting.kt`
- Test: `app/src/test/java/com/valkyrie/companion/ToolTargetingTest.kt`

**Interfaces:**
- Consumes: `Tool`/`tools` from `Tools.kt`, `TargetType` from Task 1.
- Produces: `object ToolTargeting { val map: Map<String, Set<TargetType>>; fun toolsForTarget(type: TargetType): List<Tool> }`.

- [ ] **Step 1: Write failing tests** — every id in `map` exists in `tools` (no typos); `toolsForTarget(WIFI)` contains `valkyriewps`,`wpsbrute`,`wifiaudit` and not `tagid`; `toolsForTarget(NFC_UID)` contains `tagid`; a type with no tools returns `emptyList()`.
- [ ] **Step 2: Run, verify fail.**
- [ ] **Step 3: Implement** the map for the Phase-1 wired ids plus obvious others; `toolsForTarget` filters `tools` preserving list order.
- [ ] **Step 4: Run, verify pass.**
- [ ] **Step 5: Commit** `feat(deck): tool-targeting map`.

### Task 4: Report builder from findings

**Files:**
- Modify: `app/src/main/java/com/valkyrie/companion/EngagementReport.kt`
- Test: `app/src/test/java/com/valkyrie/companion/EngagementReportTest.kt` (add cases; keep existing)

**Interfaces:**
- Consumes: `Target`, `Finding`, `Severity`.
- Produces: `fun EngagementReport.buildFromFindings(title: String, whenMs: Long, targets: List<Target>, findings: List<Finding>): String`.

- [ ] **Step 1: Write failing tests** — zero findings → header + "No findings"; findings grouped by severity (CRITICAL first); a finding with `targetId` null renders without crashing; count line correct.
- [ ] **Step 2: Run, verify fail.**
- [ ] **Step 3: Implement** `buildFromFindings` (pure Markdown), leaving the existing `build(...)` untouched.
- [ ] **Step 4: Run full unit suite, verify all pass** (existing + new).
- [ ] **Step 5: Commit** `feat(deck): report builder from generic findings`.

### Task 5: SharedPreferences stores

**Files:**
- Create: `app/src/main/java/com/valkyrie/companion/TargetStore.kt`, `app/src/main/java/com/valkyrie/companion/FindingsStore.kt`

**Interfaces:**
- Consumes: codecs from Tasks 1–2.
- Produces: `class TargetStore(context)` with `all(): List<Target>`, `upsert(Target)`, `delete(id)`, `active: Target?` (get), `setActive(id?)`; `class FindingsStore(context)` with `add(Finding)`, `all(): List<Finding>`, `clear()`. Both back onto `SharedPreferences` string sets via the codecs. Provide `companion` accessors so screens can read `TargetStore(ctx).active` without DI.

- [ ] **Step 1:** No unit test (Android `SharedPreferences`); correctness of encoding is covered by the codec tests. Ledger this as the task's verification note.
- [ ] **Step 2: Implement** both stores.
- [ ] **Step 3: Compile check** `:app:compilePersonalKotlin` → success.
- [ ] **Step 4: Commit** `feat(deck): target + findings SharedPreferences stores`.

### Task 6: TargetsScreen + CommandDeckScreen + registration

**Files:**
- Create: `app/src/main/java/com/valkyrie/companion/TargetsScreen.kt`, `app/src/main/java/com/valkyrie/companion/CommandDeckScreen.kt`
- Modify: `app/src/main/java/com/valkyrie/companion/Tools.kt` (add 2 `Tool` entries, a leading `"⌘ Command Deck"` group, 2 dispatch arms)

**Interfaces:**
- Consumes: `TargetStore`, `FindingsStore`, `ToolTargeting`, `onOpenTarget`, `onClose`.
- Produces: `@Composable fun TargetsScreen(onClose: ()->Unit)`, `@Composable fun CommandDeckScreen(onOpenTarget:(String)->Unit, onClose:()->Unit)`.

- [ ] **Step 1: Implement `TargetsScreen`** — type dropdown, value `OutlinedTextField` validated via `TargetValidator.normalize` (reject invalid, show hint), optional label, list with set-active/delete.
- [ ] **Step 2: Implement `CommandDeckScreen`** — header shows active target or prompt; grid of big buttons from `ToolTargeting.toolsForTarget(active.type)` (reuse each `Tool.icon`); tap → `onOpenTarget(id)`; empty-state when none; disabled "Run playbook" marking the Phase-2 seam.
- [ ] **Step 3: Register in `Tools.kt`** — add `Tool("deck",…)`, `Tool("targets",…)`; prepend group `ToolGroup("⌘ Command Deck", listOf("deck","targets"))`; add dispatch arms `if (openTarget=="deck"){ CommandDeckScreen(onOpenTarget, onClose); return }` and targets.
- [ ] **Step 4: Compile check** `:app:compilePersonalKotlin` → success.
- [ ] **Step 5: Commit** `feat(deck): Targets + Command Deck screens, registered in tools`.

### Task 7: Wire the first 10 tools (prefill + finding emit)

**Files (modify):** `LanScanScreen.kt`, `NetToolsScreen.kt`, `HttpClientScreen.kt`, `SubnetScreen.kt`, `WifiAuditScreen.kt`, `ValkyrieWpsScreen.kt`, `WpsBruteScreen.kt`, `BleGattScreen.kt`, `BleTrackerScreen.kt`, `TagIdentifyScreen.kt`

**Interfaces:**
- Consumes: `TargetStore(ctx).active`, `FindingsStore(ctx).add(...)`, `TargetType`.

- [ ] **Step 1:** For each screen, seed the relevant input state from `TargetStore(ctx).active?.takeIf { it.type == <expected> }?.value` on first composition (fall back to current default when null). Guard against null.
- [ ] **Step 2:** On a produced result, call `FindingsStore(ctx).add(Finding(... source=<tool id>, targetId=active?.id ...))` with a concise title/detail and a sensible severity.
- [ ] **Step 3: Compile check** `:app:compilePersonalKotlin` → success.
- [ ] **Step 4:** Spot-run the full unit suite `:app:testDebugUnitTest` → all green (no logic regressions).
- [ ] **Step 5: Commit** `feat(deck): wire first 10 tools to active target + findings`.

### Task 8: Build + branch + PR

- [ ] **Step 1:** `:app:testDebugUnitTest` full suite green; `:app:compilePersonalKotlin` clean.
- [ ] **Step 2:** `git switch -c feat/command-deck`, push `-u origin`.
- [ ] **Step 3:** Open PR to `main` with summary + the compile/test evidence and the on-device-unverified caveat (UI not device-tested).
