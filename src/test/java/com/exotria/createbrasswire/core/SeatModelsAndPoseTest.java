package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.seat.SeatPoseSpec;
import com.exotria.createbrasswire.core.seat.SeatPoseSpec.BrasswireSeatStyle;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeatModelsAndPoseTest {

    private static final Set<Double> VALID_ANGLES = Set.of(-45.0, -22.5, 0.0, 22.5, 45.0);
    private static final Pattern BOX_PATTERN = Pattern.compile(
            "\"from\"\\s*:\\s*\\[\\s*(-?[0-9.]+)\\s*,\\s*(-?[0-9.]+)\\s*,\\s*(-?[0-9.]+)\\s*]\\s*,\\s*"
                    + "\"to\"\\s*:\\s*\\[\\s*(-?[0-9.]+)\\s*,\\s*(-?[0-9.]+)\\s*,\\s*(-?[0-9.]+)\\s*]\\s*,\\s*"
                    + "\"faces\"\\s*:\\s*\\{(.*?\\}\\s*\\})(?:\\s*,\\s*\"rotation\"\\s*:\\s*\\{[^}]*\"angle\"\\s*:\\s*(-?[0-9.]+))?",
            Pattern.DOTALL
    );
    private static final Pattern FACE_KEY_PATTERN = Pattern.compile("\"(north|south|east|west|up|down)\"\\s*:");

    private record ParsedBox(double[] from, double[] to, Set<String> faces, Double rotAngle) {}

    @Test
    void poseMetadataAndYawRotationMathMatchMinecraftConventions() {
        assertFalse(BrasswireSeatStyle.CLAWFOOT_BATHTUB.standingPose());
        assertTrue(BrasswireSeatStyle.BRASS_CONTAINMENT_POD.standingPose());
        assertFalse(BrasswireSeatStyle.AVIATOR_CAPTAIN_CHAIR.standingPose());
        assertFalse(BrasswireSeatStyle.BUCKET_SEAT.standingPose());

        assertTrue(BrasswireSeatStyle.CLAWFOOT_BATHTUB.multiBlock());
        assertFalse(BrasswireSeatStyle.CLAWFOOT_BATHTUB.verticalMultiBlock());
        assertTrue(BrasswireSeatStyle.BRASS_CONTAINMENT_POD.multiBlock());
        assertTrue(BrasswireSeatStyle.BRASS_CONTAINMENT_POD.verticalMultiBlock());

        // Forward rotation: South=0 -> +Z, West=90 -> -X, North=180 -> -Z, East=270 -> +X
        Vec3d podSouth = BrasswireSeatStyle.BRASS_CONTAINMENT_POD.computeRiderOffset(0.0);
        assertEquals(0.0, podSouth.x(), 1e-6);
        assertEquals(0.06, podSouth.z(), 1e-6);

        Vec3d podWest = BrasswireSeatStyle.BRASS_CONTAINMENT_POD.computeRiderOffset(90.0);
        assertEquals(-0.06, podWest.x(), 1e-6);
        assertEquals(0.0, podWest.z(), 1e-6);

        Vec3d podNorth = BrasswireSeatStyle.BRASS_CONTAINMENT_POD.computeRiderOffset(180.0);
        assertEquals(0.0, podNorth.x(), 1e-6);
        assertEquals(-0.06, podNorth.z(), 1e-6);

        Vec3d podEast = BrasswireSeatStyle.BRASS_CONTAINMENT_POD.computeRiderOffset(270.0);
        assertEquals(0.06, podEast.x(), 1e-6);
        assertEquals(0.0, podEast.z(), 1e-6);

        // Bathtub dismounts to the side (not into faucet)
        Vec3d tubDisSouth = BrasswireSeatStyle.CLAWFOOT_BATHTUB.computeDismountOffset(0.0);
        assertEquals(1.1, tubDisSouth.x(), 1e-6);
        assertEquals(0.0, tubDisSouth.z(), 1e-6);

        // Steam only when filled AND heated
        assertFalse(SeatPoseSpec.shouldEmitBathtubSteam(false, false));
        assertFalse(SeatPoseSpec.shouldEmitBathtubSteam(false, true));
        assertFalse(SeatPoseSpec.shouldEmitBathtubSteam(true, false));
        assertTrue(SeatPoseSpec.shouldEmitBathtubSteam(true, true));
    }

    @Test
    void allSeatAssetsTagsLootAndRecipesExistAndMeetQualityChecks() throws IOException {
        Path res = Path.of("src/main/resources");
        String[] seats = {"clawfoot_bathtub", "brass_containment_pod", "aviator_captain_chair", "bucket_seat"};
        for (String s : seats) {
            assertTrue(Files.isRegularFile(res.resolve("assets/create_brasswire/blockstates/" + s + ".json")),
                    "Missing blockstate: " + s);
            assertTrue(Files.isRegularFile(res.resolve("assets/create_brasswire/models/item/" + s + ".json")),
                    "Missing item model: " + s);
            assertTrue(Files.isRegularFile(res.resolve("data/create_brasswire/loot_table/blocks/" + s + ".json")),
                    "Missing loot table: " + s);
            assertTrue(Files.isRegularFile(res.resolve("data/create_brasswire/recipe/" + s + ".json")),
                    "Missing recipe: " + s);
        }

        // Single-drop conditions on 1x2 seats
        assertTrue(Files.readString(res.resolve("data/create_brasswire/loot_table/blocks/clawfoot_bathtub.json"))
                .contains("\"part\": \"back\""));
        assertTrue(Files.readString(res.resolve("data/create_brasswire/loot_table/blocks/brass_containment_pod.json"))
                .contains("\"half\": \"lower\""));

        // Create seats tags & pickaxe tag
        for (String tagPath : new String[]{
                "data/create/tags/block/seats.json",
                "data/create/tags/item/seats.json",
                "data/minecraft/tags/block/mineable/pickaxe.json"
        }) {
            String raw = Files.readString(res.resolve(tagPath));
            assertTrue(raw.contains("\"replace\": false"), "Tag must not replace existing entries: " + tagPath);
            for (String s : seats) {
                assertTrue(raw.contains("create_brasswire:" + s), "Missing " + s + " in " + tagPath);
            }
        }

        // Original >=32x32 textures
        String[] textures = {
                "brass_ornate", "brass_trim", "cast_iron", "steel_frame",
                "porcelain_cream", "bath_water", "leather_crimson", "leather_tan",
                "mahogany_wood", "pod_glass", "pod_gauge"
        };
        for (String t : textures) {
            Path png = res.resolve("assets/create_brasswire/textures/block/seat/" + t + ".png");
            assertTrue(Files.isRegularFile(png), "Missing seat texture: " + t);
            BufferedImage img = ImageIO.read(png.toFile());
            assertNotNull(img, "Unreadable PNG: " + t);
            assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32,
                    "Seat texture " + t + " must be >= 32x32");
        }
    }

    @Test
    void allSeatBlockModelsPassBoundsAnglesAndZeroZFightingChecks() throws IOException {
        Path modelDir = Path.of("src/main/resources/assets/create_brasswire/models/block/seat");
        List<Path> models = new ArrayList<>();
        try (var stream = Files.list(modelDir)) {
            stream.filter(p -> p.toString().endsWith(".json")).forEach(models::add);
        }
        assertEquals(10, models.size(), "Expected 10 seat block models");

        for (Path mp : models) {
            String raw = Files.readString(mp);
            Matcher m = BOX_PATTERN.matcher(raw);
            List<ParsedBox> allBoxes = new ArrayList<>();
            List<ParsedBox> axisAligned = new ArrayList<>();
            while (m.find()) {
                double[] f = {Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))};
                double[] t = {Double.parseDouble(m.group(4)), Double.parseDouble(m.group(5)), Double.parseDouble(m.group(6))};
                for (int k = 0; k < 3; k++) {
                    assertTrue(f[k] >= 0.0 && f[k] <= 16.0 && t[k] >= 0.0 && t[k] <= 16.0,
                            "Out-of-bounds coord in " + mp.getFileName());
                    assertTrue(t[k] > f[k] - 1e-6, "Inverted box in " + mp.getFileName());
                }
                Set<String> faces = new HashSet<>();
                Matcher fm = FACE_KEY_PATTERN.matcher(m.group(7));
                while (fm.find()) {
                    faces.add(fm.group(1));
                }
                Double angle = m.group(8) != null ? Double.parseDouble(m.group(8)) : null;
                if (angle != null) {
                    assertTrue(VALID_ANGLES.contains(angle),
                            "Invalid rotation angle " + angle + " in " + mp.getFileName());
                }
                ParsedBox pb = new ParsedBox(f, t, faces, angle);
                allBoxes.add(pb);
                if (angle == null) {
                    axisAligned.add(pb);
                }
            }
            assertTrue(allBoxes.size() >= 15,
                    "Seat model should be detailed/embellished (found " + allBoxes.size() + "): " + mp.getFileName());

            // Verify zero coplanar overlapping axis-aligned faces (Z-fighting)
            String name = mp.getFileName().toString();
            for (int i = 0; i < axisAligned.size(); i++) {
                ParsedBox a = axisAligned.get(i);
                for (int j = i + 1; j < axisAligned.size(); j++) {
                    ParsedBox b = axisAligned.get(j);
                    assertNoFaceOverlap(name, a.faces, b.faces, "west", a.from[0], b.from[0], a.from[1], a.to[1], a.from[2], a.to[2], b.from[1], b.to[1], b.from[2], b.to[2]);
                    assertNoFaceOverlap(name, a.faces, b.faces, "east", a.to[0], b.to[0], a.from[1], a.to[1], a.from[2], a.to[2], b.from[1], b.to[1], b.from[2], b.to[2]);
                    assertNoFaceOverlap(name, a.faces, b.faces, "down", a.from[1], b.from[1], a.from[0], a.to[0], a.from[2], a.to[2], b.from[0], b.to[0], b.from[2], b.to[2]);
                    assertNoFaceOverlap(name, a.faces, b.faces, "up", a.to[1], b.to[1], a.from[0], a.to[0], a.from[2], a.to[2], b.from[0], b.to[0], b.from[2], b.to[2]);
                    assertNoFaceOverlap(name, a.faces, b.faces, "north", a.from[2], b.from[2], a.from[0], a.to[0], a.from[1], a.to[1], b.from[0], b.to[0], b.from[1], b.to[1]);
                    assertNoFaceOverlap(name, a.faces, b.faces, "south", a.to[2], b.to[2], a.from[0], a.to[0], a.from[1], a.to[1], b.from[0], b.to[0], b.from[1], b.to[1]);
                }
            }
        }
    }

    private static void assertNoFaceOverlap(
            String model, Set<String> af, Set<String> bf, String face,
            double pa, double pb,
            double a0, double a1, double a2, double a3,
            double b0, double b1, double b2, double b3
    ) {
        if (af.contains(face) && bf.contains(face) && Math.abs(pa - pb) < 1e-4) {
            boolean ov1 = (Math.min(a1, b1) - Math.max(a0, b0)) > 0.01;
            boolean ov2 = (Math.min(a3, b3) - Math.max(a2, b2)) > 0.01;
            assertFalse(ov1 && ov2, "Coplanar overlapping " + face + " face at " + pa + " in " + model);
        }
    }
}
