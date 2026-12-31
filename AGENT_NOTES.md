# Agent Notes & Shortcuts (`AGENT_NOTES.md`)

> **Purpose:** Living cheat sheet for AI agents to save tokens across fresh sessions. Read this before scanning the repo. Keep under ~120 lines and prune outdated entries.

## Active Roadmap
- **Master Roadmap (v17, audited):** `docs/ROADMAP.md`
- **Technical Design Doc (v1.1 baseline):** `docs/DESIGN.md`

## Current Progress / Next Up
- **Last Checkpoint:** Priority 0 — Slice 7 complete (P0 #4 DONE!): added `NodeEdgeAnchor#sortAnchorsAngularly` (cyclic largest-gap zero-crossing sort) + `PerimeterBox#cornerKeepOut`, and created pure-Java `core/port/PinRailLayout` (`FULL_BLOCK_12`/`FACEPLATE_16` discrete lugs, `2.5px` corner keep-out, staggered perimeter spillover waypoints, and elevated bus overflow) + `PinRailLayoutTest` (17/17 JUnit suites green in 4s).
- **Next Up (Priority 0 — Slice 8 — final Priority 0 item #3):** Split P0 #3 into crisp sub-slices: **8A** = public `create_brasswire.api` / `BrasswireAPI.notifyNodeMoved(level, oldPos, newPos)` (+ batch shift, over-stretched wires turn red & inactive instead of snapping) + tests; **8B** = 3×3 `rotate()`/`mirror()` slot remapping, `ClipboardCloneable` aimed-slot fix, and Schematicannon pending-connection buffer.

## Verified Commands
- **Unit tests (17 JUnit 5 suites — fast warm daemon in cloud VM; keep `daemon=false` in `gradle.properties`):** `./gradlew test --daemon --console=plain`
- **Client UI/render smoke tests (planned after Priority 0):** Headless `xvfb-run ./gradlew runClient` (Mesa `llvmpipe` preinstalled; check Blockpilot's `game-tests.yml` for exact flags) + `sparten11740/mc-blockpilot` CLI (`MIT`/`Apache-2.0`). Load strictly via gitignored `run/mods/` (or an opt-in Gradle flag) — **never** add unconditionally to `build.gradle`, and keep `run/` in `.gitignore` (verified) so `run/config/blockpilot/token`, launchers, worlds, and screenshots are never committed.
- **Build mod JAR:** `./gradlew build`
- **Run datagen:** `./gradlew runData` *(outputs to `src/generated/resources/`)*

## Hands-Off / Generated Files
- `src/generated/resources/` → Regenerate with `./gradlew runData` (never hand-edit)
- `build/generated/sources/modMetadata/` → Regenerated from `src/main/templates/META-INF/neoforge.mods.toml` by `generateModMetadata`

## Repo Map (Key Entry Points)
- **Mod entry & config:** `src/main/java/com/exotria/createbrasswire/CreateBrasswire.java`, `config/BrasswireConfig.java`, `command/BrasswireCommand.java`
- **Registries:** `registry/ModBlocks.java`, `ModBlockEntities.java`, `ModItems.java`, `ModDataComponents.java`, `ModCreativeTabs.java`, `network/ModNetworking.java`
- **Pure-Java core (no MC imports):**
  - Values & ports: `core/value/WireValue.java`, `PortType.java`, `TargetRef.java`, `MatchSpec.java`, `LogBuffer.java`, `core/port/NodeAddr.java`, `WireConnection.java`, `NodeEdgeAnchor.java`, `PinRailLayout.java`
  - Graph & scheduling: `core/graph/WireGraphEngine.java`, `StaggeredPollScheduler.java`, `WireGraphHost.java`, `WireGraphConfig.java`, `core/logistics/NetworkSnapshotCache.java`
  - Gates: `core/gate/GateRegistry.java`, `WireGateOp.java`, `SimpleGateOp.java`, `GateState.java`
  - Screen & math: `core/screen/WireScreenLayout.java`, `WireScreenBezel.java`, `core/sable/OrientationMath.java`, `SpaceTransform.java`
- **World & Contraption hosts:** `world/LevelWireGraphHost.java`, `compat/create/contraption/ContraptionWireGraphHost.java`
- **3×3 Chip Host Base & Blocks:** `content/base/AbstractWireBlock.java`, `AbstractWireBlockEntity.java`, `ChipGridGeometry.java`, `content/gate/WireGateBlockEntity.java`
- **I/O, Create & Sable Content:** `content/io/*`, `content/create/*`, `content/sable/SableVehicleSensorBlockEntity.java`, `content/screen/WireScreenBlockEntity.java`, `content/tool/WiringToolItem.java`
- **Sable & Soft Compat:** `compat/sable/SableHelper.java`, `compat/WireCompatLoader.java`, `compat/jade/*`, `compat/jei/*`
- **Client Rendering & UI:** `client/render/ChipGridBakedModel.java`, `WireLevelRenderer.java`, `WireScreenRenderer.java`, `client/screen/AbstractBrasswireScreen.java`
- **Tests:** `src/test/java/com/exotria/createbrasswire/core/*` (17 JUnit 5 suites incl. `GateTextureCoverageTest`, `ItemDocsCoverageTest`)

## Project Conventions & Locked-In Decisions
- **Stack:** Minecraft `1.21.1` · NeoForge `21.1.219` · Java `21` · Create `6.0.10-280` · Ponder `1.0.82` · Flywheel `1.0.6` · Sable Companion `1.6.0` (JarJar). Current: `0.4.3-alpha.1` (`create_brasswire`).
- **Wiring:** Pure relative offsets (`LOCAL_RELATIVE`) + Schematicannon pending-connection buffer + public `notifyNodeMoved(level, oldPos, newPos)` hook for Cutaway/block-movers (no global UUID registry).
- **Pin Geometry:** 3D brass terminal lugs & corner keep-out on full 16×16 blocks only; sleek 4×4px 3×3 micro-chips use `NodeEdgeAnchor` + angular pin re-sorting.
- **Chips & Migration:** Transitioning 3×3 micro-modules to Tier 1/2/3 Blank Chips flashed by Toolgun; pre-1.0 outdated blocks/items should show a clear "outdated/replace" notice or break safely instead of crashing.
- **Port Colors (v17):** Brass=`Number`, Cyan=`String`, Emerald=`Vec3`, Amber=`ItemFilter`, Crimson=`LogBuffer`, Violet=`Target`.
- **Expansion Gating:** Priority 5B narrative/worldgen/entities gated behind server config / datapack toggles.
- **Docs:** Constitution `AGENTS.md` · Pitfalls `PITFALLS.md` · Base Screen `AbstractBrasswireScreen`.
