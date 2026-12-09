# Updates Scene Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A rotation scene listing every pending Home Assistant `update.*`, with user-pinned network gear on top, shown only while something has an update waiting.

**Architecture:** Mirrors the low-batteries scene. A pure `UpdateDetector` turns entity states, the device registry, and `screensaver.updates` settings into a sorted `updates` list in `WorldState`. The browser's `updates` scene module is eligible when that list is non-empty and draws one list (layout B).

**Tech Stack:** Java 25 / Spring Boot 4 (records, `@ConfigurationProperties`, Jackson 3 `tools.jackson`), JUnit 5 + AssertJ; TypeScript + Vite + Vitest, no framework.

**Spec:** `docs/superpowers/specs/2026-12-09-updates-scene-design.md`

## Global Constraints

- Scene type `UPDATES`, JSON id `updates`, default weight 3, duration 20 s.
- Config: `screensaver.updates.pinned` (list, order kept) and `screensaver.updates.exclude` (list). Every entry starts with `update.`; no id may be in both.
- Listed iff entity id starts with `update.`, state is exactly `on`, not excluded.
- Order: pinned in configuration order, then the rest alphabetically by name, case-insensitive.
- World-state JSON per entry: `id`, `name`, `pinned`, `installedVersion`, `latestVersion`, `installing`.
- Browser: heading "Updates available"; at most 10 rows, then "and N more"; installing shows "Installing…"; pinned rows get a shield icon, larger bold text, light-blue (`#9fd8ff`) left bar and tint, so meaning never rests on hue alone; background `linear-gradient(160deg, #2a1d3d 0%, #142338 100%)`; no red, no flashing; sizes in viewport units.
- Modern clean style (like the batteries/calendar scenes), not the DOS look.

## Review Focus

1. **Long version strings** (Hue bridge builds like `1968096020 → 1970084010`) with long device names: the version must stay on one line and the name is the part that gets the ellipsis. → CSS in Task 4; checked visually in Task 5.
2. **Pinned entity that is `off`, `unavailable`, or missing**: not listed, no error, and the other pinned ones keep their order. → `pinnedEntitiesThatAreNotPendingAreSkipped` in Task 2.
3. **Two update entities on one device where one is excluded or `off`**: only one is listed, so it gets the plain device name, not "Device — title". → `suffixOnlyCountsListedUpdates` in Task 2.
4. **`in_progress` as `false`, `true`, or a number** (older Home Assistant sent percent here): `false`/missing means not installing; `true` or any number means installing. → `installingFromInProgress` in Task 2.
5. **List empties while the scene is showing**: it keeps the last list until rotation moves on, never blanks. → `update()` guard in Task 4, same as batteries.

---

### Task 1: Configuration and scene type

**Files:**
- Modify: `src/main/java/net/toadhead/ha/screensaver/config/ScreensaverProperties.java`
- Modify: `src/main/java/net/toadhead/ha/screensaver/config/SceneType.java`
- Modify: `src/test/java/net/toadhead/ha/screensaver/config/TestProperties.java`, `src/test/java/net/toadhead/ha/screensaver/kiosk/KioskConfigServiceTests.java` (constructor callers)
- Modify: `config/application.example.yaml`
- Test: `src/test/java/net/toadhead/ha/screensaver/config/ScreensaverPropertiesTests.java`

**Interfaces:**
- Produces: `ScreensaverProperties.Updates(List<String> pinned, List<String> exclude)`, accessor `ScreensaverProperties#updates()` as a new component right after `batteries` (`@Valid @DefaultValue Updates updates`). `TestProperties.noUpdates()` returns `new Updates(List.of(), List.of())`. `SceneType.UPDATES(3, Duration.ofSeconds(20))`.

- [ ] **Step 1: Write failing tests** in `ScreensaverPropertiesTests`, following `bindsBatteryDefaults` / `bindsBatterySettings`:

```java
@Test
void bindsUpdateDefaults() {
	// pinned() and exclude() are empty
}

@Test
void bindsUpdateSettings() {
	// "screensaver.updates.pinned[0]=update.router", "screensaver.updates.pinned[1]=update.ap",
	// "screensaver.updates.exclude[0]=update.mushroom", "screensaver.rotation.scenes.updates.weight=5"
	// pinned() containsExactly("update.router", "update.ap"); exclude() containsExactly("update.mushroom");
	// rotation().scenes().get(SceneType.UPDATES).weight() == 5.0
}

@Test
void rejectsUpdateIdsOutsideTheUpdateDomain() {
	assertFails("updates entries must be update entity ids", "screensaver.updates.pinned[0]=sensor.router");
	assertFails("updates entries must be update entity ids", "screensaver.updates.exclude[0]=router");
}

@Test
void rejectsUpdatesThatArePinnedAndExcluded() {
	assertFails("an update cannot be both pinned and excluded",
			"screensaver.updates.pinned[0]=update.router", "screensaver.updates.exclude[0]=update.router");
}
```

