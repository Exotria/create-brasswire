package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.sensor.RangerGimbalMath;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog.DronePersonalityCard;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Automated coverage guard for Priority 5C's {@code Brasswire: Flatgrass Showcase} World Preset
 * &amp; Interactive "Wire Convention" Museum: verifies world preset files, preset layer-signature
 * detection, drone-accessible corridor clearance, all 4 Tour Drone personality Punchcards,
 * centerpiece gate/port schemas, quaternion gimbal tracking accuracy, and 100% {@code ChipCatalog}
 * exhibit coverage.
 */
class ShowcaseCoverageTest {

    @Test
    void flatgrassShowcaseWorldPresetAndLayerSignatureMatchStrictly() throws Exception {
        Path preset = Path.of("src/main/resources/data/create_brasswire/worldgen/world_preset/flatgrass_showcase.json");
        Path tag = Path.of("src/main/resources/data/minecraft/tags/worldgen/world_preset/normal.json");
        assertTrue(Files.isRegularFile(preset), "flatgrass_showcase.json world preset must exist");
        assertTrue(Files.isRegularFile(tag), "normal.json world_preset tag must exist");

        String presetText = Files.readString(preset);
        assertTrue(presetText.contains("\"minecraft:flat\""), "World preset must use minecraft:flat superflat generator");
        assertTrue(presetText.contains("\"create:brass_casing\""), "World preset must include create:brass_casing marker layer");
        assertTrue(presetText.contains("\"minecraft:grass_block\""), "World preset must have crisp grass surface");

        String tagText = Files.readString(tag);
        assertTrue(tagText.contains("create_brasswire:flatgrass_showcase"),
                "normal.json world_preset tag must register create_brasswire:flatgrass_showcase");

        // Matches Brasswire Flatgrass Showcase layer stack (1+1+61+1 = 64)
        assertTrue(ShowcaseCatalog.isShowcaseFlatLayerSignature(
                List.of("minecraft:bedrock", "create:brass_casing", "minecraft:dirt", "minecraft:grass_block"),
                List.of(1, 1, 61, 1),
                false
        ));
        // Rejects Vanilla Classic Flat (1+2+1 = 4), structure-enabled worlds, and player custom stone flatworlds
        assertFalse(ShowcaseCatalog.isShowcaseFlatLayerSignature(
                List.of("minecraft:bedrock", "minecraft:dirt", "minecraft:grass_block"),
                List.of(1, 2, 1),
                false
        ));
        assertFalse(ShowcaseCatalog.isShowcaseFlatLayerSignature(
                List.of("minecraft:bedrock", "create:brass_casing", "minecraft:dirt", "minecraft:grass_block"),
                List.of(1, 1, 61, 1),
                true
        ));
        assertFalse(ShowcaseCatalog.isShowcaseFlatLayerSignature(
                List.of("minecraft:bedrock", "minecraft:stone", "minecraft:grass_block"),
                List.of(1, 62, 1),
                false
        ));
    }

    @Test
    void boardwalkClearanceAndPersonalityPunchcardsMeetShowcaseSpec() {
        assertTrue(ShowcaseCatalog.BOARDWALK_WIDTH_BLOCKS >= 7,
                "Wire Convention boulevards must be >= 7 blocks wide for Tour Drone flight");
        assertTrue(ShowcaseCatalog.BOARDWALK_VERTICAL_CLEARANCE >= 5,
                "Wire Convention must keep >= 5 blocks vertical flight clearance");
        assertEquals("Frank the Volunteer", ShowcaseCatalog.FRANK_DISPLAY_NAME);

        List<DronePersonalityCard> cards = ShowcaseCatalog.tourDronePersonalityCards();
        assertEquals(4, cards.size(), "Brain Room must stock all 4 hot-swappable Tour Drone personality cards");
        for (DronePersonalityCard c : cards) {
            PunchcardData data = c.toPunchcardData();
            assertEquals(PunchcardData.CardKind.PUNCHED, data.kind());
            assertEquals(4, data.values().size());
        }
        assertTrue(cards.get(3).screenMessage().contains("WIRE CONVENTION"));
    }

