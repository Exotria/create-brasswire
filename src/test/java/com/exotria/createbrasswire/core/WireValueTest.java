package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WireValueTest {

    @Test
    void sanitizesNanInfinityAndNegativeZero() {
        assertEquals(0.0, WireValue.ofNumber(Double.NaN).asNumber());
        assertEquals(0.0, WireValue.ofNumber(Double.POSITIVE_INFINITY).asNumber());
        assertEquals(0.0, WireValue.ofNumber(Double.NEGATIVE_INFINITY).asNumber());
        assertEquals(WireValue.ZERO, WireValue.ofNumber(-0.0));

        WireValue.VectorValue v = WireValue.ofVector(Double.NaN, Double.POSITIVE_INFINITY, -3.5);
        assertEquals(0.0, v.x());
        assertEquals(0.0, v.y());
        assertEquals(-3.5, v.z());
    }

    @Test
    void truthinessFollowsWireRules() {
        assertFalse(WireValue.ZERO.asBoolean());
        assertTrue(WireValue.ofNumber(0.001).asBoolean());
        assertTrue(WireValue.ofNumber(-5.0).asBoolean());

        assertFalse(WireValue.EMPTY_STRING.asBoolean());
        assertTrue(WireValue.ofString("0").asBoolean());

        assertFalse(WireValue.ZERO_VECTOR.asBoolean());
        assertTrue(WireValue.ofVector(0, 0, 0.1).asBoolean());

        assertFalse(WireValue.EMPTY_TARGET.asBoolean());
        assertTrue(WireValue.ofTarget(TargetRef.ofBlock(new GridPos(1, 2, 3), "minecraft:overworld", "Beacon")).asBoolean());

        assertFalse(WireValue.EMPTY_ITEM_FILTER.asBoolean());
        assertTrue(WireValue.ofItemFilter(MatchSpec.ofItem("minecraft:iron_ingot")).asBoolean());

        assertFalse(WireValue.EMPTY_LOG_BUFFER.asBoolean());
        assertTrue(WireValue.ofLogBuffer(LogBuffer.EMPTY.append(10L, LogBuffer.SEVERITY_INFO, "Boot")).asBoolean());
    }

    @Test
    void truncatesStringsToConfiguredLimit() {
        String longText = "a".repeat(2048);
        WireValue.StringValue sv = WireValue.ofString(longText);
        assertEquals(WireValue.DEFAULT_MAX_STRING_LENGTH, sv.value().length());

        WireValue.StringValue custom = WireValue.ofString("abcdef", 4);
        assertEquals("abcd", custom.value());
    }

    @Test
    void crossTypeCoercionsAndCompactFormatting() {
        assertEquals("42", WireValue.ofNumber(42.0).formatCompact());
        assertEquals("3.1416", WireValue.ofNumber(Math.PI).formatCompact());
        assertEquals(12.5, WireValue.ofString(" 12.5 ").asNumber(), 1e-9);
        assertEquals(0.0, WireValue.ofString("not_a_number").asNumber(), 1e-9);

        WireValue.VectorValue v = WireValue.ofVector(3.0, 4.0, 0.0);
        assertEquals(5.0, v.asNumber(), 1e-9);
        assertEquals("(3, 4, 0)", v.formatCompact());
        assertEquals(new Vec3d(3.0, 4.0, 0.0), v.asVector());
    }

    @Test
    void portTypePaletteAndCompatibilityMatrix() {
        // Locked-in v17 color palette
        assertEquals(0xD9A441, PortType.NUMBER.colorRgb());
        assertEquals(0x22D3EE, PortType.STRING.colorRgb());
        assertEquals(0x34D399, PortType.VECTOR.colorRgb());
        assertEquals(0xF59E0B, PortType.ITEM_FILTER.colorRgb());
        assertEquals(0xEF4444, PortType.LOG_BUFFER.colorRgb());
        assertEquals(0xA855F7, PortType.TARGET.colorRgb());
        assertEquals(0xE2E8F0, PortType.ANY.colorRgb());

        // Strict compatibility checks
        assertTrue(PortType.NUMBER.isCompatibleWith(PortType.NUMBER));
        assertTrue(PortType.NUMBER.isCompatibleWith(PortType.STRING));
        assertTrue(PortType.NUMBER.isCompatibleWith(PortType.ANY));
        assertTrue(PortType.VECTOR.isCompatibleWith(PortType.ANY));
        assertTrue(PortType.TARGET.isCompatibleWith(PortType.TARGET));
        assertTrue(PortType.TARGET.isCompatibleWith(PortType.ANY));
        assertTrue(PortType.ITEM_FILTER.isCompatibleWith(PortType.ITEM_FILTER));
        assertTrue(PortType.LOG_BUFFER.isCompatibleWith(PortType.LOG_BUFFER));

        assertFalse(PortType.STRING.isCompatibleWith(PortType.NUMBER));
        assertFalse(PortType.VECTOR.isCompatibleWith(PortType.NUMBER));
        assertFalse(PortType.TARGET.isCompatibleWith(PortType.VECTOR));
        assertFalse(PortType.TARGET.isCompatibleWith(PortType.STRING));
        assertFalse(PortType.ITEM_FILTER.isCompatibleWith(PortType.STRING));
        assertFalse(PortType.LOG_BUFFER.isCompatibleWith(PortType.STRING));
        assertFalse(PortType.NUMBER.isCompatibleWith(PortType.TARGET));

        // Serialization round-trip & default values
        for (PortType type : PortType.values()) {
            assertEquals(type, PortType.byName(type.serializedName()));
            assertNotNull(type.defaultValue());
        }
    }

    @Test
    void targetRefValidationAndCoercions() {
        UUID entityUuid = UUID.fromString("12345678-1234-5678-9abc-def012345678");
        TargetRef entity = TargetRef.ofEntity(entityUuid, "minecraft:overworld", "Blaze");
        assertTrue(entity.isValid());
        assertEquals(TargetRef.Kind.ENTITY, entity.kind());
        assertEquals("Blaze", entity.formatCompact());

        WireValue.TargetValue tv = WireValue.ofTarget(entity);
        assertEquals(PortType.TARGET, tv.type());
        assertEquals(entity, tv.asTarget());
        assertEquals(1.0, tv.asNumber());
        assertEquals(Vec3d.ZERO, tv.asVector());

        TargetRef block = TargetRef.ofBlock(new GridPos(10, 64, -20), "minecraft:overworld", "");
        assertEquals("Block:(10,64,-20)", block.formatCompact());
        assertEquals(new Vec3d(10, 64, -20), WireValue.ofTarget(block).asVector());

        // Missing backing ID/pos collapses safely to invalid/EMPTY
        assertFalse(new TargetRef(TargetRef.Kind.ENTITY, null, null, "", "").isValid());
        assertFalse(new TargetRef(TargetRef.Kind.BLOCK, null, null, "", "").isValid());
        assertEquals(WireValue.EMPTY_TARGET, WireValue.ofTarget(null));
    }

    @Test
    void matchSpecParsingAndMatching() {
        MatchSpec exact = MatchSpec.parse("Create:Brass_Ingot x16");
        assertEquals(MatchSpec.Kind.ITEM, exact.kind());
        assertEquals("create:brass_ingot", exact.id());
        assertEquals(16, exact.count());
        assertEquals("create:brass_ingot x16", exact.toSpecString());
        assertTrue(exact.matches("create:brass_ingot", List.of()));
        assertFalse(exact.matches("minecraft:iron_ingot", List.of()));

        MatchSpec tag = MatchSpec.parse("#minecraft:planks x64");
        assertTrue(tag.isTag());
        assertEquals("minecraft:planks", tag.id());
        assertEquals(64, tag.count());
        assertEquals("#minecraft:planks x64", tag.toSpecString());
        assertTrue(tag.matches("minecraft:oak_planks", List.of("minecraft:planks", "c:woods")));
        assertFalse(tag.matches("minecraft:stone", List.of("minecraft:base_stone_overworld")));

        WireValue.ItemFilterValue fv = WireValue.ofItemFilter(tag);
        assertEquals(PortType.ITEM_FILTER, fv.type());
        assertEquals(64.0, fv.asNumber());
        assertEquals("#minecraft:planks x64", fv.asString());
        assertEquals(WireValue.EMPTY_ITEM_FILTER, WireValue.ofItemFilter(MatchSpec.parse("   ")));
    }

    @Test
    void logBufferEnforcesRingCapAndImmutability() {
        LogBuffer buf = LogBuffer.EMPTY;
        for (int i = 0; i < 80; i++) {
            buf = buf.append(100L + i, i == 79 ? LogBuffer.SEVERITY_CRIT : LogBuffer.SEVERITY_INFO, "Event #" + i);
        }
        assertEquals(LogBuffer.MAX_ENTRIES, buf.size());
        assertEquals("Event #16", buf.entries().get(0).message());
        assertEquals("Event #79", buf.latestMessage());
        assertTrue(buf.hasCrit());

        // Original EMPTY stays untouched
        assertTrue(LogBuffer.EMPTY.isEmpty());
        assertFalse(LogBuffer.EMPTY.hasCrit());

        // Message length and severity clamping
        LogBuffer clamped = LogBuffer.EMPTY.append(1L, 99, "x".repeat(300));
        assertEquals(LogBuffer.SEVERITY_CRIT, clamped.latest().severity());
        assertEquals(LogBuffer.MAX_MESSAGE_LENGTH, clamped.latestMessage().length());

        WireValue.LogBufferValue lv = WireValue.ofLogBuffer(buf);
        assertEquals(PortType.LOG_BUFFER, lv.type());
        assertEquals(64.0, lv.asNumber());
        assertEquals("Event #79", lv.asString());
    }

    @Test
    void portSpecFactoriesAndScreenFormattingSupportNewTypes() {
        PortSpec targetIn = PortSpec.targetInput("Target");
        assertEquals(PortDirection.INPUT, targetIn.direction());
        assertEquals(PortType.TARGET, targetIn.type());
        assertEquals(WireValue.EMPTY_TARGET, targetIn.defaultValue());

        PortSpec filterOut = PortSpec.itemFilterOutput("Filter");
        assertEquals(PortDirection.OUTPUT, filterOut.direction());
        assertEquals(PortType.ITEM_FILTER, filterOut.type());
        assertEquals(WireValue.EMPTY_ITEM_FILTER, filterOut.defaultValue());

        PortSpec logOut = PortSpec.logBufferOutput("Log");
        assertEquals(PortDirection.OUTPUT, logOut.direction());
        assertEquals(PortType.LOG_BUFFER, logOut.type());
        assertEquals(WireValue.EMPTY_LOG_BUFFER, logOut.defaultValue());

        UUID shipId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        assertEquals("Airship", WireScreenLayout.formatValue(
                WireValue.ofTarget(TargetRef.ofSublevel(shipId, "minecraft:overworld", "Airship")), 2));
        assertEquals("#c:ingots x8", WireScreenLayout.formatValue(
                WireValue.ofItemFilter(MatchSpec.ofTag("c:ingots", 8)), 2));
        assertEquals("[1] Ready", WireScreenLayout.formatValue(
                WireValue.ofLogBuffer(LogBuffer.EMPTY.append(1L, LogBuffer.SEVERITY_INFO, "Ready")), 2));
    }
}