- [ ] **Step 2: Run** `./mvnw -q test -Dtest=ScreensaverPropertiesTests`. Expected: compile failure (`updates()` / `SceneType.UPDATES` don't exist).

- [ ] **Step 3: Implement.**
  - Add the `Updates` record. Null lists become `List.of()`, others become `List.copyOf`.
  - Add two `@AssertTrue` methods with exactly these messages: `"updates entries must be update entity ids"` (every entry `startsWith("update.")`) and `"an update cannot be both pinned and excluded"`.
  - Add the `updates` component and its javadoc `@param`.
  - Add `UPDATES` to `SceneType`.
  - Fix the `new ScreensaverProperties(...)` callers by passing `TestProperties.noUpdates()`.
  - Add to `config/application.example.yaml`, after `batteries`:

```yaml
  updates:
    pinned:                  # update entity ids shown first, in this order (network gear)
      - update.dream_machine_pro
    exclude: []              # update entity ids never shown
```

  and `updates: { weight: 3, duration: 20s }` under `rotation.scenes`.

- [ ] **Step 4: Run** `./mvnw -q test -Dtest='ScreensaverPropertiesTests,KioskConfigServiceTests'`. Expected: PASS.

- [ ] **Step 5: Commit** `Add updates configuration and scene type`.

---

### Task 2: Detect pending updates

**Files:**
- Create: `src/main/java/net/toadhead/ha/screensaver/updates/PendingUpdate.java`
- Create: `src/main/java/net/toadhead/ha/screensaver/updates/UpdateDetector.java`
- Test: `src/test/java/net/toadhead/ha/screensaver/updates/UpdateDetectorTests.java`

**Interfaces:**
- Consumes: `ScreensaverProperties.Updates` (Task 1), `EntityState`, `DeviceRegistry`.
- Produces:
  - `record PendingUpdate(String id, String name, boolean pinned, String installedVersion, String latestVersion, boolean installing)`. `id` is the entity id. The versions are `null` when the attribute is missing.
  - `UpdateDetector.detect(Collection<EntityState> states, DeviceRegistry registry, Updates settings) -> List<PendingUpdate>`, a final class with a private constructor, like `LowBatteryDetector`.

- [ ] **Step 1: Write failing tests.** Build states the way `LowBatteryDetectorTests` does (`JsonMapper.shared().readTree(...)` for attributes). Use a helper `update(entityId, state, attributesJson)`.

```java
@Test void listsUpdatesThatAreOn()
	// update.router "on" {"friendly_name":"Router firmware","installed_version":"4.1.13","latest_version":"4.3.6"}
	// → containsExactly(new PendingUpdate("update.router","Router firmware",false,"4.1.13","4.3.6",false))
@Test void ignoresOtherStatesAndDomains()
	// "off", "unavailable", "unknown" on update.* → empty; sensor.x "on" → empty
@Test void excludedUpdatesAreNeverListed()
@Test void namesByDeviceThenFriendlyNameThenEntityId()
	// registry maps update.router→dev1, dev1→"Dream Machine Pro" → name "Dream Machine Pro";
	// no device → friendly_name; no friendly_name → "update.router"
@Test void twoUpdatesOnOneDeviceAddTheTitle()
	// update.hue_firmware (title "Hue Bridge firmware") and update.hue_app (no title, friendly_name "Hue app")
	// both on device "Hue Bridge" → names "Hue Bridge — Hue Bridge firmware", "Hue Bridge — Hue app"
@Test void suffixOnlyCountsListedUpdates()
	// same device, second entity "off" (and separately: excluded) → single entry named "Hue Bridge"
@Test void pinnedComeFirstInConfigurationOrderThenAlphabetical()
	// pinned [update.switch, update.router]; also on: "esphome" (name "ESPHome"), "core" (name "Home Assistant Core"),
	// "zz" (name "awesome cards") → order switch, router, awesome cards, ESPHome, Home Assistant Core;
	// pinned flags true,true,false,false,false
@Test void pinnedEntitiesThatAreNotPendingAreSkipped()
	// pinned [update.gone, update.router, update.ap(off)] with only router on → just router, pinned=true
@Test void missingVersionsAreNull()
@Test void installingFromInProgress()
	// in_progress true → installing; 42 → installing; false → not; absent → not; null → not
```

- [ ] **Step 2: Run** `./mvnw -q test -Dtest=UpdateDetectorTests`. Expected: compile failure.

- [ ] **Step 3: Implement** `UpdateDetector.detect`.
  - Filter to listed entities first. Group them by `registry.deviceId(...)` to count listed updates per device; the suffix applies only when that count is greater than 1. The separator is ` — ` (em dash with spaces). The suffix is the `title` attribute, falling back to `friendly_name`, then the entity id.
  - Read `in_progress` from `state.attributes()` as a `JsonNode`, not through `attribute()`, which stringifies: installing = `node.isBoolean() ? node.asBoolean() : node.isNumber()`.
  - Sort pinned entries by index in `settings.pinned()`, then the rest with `String.CASE_INSENSITIVE_ORDER` on name.

- [ ] **Step 4: Run** `./mvnw -q test -Dtest=UpdateDetectorTests`. Expected: PASS.

- [ ] **Step 5: Commit** `Detect pending updates`.

---

### Task 3: Stream updates to the kiosks

**Files:**
- Modify: `src/main/java/net/toadhead/ha/screensaver/stream/WorldState.java`
- Modify: `src/main/java/net/toadhead/ha/screensaver/stream/WorldStateAssembler.java`
- Test: `src/test/java/net/toadhead/ha/screensaver/stream/WorldStateAssemblerTests.java`

**Interfaces:**
- Consumes: `UpdateDetector.detect` (Task 2), `properties.updates()` (Task 1).
- Produces: `WorldState` gains a last component, `List<PendingUpdate> updates`, with `@param updates pending updates, pinned first, sorted for display`. The JSON field is `updates`.

- [ ] **Step 1: Write failing tests** next to `includesLowBatteries` / `serializesLowBatteriesForTheBrowser`:
  - `includesPendingUpdates`: `update.router` is `on` with `friendly_name` "Router" → `state.updates()` containsExactly the matching `PendingUpdate`.
  - `serializesUpdatesForTheBrowser`: the JSON `updates[0]` has `name`, `pinned` (boolean), `installedVersion`, `latestVersion`, `installing`. A null `latestVersion` serializes as JSON null.
  - Update the existing `new WorldState(...)` call in that file to pass `List.of()` for updates.

- [ ] **Step 2: Run** `./mvnw -q test -Dtest=WorldStateAssemblerTests`. Expected: compile failure.

- [ ] **Step 3: Implement.** Add the component. In `assemble`, pass `UpdateDetector.detect(ha.all(), ha.registry(), properties.updates())`.

- [ ] **Step 4: Run** `./mvnw -q test`. Expected: all Java and frontend tests PASS. The frontend is untouched so far, so its types still lack `updates`; that's fine.

- [ ] **Step 5: Commit** `Stream pending updates to the kiosks`.

---

### Task 4: The updates scene in the browser

**Files:**
- Modify: `src/main/frontend/src/types.ts`, `src/main/frontend/src/main.ts`, `src/main/frontend/src/demo.ts`, `src/main/frontend/src/demo.test.ts`
- Create: `src/main/frontend/src/scenes/updates/model.ts`, `model.test.ts`, `updates.ts`, `updates.css`

**Interfaces:**
- Consumes: the world-state JSON from Task 3.
- Produces:
  - In `types.ts`: `'updates'` is added to `SceneType`. A new `export interface PendingUpdate { id: string; name: string; pinned: boolean; installedVersion: string | null; latestVersion: string | null; installing: boolean }`, documented as matching `net.toadhead.ha.screensaver.updates.PendingUpdate`. `WorldState.updates: PendingUpdate[]`.
  - In `model.ts`: `MAX_ROWS = 10`; `rows(count: number): { shown: number; more: number }`; `versionParts(u: PendingUpdate): { plain: string; bold: string }`.
  - In `updates.ts`: `updatesModule: SceneModule`.

- [ ] **Step 1: Write failing tests** in `scenes/updates/model.test.ts`:

```ts
describe('rows', () => {
  it('draws up to ten and counts the rest', () => {
    expect(rows(3)).toEqual({ shown: 3, more: 0 });
    expect(rows(10)).toEqual({ shown: 10, more: 0 });
    expect(rows(13)).toEqual({ shown: 10, more: 3 });
  });
});

describe('versionParts', () => {
  // base: { id:'u', name:'U', pinned:false, installedVersion:'4.1.13', latestVersion:'4.3.6', installing:false }
  it('shows installed → latest with latest bold', () => expect(versionParts(base)).toEqual({ plain: '4.1.13 → ', bold: '4.3.6' }));
  it('shows Installing… while installing', () => expect(versionParts({ ...base, installing: true })).toEqual({ plain: 'Installing…', bold: '' }));
  it('shows just latest when installed is unknown', () => expect(versionParts({ ...base, installedVersion: null })).toEqual({ plain: '', bold: '4.3.6' }));
  it('shows just installed when latest is unknown', () => expect(versionParts({ ...base, latestVersion: null })).toEqual({ plain: '4.1.13', bold: '' }));
  it('shows nothing when neither is known', () => expect(versionParts({ ...base, installedVersion: null, latestVersion: null })).toEqual({ plain: '', bold: '' }));
});
```

  And in `demo.test.ts`, a `describe('demo updates')` block:
  - `DEMO_CONFIG.scenes` contains `'updates'`.
  - `demoState(...).updates` has at least 2 pinned entries, all of them before every unpinned one; one entry with `installing: true`; and more than 10 entries in total.

- [ ] **Step 2: Run** `cd src/main/frontend && npx vitest run`. Expected: FAIL (module not found / missing demo data).

- [ ] **Step 3: Implement.**
  - `model.ts` as specified by the interfaces and tests.
  - `updates.ts`, structured like `batteries.ts`:
    - `isEligible: (_, state) => state.updates.length > 0`.
    - `update()` ignores an empty list (keeps the last one on screen).
    - `render()` builds: `h1.heading` "Updates available"; then a `.list` with one `.row` per shown update (`.row.pinned` for pinned ones); then `.more` "and N more" when `more > 0`.
    - Each row holds `.icon` (an inline SVG shield for pinned rows, empty otherwise), `.name`, and `.version` (text node `plain` plus `<b>` `bold`).
    - Shield path: `M12 2 4 5v6c0 5 3.4 9.7 8 11 4.6-1.3 8-6 8-11V5z`, fill `#9fd8ff`, viewBox `0 0 24 24`.
  - `updates.css`, scoped under `.updates-scene`:
    - Background, font, and padding as in the batteries scene, but with the Global Constraints gradient. Heading at `6vmin`.
    - Rows on a grid: `grid-template-columns: 3.4vmin 1fr auto`.
    - `.name`: `white-space: nowrap; overflow: hidden; text-overflow: ellipsis; min-width: 0`.
    - `.version`: `white-space: nowrap`, tabular numbers, `rgba(255,255,255,.7)` with the `b` in white.
    - Normal rows at `2.6vmin`. Pinned rows at `3.4vmin`, bold, with `background: rgba(159,216,255,.12); border-left: 0.8vmin solid #9fd8ff`.
    - `.more` styled like the batteries one.
  - `main.ts`: register `updates: updatesModule` and add `updates: []` to the fallback state literal.
  - `demo.ts`: add `{ type: 'updates', weight: 2, durationMs: 20_000 }`, plus 12 updates in display order. Pinned first: "Dream Machine Pro" `4.1.13`→`4.3.6`, then "Office access point" installing. Then 10 unpinned, alphabetical, including "Hue Bridge" `1968096020`→`1970084010` and one with a very long name.

- [ ] **Step 4: Run** `cd src/main/frontend && npx vitest run && npm run build`. Expected: tests PASS and `tsc --noEmit` is clean.

- [ ] **Step 5: Commit** `Add the updates scene`.

---

### Task 5: Docs and real-world check

**Files:**
- Modify: `README.md` (line 3 scene list and spec link; a paragraph after the low-batteries one at line 30; `?scene=updates` on line 54)

- [ ] **Step 1: Update `README.md`.** The updates paragraph says: lists every `update.*` entity Home Assistant reports as having an update; `screensaver.updates.pinned` entities show first, in order, highlighted; `screensaver.updates.exclude` hides entities; Skip in Home Assistant also hides an update; the scene only appears while something is pending.

- [ ] **Step 2: Visual check.** Run `cd src/main/frontend && npx vite`, then open `?demo&scene=updates`. Check that:
  - the pinned rows read as distinct without color: the shield and the size do the work
  - the Hue version stays on one line
  - the long name gets an ellipsis
  - "and 2 more" shows
  - "Installing…" shows

- [ ] **Step 3: Full build** with `./mvnw -q verify`. Expected: BUILD SUCCESS.

- [ ] **Step 4: Verify against the user's real Home Assistant** (with the user). Run the jar with their config and `?scene=updates`. Confirm:
  - the network gear's `update.*` ids exist and are pinned as configured
  - names come from the device registry
  - versions read sensibly

- [ ] **Step 5: Commit** `Document the updates scene`.
