package com.exotria.createbrasswire.config;

import com.exotria.createbrasswire.core.graph.WireGraphConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server and client configuration specs for Create: Brasswire.
 */
public final class BrasswireConfig {

    public enum WireVisibilityMode {
        NORMAL,
        TOOL_ONLY,
        STUBS_ONLY,
        HIDDEN
    }

    public static final ModConfigSpec SERVER_SPEC;
    public static final Server SERVER;

    public static final ModConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    static {
        ModConfigSpec.Builder serverBuilder = new ModConfigSpec.Builder();
        SERVER = new Server(serverBuilder);
        SERVER_SPEC = serverBuilder.build();

        ModConfigSpec.Builder clientBuilder = new ModConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }

    private BrasswireConfig() {}

    public static WireGraphConfig snapshotGraphConfig() {
        if (!SERVER_SPEC.isLoaded()) {
            return WireGraphConfig.DEFAULT;
        }
        return new WireGraphConfig(
                SERVER.globalTickEvalBudget.get(),
                SERVER.perChunkTickEvalBudget.get(),
                SERVER.throttleStrikeThreshold.get(),
                SERVER.throttledStepIntervalTicks.get(),
                SERVER.throttleCooldownTicks.get(),
                SERVER.maxFanOutPerPort.get(),
                SERVER.maxLocalWireLength.get()
        );
    }

    public static final class Server {
        public final ModConfigSpec.DoubleValue maxLocalWireLength;
        public final ModConfigSpec.DoubleValue maxCrossFrameLength;
        public final ModConfigSpec.BooleanValue allowCrossSubLevelPhysicalWires;
        public final ModConfigSpec.DoubleValue toolReach;
        public final ModConfigSpec.IntValue maxFanOutPerPort;
        public final ModConfigSpec.IntValue maxWireNodesPerChunk;
        public final ModConfigSpec.IntValue globalTickEvalBudget;
        public final ModConfigSpec.IntValue perChunkTickEvalBudget;
        public final ModConfigSpec.IntValue throttleStrikeThreshold;
        public final ModConfigSpec.IntValue throttledStepIntervalTicks;
        public final ModConfigSpec.IntValue throttleCooldownTicks;
        public final ModConfigSpec.IntValue redstoneMinTransitionTicks;
        public final ModConfigSpec.IntValue screenMinSyncIntervalTicks;
        public final ModConfigSpec.IntValue maxStringLength;
        public final ModConfigSpec.IntValue maxDelayTicks;
        public final ModConfigSpec.BooleanValue fxAllowAllParticlesInSurvival;
        public final ModConfigSpec.DoubleValue fxMaxEffectRadius;
        public final ModConfigSpec.DoubleValue dynamoBusRadius;
        public final ModConfigSpec.DoubleValue dynamoStressImpact;
        public final ModConfigSpec.DoubleValue electromagnetMaxVelocity;
        public final ModConfigSpec.BooleanValue enableWiredShipyardAssembler;
        public final ModConfigSpec.BooleanValue enableRecursiveGlue;
        public final ModConfigSpec.IntValue maxRecursiveGlueBlocks;
        public final ModConfigSpec.IntValue maxShipyardSpan;
        public final ModConfigSpec.IntValue shipyardAssembleCooldownTicks;
        public final ModConfigSpec.IntValue maxNearbySublevels;
        public final ModConfigSpec.IntValue glueMbPerBlock;
        public final ModConfigSpec.BooleanValue allowTargetingOtherSublevels;
        public final ModConfigSpec.BooleanValue enableCreativePhysicsChips;
        public final ModConfigSpec.DoubleValue maxCreativeForceMagnitude;
        public final ModConfigSpec.DoubleValue maxCreativeTorqueMagnitude;
        public final ModConfigSpec.BooleanValue enableWirePortal;
        public final ModConfigSpec.DoubleValue wirePortalMaxDistance;
        public final ModConfigSpec.BooleanValue enableWireChunkloader;
        public final ModConfigSpec.IntValue maxChunkloaderRadius;
        public final ModConfigSpec.IntValue maxActiveChunkloadersPerDimension;
        public final ModConfigSpec.DoubleValue maxCameraTetherRadius;
        public final ModConfigSpec.DoubleValue maxPeriscopeViewRange;
        public final ModConfigSpec.BooleanValue enableResonanceExpansion;
        public final ModConfigSpec.DoubleValue resonantDishMaxRange;
        public final ModConfigSpec.IntValue seismicThumperRadius;
        public final ModConfigSpec.ConfigValue<java.util.List<? extends String>> disabledCompatModules;

