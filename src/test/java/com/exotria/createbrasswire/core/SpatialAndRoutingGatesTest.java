package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.sable.SpaceTransform;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for Priority 1 3D/spatial & routing gates:
 * quat_angle_delta, vec_rotate_angles, quat_slerp, world_to_local,
 * local_to_world, mux8, and hold_value.
 */
class SpatialAndRoutingGatesTest {

    private static Map<String, WireValue> eval(
            String gateId,
            Map<String, WireValue> inputs,
            GateState state,
            long tick
    ) {
        WireGateOp op = GateRegistry.get(gateId);
        Map<String, WireValue> out = new LinkedHashMap<>();
        WireEvaluationContext wireCtx = new WireEvaluationContext() {
            @Override
            public long currentTick() {
                return tick;
            }

            @Override
            public WireValue getInput(String inputPortId) {
                if (inputs.containsKey(inputPortId)) {
                    return inputs.get(inputPortId);
                }
                for (PortSpec spec : op.ports()) {
                    if (spec.id().equals(inputPortId)) {
                        return spec.defaultValue();
                    }
                }
                return WireValue.ZERO;
            }

            @Override
            public boolean isConnected(String inputPortId) {
                return inputs.containsKey(inputPortId);
            }

            @Override
            public boolean isSourceUnloaded(String inputPortId) {
                return false;
            }

            @Override
            public void requestNextTick() {}
        };
        op.evaluate(new GateEvalContext(wireCtx, state, out, 200, 1024));
        return out;
    }

    @Test
    void eulerToQuatRoundTripMatchesOrientationMath() {
        OrientationMath.Quat q = OrientationMath.fromEuler(23.5, -135.0, 17.25);
        OrientationMath.EulerAngles roundTrip = q.toEuler();
        assertEquals(23.5, roundTrip.pitchDeg(), 1e-6);
        assertEquals(-135.0, roundTrip.yawDeg(), 1e-6);
        assertEquals(17.25, roundTrip.rollDeg(), 1e-6);
    }

    @Test
    void quatAngleDeltaTakesShortestArcAcross180SeamAndNearGimbalLock() {
        // Crossing +/-180 deg yaw seam: 170 -> -170 is +20 deg shortest arc (never -340!)
        Map<String, WireValue> seam = eval("quat_angle_delta", Map.of(
                "Pitch", WireValue.ofNumber(0.0),
                "Yaw", WireValue.ofNumber(170.0),
                "Roll", WireValue.ofNumber(0.0),
                "TargetPitch", WireValue.ofNumber(0.0),
                "TargetYaw", WireValue.ofNumber(-170.0),
                "TargetRoll", WireValue.ofNumber(0.0)
        ), new GateState(), 1);
        assertEquals(20.0, seam.get("YawErr").asNumber(), 1e-6);
        assertEquals(0.0, seam.get("PitchErr").asNumber(), 1e-6);
        assertEquals(0.0, seam.get("RollErr").asNumber(), 1e-6);
        assertEquals(20.0, seam.get("Angle").asNumber(), 1e-6);

        // Near vertical nose-down gimbal lock (Pitch=89 -> Pitch=90) stays smooth (1 deg total!)
        Map<String, WireValue> gimbal = eval("quat_angle_delta", Map.of(
                "Pitch", WireValue.ofNumber(89.0),
                "Yaw", WireValue.ofNumber(45.0),
                "Roll", WireValue.ofNumber(0.0),
                "TargetPitch", WireValue.ofNumber(90.0),
                "TargetYaw", WireValue.ofNumber(45.0),
                "TargetRoll", WireValue.ofNumber(0.0)
        ), new GateState(), 2);
        assertEquals(1.0, gimbal.get("Angle").asNumber(), 1e-6);
        assertEquals(1.0, gimbal.get("PitchErr").asNumber(), 1e-6);

        // Identical orientations produce zero error
        Map<String, WireValue> zero = eval("quat_angle_delta", Map.of(
                "Pitch", WireValue.ofNumber(15.0),
                "Yaw", WireValue.ofNumber(-60.0),
                "Roll", WireValue.ofNumber(30.0),
                "TargetPitch", WireValue.ofNumber(15.0),
                "TargetYaw", WireValue.ofNumber(-60.0),
                "TargetRoll", WireValue.ofNumber(30.0)
        ), new GateState(), 3);
        assertEquals(0.0, zero.get("Angle").asNumber(), 1e-6);
        assertEquals(Vec3d.ZERO, zero.get("LocalDelta").asVector());
    }

