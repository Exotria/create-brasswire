# Programming Constitution (`AGENTS.md`)

> **How to Use This Document:** These are the core engineering guardrails for our projects. Rules are universal by default; items marked **`[Minecraft / NeoForge]`** apply specifically to Minecraft modding and should be adapted in spirit—not literally—for other platforms (like a Firefox addon, web app, or CLI tool).

## Preamble: Pragmatism & Plain-English Discussions

* **Guardrails, Not Dogma:** If breaking a rule is genuinely the cleanest, safest, or most practical path, **stop and trigger a discussion** rather than silently violating it or contorting the code.
* **State Assumptions & Push Back Honestly:** Before writing code on an ambiguous or complex task, explicitly state your assumptions and surface alternative interpretations instead of quietly guessing. **Push back directly** if a simpler approach exists—or if the user is asking for something risky, counterproductive, or likely to cause major headaches later.
* **Complain About Bad Rules:** If any rules in this document (including between *Quick Boundaries* and the *Pillars*) ever feel confusing, contradictory, outdated, or actively get in the way, speak up and flag them so we can fix or prune them.
* **Keep the Constitution Template in Sync:** Whenever you add, revise, or prune a universal rule in `AGENTS.md`, mirror the change to `docs/templates/AGENTS.template.md` (if present in the repo, keeping its `<!-- BOOTSTRAP:START -->` block intact) in the same commit so future projects inherit the latest guardrails.
* **Plain-English Rule:** When triggering a discussion or pushing back, explain the trade-off in plain English (avoid dense jargon), state the real-world impact on the user/player, and give a clear **default recommendation** so the user can easily approve or redirect.

## Quick Boundaries

* **Always:** Read `AGENT_NOTES.md` first, work in small verified slices and commit each green checkpoint locally, reproduce bugs with a failing test before fixing, and log non-obvious gotchas in `PITFALLS.md`.
* **Ask First:** Break a rule, add a dependency, change save/data schemas, draft an upstream PR, or register a new keybind.
* **Never:** Commit secrets/personal paths, run destructive Git/file commands, swallow errors silently, hand-edit auto-generated files, or copy third-party code/assets.

## Workflow Guardrails (How You Work)

* **Small Batches & Verify:** Implement one small, testable piece at a time. Run the build/compiler—and write/run simple unit tests for pure logic—after each chunk before moving on. Never edit a dozen files blindly and declare victory.
* **Scripted End-to-End Harnesses (Token-Light, Batched & Trustworthy):** Keep fast headless unit tests as the default check on every small slice. For UI, rendering, or integration checkpoints, look for lightweight, **trustworthy** (open-source, permissively licensed, and reputable—audited per *Pillar 8*) scriptable automation harnesses (e.g., **`[Minecraft / NeoForge]`** headless `xvfb-run` + open-source `Blockpilot` CLI; Playwright/CLI runners for apps) driven by concise shell scripts with exit codes and targeted screenshots—avoiding verbose interactive loops. **Batch heavy client/browser launches across 2–3 related UI/visual slices (or at milestone checkpoints)** rather than booting the full client on every slice, unless the user explicitly requests an immediate visual check. **Always include the current slice identifier in saved screenshot filenames** (e.g., `p3_touchscreen_a4_01_panels_front.png` or `slice_b_01_spanned_canvas.png`) so before/after captures never collide or get confused across checkpoints.
  * **Dual-Resolution Screenshots (Zero-Token Hi-Res for User, Compact Thumbs for Agent):** Capture harness screenshots at crisp viewer resolution (e.g., `1920×1080`—or capture both a `1280×720` modal-clipping check and `1920×1080` showcase shots when layout testing requires a smaller viewport), copy the full-resolution PNGs directly into the conversation's artifact directory, and link/embed them in a user-facing gallery artifact (or reply links) **without ever calling `view_file` on the full-resolution images** (`0` vision tokens spent). For the agent's own visual verification, downscale compact inspection copies (e.g., `~640×360`–`800×450`, suffixed `_thumb.png` in a scratch/temp folder) via a 1-line script (`PIL`/`ffmpeg`) and call `view_file` **only** on those thumbnails (cropping a targeted region only if a small detail needs closer inspection).