        Server(ModConfigSpec.Builder b) {
            b.push("wiring");
            maxLocalWireLength = b
                    .comment("Maximum allowed length (in blocks) for local same-frame physical wires.")
                    .defineInRange("maxLocalWireLength", 32.0, 2.0, 256.0);
            maxCrossFrameLength = b
                    .comment("Maximum allowed global distance (in blocks) for cross-sublevel / cross-frame wires.")
                    .defineInRange("maxCrossFrameLength", 48.0, 2.0, 256.0);
            allowCrossSubLevelPhysicalWires = b
                    .comment("If false, physical wires cannot span across different Sable sublevels (use wireless bridges instead).")
                    .define("allowCrossSubLevelPhysicalWires", false);
            toolReach = b
                    .comment("Maximum server-validated interaction distance for the Wiring Tool and config screens.")
                    .defineInRange("toolReach", 10.0, 4.0, 32.0);
            maxFanOutPerPort = b
                    .comment("Maximum number of receivers that may subscribe to a single output port.")
                    .defineInRange("maxFanOutPerPort", 32, 1, 256);
            maxWireNodesPerChunk = b
                    .comment("Maximum Brasswire nodes allowed per 16x16 chunk (0 = unlimited).")
                    .defineInRange("maxWireNodesPerChunk", 64, 0, 1024);
            b.pop();

            b.push("budgets");
            globalTickEvalBudget = b
                    .comment("Maximum total wire node evaluations per dimension per server tick.")
                    .defineInRange("globalTickEvalBudget", 4096, 64, 65536);
            perChunkTickEvalBudget = b
                    .comment("Maximum wire node evaluations per chunk scope per server tick before throttling strikes.")
                    .defineInRange("perChunkTickEvalBudget", 128, 8, 4096);
            throttleStrikeThreshold = b
                    .comment("Consecutive ticks a chunk/contraption must exceed its budget before entering throttled backoff.")
                    .defineInRange("throttleStrikeThreshold", 3, 1, 20);
            throttledStepIntervalTicks = b
                    .comment("Evaluation interval (in ticks) applied to a throttled chunk/contraption.")
                    .defineInRange("throttledStepIntervalTicks", 4, 2, 20);
            throttleCooldownTicks = b
                    .comment("Duration (in ticks) a chunk/contraption stays in throttled mode after tripping its budget.")
                    .defineInRange("throttleCooldownTicks", 40, 10, 600);
            redstoneMinTransitionTicks = b
                    .comment("Minimum ticks between analog Redstone output neighbor updates per bridge block.")
                    .defineInRange("redstoneMinTransitionTicks", 2, 0, 40);
            screenMinSyncIntervalTicks = b
                    .comment("Minimum ticks between network visual sync packets per Wire Screen (4 ticks = max 5 Hz).")
                    .defineInRange("screenMinSyncIntervalTicks", 4, 1, 40);
            maxStringLength = b
                    .comment("Maximum character length for String wire values.")
                    .defineInRange("maxStringLength", 1024, 32, 4096);
            maxDelayTicks = b
                    .comment("Maximum delay buffer length (in ticks) for Delay and Pulse Extender gates.")
                    .defineInRange("maxDelayTicks", 200, 1, 1200);
            b.pop();

            b.push("fx");
            fxAllowAllParticlesInSurvival = b
                    .comment("If true, Survival players may pick any registered simple particle in the FX Emitter Browser; otherwise full modded particles require Creative or OP.")
                    .define("fxAllowAllParticlesInSurvival", false);
            fxMaxEffectRadius = b
                    .comment("Maximum distance (in blocks) from an FX Emitter chip where its particles, trails, or Tesla arcs may project.")
                    .defineInRange("fxMaxEffectRadius", 32.0, 4.0, 96.0);
            b.pop();

            b.push("dynamo");
            dynamoBusRadius = b
                    .comment("Maximum Euclidean bus radius (in blocks) over which Harmonic Dynamo links and field consumers operate.")
                    .defineInRange("dynamoBusRadius", 8.0, 2.0, 32.0);
            dynamoStressImpact = b
                    .comment("Base Create rotational stress impact (SU per RPM) of the Harmonic Dynamo.")
                    .defineInRange("dynamoStressImpact", 4.0, 0.0, 64.0);
            electromagnetMaxVelocity = b
                    .comment("Maximum per-tick velocity impulse (blocks/tick) applied by Harmonic Dynamo's variable electromagnet mode.")
                    .defineInRange("electromagnetMaxVelocity", 0.65, 0.05, 2.0);
            b.pop();

            b.push("shipyard");
            enableWiredShipyardAssembler = b
                    .comment("Master server kill-switch for the Wired Shipyard Glue Nozzle & Physics Assembler.")
                    .define("enableWiredShipyardAssembler", true);
            enableRecursiveGlue = b
                    .comment("Allow Recursive Midair flood-fill gluing inside a Drydock Bounding Box.")
                    .define("enableRecursiveGlue", true);
            maxRecursiveGlueBlocks = b
                    .comment("Maximum number of connected blocks a single Shipyard Nozzle glue pulse may process.")
                    .defineInRange("maxRecursiveGlueBlocks", 512, 16, 4096);
            maxShipyardSpan = b
                    .comment("Maximum edge length (in blocks) of a Shipyard Nozzle Drydock Bounding Box.")
                    .defineInRange("maxShipyardSpan", 32, 4, 64);
            shipyardAssembleCooldownTicks = b
                    .comment("Minimum cooldown (in ticks) between Wired Shipyard Nozzle glue/assemble pulses.")
                    .defineInRange("shipyardAssembleCooldownTicks", 80, 10, 600);
            maxNearbySublevels = b
                    .comment("Maximum active Sable sublevels allowed near a Shipyard Nozzle before assembly pauses.")
                    .defineInRange("maxNearbySublevels", 12, 1, 64);
            glueMbPerBlock = b
                    .comment("Fluid cost (in mB) per newly glued block when spraying from a Shipyard Glue Nozzle (0 mB for already-glued blocks).")
                    .defineInRange("glueMbPerBlock", 25, 1, 250);
            allowTargetingOtherSublevels = b
                    .comment("If false, Wired Shipyard Nozzles cannot target blocks belonging to another Sable sublevel.")
                    .define("allowTargetingOtherSublevels", false);
            b.pop();

            b.push("admin");
            enableCreativePhysicsChips = b
                    .comment("Enable Creative/OP-only physics chips & blocks (ApplyForce, ApplyAngForce, KeepUpright, Hoverball, Creative Thrusters).")
                    .define("enableCreativePhysicsChips", true);
            maxCreativeForceMagnitude = b
                    .comment("Maximum clamped force magnitude for Creative ApplyForce / Hoverball / Creative Thruster blocks.")
                    .defineInRange("maxCreativeForceMagnitude", 120.0, 1.0, 1000.0);
            maxCreativeTorqueMagnitude = b
                    .comment("Maximum clamped angular torque magnitude for Creative ApplyAngForce / KeepUpright chips.")
                    .defineInRange("maxCreativeTorqueMagnitude", 90.0, 1.0, 1000.0);
            enableWirePortal = b
                    .comment("Enable Creative/Admin Wired Admin Portal (WirePortal) entity teleportation.")
                    .define("enableWirePortal", true);
            wirePortalMaxDistance = b
                    .comment("Maximum teleport distance (in blocks) allowed for Wired Admin Portal.")
                    .defineInRange("wirePortalMaxDistance", 512.0, 16.0, 10000.0);
            enableWireChunkloader = b
                    .comment("Enable Creative/Admin Wired Chunkloader (WireChunkloader) ticket forcing.")
                    .define("enableWireChunkloader", true);
            maxChunkloaderRadius = b
                    .comment("Maximum chunk radius (0 = 1x1, 1 = 3x3, 2 = 5x5, 3 = 7x7) allowed per WireChunkloader.")
                    .defineInRange("maxChunkloaderRadius", 1, 0, 3);
            maxActiveChunkloadersPerDimension = b
                    .comment("Maximum number of active WireChunkloaders allowed per dimension.")
                    .defineInRange("maxActiveChunkloadersPerDimension", 16, 0, 128);
            b.pop();

            b.push("camera");
            maxCameraTetherRadius = b
                    .comment("Maximum allowed DollyOffset radius (in blocks) for Wire Camera Spline Dolly mode (LOS-clamped to prevent X-ray).")
                    .defineInRange("maxCameraTetherRadius", 24.0, 4.0, 32.0);
            maxPeriscopeViewRange = b
                    .comment("Maximum distance (in blocks) from a Wire Camera at which a player can view its Periscope Viewport.")
                    .defineInRange("maxPeriscopeViewRange", 128.0, 16.0, 256.0);
            b.pop();

            b.push("resonance");
            enableResonanceExpansion = b
                    .comment("Master toggle for Priority 5B Narrative & Resonance Expansion (Resonant Dish beacons, Latent Resonant Veins, Makers Caches, Harmonic Vaults, and Echoes).")
                    .define("enableResonanceExpansion", true);
            resonantDishMaxRange = b
                    .comment("Maximum sweep range (in blocks) for the Resonant Dish structure radar.")
                    .defineInRange("resonantDishMaxRange", 512.0, 64.0, 2048.0);
            seismicThumperRadius = b
                    .comment("Subsurface scan radius (in blocks) for the Brass Seismic Thumper.")
                    .defineInRange("seismicThumperRadius", 32, 8, 64);
            b.pop();

            b.push("compat");
            disabledCompatModules = b
                    .comment("Optional mod IDs whose Brasswire compatibility bridges should be manually disabled (wires remain safely dormant).")
                    .defineListAllowEmpty("disabledCompatModules", java.util.List.of(), () -> "", o -> o instanceof String);
            b.pop();
        }
    }

