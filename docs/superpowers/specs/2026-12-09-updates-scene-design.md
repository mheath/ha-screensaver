# Updates Scene — Design

**Date:** 2026-12-09
**Status:** Draft for review
**Extends:** [HA Screensaver — Design](2026-10-08-ha-screensaver-design.md), following the pattern of the [low batteries scene](2026-11-10-low-batteries-scene-design.md).

## 1. Purpose

With a flood of new vulnerabilities being disclosed, the user relies on Home Assistant to tell them when router and network-hardware firmware needs upgrading. This scene keeps those updates in front of them on the wall tablets. It also lists every other pending update Home Assistant knows about, with the network gear pinned at the top so it never gets buried. When nothing has an update waiting, the scene isn't shown.

### Goals

- List every `update.*` entity that has an update waiting.
- Pin user-chosen entities (the network gear) to the top, visually set apart.
- Show installed → latest version for each.

### Non-goals

- Installing updates, release notes, or update history. The tablets are look-only.
- Judging which updates are security fixes (Home Assistant doesn't say).

### Anti-goals

- Network firmware lost among a dozen add-on bumps.
- Pinned versus other distinguished by hue alone (the user is color blind). Use size, position, and an icon.
- Alarming visuals: no red, no flashing.

## 2. Which updates are listed

- An entity is listed when its id starts with `update.`, its state is `on`, and it isn't in `exclude`. Skipping an update in Home Assistant turns its entity `off`, which removes it. Entities that are `off`, `unavailable`, or `unknown` aren't listed.
- **Name:** the device's name from the device registry (`name_by_user`, else `name`), as in the batteries scene. If an entity has no device, use `friendly_name`, falling back to the entity id. *My call:* when one device has more than one listed update entity, each entry becomes "Device — title", using the entity's `title` attribute (falling back to `friendly_name`).
- **Versions:** the `installed_version` and `latest_version` attributes, shown as given. Either may be missing; show whatever is there.
- **Installing:** when the `in_progress` attribute is `true` (or a number, which means percent done), the entry is flagged as installing.
- **Order:** pinned entities first, in the order they're configured. Then everything else, alphabetically by name, case-insensitive.

## 3. Backend

```yaml
screensaver:
  updates:
    pinned:                  # update entity ids shown first, in this order
      - update.dream_machine_pro
      - update.office_ap
    exclude: []              # update entity ids never shown
```

Validation: entries in `pinned` and `exclude` start with `update.`, and no id is in both. Pinned ids that don't exist in Home Assistant are ignored without complaint, because the device may be offline.

A new scene type `UPDATES` (JSON id `updates`) with default weight 3 and duration 20 s.

An `UpdateDetector` alongside `LowBatteryDetector`: a pure function over entity states, the device registry, and the settings. It's re-run wherever the batteries list is re-derived. No clock is needed.

World state gains a field, sorted as in §2 and uncapped:

```json
"updates": [
  { "id": "update.dream_machine_pro", "name": "Dream Machine Pro", "pinned": true,
    "installedVersion": "4.1.13", "latestVersion": "4.3.6", "installing": false }
]
```

## 4. Browser scene

Layout B, chosen by the user from mockups (`.superpowers/brainstorm/562088-1796851932/content/updates-layout.html`, option B). Modern, clean style like the calendar and batteries scenes, not the DOS look.

```
Updates available
 ▌🛡 Dream Machine Pro        4.1.13 → 4.3.6
 ▌🛡 Office access point      7.0.66 → 7.1.12
     Home Assistant Core   2026.11.4 → 2026.12.0
     ESPHome               2026.11.2 → 2026.12.0
                                    and 3 more
```

- **Eligible** when `updates` is non-empty. While on screen, it redraws on state changes. If the list empties mid-display, it keeps the last content until the rotation moves on, as the batteries scene does.
- **Background:** its own dark gradient, distinct from the calendar and batteries scenes. The mockup used plum to navy (`#2a1d3d` → `#142338`).
- **Heading:** "Updates available", top left.
- **Pinned rows:** larger, bold text, a light-blue left bar and tint, and a shield icon.
- **Other rows:** plain and smaller.
- **Version column:** right-aligned, `installed → latest`, with the latest version in bold. An installing entry shows "Installing…" instead.
- **Limit:** at most 10 rows drawn. Beyond that, a small "and N more" line at the bottom right. Pinned rows come first, so they're never the ones cut. Long names are cut off with "…" on one line.
- Sized in viewport units.
- **Demo:** `?demo` data gains a few updates (two pinned, one installing, enough unpinned to trigger "and N more"). `?scene=updates` shows the scene alone.

## 5. Testing

- Detector: state `on` vs. other states, exclude, pinned ordering (configuration order, missing pinned ids ignored), alphabetical rest, device-name fallbacks, the two-updates-on-one-device naming, missing versions, `in_progress` as `true` or as a number.
- Property validation.
- Browser: eligibility, the 10-row cap with "and N more", pinned rows rendered with the icon.
- Verify against the user's real Home Assistant: the network gear's update entity ids exist, and names and versions read sensibly.

## 6. Approaches considered

- **Chosen:** backend detector → world-state list → browser scene, mirroring low batteries. This keeps "what's true about the house" in the backend, along with the config that filters it.
- Rejected: stream raw `update.*` states and filter in the browser. This splits the rules across two places.
- Rejected: fold updates into the planned alerts scene. Alerts are one message per alert, and a list doesn't fit that shape. Alerts also aren't built yet.

## 7. Left to the builder

Exact sizes, spacing, and icon; class and package names following the existing code; where the detector is invoked within the world-state assembly.
