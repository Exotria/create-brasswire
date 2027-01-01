# Agent Notes & Shortcuts (`AGENT_NOTES.md`)

> **Purpose:** Living cheat sheet for AI agents to save tokens across fresh sessions. Read this before scanning the repo. Keep under ~120 lines and prune outdated entries.

## Active Roadmap
- **Master Roadmap (v17, audited):** `docs/ROADMAP.md`
- **Technical Design Doc (v1.1 baseline):** `docs/DESIGN.md`

## Current Progress / Next Up
- **Last Checkpoint:** **UX & 3×3 GRID POLISH COMPLETE + VERIFIED IN BLOCKPILOT (34/34 JUnit 5 suites green)!** (1) Condensed Radial Mode Wheel to 6 sectors (`Wire`, `Chip Placer`, `Chip Browser`, `Configure`, `Utility`, `Settings`), switched `Shift + Right-click` **short press** to open the wheel (leaving long-press unused), and folded `Trace`, `Tidy`, `Conceal`, and `Copy/Paste` into `Utility` (9 sub-modes cycled via `Shift + Scroll`). (2) Added distance- & budget-culled 1-line in-world chip labels in 3×3 grid gaps (`ChipLabelLayout` + `ChipLabelRenderer`). (3) Sorted `ChipCatalog` and Pinned Favorites strictly **Tier (`T1 -> T2 -> T3`) → Alphabetical**, with a Tier filter pill in `ChipBrowserScreen`. (4) Unified **Analog Redstone Bridge** onto the shared 3×3 `WireGateBlock` (`ChipSlotKind.REDSTONE_BRIDGE`), with **strongest-signal-wins** (`Math.max`) multi-bridge aggregation and configurable board-relative **Input/Output Redstone sides** (`RedstoneSideConfig` + `RedstoneBridgeScreen`). Protocol v17.
- **Next Up:** Execute **Priority 2.5 — Core Spine Hardening (`Slice 2.5-A` → `Slice 2.5-F` in `docs/ROADMAP.md` line 288)** before starting Priority 3 content—starting with **`Slice 2.5-A`** (reproduce & fix `WireGraphEngine#sweepStaleEntries` >64-source `ConcurrentModificationException` crash + pin `sable_companion_version` & align `neo_version=21.1.248`).

## Verified Commands
- **Unit tests (34 JUnit 5 suites — fast warm daemon in cloud VM; keep `daemon=false` in `gradle.properties`):** `./gradlew test --daemon --console=plain`
- **Client UI/render smoke tests (VERIFIED!):** Drop `blockpilot-1.13.1+1.21.1-neoforge.jar` (`Apache-2.0`) into gitignored `run/mods/` (never add to `build.gradle`), set `renderDistance:4` in `run/options.txt`, launch headless with `ALSOFT_DRIVERS=null LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient -Pneo_version=21.1.248 --daemon --console=plain`, and drive via `run/blockpilot/blockpilot "..."` (note: `server` commands run as console, so use `@p`/`@a`, not `@s`). **Version disparity note:** `Slice 2.5-A` aligns `gradle.properties` `neo_version` from `21.1.219` to `21.1.248` so unit builds and Blockpilot `1.13.1` run against the identical NeoForge patch.
- **Build mod JAR:** `./gradlew build`
- **Run datagen:** `./gradlew runData` *(outputs to `src/generated/resources/`)*

## Hands-Off / Generated Files
- `src/generated/resources/` → Regenerate with `./gradlew runData` (never hand-edit)
- `build/generated/sources/modMetadata/` → Regenerated from `src/main/templates/META-INF/neoforge.mods.toml` by `generateModMetadata`

## Repo Map (Key Entry Points)
- **Mod entry, API & config:** `src/main/java/com/exotria/createbrasswire/CreateBrasswire.java`, `api/BrasswireAPI.java`, `api/IToolgunLinkable.java`, `config/BrasswireConfig.java`, `command/BrasswireCommand.java`
- **Registries:** `registry/ModBlocks.java`, `ModBlockEntities.java`, `ModItems.java`, `ModDataComponents.java`, `ModCreativeTabs.java`, `network/ModNetworking.java`, `TraceSessionManager.java`
- **Pure-Java core (no MC imports):**
  - Values & ports: `core/value/WireValue.java`, `PortType.java`, `WireColor.java`, `TargetRef.java`, `MatchSpec.java`, `LogBuffer.java`, `core/analog/AnalogScaler.java`, `RedstoneSideConfig.java`, `core/port/NodeAddr.java`, `WireConnection.java`, `NodeEdgeAnchor.java`, `PinRailLayout.java`, `LabelPlateIcon.java`, `ChipLabelLayout.java`, `WireRayHitTest.java`, `WireTidyRouter.java`, `WireElbowMath.java`
  - Graph & scheduling: `core/graph/WireGraphEngine.java`, `StaggeredPollScheduler.java`, `WireGraphHost.java`, `WireGraphConfig.java`, `core/logistics/NetworkSnapshotCache.java`
  - Gates & toolgun: `core/gate/GateRegistry.java`, `WireGateOp.java`, `SimpleGateOp.java`, `GateState.java`, `FormulaEvaluator.java`, `RichStringFormatter.java`, `core/tool/ToolgunMode.java`, `ToolgunUtilitySubMode.java`, `ToolgunScreenView.java`, `ToolgunCrtLayout.java`, `OscilloscopeBuffer.java`, `ToolgunReachMath.java`, `ToolgunRulerMath.java`, `CircuitDuplicatorMath.java`, `MassInspectionMath.java`, `RadialWheelMath.java`, `ToolgunGestureState.java`, `PortPickerModel.java`, `ChipTier.java`, `ChipCatalog.java`, `ChipStatePolicy.java`, `ChipMagazineMath.java`, `TraceFlowchartLayout.java`
  - Screen & math: `core/screen/WireScreenLayout.java`, `WireScreenBezel.java`, `core/sable/OrientationMath.java`, `SpaceTransform.java`
