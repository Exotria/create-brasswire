# Agent Notes & Shortcuts (`AGENT_NOTES.md`)

> **Purpose:** Living cheat sheet for AI agents to save tokens across fresh sessions. Read this before scanning the repo. Keep under ~120 lines and prune outdated entries.

## Active Roadmap
- **Master Roadmap (v17, audited):** `docs/ROADMAP.md`
- **Technical Design Doc (v1.1 baseline):** `docs/DESIGN.md`

## Current Progress / Next Up
- **Last Checkpoint:** Priority 1 — Slice 7 complete (**Formula `"E2-Lite"` & Rich `StringFormat` Core Engines + Gates** DONE!): added pure-Java `FormulaEvaluator` (`formula` gate: `Expr`, `A..D` → `Out`, `Valid`, `Error`; math/trig/vector/ternary, `NaN`/div-by-0 safety, AST cache) and `RichStringFormatter` (upgraded `format` gate: `{0:0.1f}`, `{1:03d}`, `%`, hex, `vec`, case, escapes), original `32×32` `gate_formula.png`, and `FormulaAndFormatTest` (21/21 JUnit suites green).
- **Next Up (Priority 1 — Slice 8):** **`GatePickerScreen` UX Upgrade** — scrollable Inline Port Constants (unlocking all inputs on >5-port gates like `pid_controller`, `wave_generator`, `fault_latch`), 128-char `Expr`/`Template` input fields, inline **`?` Cheat-Sheet / Help Popover**, **1-click Preset Templates** (`FormulaEvaluator.PRESETS` / `RichStringFormatter.PRESETS`), and **Live Preview** box! *(Followed by PID Superset `[Simple | Adv]` + Auto-Tune + `Debug` port, and Consolidated FX Emitter Chip.)*

## Verified Commands
- **Unit tests (21 JUnit 5 suites — fast warm daemon in cloud VM; keep `daemon=false` in `gradle.properties`):** `./gradlew test --daemon --console=plain`
- **Client UI/render smoke tests (VERIFIED!):** Drop `blockpilot-1.13.1+1.21.1-neoforge.jar` (`Apache-2.0`) into gitignored `run/mods/` (never add to `build.gradle`), set `renderDistance:4` in `run/options.txt`, launch headless with `ALSOFT_DRIVERS=null LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient -Pneo_version=21.1.248 --daemon --console=plain`, and drive via `run/blockpilot/blockpilot --wait-ready 180 "..."` (note: `server` commands run as console, so use `@p`/`@a`, not `@s`). **Version disparity note:** `gradle.properties` stays on `21.1.219` while Blockpilot `1.13.1` requires `-Pneo_version=21.1.248` — flag any environment-only quirks as potential NeoForge patch-version disparities and finalize target `neo_version` before public release.
- **Build mod JAR:** `./gradlew build`
- **Run datagen:** `./gradlew runData` *(outputs to `src/generated/resources/`)*

## Hands-Off / Generated Files
- `src/generated/resources/` → Regenerate with `./gradlew runData` (never hand-edit)
- `build/generated/sources/modMetadata/` → Regenerated from `src/main/templates/META-INF/neoforge.mods.toml` by `generateModMetadata`

## Repo Map (Key Entry Points)
- **Mod entry, API & config:** `src/main/java/com/exotria/createbrasswire/CreateBrasswire.java`, `api/BrasswireAPI.java`, `config/BrasswireConfig.java`, `command/BrasswireCommand.java`
- **Registries:** `registry/ModBlocks.java`, `ModBlockEntities.java`, `ModItems.java`, `ModDataComponents.java`, `ModCreativeTabs.java`, `network/ModNetworking.java`
- **Pure-Java core (no MC imports):**
  - Values & ports: `core/value/WireValue.java`, `PortType.java`, `WireColor.java`, `TargetRef.java`, `MatchSpec.java`, `LogBuffer.java`, `core/port/NodeAddr.java`, `WireConnection.java`, `NodeEdgeAnchor.java`, `PinRailLayout.java`, `LabelPlateIcon.java`
  - Graph & scheduling: `core/graph/WireGraphEngine.java`, `StaggeredPollScheduler.java`, `WireGraphHost.java`, `WireGraphConfig.java`, `core/logistics/NetworkSnapshotCache.java`
  - Gates: `core/gate/GateRegistry.java`, `WireGateOp.java`, `SimpleGateOp.java`, `GateState.java`, `FormulaEvaluator.java`, `RichStringFormatter.java`
  - Screen & math: `core/screen/WireScreenLayout.java`, `WireScreenBezel.java`, `core/sable/OrientationMath.java`, `SpaceTransform.java`
- **World & Contraption hosts:** `world/LevelWireGraphHost.java`, `compat/create/contraption/ContraptionWireGraphHost.java`
- **3×3 Chip Host Base & Blocks:** `content/base/AbstractWireBlock.java`, `AbstractWireBlockEntity.java`, `ChipGridGeometry.java`, `content/gate/WireGateBlockEntity.java`
- **I/O, Create & Sable Content:** `content/io/*`, `content/create/*`, `content/sable/SableVehicleSensorBlockEntity.java`, `content/screen/WireScreenBlockEntity.java`, `content/tool/WiringToolItem.java`
- **Sable & Soft Compat:** `compat/sable/SableHelper.java`, `compat/WireCompatLoader.java`, `compat/jade/*`, `compat/jei/*`
- **Client Rendering & UI:** `client/render/ChipGridBakedModel.java`, `WireLevelRenderer.java`, `WireScreenRenderer.java`, `client/screen/AbstractBrasswireScreen.java`
- **Tests:** `src/test/java/com/exotria/createbrasswire/core/*` (21 JUnit 5 suites incl. `GateTextureCoverageTest`, `ItemDocsCoverageTest`, `SignalConditioningGatesTest`, `SpatialAndRoutingGatesTest`, `FormulaAndFormatTest`)

## Project Conventions & Locked-In Decisions
- **Stack:** Minecraft `1.21.1` · NeoForge `21.1.219` · Java `21` · Create `6.0.10-280` · Ponder `1.0.82` · Flywheel `1.0.6` · Sable Companion `1.6.0` (JarJar). Current: `0.4.3-alpha.1` (`create_brasswire`).
- **Wiring:** Pure relative offsets (`LOCAL_RELATIVE`) + Schematicannon pending-connection buffer + public `notifyNodeMoved(level, oldPos, newPos)` hook for Cutaway/block-movers (no global UUID registry).
- **Pin Geometry:** 3D brass terminal lugs & corner keep-out on full 16×16 blocks only; sleek 4×4px 3×3 micro-chips use `NodeEdgeAnchor` + angular pin re-sorting.
- **Chips & Migration:** Transitioning 3×3 micro-modules to Tier 1/2/3 Blank Chips flashed by Toolgun; pre-1.0 outdated blocks/items should show a clear "outdated/replace" notice or break safely instead of crashing.
- **Port Colors (v17):** Brass=`Number`, Cyan=`String`, Emerald=`Vec3`, Amber=`ItemFilter`, Crimson=`LogBuffer`, Violet=`Target`.
- **Expansion Gating:** Priority 5B narrative/worldgen/entities gated behind server config / datapack toggles.
- **Docs:** Constitution `AGENTS.md` · Pitfalls `PITFALLS.md` · Base Screen `AbstractBrasswireScreen`.
