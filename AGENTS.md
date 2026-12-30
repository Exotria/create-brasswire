---
trigger: always_on
description: "Universal programming constitution, code craft, and license hygiene guardrails"
---

# Programming Constitution

> **How to Use This Document:** This constitution defines the core engineering principles for our projects. Rules are universal by default; items marked **`[Minecraft / NeoForge]`** apply specifically to Minecraft modding and may not map 1-to-1 onto other platforms (such as a Firefox addon, web app, or CLI tool)—adapt the underlying intent rather than forcing the literal mechanism.

## Preamble: Pragmatism Over Dogma (The Discussion Trigger)

* **Rules Are Guardrails, Not Law:** These principles exist to prevent predictable headaches, not to force awkward engineering. If you hit a scenario where breaking a rule is genuinely the cleanest, safest, or most practical path, **stop and trigger a discussion**—name the rule, explain why bending it makes sense here, and lay out the trade-offs.

* **No Silent Violations:** Never silently bypass a principle, and never contort the codebase just to satisfy a rule on paper.

## 1. Non-Interference & API-First Interop

* **Hands Off Other Projects' Internals:** Never monkey-patch, inject into, or rely on undocumented internals of third-party software or sibling extensions. Interact strictly through official public APIs, events, and standard extension points.

  * **`[Minecraft / NeoForge]`**: Never Mixin into another mod's internal classes, private fields, or undocumented methods. Use NeoForge Capabilities (`IItemHandler`, `IFluidHandler`, `IEnergyStorage`), Events, Tags, and Data Maps.

* **Upstream PR Gate:** If an integration is blocked by a genuine bug in a dependency—or a missing API hook with a very high reward-to-effort ratio—**do not** hack around it with a brittle patch. Stop and ask before drafting an upstream pull request.

* **Strict Optional-Dependency Isolation:** Every optional integration must live behind runtime feature-detection / loader guards so the project runs cleanly standalone with zero missing-dependency crashes.

  * **`[Minecraft / NeoForge]`**: Isolate all optional mod bridges behind `ModList.get().isLoaded(...)` proxy boundaries so there is zero `ClassNotFoundException` risk.

## 2. Performance by Architecture (Zero Idle Cost)

* **Event-Driven First:** Idle systems should sleep at `0` CPU cost when inputs aren't changing. Never run continuous polling loops when an event listener or state-change callback will do.

* **Budgeted Polling & Shared Caches:** Any system that *must* poll external state should run on a staggered/throttled schedule and share cached snapshots across consumers rather than querying redundantly.

* **Network & Render Hygiene:** Transmit only deltas (not full state dumps), quantize noisy values, and only push updates to active observers.

  * **`[Minecraft / NeoForge]`**: Sync only to players actively tracking the chunk, and override `getRenderBoundingBox()` on custom renderers so long spans or multiblocks never vanish from frustum culling.

## 3. Respect the User's Controls & Screen

* **No Unapproved Keybinds:** Never register new global hotkeys or keybinds unless explicitly approved. Prefer native, contextual, and discoverable interactions so we never conflict with the host environment or other addons.

  * **`[Minecraft / NeoForge]`**: Rely on standard Minecraft/Create-native interactions (`Right-click`, `Shift + Right-click`, `Shift + Scroll`, radial wheels, and in-world direct manipulation).

* **Progressive Disclosure (`[Simple | Adv]`):** Complex components default to a clean, low-friction *Simple* mode covering 80% of use cases; *Advanced* mode reveals deeper options non-destructively (switching back hides settings without wiping them).

* **Strict Superset Design:** New features and upgrades layer on top of baseline behavior—never strip out or break simple, obvious functionality to make room for advanced mechanics.

* **Responsive / Scale-Safe UI:** Layouts must adapt cleanly across zoom levels, window sizes, and DPI/GUI scales without overlapping or clipping.

  * **`[Minecraft / NeoForge]`**: Use relative `leftPos`/`topPos` coordinates in `#init` and scissor clipping on scrollable lists so screens hold up across GUI Scales `1–4`.

## 4. State, Data & World Safety

* **Authoritative State Ownership:** Keep a single source of truth for state mutations; UI/render layers send validated intents and display state without silently mutating authoritative data.

  * **`[Minecraft / NeoForge]`**: Server-authoritative always. Clients render visuals and send validated intents; the server owns all state, graph evaluation, and world mutations.

* **Fail-Safe Persistence & Portability:** State changes must be atomic and fail safely if interrupted. Serialize references relative to their container whenever possible so user data survives copying, exporting, or moving.

  * **`[Minecraft / NeoForge]`**: Never silently force-load chunks behind the player's back (hold last-known state across unloaded chunk boundaries). Use atomic NBT transfers and standard `FakePlayer` / `BlockEvent` hooks so claim mods and anti-dupe protections work automatically. Serialize wire connections and waypoints as relative offsets—never raw world coordinates—so builds survive Create Schematics, pasting, and moving Sable sublevels.

## 5. Data-Driven & Configurable

* **Data Over Hardcoding:** Never hardcode allowlists, denylists, or tunable registries in source code when configuration files, schemas, or data tags let users and pack authors customize them cleanly.

  * **`[Minecraft / NeoForge]`**: Prefer NeoForge Tags (e.g., `#brasswire:arm_immovable`) and Data Maps (`"replace": false`) over hardcoded Java lists.

* **Clean Config Split:** Separate shared/authoritative balance & safety limits from personal UI/visual preferences.

  * **`[Minecraft / NeoForge]`**: Balance limits, reach/mass caps, and poll budgets belong in **Server Config** (synced to clients); UI defaults and visual preferences belong in **Client Config**.

* **Reload Resilience:** Never hold stale references to dynamically reloadable data.

  * **`[Minecraft / NeoForge]`**: Never cache `RecipeManager` or registry references across `/reload` or midgame recipe changes.

## 6. Sharp Scope & Maintainability

* **Complement, Don't Clone:** Don't re-implement features that the host platform or core ecosystem already does well; build distinct tools that pair with them cleanly.

* **Shared Primitives Over Boilerplate:** Centralize cross-cutting mechanics (graph solvers, coordinate transforms, base UI classes) instead of duplicating logic across individual components.

## 7. Code Craft, Readability & "Why" Comments

* **Human-Readable First:** Organize packages, modules, classes, and functions so a human can follow the control flow without a debugger. Prefer clear, boring code over clever one-liners.

* **Intent-Focused Commenting:** Write friendly, plain-English comments explaining *what* a subsystem is doing and *why* it is structured that way—not redundant comments restating obvious syntax.

* **Mandatory Workaround & Decision Notes:** Any implementation detail that looks unusual, controversial, or exists specifically to work around a funky platform or third-party bug **must** carry an inline comment explaining:

  1. What went wrong without it.

  2. Why this workaround was chosen over alternatives.

  3. What condition would allow it to be safely removed later.

## 8. License Hygiene & Dependency Auditing

* **Audit Before Building:** Before adding a library, compiling against a third-party API, or adapting code/assets from an existing repo, inspect its license first (MIT, Apache 2.0, LGPL, GPL, All Rights Reserved, etc.) and verify compatibility with the project's own license.

* **Flag Anything Iffy Early:** If a dependency is All Rights Reserved (ARR), has copyleft terms that clash with the project, lacks a clear license file, or carries attribution/redistribution strings, pause and flag it immediately before writing code against it.