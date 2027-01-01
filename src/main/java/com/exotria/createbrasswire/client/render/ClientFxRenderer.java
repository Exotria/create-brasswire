package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.fx.IFxEmitterHost;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode;
import com.exotria.createbrasswire.core.fx.FxGeometry;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * World-stage renderer for FX Emitter {@code Trail} ribbons and {@code Tesla Arc} electric bolts.
 *
 * <p>Uses standard Minecraft {@link RenderType#lightning()} on
 * {@link RenderLevelStageEvent.Stage#AFTER_TRANSLUCENT_BLOCKS} for Vanilla, Sodium/Embeddium,
 * Iris, and Flywheel compatibility with zero frustum pop-out, Sable sublevel projection, and
 * strict per-frame distance + count budgets.
 */
public final class ClientFxRenderer {

    private static final int MAX_FX_EFFECTS_PER_FRAME = 64;
    private static final Map<Long, FxGeometry.TrailBuffer> ACTIVE_TRAILS = new HashMap<>();

    private ClientFxRenderer() {}

    /**
     * Clears all client-side ribbon buffers on world/level unload (prevents ghost trails across reloads).
     */
    public static void clear() {
        ACTIVE_TRAILS.clear();
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }

        double renderDist = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.fxRenderDistance.get() : 48.0;
        double renderDistSq = renderDist * renderDist;
        double maxRadius = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.fxMaxEffectRadius.get() : 32.0;

        Vec3 camPos = event.getCamera().getPosition();
        long nowMs = System.currentTimeMillis();
        long arcSlice = nowMs / 50L; // Crisp 20 Hz crackle cadence

        Set<Long> seenTrailKeys = new HashSet<>();
        int renderedEffects = 0;

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lightningConsumer = null;
        boolean pushedPose = false;

        for (BlockPos pos : ClientWireRegistry.getNodesNearGlobal(level, camPos, renderDist + 2.0)) {
            if (renderedEffects >= MAX_FX_EFFECTS_PER_FRAME) {
                break;
            }
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof IFxEmitterHost fxHost) || !fxHost.hasAnyFxEmitter()) {
                continue;
            }
            Vec3 blockGlobal = SableHelper.projectToGlobal(level, Vec3.atCenterOf(pos));
            if (camPos.distanceToSqr(blockGlobal) > renderDistSq) {
                continue;
            }

            BlockState state = fxHost.getBlockState();
            for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
                if (renderedEffects >= MAX_FX_EFFECTS_PER_FRAME) {
                    break;
                }
                IFxEmitterHost.SlotView slot = fxHost.getFxSlotView(s);
                if (slot == null || !slot.isOccupied()) {
                    continue;
                }
                FxMode mode = slot.getMode();
                if (mode != FxMode.TRAIL && mode != FxMode.TESLA_ARC) {
                    continue;
                }
                long key = (pos.asLong() * 31L) ^ s;

                if (mode == FxMode.TRAIL) {
                    FxGeometry.TrailBuffer trail = ACTIVE_TRAILS.get(key);
                    if (slot.isActive()) {
                        if (trail == null) {
                            trail = new FxGeometry.TrailBuffer();
                            ACTIVE_TRAILS.put(key, trail);
                        }
                        Vec3 samplePt = resolveTrailPoint(level, pos, state, s, slot, maxRadius);
                        if (!mc.isPaused()) {
                            trail.record(new Vec3d(samplePt.x, samplePt.y, samplePt.z), nowMs, FxGeometry.DEFAULT_MIN_STEP_DIST);
                        }
                    }
                    if (trail != null) {
                        trail.prune(nowMs, slot.getLiveLifetimeSec());
                        if (trail.size() >= 2) {
                            seenTrailKeys.add(key);
                            if (!pushedPose) {
                                poseStack.pushPose();
                                poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
                                pushedPose = true;
                            }
                            if (lightningConsumer == null) {
                                lightningConsumer = buffers.getBuffer(RenderType.lightning());
                            }
                            drawTrailRibbon(
                                    lightningConsumer, poseStack.last(), camPos, trail.snapshot(), nowMs,
                                    slot.getLiveLifetimeSec(), slot.getLiveWidth(), slot.getLiveColorRgb()
                            );
                            renderedEffects++;
                        } else if (!slot.isActive() && trail.isEmpty()) {
                            ACTIVE_TRAILS.remove(key);
                        } else {
                            seenTrailKeys.add(key);
                        }
                    }
                } else if (slot.isActive()) {
                    // TESLA_ARC mode
                    Vec3 start = resolveArcStart(level, pos, state, s, slot, maxRadius);
                    Vec3 end = resolveArcEnd(level, start, slot, maxRadius);
                    if (start.distanceToSqr(end) > 1e-4) {
                        if (!pushedPose) {
                            poseStack.pushPose();
                            poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
                            pushedPose = true;
                        }
                        if (lightningConsumer == null) {
                            lightningConsumer = buffers.getBuffer(RenderType.lightning());
                        }
                        drawTeslaArcs(
                                lightningConsumer, poseStack.last(), camPos,
                                new Vec3d(start.x, start.y, start.z),
                                new Vec3d(end.x, end.y, end.z),
                                slot.getLiveColorRgb(),
                                slot.getLiveIntensity(),
                                key ^ (arcSlice * 0x9E3779B97F4A7C15L)
                        );
                        renderedEffects++;
                    }
                }
            }
        }

        // Prune orphaned trails whose emitter blocks unloaded or switched modes
        if (!ACTIVE_TRAILS.isEmpty()) {
            ACTIVE_TRAILS.keySet().removeIf(k -> !seenTrailKeys.contains(k));
        }

        if (lightningConsumer != null) {
            buffers.endBatch(RenderType.lightning());
        }
        if (pushedPose) {
            poseStack.popPose();
        }
    }

    private static Vec3 resolveTrailPoint(
            ClientLevel level,
            BlockPos pos,
            BlockState state,
            int slotIndex,
            IFxEmitterHost.SlotView slot,
            double maxRadius
    ) {
        Vec3 chipGlobal = SableHelper.projectToGlobal(
                level,
                Vec3.atLowerCornerOf(pos).add(ChipGridGeometry.getSlotAnchorLocal(state, slotIndex))
        );
        TargetRef target = slot.getLiveTarget();
        if (target != null && target.isValid()) {
            Vec3 resolved = ClientFxParticleEngine.resolveClientTargetPos(level, target);
            if (resolved != null) {
                Vec3d clamped = FxEmitterSpec.clampPointWithinRadius(
                        new Vec3d(chipGlobal.x, chipGlobal.y, chipGlobal.z),
                        new Vec3d(resolved.x, resolved.y, resolved.z),
                        maxRadius
                );
                return new Vec3(clamped.x(), clamped.y(), clamped.z());
            }
        }
        return chipGlobal;
    }

    private static Vec3 resolveArcStart(
            ClientLevel level,
            BlockPos pos,
            BlockState state,
            int slotIndex,
            IFxEmitterHost.SlotView slot,
            double maxRadius
    ) {
        Vec3 chipGlobal = SableHelper.projectToGlobal(
                level,
                Vec3.atLowerCornerOf(pos).add(ChipGridGeometry.getSlotAnchorLocal(state, slotIndex))
        );
        if (slot.hasCustomStart()) {
            Vec3d clamped = FxEmitterSpec.clampPointWithinRadius(
                    new Vec3d(chipGlobal.x, chipGlobal.y, chipGlobal.z),
                    slot.getLiveStartPos(),
                    maxRadius
            );
            return new Vec3(clamped.x(), clamped.y(), clamped.z());
        }
        return chipGlobal;
    }

    private static Vec3 resolveArcEnd(
            ClientLevel level,
            Vec3 startGlobal,
            IFxEmitterHost.SlotView slot,
            double maxRadius
    ) {
        Vec3d originRef = new Vec3d(startGlobal.x, startGlobal.y, startGlobal.z);
        TargetRef target = slot.getLiveTarget();
        if (target != null && target.isValid()) {
            Vec3 resolved = ClientFxParticleEngine.resolveClientTargetPos(level, target);
            if (resolved != null) {
                Vec3d clamped = FxEmitterSpec.clampPointWithinRadius(
                        originRef, new Vec3d(resolved.x, resolved.y, resolved.z), maxRadius);
                return new Vec3(clamped.x(), clamped.y(), clamped.z());
            }
        }
        if (slot.hasCustomEnd()) {
            Vec3d clamped = FxEmitterSpec.clampPointWithinRadius(originRef, slot.getLiveEndPos(), maxRadius);
            return new Vec3(clamped.x(), clamped.y(), clamped.z());
        }
        // Safe visual default if EndPos/Target aren't wired yet: crisp 2-block vertical discharge
        return startGlobal.add(0.0, 2.0, 0.0);
    }

    private static void drawTrailRibbon(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 camPos,
            List<FxGeometry.TrailSample> samples,
            long nowMs,
            double lifetimeSec,
            double width,
            int rgb
    ) {
        double maxAgeMs = Math.max(50.0, lifetimeSec * 1000.0);
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        float coreR = Math.min(1.0f, r * 0.45f + 0.55f);
        float coreG = Math.min(1.0f, g * 0.45f + 0.55f);
        float coreB = Math.min(1.0f, b * 0.45f + 0.55f);

        for (int i = 0; i < samples.size() - 1; i++) {
            FxGeometry.TrailSample s0 = samples.get(i);
            FxGeometry.TrailSample s1 = samples.get(i + 1);

            float life0 = (float) Math.max(0.0, Math.min(1.0, 1.0 - (nowMs - s0.timeMs()) / maxAgeMs));
            float life1 = (float) Math.max(0.0, Math.min(1.0, 1.0 - (nowMs - s1.timeMs()) / maxAgeMs));
            if (life0 <= 0.01f && life1 <= 0.01f) {
                continue;
            }

            Vec3 p0 = new Vec3(s0.pos().x(), s0.pos().y(), s0.pos().z());
            Vec3 p1 = new Vec3(s1.pos().x(), s1.pos().y(), s1.pos().z());

            // Outer translucent colored ribbon
            double hw0 = width * 0.5 * life0;
            double hw1 = width * 0.5 * life1;
            emitBillboardSegment(consumer, pose, camPos, p0, p1, hw0, hw1, r, g, b, 0.55f * life0, 0.55f * life1);

            // Bright hot inner core
            emitBillboardSegment(consumer, pose, camPos, p0, p1, hw0 * 0.42, hw1 * 0.42, coreR, coreG, coreB, 0.85f * life0, 0.85f * life1);
        }
    }

    private static void drawTeslaArcs(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 camPos,
            Vec3d start,
            Vec3d end,
            int rgb,
            double intensity,
            long baseSeed
    ) {
        int bolts = FxGeometry.boltCountForIntensity(intensity);
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        float coreR = Math.min(1.0f, r * 0.3f + 0.7f);
        float coreG = Math.min(1.0f, g * 0.3f + 0.7f);
        float coreB = Math.min(1.0f, b * 0.3f + 0.7f);

        for (int k = 0; k < bolts; k++) {
            double strandScale = (k == 0) ? 1.0 : 0.65;
            List<Vec3d> pts = FxGeometry.generateTeslaArc(start, end, intensity * (k == 0 ? 1.0 : 1.35), baseSeed + k * 7919L);
            double outerHalfW = (0.048 + 0.012 * intensity) * strandScale;
            double coreHalfW = outerHalfW * 0.38;

            for (int i = 0; i < pts.size() - 1; i++) {
                Vec3 p0 = new Vec3(pts.get(i).x(), pts.get(i).y(), pts.get(i).z());
                Vec3 p1 = new Vec3(pts.get(i + 1).x(), pts.get(i + 1).y(), pts.get(i + 1).z());
                emitBillboardSegment(consumer, pose, camPos, p0, p1, outerHalfW, outerHalfW, r, g, b, (float) (0.50 * strandScale), (float) (0.50 * strandScale));
                emitBillboardSegment(consumer, pose, camPos, p0, p1, coreHalfW, coreHalfW, coreR, coreG, coreB, (float) (0.92 * strandScale), (float) (0.92 * strandScale));
            }
        }
    }

    private static void emitBillboardSegment(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 camPos,
            Vec3 p0,
            Vec3 p1,
            double halfW0,
            double halfW1,
            float r,
            float g,
            float b,
            float a0,
            float a1
    ) {
        Vec3 dir = p1.subtract(p0);
        if (dir.lengthSqr() < 1e-8) {
            return;
        }
        Vec3 mid = p0.add(p1).scale(0.5);
        Vec3 toCam = camPos.subtract(mid);
        Vec3 side = dir.cross(toCam);
        if (side.lengthSqr() < 1e-8) {
            side = new Vec3(0, 1, 0);
        } else {
            side = side.normalize();
        }

        Vec3 off0 = side.scale(halfW0);
        Vec3 off1 = side.scale(halfW1);

        Vec3 v0 = p0.subtract(off0);
        Vec3 v1 = p0.add(off0);
        Vec3 v2 = p1.add(off1);
        Vec3 v3 = p1.subtract(off1);

        // RenderType.lightning() uses POSITION_COLOR (no lightmap/normal required)
        consumer.addVertex(pose, (float) v0.x, (float) v0.y, (float) v0.z).setColor(r, g, b, a0);
        consumer.addVertex(pose, (float) v1.x, (float) v1.y, (float) v1.z).setColor(r, g, b, a0);
        consumer.addVertex(pose, (float) v2.x, (float) v2.y, (float) v2.z).setColor(r, g, b, a1);
        consumer.addVertex(pose, (float) v3.x, (float) v3.y, (float) v3.z).setColor(r, g, b, a1);
    }
}