- **World & Contraption hosts:** `world/LevelWireGraphHost.java`, `compat/create/contraption/ContraptionWireGraphHost.java`
- **3×3 Chip Host Base & Blocks:** `content/base/AbstractWireBlock.java`, `AbstractWireBlockEntity.java`, `ChipGridGeometry.java`, `ChipSlotKind.java`, `content/gate/WireGateBlock.java`, `WireGateBlockEntity.java`
- **I/O, Create & Sable Content:** `content/io/*`, `content/create/*`, `content/sable/SableVehicleSensorBlockEntity.java`, `content/screen/WireScreenBlockEntity.java`, `content/tool/WiringToolItem.java`, `PrecisionLensItem.java`, `BlankChipItem.java`, `ToolgunMagazine.java`, `ChipPlacerHandler.java`, `ToolgunUtilityHandler.java`, `SavedChipData.java`, `CircuitBlueprintData.java`, `RulerMeasureData.java`, `LinkedTargetData.java`
- **Sable & Soft Compat:** `compat/sable/SableHelper.java`, `compat/WireCompatLoader.java`, `compat/jade/*`, `compat/jei/*`
- **Client Rendering & UI:** `client/ClientToolgunInput.java`, `ClientTraceState.java`, `client/render/ChipGridBakedModel.java`, `ChipLabelRenderer.java`, `ToolgunItemRenderer.java`, `WireLevelRenderer.java`, `WireScreenRenderer.java`, `client/screen/AbstractBrasswireScreen.java`, `ToolgunRadialScreen.java`, `SplitPortPickerScreen.java`, `ChipBrowserScreen.java`, `RedstoneBridgeScreen.java`, `TraceFlowchartScreen.java`, `QuickLabelScreen.java`
- **Tests:** `src/test/java/com/exotria/createbrasswire/core/*` (34 JUnit 5 suites incl. `GateTextureCoverageTest`, `ItemDocsCoverageTest`, `ToolgunCoreTest`, `PortPickerAndWireHitTest`, `ChipCatalogAndMagazineTest`, `ChipLabelLayoutTest`, `RedstoneSideConfigTest`, `TraceFlowchartTest`, `WireTidyAndOverrideTest`, `ToolgunUtilitiesTest`, `ToolgunScreenAndLensTest`, `WireElbowMathTest`)

## Project Conventions & Locked-In Decisions
- **Stack:** Minecraft `1.21.1` · NeoForge `21.1.219` · Java `21` · Create `6.0.10-280` · Ponder `1.0.82` · Flywheel `1.0.6` · Sable Companion `1.6.0` (JarJar). Current: `0.5.0-alpha.2` (`create_brasswire`).
- **Wiring:** Pure relative offsets (`LOCAL_RELATIVE`) + Schematicannon pending-connection buffer + public `notifyNodeMoved(level, oldPos, newPos)` hook for Cutaway/block-movers (no global UUID registry).
- **Pin Geometry:** 3D brass terminal lugs & corner keep-out on full 16×16 blocks only; sleek 4×4px 3×3 micro-chips use `NodeEdgeAnchor` + angular pin re-sorting.
- **Chips & Migration:** Transitioning 3×3 micro-modules to Tier 1/2/3 Blank Chips flashed by Toolgun; pre-1.0 outdated blocks/items should show a clear "outdated/replace" notice or break safely instead of crashing.
- **Port Colors (v17):** Brass=`Number`, Cyan=`String`, Emerald=`Vec3`, Amber=`ItemFilter`, Crimson=`LogBuffer`, Violet=`Target`.
- **Expansion Gating:** Priority 5B narrative/worldgen/entities gated behind server config / datapack toggles.
- **Docs:** Constitution `AGENTS.md` · Pitfalls `PITFALLS.md` · Base Screen `AbstractBrasswireScreen`.