    public static final class Client {
        public final ModConfigSpec.EnumValue<WireVisibilityMode> wireVisibilityMode;
        public final ModConfigSpec.DoubleValue wireFadeStart;
        public final ModConfigSpec.DoubleValue wireVisualCutoff;
        public final ModConfigSpec.IntValue maxRenderedWiresPerFrame;
        public final ModConfigSpec.DoubleValue screenRenderDistance;
        public final ModConfigSpec.IntValue maxRenderedScreensPerFrame;
        public final ModConfigSpec.DoubleValue chipLabelRenderDistance;
        public final ModConfigSpec.IntValue maxRenderedChipLabelsPerFrame;
        public final ModConfigSpec.DoubleValue fxRenderDistance;
        public final ModConfigSpec.IntValue maxFxParticlesPerTick;
        public final ModConfigSpec.BooleanValue defaultAdvancedMode;
        public final ModConfigSpec.BooleanValue toolgunHudMirror;
        public final ModConfigSpec.BooleanValue useSplitPortPicker;
        public final ModConfigSpec.BooleanValue notifyDegradedCompatOnJoin;

        Client(ModConfigSpec.Builder b) {
            b.push("rendering");
            wireVisibilityMode = b
                    .comment("Controls wire visibility: NORMAL, TOOL_ONLY, STUBS_ONLY, or HIDDEN.")
                    .defineEnum("wireVisibilityMode", WireVisibilityMode.NORMAL);
            wireFadeStart = b
                    .comment("Distance (in blocks) where wire alpha starts fading out.")
                    .defineInRange("wireFadeStart", 24.0, 4.0, 128.0);
            wireVisualCutoff = b
                    .comment("Distance or global wire length (in blocks) beyond which wires become completely invisible.")
                    .defineInRange("wireVisualCutoff", 32.0, 8.0, 192.0);
            maxRenderedWiresPerFrame = b
                    .comment("Hard cap on catenary wires drawn per client frame.")
                    .defineInRange("maxRenderedWiresPerFrame", 512, 16, 4096);
            screenRenderDistance = b
                    .comment("Maximum distance (in blocks) at which Wire Screen text/gauges render (beyond this only the static screen casing renders).")
                    .defineInRange("screenRenderDistance", 32.0, 8.0, 128.0);
            maxRenderedScreensPerFrame = b
                    .comment("Hard cap on Wire Screen dynamic text/gauge overlays drawn per client frame to protect FPS in screen-heavy rooms.")
                    .defineInRange("maxRenderedScreensPerFrame", 64, 8, 512);
            chipLabelRenderDistance = b
                    .comment("Maximum distance (in blocks) at which 3x3 chip 1-line nameplates render (beyond this they cull cleanly for high FPS).")
                    .defineInRange("chipLabelRenderDistance", 14.0, 4.0, 48.0);
            maxRenderedChipLabelsPerFrame = b
                    .comment("Hard cap on in-world 3x3 chip labels drawn per client frame.")
                    .defineInRange("maxRenderedChipLabelsPerFrame", 128, 16, 512);
            fxRenderDistance = b
                    .comment("Maximum distance (in blocks) at which FX Emitter particles, trails, and Tesla arcs render.")
                    .defineInRange("fxRenderDistance", 48.0, 8.0, 128.0);
            maxFxParticlesPerTick = b
                    .comment("Per-player client cap on FX Emitter particles spawned per tick (0 mutes Brasswire FX particles).")
                    .defineInRange("maxFxParticlesPerTick", 64, 0, 512);
            b.pop();

            b.push("ui");
            defaultAdvancedMode = b
                    .comment("Default state of the [Simple | Adv] progressive disclosure toggle in complex Brasswire config screens.")
                    .define("defaultAdvancedMode", false);
            toolgunHudMirror = b
                    .comment("Accessibility option: mirror the 3D Toolgun's built-in CRT display as a 2D HUD panel in the lower-right corner (false by default).")
                    .define("toolgunHudMirror", false);
            useSplitPortPicker = b
                    .comment("When true, right-clicking 4+ port blocks in Wire mode opens the two-column Split Port Picker popup instead of cycling all ports inline with the scroll wheel (false by default).")
                    .define("useSplitPortPicker", false);
            notifyDegradedCompatOnJoin = b
                    .comment("Show a concise one-time chat notice on initial world login if any optional third-party compat bridge was quarantined.")
                    .define("notifyDegradedCompatOnJoin", true);
            b.pop();
        }
    }
}
