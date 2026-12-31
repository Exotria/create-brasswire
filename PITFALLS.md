# Known Pitfalls & Gotchas (`PITFALLS.md`)

> **Purpose:** Prevents repeating framework, version, and dependency bugs across sessions.
> **At Project Start:** Seed this file with known pitfalls for the project's stack, version, and key dependencies before writing feature code.
> **Format:** `- `YYYY-MM-DD` — **[Short Title]:** [Symptom] → [Root Cause] → **Rule:** [How to avoid it]`

## UI & Rendering

* `2026-12-30` — **Blurry custom GUI panels (Minecraft 1.21+):** Custom menus and widgets render blurred out on the first pass → Vanilla `Screen#render` runs `renderBackground()`, which applies the menu blur shader; drawing custom panels *before* `super.render(...)` or calling `renderBackground()` out of order blurs the mod's own UI → **Rule:** Extend `AbstractBrasswireScreen` (which cleanly overrides `renderBackground()` with a crisp dim and calls `renderPanelBackground()` before widgets).
* `2026-12-31` — **Synchronous chunk remesh stalls (`UPDATE_ALL_IMMEDIATE`):** Blinking indicators or frequently updating 3×3 chips hitch dense Create chunks → `AbstractWireBlockEntity#refreshClientModel` triggers `Block.UPDATE_ALL_IMMEDIATE` on every data packet sync → **Rule:** Prefer `Block.UPDATE_CLIENTS` for non-critical visual updates so chunk rebuilds schedule asynchronously.
* `2026-12-31` — **Frustum culling on long wire spans / custom BERs:** Custom renderers disappear when their origin block leaves the camera frustum → Default `BlockEntityRenderer` uses a 1×1×1 block AABB → **Rule:** Render world wires in batched `RenderLevelStageEvent` (`WireLevelRenderer`) and override `getRenderBoundingBox()` on any wide/multi-block BER (e.g., spanning `WireScreen`, Holo-Projectors, Articulated Arms).

## Networking & Concurrency

* `2026-12-31` — **Chunk-unload false wire pruning (`setRemoved` vs `onChunkUnloaded`):** Wires crossing chunk borders get falsely pruned when one chunk unloads → NeoForge calls `BlockEntity#setRemoved()` on *both* block break and chunk unload; calling `unregisterFromHost()` unconditionally schedules downstream dirty checks mid-unload → **Rule:** Track chunk-unload state in `onChunkUnloaded()` before `setRemoved()` so unloading chunks hold cached input values instead of pruning connections, and notify subscribers on `onLoad()`.
* `2026-12-31` — **Client-only imports in common/server classes:** Dedicated servers crash with `NoClassDefFoundError` → Importing `net.minecraft.client.*` or client screen classes directly into shared `Item`/`Block` code loads client classes on server → **Rule:** Gate all client calls behind `FMLEnvironment.dist == Dist.CLIENT` and dedicated client-only facades (`ClientScreenOpener`).

## Persistence, Saves & Reloads

* `2026-12-31` — **MC 1.21 Item DataComponents (no legacy item NBT):** Item state fails to serialize or throws codec errors → Minecraft 1.21 replaced `ItemStack` raw `CompoundTag` with typed `DataComponentType`s → **Rule:** Register all item state (Toolgun settings, pending wires, Punchcards, preserved stateful chips) in `ModDataComponents` with explicit `Codec` + `StreamCodec` and schema versioning where needed.
* `2026-12-31` — **3×3 slot coordinates on structure rotation/mirror:** Rotated or mirrored schematics keep old `(row, col)` chip slot indices even when wire offsets rotate → `AbstractWireBlockEntity#transform()` transforms `sourceOffset`s, while slot index `0..8` stays static unless explicitly remapped → **Rule:** Remap both internal `(row, col)` slot indices and any `sourceSlot` references pointing into rotated 3×3 blocks during `StructureTransform`.

## Dependencies & Third-Party APIs

* `2026-12-31` — **NeoForge 1.21.1 `neoforge.mods.toml` dependency syntax:** Optional mods crash or fail to load → NeoForge 1.21 uses `type = "optional"` / `type = "required"` instead of legacy Forge `mandatory = false` → **Rule:** Always declare soft dependencies with `type="optional"` and isolate their classes behind `ModList.get().isLoaded(...)` (`WireCompatLoader`).
* `2026-12-31` — **Create 6.0 dual license & asset restriction:** Accidental asset license violation → Create 6.0 code is MIT, but `./src/main/resources/assets/` is All Rights Reserved (ARR) → **Rule:** Author 100% original textures, models, sounds, and Ponder assets from scratch; never copy or trace Create assets (or ARR soft-dep assets such as Thaumaturge).
* `2026-12-31` — **Pure-Java `core/` test boundary:** Unit tests break or require full Minecraft bootstrap → Adding `net.minecraft.*` imports to `com.exotria.createbrasswire.core.*` prevents fast headless JUnit execution → **Rule:** Keep all graph, gate, math, anchor, and layout logic inside `core/` using pure Java (`GridPos`, `Vec3d`, `WireValue`).
* `2026-12-31` — **Blockpilot dev-harness isolation & token hygiene:** CI/other machines fail to resolve `build.gradle` OR auth tokens/screenshots leak into commits → Blockpilot is published to `mavenLocal()`/local JARs and writes `run/config/blockpilot/token`, launchers, and captures under `run/` → **Rule:** Keep `run/` in `.gitignore` (verified), never add Blockpilot unconditionally to `build.gradle` (use `run/mods/` or an opt-in Gradle flag), and check Blockpilot's `game-tests.yml` for headless `xvfb-run`/Mesa flags.