    @Test
    void vecRotateAnglesForwardAndInverseRoundTrip() {
        // Yaw +90 deg rotates local Forward (0, 0, 1) -> (+1, 0, 0)
        Vec3d rotated = eval("vec_rotate_angles", Map.of(
                "Vec", WireValue.ofVector(new Vec3d(0.0, 0.0, 1.0)),
                "Yaw", WireValue.ofNumber(90.0)
        ), new GateState(), 1).get("Out").asVector();
        assertEquals(1.0, rotated.x(), 1e-6);
        assertEquals(0.0, rotated.y(), 1e-6);
        assertEquals(0.0, rotated.z(), 1e-6);

        // Full arbitrary 3D rotation round-trips cleanly with Invert=1
        Vec3d original = new Vec3d(3.5, -2.0, 7.25);
        Vec3d fwd = eval("vec_rotate_angles", Map.of(
                "Vec", WireValue.ofVector(original),
                "Pitch", WireValue.ofNumber(35.0),
                "Yaw", WireValue.ofNumber(-112.0),
                "Roll", WireValue.ofNumber(48.0),
                "Invert", WireValue.ofNumber(0.0)
        ), new GateState(), 2).get("Out").asVector();
        Vec3d back = eval("vec_rotate_angles", Map.of(
                "Vec", WireValue.ofVector(fwd),
                "Pitch", WireValue.ofNumber(35.0),
                "Yaw", WireValue.ofNumber(-112.0),
                "Roll", WireValue.ofNumber(48.0),
                "Invert", WireValue.ofNumber(1.0)
        ), new GateState(), 3).get("Out").asVector();
        assertEquals(original.x(), back.x(), 1e-6);
        assertEquals(original.y(), back.y(), 1e-6);
        assertEquals(original.z(), back.z(), 1e-6);
    }

    @Test
    void quatSlerpInterpolatesShortestArcAcrossSeam() {
        // 170 -> -170 at T=0.5 must pass through +/-180 deg, NOT 0 deg!
        Map<String, WireValue> mid = eval("quat_slerp", Map.of(
                "YawA", WireValue.ofNumber(170.0),
                "YawB", WireValue.ofNumber(-170.0),
                "T", WireValue.ofNumber(0.5)
        ), new GateState(), 1);
        assertEquals(180.0, Math.abs(mid.get("Yaw").asNumber()), 1e-6);
        assertEquals(0.0, mid.get("Pitch").asNumber(), 1e-6);
        assertEquals(0.0, mid.get("Roll").asNumber(), 1e-6);

        // Clamps T outside [0, 1]
        Map<String, WireValue> clampedEnd = eval("quat_slerp", Map.of(
                "PitchA", WireValue.ofNumber(10.0),
                "PitchB", WireValue.ofNumber(50.0),
                "T", WireValue.ofNumber(2.5)
        ), new GateState(), 2);
        assertEquals(50.0, clampedEnd.get("Pitch").asNumber(), 1e-6);
    }