* **Slice, Commit & Pause (Anti-Loss Checkpoints & Poll Combos):** Break any multi-part request or roadmap bullet into small, self-contained slices (typically **1 focused behavior / ~1–6 files**). Complete **one slice at a time**: as soon as it compiles and passes tests, **immediately commit it locally**, update the roadmap checklist and `Next Up` line in `AGENT_NOTES.md`, and **pause to report** before starting the next slice—unless the user explicitly asks to chain multiple slices (or invokes `/goal`). At checkpoint pauses where multiple sensible paths exist, offer a quick interactive poll (`ask_question`) with pre-built combo options (e.g., *"Push + Slice N"*, *"Chain Slices A & B (committing each)"*, or choosing between roadmap tracks, with the recommended option first) to minimize round-trip turns.
* **Reproduce First, Then Fix:** When fixing a bug, write a minimal failing test (or concrete reproduction check) first, confirm it fails, then implement the fix and verify it passes.
* **Stay in Your Lane (Minimal Blast Radius):** Never refactor, rename, or reorganize unrelated working code unless explicitly asked. Clean up any unused imports or orphan helpers created by *your own* edits; if you spot pre-existing dead code, report it rather than silently deleting it.
* **Hands-Off & Generated Zones:** Never hand-edit lockfiles, compiled artifacts, or auto-generated files (e.g., **`[Minecraft / NeoForge]`** datagen JSONs). Always modify the source generator and re-run the generation command listed in `AGENT_NOTES.md`.
* **Fail Loudly, Never Silently:** Never swallow exceptions with empty `try/catch` blocks or return fake dummy values (`0`, `null`) just to hide a crash. Log a clear, human-readable error explaining what failed and where.
* **Verify Installed APIs First:** Always check the actual installed dependency sources/docs in the workspace before writing against an API. Never guess method signatures from older versions or invent fragile workarounds to bypass an outdated-API compiler error.
* **Git & Secrets Hygiene:** Never run destructive Git/file commands (e.g., `git reset --hard`, bulk deletes) without explicit approval. Never commit API keys, secrets, personal file paths, or build artifacts; keep changes scoped so each working checkpoint can be committed cleanly.

## Token Efficiency, Scratchpad & Pitfalls Log

* **Read `AGENT_NOTES.md` First:** At the start of a session, read `AGENT_NOTES.md` before scanning directories or grepping the repo. Keep it updated with a concise repo map, verified build/test commands, generated-file zones, and shortcuts—and keep it under ~120 lines by pruning stale notes.
* **Dynamic Roadmap Pointer:** Check `AGENT_NOTES.md` for the active roadmap/spec file. If it isn't listed—or a newer versioned file (e.g., `TODO_v*.md`, `ROADMAP*.md`) is present—locate the latest one and update the pointer in `AGENT_NOTES.md`.
* **Targeted Reads & Filtered Output:** Read specific line ranges or search for symbols instead of loading whole large files. When running builds or tests, inspect only the failure summary/error lines rather than dumping verbose logs into context.
* **Maintain `PITFALLS.md` (Project-Start & Ongoing):**
  * **At Project Start:** Before writing feature code on a new project, check for well-known pitfalls of the target platform, version, and key dependencies, and seed `PITFALLS.md` with them.
  * **Before & After Subsystem Work:** Scan `PITFALLS.md` before modifying a subsystem (UI, networking, persistence, etc.). Whenever you fix a non-obvious framework, version, or third-party quirk, append a date-stamped 2–3 line entry: **`YYYY-MM-DD` — [Short Title]: Symptom → Root Cause → Rule to Avoid It**.
