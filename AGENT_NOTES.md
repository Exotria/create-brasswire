# Agent Notes & Shortcuts (`AGENT_NOTES.md`)

> **Purpose:** Living cheat sheet for AI agents to save tokens across fresh sessions. Read this before scanning the repo. Keep under ~120 lines and prune outdated entries.

## Active Roadmap
- **Master Roadmap (v17, audited):** `docs/ROADMAP.md`
- **Technical Design Doc (v1.1 baseline):** `docs/DESIGN.md`

## Current Progress / Next Up
- **Last Checkpoint:** **Priority 3 — Full-Block Cockpit Controls COMPLETE (46/46 JUnit 5 suites / 239 tests green on NeoForge `21.1.248`, protocol `"22"`):** Added `CockpitControlMath`, shared `AbstractFullAnalogControlBlock`/`Entity` (`IAnalogControlHost` + 5-step quantized `STEP` blockstate), `BrassThrottleLeverBlock`, `BrassPanelSliderBlock`, `CockpitButtonBlock` (`PRESSED`/`LIT`/`GUARDED` + `Lamp` input + `BlockColors` cap tint + shared `ButtonConfigScreen`), 6 original 32×32 cockpit textures, 3D blockstate/model JSONs, drop-self loot tables, survival recipes, JEI/tooltip docs, and `CockpitControlsTest`.
- **Next Up:** **Priority 3 — Custom Stylish Seats (Clawfoot Bathtub, Brass Containment Pod, Captain Chair, Bucket Seat)** `[Orchestrator: Neon]` (`docs/ROADMAP.md` Priority 3).

## Verified Commands
- **Unit tests (46 JUnit 5 suites — fast warm daemon in cloud VM; keep `daemon=false` in `gradle.properties`):** `./gradlew test --daemon --console=plain`
- **Client UI/render smoke tests (VERIFIED!):** Drop `blockpilot-1.13.1+1.21.1-neoforge.jar` (`Apache-2.0`) into gitignored `run/mods/` (never add to `build.gradle`), set `renderDistance:4` in `run/options.txt`, launch headless with `ALSOFT_DRIVERS=null LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient --daemon --console=plain`, and drive via `run/blockpilot/blockpilot "..."` (note: `server` commands run as console, so use `@p`/`@a`, not `@s`). `gradle.properties` is now unified on `neo_version=21.1.248`, matching Blockpilot `1.13.1`.
- **Build mod JAR:** `./gradlew build`
- **Run datagen:** `./gradlew runData` *(outputs to `src/generated/resources/`)*

## Hands-Off / Generated Files
- `src/generated/resources/` → Regenerate with `./gradlew runData` (never hand-edit)
- `build/generated/sources/modMetadata/` → Regenerated from `src/main/templates/META-INF/neoforge.mods.toml` by `generateModMetadata`

## Repo Map (Key Entry Points)
- **Mod entry, API & config:** `src/main/java/com/exotria/createbrasswire/CreateBrasswire.java`, `api/BrasswireAPI.java`, `api/IWireNode.java`, `api/BrasswireCapabilities.java`, `api/IToolgunLinkable.java`, `config/BrasswireConfig.java`, `command/BrasswireCommand.java`
- **Registries & networking:** `registry/ModBlocks.java`, `ModBlockEntities.java`, `ModItems.java`, `ModCapabilities.java`, `ModDataComponents.java`, `ModCreativeTabs.java`, `network/ModNetworking.java`, `ModuleConfigPayload.java`, `AnalogDragValuePayload.java`, `AnalogControlConfigPayload.java`, `TraceSessionManager.java`
- **Pure-Java core (no MC imports):**
  - Values & ports: `core/value/WireValue.java`, `PortType.java`, `WireColor.java`, `TargetRef.java`, `MatchSpec.java`, `LogBuffer.java`, `core/analog/AnalogScaler.java`, `AnalogControlSpec.java`, `AnalogDragSessionMath.java`, `ControlHardwareModifiers.java`, `CockpitControlMath.java`, `KeypadLogic.java`, `RedstoneSideConfig.java`, `core/port/NodeAddr.java`, `WireConnection.java`, `NodeEdgeAnchor.java`, `PinRailLayout.java`, `LabelPlateIcon.java`, `ChipLabelLayout.java`, `ChunkSpatialIndex.java`, `WireRayHitTest.java`, `WireTidyRouter.java`, `WireElbowMath.java`, `WireFlowBeadMath.java`
  - Graph & scheduling: `core/graph/WireGraphEngine.java`, `StaggeredPollScheduler.java`, `ForeignPollTracker.java`, `WireGraphHost.java`, `WireGraphConfig.java`, `core/logistics/NetworkSnapshotCache.java`
  - Gates & toolgun: `core/gate/GateRegistry.java`, `WireGateOp.java`, `SimpleGateOp.java`, `GateState.java`, `FormulaEvaluator.java`, `RichStringFormatter.java`, `core/tool/ToolgunMode.java`, `ToolgunUtilitySubMode.java`, `ToolgunScreenView.java`, `ToolgunCrtLayout.java`, `OscilloscopeBuffer.java`, `ToolgunReachMath.java`, `ToolgunRulerMath.java`, `CircuitDuplicatorMath.java`, `MassInspectionMath.java`, `RadialWheelMath.java`, `ToolgunGestureState.java`, `PortPickerModel.java`, `ModuleConfigPolicy.java`, `ChipTier.java`, `ChipCatalog.java`, `ChipStatePolicy.java`, `ChipMagazineMath.java`, `TraceFlowchartLayout.java`
  - Screen & math: `core/screen/WireScreenLayout.java`, `WireScreenBezel.java`, `core/sable/OrientationMath.java`, `SpaceTransform.java`, `core/foreign/ForeignAdapterMath.java`, `core/log/BlackBoxLogic.java`, `core/readout/MiniReadoutMath.java`