    @Test
    void worldToLocalAndLocalToWorldAreExactInversesAndMatchSpaceTransform() {
        Vec3d origin = new Vec3d(100.0, 64.0, -50.0);
        Vec3d worldTarget = new Vec3d(112.0, 70.0, -34.0);
        double pitch = -15.0, yaw = 72.0, roll = 22.0;

        Map<String, WireValue> toLocal = eval("world_to_local", Map.of(
                "TargetPos", WireValue.ofVector(worldTarget),
                "OriginPos", WireValue.ofVector(origin),
                "Pitch", WireValue.ofNumber(pitch),
                "Yaw", WireValue.ofNumber(yaw),
                "Roll", WireValue.ofNumber(roll)
        ), new GateState(), 1);
        Vec3d local = toLocal.get("Local").asVector();
        assertEquals(local.x(), toLocal.get("Right").asNumber(), 1e-9);
        assertEquals(local.y(), toLocal.get("Up").asNumber(), 1e-9);
        assertEquals(local.z(), toLocal.get("Forward").asNumber(), 1e-9);
        assertEquals(worldTarget.distanceTo(origin), toLocal.get("Distance").asNumber(), 1e-6);

        // Must agree identically with SpaceTransform
        OrientationMath.Quat q = OrientationMath.fromEuler(pitch, yaw, roll);
        SpaceTransform st = SpaceTransform.of(Vec3d.ZERO, origin, q.x(), q.y(), q.z(), q.w());
        Vec3d expectedLocal = st.worldPointToLocal(worldTarget);
        assertEquals(expectedLocal.x(), local.x(), 1e-6);
        assertEquals(expectedLocal.y(), local.y(), 1e-6);
        assertEquals(expectedLocal.z(), local.z(), 1e-6);

        // Round-trip back via local_to_world
        Map<String, WireValue> toWorld = eval("local_to_world", Map.of(
                "LocalPos", WireValue.ofVector(local),
                "OriginPos", WireValue.ofVector(origin),
                "Pitch", WireValue.ofNumber(pitch),
                "Yaw", WireValue.ofNumber(yaw),
                "Roll", WireValue.ofNumber(roll)
        ), new GateState(), 2);
        Vec3d recovered = toWorld.get("World").asVector();
        assertEquals(worldTarget.x(), recovered.x(), 1e-6);
        assertEquals(worldTarget.y(), recovered.y(), 1e-6);
        assertEquals(worldTarget.z(), recovered.z(), 1e-6);
    }

    @Test
    void mux8RoutesAnyValueTypesIncludingTargetRefAndClampsSelector() {
        TargetRef cam6 = new TargetRef(
                TargetRef.Kind.BLOCK, null,
                new com.exotria.createbrasswire.core.port.GridPos(10, 20, 30),
                "minecraft:overworld", "Cam6"
        );
        Map<String, WireValue> inputs = new LinkedHashMap<>();
        inputs.put("In0", WireValue.ofString("alpha"));
        inputs.put("In6", WireValue.ofTarget(cam6));
        inputs.put("In7", WireValue.ofVector(new Vec3d(7, 8, 9)));

        // Select TargetRef on channel 6
        inputs.put("Sel", WireValue.ofNumber(6));
        assertEquals(cam6, eval("mux8", inputs, new GateState(), 1).get("Out").asTarget());

        // Clamp negative selector to In0
        inputs.put("Sel", WireValue.ofNumber(-4));
        assertEquals("alpha", eval("mux8", inputs, new GateState(), 2).get("Out").asString());

        // Clamp high selector to In7
        inputs.put("Sel", WireValue.ofNumber(42));
        assertEquals(new Vec3d(7, 8, 9), eval("mux8", inputs, new GateState(), 3).get("Out").asVector());
    }

    @Test
    void holdValueSnapshotsOnRisingEdgeSupportsTrackModeAndResets() {
        GateState s = new GateState();
        // Live Track mode passes values through while Held=0
        Map<String, WireValue> t1 = eval("hold_value", Map.of(
                "Value", WireValue.ofNumber(120.5),
                "Track", WireValue.ofNumber(1.0)
        ), s, 1);
        assertEquals(120.5, t1.get("Out").asNumber(), 1e-9);
        assertFalse(t1.get("Held").asBoolean());

        // Rising Hold edge snapshots a Vec3d position and sets Held=1
        Vec3d waypoint = new Vec3d(50, 90, -25);
        Map<String, WireValue> t2 = eval("hold_value", Map.of(
                "Value", WireValue.ofVector(waypoint),
                "Hold", WireValue.ofNumber(1.0)
        ), s, 2);
        assertEquals(waypoint, t2.get("Out").asVector());
        assertTrue(t2.get("Held").asBoolean());

        // Even if Hold stays high and Value changes, held snapshot remains locked (edge-triggered!)
        Map<String, WireValue> t3 = eval("hold_value", Map.of(
                "Value", WireValue.ofVector(new Vec3d(999, 999, 999)),
                "Hold", WireValue.ofNumber(1.0)
        ), s, 3);
        assertEquals(waypoint, t3.get("Out").asVector());
        assertTrue(t3.get("Held").asBoolean());

        // Reset clears snapshot and Held flag
        Map<String, WireValue> t4 = eval("hold_value", Map.of(
                "Value", WireValue.ofNumber(500.0),
                "Reset", WireValue.ofNumber(1.0)
        ), s, 4);
        assertEquals(WireValue.ZERO, t4.get("Out"));
        assertFalse(t4.get("Held").asBoolean());
    }
}