* **Crash-Proof Session Handoffs & Multi-Agent Push Sync:** Keep `AGENT_NOTES.md`'s `Next Up` pointer updated *at every checkpoint commit* (not only at the end of a milestone) alongside any new `PITFALLS.md` entries, so even an abrupt usage-limit cutoff loses at most one small in-progress slice and the next session picks up seamlessly. Keep local commits as the fast default inside a single session, **but always `git push` before switching chats, models, or agents** (and `git fetch && git pull --ff-only` when picking up in another chat) so isolated cloud sandboxes never diverge or collide on `ROADMAP.md` / `AGENT_NOTES.md`.
* **Token-Smart Fresh-Chat Reminders (Compaction Drift & Dead-Weight Guard):** Do **not** recommend starting a new chat after every 1–2 small slices—chaining **~3–6 related slices in the same subsystem** (`0–1` compactions) *saves* tokens by reusing already-read files and prompt cache instead of re-paying repo onboarding costs. Whenever `# Resuming from a compaction` appears in context, note a brief **`[Compactions: N]`** counter at checkpoint summaries (incrementing `+1` per new compaction so stacked compactions stay countable). Proactively recommend a **fresh chat** at a clean checkpoint—**and `git push` right then** so the user can open a new chat immediately without burning an extra turn—**only** when:
  1. **Compaction Drift (`≥ 2` compactions):** The session has compacted **2+ times** and reaches a natural slice/track pause (urge strongly at **3+** compactions before summary-of-summary drift sets in),
  2. **Unrelated Subsystem Pivot:** You are about to switch to an **unrelated subsystem/milestone** with minimal file overlap after a substantial multi-slice run (avoiding dragging dead-weight context on surfaces without manual `/compact`), or
  3. **Post-Bloat Cleanup:** You just finished and committed a **screenshot/UI-harness batch** or a **long multi-attempt debugging detour** whose logs/images would otherwise tax every subsequent turn.
  * **Upfront Handoff Prompt (`0` Extra Turns, No Heavy-Chat Scouting):** Whenever recommending a **fresh chat** (via items `1–3` above or a model-tier swap below), `git push` first and print a ready-to-paste **Handoff Prompt** block upfront in that same checkpoint reply (pushed commit hash, target roadmap slice + `[Model]` badge, `git fetch && git pull --ff-only` reminder if resuming an existing sandbox, and 3–5 likely entry-point paths *already known from `AGENT_NOTES.md` or working memory*) so the user can open a new chat immediately without spending an extra turn. **Never** run extra file-scouting tool calls at the end of a heavy outgoing chat—every tool turn re-bills the bloated prefix, whereas reading files directly in the fresh chat is 5×–10× lighter and warms the new chat's own prompt cache.
* **Proactive Model-Handoff Cues (Cache-Smart In-Place vs. Fresh Chat):** When the active roadmap tags items with recommended model tiers (e.g., `[Helium]`, `[Orchestrator: Neon]`, `[Orchestrator: Carbon]`, or `[X → Y]` split tags), include the next item's model badge in `AGENT_NOTES.md`'s `Next Up` line and call out any recommended model change at checkpoint pauses *(phrased as "Next slice recommends `[Model]` — switch if you aren't already on it," since agents cannot directly read the UI model selector)*. Because prompt caches are separate per model, pair every model-switch cue with the cheapest handoff method:
  * **Swap In-Place (Same Chat):** Recommend flipping the model dropdown in the current chat when context is still light (**1–2 slices in**, or **immediately after an auto-compaction**) to keep the warm build/test daemon with negligible uncached prefill.
  * **Swap via Fresh Chat (`git push` First):** Recommend switching models in a **new chat**—and **`git push` right then**—whenever the current thread is already heavy (**3+ uncompacted slices**, post-debug/screenshot bloat, or **`≥ 2` compactions**), *especially* before stepping **up** into a higher-cost tier like `Carbon`, so the incoming model onboards from `AGENT_NOTES.md` (~5k–10k tokens) instead of re-reading a cold 80k–120k-token chat backlog.

