package com.exotria.createbrasswire.core;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies Priority 5C Create Ponder schematic NBT files exist and decode cleanly as gzipped
 * Minecraft structure NBT archives.
 */
class PonderScenesTest {

    @Test
    void allThreePonderSchematicNbtsExistAndAreValidGzipNbt() throws Exception {
        List<String> scenes = List.of(
                "panels_dynamo_basics",
                "cockpit_flight_loop",
                "master_screen_spanning"
        );
        for (String name : scenes) {
            Path p = Path.of("src/main/resources/assets/create_brasswire/ponder/" + name + ".nbt");
            assertTrue(Files.isRegularFile(p), "Ponder schematic missing: " + p);
            try (InputStream fis = Files.newInputStream(p);
                 GZIPInputStream gz = new GZIPInputStream(fis)) {
                byte[] bytes = gz.readAllBytes();
                assertTrue(bytes.length > 20, "Ponder NBT unexpectedly small: " + name);
                assertEquals(10, bytes[0], "Root NBT tag must be TAG_Compound (10) for " + name);
                String rawAscii = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
                assertTrue(rawAscii.contains("palette"), "Ponder structure NBT must contain palette: " + name);
                assertTrue(rawAscii.contains("blocks"), "Ponder structure NBT must contain blocks: " + name);
                assertTrue(rawAscii.contains("size"), "Ponder structure NBT must contain size: " + name);
            }
        }
    }
}