    @Test
    void centerpiecePreWiredGatesAndQuaternionGimbalPipelineVerifyCleanly() {
        // Verify every GateRegistry gate & port name wired in ShowcaseMuseumBuilder exists!
        assertGatePorts("or", List.of("A", "B"), List.of("Out"));
        assertGatePorts("mux2", List.of("Sel", "A", "B"), List.of("Out"));
        assertGatePorts("mux4", List.of("Sel", "In0", "In1", "In2", "In3"), List.of("Out"));
        assertGatePorts("format", List.of("Template", "A"), List.of("Out"));
        assertGatePorts("not", List.of("A"), List.of("Out"));
        assertGatePorts("wave_generator", List.of("Mode", "Frequency", "Amplitude", "Offset", "Run"), List.of("Out"));
        assertGatePorts("multiply", List.of("A", "B"), List.of("Out"));
        assertGatePorts("vec_add", List.of("A", "B"), List.of("Out"));
        assertGatePorts("world_to_local", List.of("TargetPos", "OriginPos", "Angles"), List.of("Local"));
        assertGatePorts("vec_scale", List.of("Vec", "Scalar"), List.of("Out"));
        assertGatePorts("vec_to_angles", List.of("In"), List.of("Pitch", "Yaw"));
        assertGatePorts("quat_slerp", List.of("PitchB", "YawB", "T"), List.of("Pitch", "Yaw"));
        assertGatePorts("vec_rotate_angles", List.of("Vec", "Yaw"), List.of("Out"));

        // Verify Aisle 5 quaternion gimbal pipeline aims laser dead-on at Frank across the whole 9-block shuttle!
        Vec3d gimbalOrigin = new Vec3d(-3.5, 1.5, 76.5);
        Vec3d forward = new Vec3d(0, 0, -1); // UP-mounted gimbal basis
        Vec3d right = new Vec3d(1, 0, 0);
        Vec3d up = new Vec3d(0, 1, 0);

        for (int dz = 2; dz <= 10; dz++) {
            Vec3d frankChest = new Vec3d(5.5, 0.95, 70.0 + dz + 0.5);
            Map<String, WireValue> w2l = evalGate("world_to_local", Map.of(
                    "TargetPos", WireValue.ofVector(frankChest),
                    "OriginPos", WireValue.ofVector(gimbalOrigin),
                    "Angles", WireValue.ofVector(Vec3d.ZERO)
            ));
            Map<String, WireValue> flipped = evalGate("vec_scale", Map.of(
                    "Vec", w2l.get("Local"),
                    "Scalar", WireValue.ofNumber(-1.0)
            ));
            Map<String, WireValue> euler = evalGate("vec_to_angles", Map.of(
                    "In", flipped.get("Out")
            ));
            Map<String, WireValue> slerped = evalGate("quat_slerp", Map.of(
                    "PitchB", euler.get("Pitch"),
                    "YawB", euler.get("Yaw"),
                    "T", WireValue.ofNumber(1.0)
            ));

            Vec3d laserDir = RangerGimbalMath.aimDirectionFromMountAngles(
                    forward, right, up,
                    slerped.get("Pitch").asNumber(),
                    slerped.get("Yaw").asNumber()
            );
            Vec3d trueDir = frankChest.subtract(gimbalOrigin).normalize();
            assertEquals(1.0, laserDir.dot(trueDir), 1e-6,
                    "Socketed Gimbal Ranger laser must point straight at Frank at dz=" + dz);
        }
    }

    @Test
    void everyChipCatalogEntryIsExhibitedInWireConventionMuseum() {
        Set<String> exhibited = ShowcaseCatalog.allExhibitedIds();
        for (ChipCatalogEntry chip : ChipCatalog.all()) {
            assertTrue(exhibited.contains(chip.id()),
                    "ChipCatalog entry missing from Wire Convention ShowcaseCatalog: " + chip.id());
        }
    }

    @Test
    void everyPlayableModBlockIsExhibitedInShowcaseCatalogAndBuilder() throws Exception {
        String modBlocksSrc = Files.readString(
                Path.of("src/main/java/com/exotria/createbrasswire/registry/ModBlocks.java"));
        String builderSrc = Files.readString(
                Path.of("src/main/java/com/exotria/createbrasswire/world/ShowcaseMuseumBuilder.java"));

        // Fluids and pre-unified standalone 3x3 duplicates (covered via ChipCatalog specimen boards)
        Set<String> excluded = Set.of(
                "liquid_slime",
                "constant_value", "wire_button", "wire_indicator",
                "redstone_bridge", "sable_vehicle_sensor", "fx_emitter"
        );

        Set<String> exhibited = ShowcaseCatalog.allExhibitedIds();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("BLOCKS\\.register\\(\"([a-z0-9_]+)\"")
                .matcher(modBlocksSrc);
        int checked = 0;
        while (m.find()) {
            String blockId = m.group(1);
            if (excluded.contains(blockId)) {
                continue;
            }
            checked++;
            assertTrue(exhibited.contains(blockId),
                    "ModBlocks entry missing from ShowcaseCatalog: " + blockId);
            String enumName = "ModBlocks." + blockId.toUpperCase(java.util.Locale.ROOT);
            assertTrue(builderSrc.contains(enumName),
                    "ModBlocks entry not physically placed in ShowcaseMuseumBuilder.java: " + enumName);
        }
        assertTrue(checked >= 55, "Expected at least 55 playable blocks in ModBlocks.java, got " + checked);
    }

    private static void assertGatePorts(String gateId, List<String> expectedInputs, List<String> expectedOutputs) {
        WireGateOp op = GateRegistry.get(gateId);
        assertNotNull(op, "Missing GateRegistry op: " + gateId);
        assertEquals(gateId, op.id(), "Gate ID fell back to default instead of matching: " + gateId);
        for (String in : expectedInputs) {
            assertTrue(op.ports().stream().anyMatch(p -> p.direction() == PortDirection.INPUT && p.id().equals(in)),
                    "Gate " + gateId + " missing INPUT port: " + in);
        }
        for (String out : expectedOutputs) {
            assertTrue(op.ports().stream().anyMatch(p -> p.direction() == PortDirection.OUTPUT && p.id().equals(out)),
                    "Gate " + gateId + " missing OUTPUT port: " + out);
        }
    }

    private static Map<String, WireValue> evalGate(String gateId, Map<String, WireValue> inputs) {
        WireGateOp op = GateRegistry.get(gateId);
        Map<String, WireValue> outs = new HashMap<>();
        GateState state = new GateState();
        WireEvaluationContext wireCtx = new WireEvaluationContext() {
            @Override
            public long currentTick() {
                return 100L;
            }

            @Override
            public WireValue getInput(String portId) {
                if (inputs.containsKey(portId)) {
                    return inputs.get(portId);
                }
                for (PortSpec spec : op.ports()) {
                    if (spec.id().equals(portId)) {
                        return spec.defaultValue();
                    }
                }
                return WireValue.ZERO;
            }

            @Override
            public boolean isConnected(String portId) {
                return inputs.containsKey(portId);
            }

            @Override
            public boolean isSourceUnloaded(String portId) {
                return false;
            }

            @Override
            public boolean hasAnyUnloadedInput() {
                return false;
            }

            @Override
            public void requestNextTick() {}
        };
        op.evaluate(new GateEvalContext(wireCtx, state, outs, 200, 1024));
        return outs;
    }
}