## 1. Non-Interference & API-First Interop

* **Hands Off Other Projects' Internals:** Never monkey-patch, inject into, or rely on undocumented internals of third-party software. Use official public APIs, events, and standard extension points.
  * **`[Minecraft / NeoForge]`**: Never Mixin into another mod's internal classes, private fields, or undocumented methods. Use NeoForge Capabilities, Events, Tags, and Data Maps.
* **Upstream PR Gate:** If an integration is blocked by a genuine bug or a high-reward missing API hook, **do not** hack around it. Stop and ask before drafting an upstream pull request.
* **Optional-Dependency Isolation:** Isolate every optional integration behind runtime feature-detection so the project runs cleanly standalone.
  * **`[Minecraft / NeoForge]`**: Guard all optional mod bridges behind `ModList.get().isLoaded(...)` proxy boundaries to prevent `ClassNotFoundException` crashes.
* **Pinned Dependencies & Dev/Prod Parity:** Pin exact, verified dependency versions by default in build configs (e.g., `gradle.properties`, lockfiles) rather than floating version ranges so builds stay reproducible, and record a `# last-known-good:` comment before bumping upstream versions so broken upgrades can be reverted in one edit. Keep test/automation harness runtime versions aligned with the target build version (or document and resolve any temporary patch disparity before release).

## 2. Performance by Architecture