- **World & Contraption hosts:** `world/LevelWireGraphHost.java`, `compat/create/contraption/ContraptionWireGraphHost.java`
- **3×3 Chip Host Base & Blocks:** `content/base/AbstractWireBlock.java`, `AbstractWireBlockEntity.java`, `ChipGridGeometry.java`, `ChipSlotKind.java`, `content/analog/IAnalogControlHost.java`, `IAnalogControlSlot.java`, `AnalogControlNbt.java`, `ControlHardwareModifiersNbt.java`, `content/cockpit/*`, `content/gate/WireGateBlock.java`, `WireGateBlockEntity.java`, `content/gate/module/ChipSlotModule.java`, `AbstractAnalogControlSlotModule.java`, `MicroSliderSlotModule.java`, `MicroLeverSlotModule.java`, `MicroRotarySlotModule.java`, `BrassTerminalPostSlotModule.java`, `KeypadSlotModule.java`, `MiniDigitsSlotModule.java`, `MicroDialSlotModule.java`, `MicroBargraphSlotModule.java`, `MicroScopeSlotModule.java`, `AnnunciatorLampSlotModule.java`, `AnnunciatorChimeSlotModule.java`, `BlackBoxLoggerSlotModule.java`, `content/fx/IFxEmitterHost.java`
- **I/O, Foreign, Create & Sable Content:** `content/io/*`, `content/foreign/*`, `content/create/*`, `content/sable/SableVehicleSensorBlockEntity.java`, `content/screen/WireScreenBlockEntity.java`, `content/tool/WiringToolItem.java`, `PrecisionLensItem.java`, `BlankChipItem.java`, `ToolgunMagazine.java`, `ChipPlacerHandler.java`, `ToolgunUtilityHandler.java`, `SavedChipData.java`, `CircuitBlueprintData.java`, `RulerMeasureData.java`, `LinkedTargetData.java`
- **Sable & Soft Compat:** `compat/sable/SableHelper.java`, `compat/WireCompatLoader.java`, `compat/create/CreateBlockAdapters.java`, `compat/jade/*`, `compat/jei/*`
- **Client Rendering & UI:** `client/ClientToolgunInput.java`, `ClientAnalogDragController.java`, `ClientTraceState.java`, `client/render/ChipGridBakedModel.java`, `ChipLabelRenderer.java`, `MiniReadoutRenderer.java`, `ToolgunItemRenderer.java`, `WireLevelRenderer.java`, `WireScreenRenderer.java`, `client/screen/AbstractBrasswireScreen.java`, `ToolgunRadialScreen.java`, `SplitPortPickerScreen.java`, `ChipBrowserScreen.java`, `RedstoneBridgeScreen.java`, `TraceFlowchartScreen.java`, `QuickLabelScreen.java`, `BlackBoxLoggerScreen.java`, `AnalogControlConfigScreen.java`, `KeypadScreen.java`
- **Tests:** `src/test/java/com/exotria/createbrasswire/core/*` (46 JUnit 5 suites incl. `CockpitControlsTest`, `MiniReadoutsAndAnnunciatorsTest`, `TerminalPostAndKeypadTest`, `HardwareModifiersAndMicroControlsTest`, `AnalogDragSessionTest`, `BlackBoxLogicTest`, `ForeignAdapterMathTest`, `WireFlowBeadMathTest`, `ForeignSubscriptionPollingTest`, `ModuleConfigPolicyTest`, `GateTextureCoverageTest`, `ItemDocsCoverageTest`, `ToolgunCoreTest`, `PortPickerAndWireHitTest`, `ChipCatalogAndMagazineTest`, `ChipLabelLayoutTest`, `RedstoneSideConfigTest`, `TraceFlowchartTest`, `WireTidyAndOverrideTest`, `ToolgunUtilitiesTest`, `ToolgunScreenAndLensTest`, `WireElbowMathTest`, `ClientSyncHygieneTest`, `ChunkSpatialIndexTest`)

## Project Conventions & Locked-In Decisions
- **Stack:** Minecraft `1.21.1` · NeoForge `21.1.248` · Java `21` · Create `6.0.10-280` · Ponder `1.0.82` · Flywheel `1.0.6` · Sable Companion `1.6.0` (JarJar). Current: `0.5.0-alpha.2` (`create_brasswire`).
- **Wiring:** Pure relative offsets (`LOCAL_RELATIVE`) + Schematicannon pending-connection buffer + public `notifyNodeMoved(level, oldPos, newPos)` hook for Cutaway/block-movers (no global UUID registry).
- **Pin Geometry:** 3D brass terminal lugs & corner keep-out on full 16×16 blocks only; sleek 4×4px 3×3 micro-chips use `NodeEdgeAnchor` + angular pin re-sorting.
- **Chips & Migration:** Transitioning 3×3 micro-modules to Tier 1/2/3 Blank Chips flashed by Toolgun; pre-1.0 outdated blocks/items should show a clear "outdated/replace" notice or break safely instead of crashing.
- **Port Colors (v17):** Brass=`Number`, Cyan=`String`, Emerald=`Vec3`, Amber=`ItemFilter`, Crimson=`LogBuffer`, Violet=`Target`.
- **Expansion Gating:** Priority 5B narrative/worldgen/entities gated behind server config / datapack toggles.
- **Docs:** Constitution `AGENTS.md` · Pitfalls `PITFALLS.md` · Base Screen `AbstractBrasswireScreen`.
