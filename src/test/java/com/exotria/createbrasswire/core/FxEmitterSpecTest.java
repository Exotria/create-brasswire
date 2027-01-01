package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.fx.FxEmitterSpec;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for {@link FxEmitterSpec}: mode ports, curated survival allowlist,
 * particle ID sanitization, radius clamping, velocity clamping, and RGB color decoding.
 */
class FxEmitterSpecTest {

    @Test
    void modePortsExposeExpectedInputs() {
        Set<String> particlePorts = FxEmitterSpec.portsForMode(FxMode.PARTICLES).stream()
                .map(PortSpec::id).collect(Collectors.toSet());
        assertTrue(particlePorts.containsAll(List.of(
                "Active", "Rate", "Target", "Pos", "Velocity", "Color", "Size", "Spread", "ParticleId")));

        Set<String> trailPorts = FxEmitterSpec.portsForMode(FxMode.TRAIL).stream()
                .map(PortSpec::id).collect(Collectors.toSet());
        assertTrue(trailPorts.containsAll(List.of("Active", "Target", "Color", "Width", "Lifetime")));

        Set<String> arcPorts = FxEmitterSpec.portsForMode(FxMode.TESLA_ARC).stream()
                .map(PortSpec::id).collect(Collectors.toSet());
        assertTrue(arcPorts.containsAll(List.of("Active", "StartPos", "EndPos", "Target", "Color", "Intensity")));
    }

    @Test
    void particleIdSanitizationAndSurvivalGating() {
        assertEquals("minecraft:flame", FxEmitterSpec.sanitizeParticleId("flame"));
        assertEquals("minecraft:electric_spark", FxEmitterSpec.sanitizeParticleId("  MINECRAFT:ELECTRIC_SPARK  "));
        assertEquals("create:air_flow", FxEmitterSpec.sanitizeParticleId("create:air_flow"));
        assertEquals(FxEmitterSpec.DEFAULT_PARTICLE_ID, FxEmitterSpec.sanitizeParticleId(""));
        assertEquals(FxEmitterSpec.DEFAULT_PARTICLE_ID, FxEmitterSpec.sanitizeParticleId("bad id with spaces!"));
        assertEquals(FxEmitterSpec.DEFAULT_PARTICLE_ID, FxEmitterSpec.sanitizeParticleId("a:b:c"));

        // Survival mode restricts to curated survival-safe list
        assertEquals("minecraft:flame", FxEmitterSpec.resolveAllowedParticleId("flame", false));
        assertEquals(FxEmitterSpec.DEFAULT_PARTICLE_ID, FxEmitterSpec.resolveAllowedParticleId("minecraft:explosion_emitter", false));
        assertEquals(FxEmitterSpec.DEFAULT_PARTICLE_ID, FxEmitterSpec.resolveAllowedParticleId("create:air_flow", false));

        // Creative / OP or server override allows full registry IDs
        assertEquals("create:air_flow", FxEmitterSpec.resolveAllowedParticleId("create:air_flow", true));
        assertEquals("minecraft:explosion_emitter", FxEmitterSpec.resolveAllowedParticleId("minecraft:explosion_emitter", true));
    }

    @Test
    void numericAndSpatialClampingProtectsFpsAndBounds() {
        assertEquals(FxEmitterSpec.MIN_RATE_HZ, FxEmitterSpec.clampRateHz(-10.0), 1e-9);
        assertEquals(FxEmitterSpec.MAX_RATE_HZ, FxEmitterSpec.clampRateHz(500.0), 1e-9);
        assertEquals(FxEmitterSpec.DEFAULT_RATE_HZ, FxEmitterSpec.clampRateHz(Double.NaN), 1e-9);

        assertEquals(FxEmitterSpec.MIN_WIDTH, FxEmitterSpec.clampWidth(0.0), 1e-9);
        assertEquals(FxEmitterSpec.MAX_LIFETIME_SEC, FxEmitterSpec.clampLifetimeSec(999.0), 1e-9);

        Vec3d origin = new Vec3d(10, 64, -5);
        Vec3d farTarget = new Vec3d(1010, 64, -5);
        Vec3d clamped = FxEmitterSpec.clampPointWithinRadius(origin, farTarget, 32.0);
        assertEquals(42.0, clamped.x(), 1e-6);
        assertEquals(64.0, clamped.y(), 1e-6);
        assertEquals(-5.0, clamped.z(), 1e-6);

        Vec3d vel = FxEmitterSpec.clampVelocity(new Vec3d(100.0, -50.0, Double.POSITIVE_INFINITY));
        assertEquals(4.0, vel.x(), 1e-9);
        assertEquals(-4.0, vel.y(), 1e-9);
        assertEquals(0.0, vel.z(), 1e-9);
    }

    @Test
    void colorDecodingAcceptsHexStringVectorAndNumber() {
        assertEquals(0xFF4500, FxEmitterSpec.decodeColor(WireValue.ofString("#FF4500"), 0));
        assertEquals(0x00FF80, FxEmitterSpec.decodeColor(WireValue.ofVector(0, 255, 128), 0));
        assertEquals(0x38BDF8, FxEmitterSpec.decodeColor(WireValue.ofNumber(0x38BDF8), 0));
    }
}