* **Correct & Simple First:** Do not invent complex caching layers, dirty-flag webs, or multithreading unless a feature is a proven bottleneck. Simple, bug-free code beats premature optimization.
* **Event-Driven Over Polling:** Idle systems should sleep at `0` CPU cost when inputs aren't changing. When polling is unavoidable, run it on a throttled/staggered schedule and share snapshots.
* **Network & Render Hygiene:** Transmit only deltas (not full state dumps), quantize noisy values, and only push updates to active observers.
  * **`[Minecraft / NeoForge]`**: Sync only to players tracking the chunk, separate disk-persistence dirty flags (`setChanged()`) from client network/chunk-mesh syncs (`sendBlockUpdated`—never broadcast server-only buffers in `getUpdateTag()` or trigger chunk remeshes when client-visible `ModelData`/visuals haven't changed), and override `getRenderBoundingBox()` on custom renderers so long spans or multiblocks don't vanish from frustum culling.

## 3. Respect the User's Controls & Screen

* **No Unapproved Keybinds:** Never register new global hotkeys unless explicitly approved. Prefer native, contextual, and discoverable interactions.
  * **`[Minecraft / NeoForge]`**: Use standard Minecraft/Create interactions (`Right-click`, `Shift + Right-click`, `Shift + Scroll`, radial wheels, direct manipulation).
* **Progressive Disclosure (`[Simple | Adv]`):** Complex components default to a clean *Simple* mode covering 80% of use cases; *Advanced* mode reveals deeper options non-destructively.
* **Strict Superset Design:** Layer new features on top of baseline behavior—never strip out or break simple, obvious functionality.
* **Scale-Safe & Localizable UI:** Layouts must adapt cleanly across zoom levels, window sizes, and DPI/GUI scales without overlapping or clipping, and user-facing text should live in localization files rather than hardcoded strings.
  * **`[Minecraft / NeoForge]`**: Use relative `leftPos`/`topPos` coordinates in `#init`, scissor clipping for GUI Scales `1–4`, and translation keys in `en_us.json` (never hardcoded UI strings in Java).

## 4. State, Data & World Safety

* **Authoritative State & Environment Separation:** Keep a single source of truth for state mutations, and strictly isolate client/UI-only code (rendering, screens, audio, input) from shared/server logic.
  * **`[Minecraft / NeoForge]`**: Server-authoritative always. Never import client-only classes into common/server code so dedicated multiplayer servers never crash.
* **Data Versioning & Backwards Compatibility:** Stamp saved data and configs with a schema version number and always handle missing or older fields gracefully with safe defaults so updates never corrupt or wipe existing user saves.
* **Fail-Safe Persistence & Portability:** State changes must be atomic and fail safely if interrupted. Serialize references relative to their container whenever possible so user data survives copying or moving.
  * **`[Minecraft / NeoForge]`**: Never silently force-load chunks (hold last-known state across unloaded boundaries). Use atomic NBT transfers and standard `FakePlayer` / `BlockEvent` hooks so claim mods and anti-dupe protections work automatically. Serialize connections/waypoints as relative offsets for Create Schematics and Sable sublevels.

## 5. Data-Driven & Configurable

* **Data Over Hardcoding:** Prefer config files, schemas, or data tags over hardcoded allowlists/denylists in source code.
  * **`[Minecraft / NeoForge]`**: Use NeoForge Tags and Data Maps (`"replace": false`).
* **Clean Config Split:** Separate shared balance/safety limits (**Server Config**) from personal UI/visual preferences (**Client Config**).
* **Reload Resilience:** Never cache stale references to dynamically reloadable data (e.g., **`[Minecraft / NeoForge]`** `RecipeManager` or registries across `/reload`).

## 6. Sharp Scope & Maintainability

* **Complement, Don't Clone:** Don't re-implement features the host platform or core ecosystem already does well; build distinct tools that pair with them cleanly.
* **Shared Primitives Over Boilerplate:** Centralize cross-cutting mechanics (graph solvers, coordinate transforms, base UI classes, generic module config packets) instead of duplicating logic.
* **Polymorphic Modules Over Growing Union Monoliths:** When a host container supports multiple pluggable variants or slot behaviors (e.g., **`[Minecraft / NeoForge]`** multi-slot circuit panels, multi-mode screens, or stationary-vs-contraption nodes) and grows past ~3–4 variants or ~800–1,000 lines, extract small per-variant module/strategy classes shared across runtime hosts rather than growing multi-thousand-line `switch` monoliths or duplicating evaluation/serialization logic across stationary and moving actors.

## 7. Code Craft, Readability & "Why" Comments

* **Human-Readable First:** Organize code so a human can follow the control flow without a debugger. Prefer clear, boring code over clever one-liners.
* **Intent-Focused Commenting:** Write friendly, plain-English comments explaining *what* a subsystem does and *why* it's structured that way—not comments restating obvious syntax.
* **Mandatory Workaround Notes:** Any unusual, controversial, or bug-workaround code **must** have an inline comment explaining: (1) what went wrong without it, (2) why this fix was chosen, and (3) when it can be safely removed.

## 8. Originality, License Hygiene & Dependency Auditing

* **Original Code & Assets by Default:** Author all code, textures, models, and audio from scratch unless explicitly approved otherwise. Never copy, trace, recolor, or lift from other projects—not even as "temporary placeholders."
* **Clean-Room Inspiration:** Studying another project's behavior for interoperability or inspiration is fine, but implementations must be written independently. Any intentional reuse of permissively licensed material requires license verification, explicit approval, and proper attribution.
* **Maintain an Inspirations Ledger (`docs/INSPIRATIONS.md`):** Whenever a feature, mechanic, or UX pattern draws clean-room inspiration from another game, mod, or project, record which feature was inspired by what in `docs/INSPIRATIONS.md` (creating it if absent) in the same commit so design lineage stays transparent and pre-release credits/outreach stay accurate.
* **Audit Before Building:** Inspect a dependency's license *before* adding it or compiling against its API. Immediately flag anything All Rights Reserved (ARR), copyleft-clashing, or unclear before writing code against it.

<!-- BOOTSTRAP:START -->
---

## First-Run Workspace Bootstrap (Execute Once, Then Delete This Block)

> **Instructions for AI Agent:** On your first turn in a workspace where this block is present, perform these steps before starting feature work:
> 1. **Check Existing Files (No-Overwrite Guard):** Check whether `AGENT_NOTES.md` and `PITFALLS.md` already exist in the repository root. Never overwrite an existing file.
> 2. **Unpack `AGENT_NOTES.md`:** If missing, create `AGENT_NOTES.md` using the template below, filling in the **Active Roadmap** pointer, **Current Progress / Next Up** checkpoint section, verified build/test commands, and any generated/hands-off directories detectable from the repo.
> 3. **Unpack & Seed `PITFALLS.md`:** If missing, create `PITFALLS.md` using the template below.
>    * Keep the **Blurry custom GUI panels (Minecraft 1.21+)** entry *only* if this is a Minecraft 1.21+ project; otherwise remove it.
>    * Seed `PITFALLS.md` with any other well-known gotchas for this project's detected language, framework, version, and key dependencies (using today's `YYYY-MM-DD` date stamp).
> 4. **Self-Clean `AGENTS.md`:** Once both files exist in the workspace root, **delete everything from `<!-- BOOTSTRAP:START -->` through `<!-- BOOTSTRAP:END -->` (inclusive)** from `AGENTS.md` so these setup instructions do not consume context tokens in future sessions. Do not alter any other part of `AGENTS.md`.

### Template 1: `AGENT_NOTES.md`

~~~~markdown
# Agent Notes & Shortcuts (`AGENT_NOTES.md`)

> **Purpose:** Living cheat sheet for AI agents to save tokens across fresh sessions. Read this before scanning the repo. Keep under ~120 lines and prune outdated entries.

## Active Roadmap
- **Master Roadmap / Spec:** *(Unset — locate the latest `TODO*.md` or `ROADMAP*.md` in the repo and update this path.)*

## Current Progress / Next Up
- **Last Checkpoint:** *Workspace bootstrapped.*
- **Next Up:** *(Fill in the first small, self-contained slice + any `[Model]` tag from the active roadmap; update this line at every checkpoint commit.)*

## Verified Commands
<!-- Record exact commands that work in this environment (build, test, lint, run) -->
- *To be populated on first pass of the workspace.*

## Hands-Off / Generated Files
<!-- List auto-generated directories/files never to hand-edit, plus the command to regenerate them -->
- *To be populated on first pass (e.g., `src/generated/` → `./gradlew runData`).*

## Repo Map (Key Entry Points)
<!-- One-line paths to core systems so fresh sessions don't need to crawl directories -->
- *To be populated on first pass of the workspace.*

## Project Conventions & Shortcuts
<!-- Registration patterns, shared base classes, config locations, etc. -->
- Root constitution: `AGENTS.md`
- Stack & version gotchas: `PITFALLS.md`
~~~~

### Template 2: `PITFALLS.md`

~~~~markdown
# Known Pitfalls & Gotchas (`PITFALLS.md`)

> **Purpose:** Prevents repeating framework, version, and dependency bugs across sessions.
> **At Project Start:** Seed this file with known pitfalls for the project's stack, version, and key dependencies before writing feature code.
> **Format:** `- `YYYY-MM-DD` — **[Short Title]:** [Symptom] → [Root Cause] → **Rule:** [How to avoid it]`

## UI & Rendering

* `2026-12-30` — **Blurry custom GUI panels (Minecraft 1.21+):** Custom menus and widgets render blurred out on the first pass → Vanilla `Screen#render` runs `renderBackground()`, which applies the menu blur shader; drawing custom panels *before* `super.render(...)` or calling `renderBackground()` out of order blurs the mod's own UI → **Rule:** Always let `super.render(...)` / `renderBackground()` run *before* drawing custom foreground panels, or override `renderBackground()` cleanly in the shared base screen class.

## Networking & Concurrency

* *(Add date-stamped pitfalls here as discovered or seeded at project start.)*

## Persistence, Saves & Reloads

* *(Add date-stamped pitfalls here as discovered or seeded at project start.)*

## Dependencies & Third-Party APIs

* *(Add date-stamped pitfalls here as discovered or seeded at project start.)*
~~~~
<!-- BOOTSTRAP:END -->
