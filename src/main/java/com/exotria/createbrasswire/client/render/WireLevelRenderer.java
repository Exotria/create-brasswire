package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.world.PosUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.equipment.goggles.GogglesItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Level-pass 3D wire and cable-routing renderer supporting custom thickness, configurable sag/tautness,
 * per-wire invisibility (visible as faint guides with Toolgun or Engineer's Goggles), custom endpoint
 * attachment anchors, up to 16 block-pinned cable waypoints, Sable sublevel projection, and a live
 * routing preview cable while linking with the Brass Toolgun.
 */
public final class WireLevelRenderer {

    private record RenderEdge(
            List<Vec3> points,
            double camDistSqr,
            double spanLength,
            int colorRgb,
            float thickness,
            float sag,
            boolean stubOnly,
            boolean sameBlockJumper,
            boolean invisibleGuide,
            boolean animateFlow,
            int packedLight,
            Vec3 recvNormalGlobal,
            Vec3 srcNormalGlobal
    ) {}

    private WireLevelRenderer() {}

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Player player = mc.player;
        if (level == null || player == null) {
            return;
        }

        BrasswireConfig.WireVisibilityMode mode = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.wireVisibilityMode.get()
                : BrasswireConfig.WireVisibilityMode.NORMAL;

        ItemStack heldTool = findHeldTool(player);
        boolean holdingTool = !heldTool.isEmpty();
        boolean wearingGoggles = GogglesItem.isWearingGoggles(player);
        boolean canSeeInvisible = holdingTool || wearingGoggles;

        PendingWireSelection pending = holdingTool ? heldTool.get(ModDataComponents.PENDING_WIRE.get()) : null;
        long animTimeMs = net.minecraft.Util.getMillis();

        boolean skipStaticWires = mode == BrasswireConfig.WireVisibilityMode.HIDDEN
                || (mode == BrasswireConfig.WireVisibilityMode.TOOL_ONLY && !holdingTool);

        double fadeStart = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.wireFadeStart.get() : 24.0;
        double cutoff = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.wireVisualCutoff.get() : 32.0;
        int frameCap = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.maxRenderedWiresPerFrame.get() : 512;

        Vec3 camPos = event.getCamera().getPosition();
        List<RenderEdge> edges = new ArrayList<>();

        // Resolve hovered chip for subtle Signal Beads flow animation (defaults ON in Toolgun settings)
        com.exotria.createbrasswire.core.port.NodeAddr hoverFocusAddr = null;
        if (holdingTool
                && WiringToolItem.getSettings(heldTool).hoverFlowAnimation()
                && mc.hitResult instanceof BlockHitResult hoverBhr
                && hoverBhr.getType() == HitResult.Type.BLOCK) {
            IWireNode hoverCap = BrasswireCapabilities.resolveAnySide(level, hoverBhr.getBlockPos(), hoverBhr.getDirection());
            if (hoverCap != null) {
                int hoverSlot = hoverCap.resolveHitSlot(
                        level.getBlockState(hoverBhr.getBlockPos()), level, hoverBhr.getBlockPos(), hoverBhr.getLocation());
                if (hoverCap.isSlotOccupied(hoverSlot) && hoverCap.getNodeForSlot(hoverSlot) != null) {
                    hoverFocusAddr = com.exotria.createbrasswire.core.port.NodeAddr.of(
                            PosUtil.toGrid(hoverBhr.getBlockPos()), hoverSlot);
                }
            }
        }

        // Client-side Upstream (Cyan) / Downstream (Emerald) Chain Highlight when sneaking in Trace mode
        boolean chainActive = false;
        java.util.Set<com.exotria.createbrasswire.core.port.NodeAddr> upstreamChain = null;
        java.util.Set<com.exotria.createbrasswire.core.port.NodeAddr> downstreamChain = null;
        if (holdingTool
                && WiringToolItem.getMode(heldTool) == com.exotria.createbrasswire.core.tool.ToolgunMode.UTILITY
                && WiringToolItem.getSettings(heldTool).utilitySubMode()
                        == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.TRACE
                && (player.isShiftKeyDown() || mc.options.keyShift.isDown())
                && mc.hitResult instanceof BlockHitResult aimBhr
                && aimBhr.getType() == HitResult.Type.BLOCK) {
            IWireNode aimCap = BrasswireCapabilities.resolveAnySide(level, aimBhr.getBlockPos(), aimBhr.getDirection());
            if (aimCap != null) {
                int aimSlot = aimCap.resolveHitSlot(
                        level.getBlockState(aimBhr.getBlockPos()), level, aimBhr.getBlockPos(), aimBhr.getLocation());
                if (aimCap.isSlotOccupied(aimSlot)) {
                    com.exotria.createbrasswire.core.port.NodeAddr focus =
                            com.exotria.createbrasswire.core.port.NodeAddr.of(PosUtil.toGrid(aimBhr.getBlockPos()), aimSlot);
                    java.util.Set<com.exotria.createbrasswire.core.port.NodeAddr>[] chains =
                            computeClientSignalChains(level, focus);
                    upstreamChain = chains[0];
                    downstreamChain = chains[1];
                    chainActive = true;
                }
            }
        }

        if (!skipStaticWires) {
            double maxLocalLen = BrasswireConfig.SERVER_SPEC.isLoaded()
                    ? BrasswireConfig.SERVER.maxLocalWireLength.get()
                    : com.exotria.createbrasswire.core.graph.WireGraphConfig.DEFAULT_MAX_LOCAL_WIRE_LENGTH;
            List<BlockPos> nodes = ClientWireRegistry.getNodesNearGlobal(level, camPos, cutoff + Math.max(cutoff, maxLocalLen) + 4.0);
            for (BlockPos receiverPos : nodes) {
                if (!level.isLoaded(receiverPos)) {
                    continue;
                }
                IWireNode cap = BrasswireCapabilities.resolveAnySide(level, receiverPos, null);
                if (cap == null) {
                    continue;
                }
                GridPos recvGrid = PosUtil.toGrid(receiverPos);
                int slotCount = cap.getSlotCount();
                net.minecraft.world.level.block.state.BlockState recvState = level.getBlockState(receiverPos);
                int packedLight = sampleSoftLight(level, receiverPos);

                for (int recvSlot = 0; recvSlot < slotCount; recvSlot++) {
                    if (!cap.isSlotOccupied(recvSlot)) {
                        continue;
                    }
                    WireNode recvNode = cap.getNodeForSlot(recvSlot);
                    if (recvNode == null || recvNode.getInputConnections().isEmpty()) {
                        continue;
                    }
                    Vec3 defaultRecvWorld = cap.getWireAnchorWorld(receiverPos, recvSlot);
                    com.exotria.createbrasswire.core.port.NodeAddr recvAddr =
                            (chainActive || hoverFocusAddr != null)
                                    ? com.exotria.createbrasswire.core.port.NodeAddr.of(recvGrid, recvSlot)
                                    : null;

                    for (WireConnection conn : recvNode.getInputConnections().values()) {
                        if (conn.invisible() && !canSeeInvisible) {
                            continue;
                        }
                        BlockPos srcPos = PosUtil.toBlock(conn.resolveSourcePos(recvGrid));
                        if (!level.isLoaded(srcPos)) {
                            continue;
                        }

                        Vec3 recvLocalWorld = conn.receiverAnchor() != null
                                ? anchorToWorld(receiverPos, conn.receiverAnchor())
                                : defaultRecvWorld;
                        Vec3 endGlobal = SableHelper.projectToGlobal(level, recvLocalWorld);

                        Vec3 srcLocalWorld;
                        if (conn.sourceAnchor() != null) {
                            srcLocalWorld = anchorToWorld(srcPos, conn.sourceAnchor());
                        } else {
                            IWireNode srcCap = BrasswireCapabilities.resolveAnySide(level, srcPos, null);
                            srcLocalWorld = srcCap != null
                                    ? srcCap.getWireAnchorWorld(srcPos, conn.sourceSlot())
                                    : Vec3.atCenterOf(srcPos);
                        }
                        Vec3 startGlobal = SableHelper.projectToGlobal(level, srcLocalWorld);

                        double span = startGlobal.distanceTo(endGlobal);
                        boolean overstretched = conn.linkMode() == com.exotria.createbrasswire.core.port.WireLinkMode.LOCAL_RELATIVE
                                && conn.isOverstretched(recvGrid, maxLocalLen);
                        int wireColor = overstretched ? 0xEF4444 : conn.colorRgb();
                        float wireThickness = conn.thickness();
                        float wireSag = overstretched ? 0.0f : conn.sag();
                        com.exotria.createbrasswire.core.port.NodeAddr srcAddr =
                                ((chainActive || hoverFocusAddr != null) && !overstretched)
                                        ? conn.resolveSourceAddr(recvGrid)
                                        : null;
                        boolean animateFlow = hoverFocusAddr != null && !overstretched
                                && (hoverFocusAddr.equals(recvAddr) || hoverFocusAddr.equals(srcAddr));

                        if (chainActive && !overstretched) {
                            boolean isUp = upstreamChain.contains(recvAddr) && upstreamChain.contains(srcAddr);
                            boolean isDown = downstreamChain.contains(recvAddr) && downstreamChain.contains(srcAddr);
                            if (isUp) {
                                wireColor = 0x38BDF8; // Bright Cyan: upstream feeding signal
                                wireThickness = Math.max(2.4f, wireThickness);
                            } else if (isDown) {
                                wireColor = 0x22C55E; // Bright Emerald: downstream consumers
                                wireThickness = Math.max(2.4f, wireThickness);
                            } else {
                                wireColor = 0x334155; // Dim unrelated cables
                            }
                        }

                        Vec3 mid = startGlobal.add(endGlobal).scale(0.5);
                        double camDistSqr = Math.min(camPos.distanceToSqr(mid),
                                Math.min(camPos.distanceToSqr(endGlobal), camPos.distanceToSqr(startGlobal)));

                        boolean pastCutoff = (!overstretched && span > cutoff) || camDistSqr > cutoff * cutoff;
                        if (pastCutoff) {
                            if (holdingTool && camPos.distanceToSqr(endGlobal) <= cutoff * cutoff) {
                                edges.add(new RenderEdge(
                                        List.of(endGlobal, startGlobal),
                                        camPos.distanceToSqr(endGlobal),
                                        span,
                                        wireColor,
                                        wireThickness,
                                        wireSag,
                                        true,
                                        false,
                                        conn.invisible(),
                                        false,
                                        packedLight,
                                        null,
                                        null
                                ));
                            }
                            continue;
                        }

                        List<Vec3> polyline = buildPolylineGlobal(level, receiverPos, endGlobal, startGlobal, conn.waypoints());
                        boolean stubOnly = (mode == BrasswireConfig.WireVisibilityMode.STUBS_ONLY);
                        boolean floorJumper = srcPos.equals(receiverPos)
                                && conn.waypoints().isEmpty()
                                && recvState.hasProperty(AbstractWireBlock.FACE)
                                && recvState.getValue(AbstractWireBlock.FACE) == net.minecraft.world.level.block.state.properties.AttachFace.FLOOR;
                        Vec3 recvNormalGlobal = null;
                        Vec3 srcNormalGlobal = null;
                        if (!floorJumper && !stubOnly && !conn.invisible()) {
                            if (conn.receiverAnchor() != null) {
                                Vec3d rn = com.exotria.createbrasswire.content.foreign.VoxelShapeSmartAnchor
                                        .inferNormalForBlock(level, receiverPos, conn.receiverAnchor());
                                if (rn != null) {
                                    recvNormalGlobal = projectNormalToGlobal(level, receiverPos, rn);
                                }
                            }
                            if (conn.sourceAnchor() != null) {
                                Vec3d sn = com.exotria.createbrasswire.content.foreign.VoxelShapeSmartAnchor
                                        .inferNormalForBlock(level, srcPos, conn.sourceAnchor());
                                if (sn != null) {
                                    srcNormalGlobal = projectNormalToGlobal(level, srcPos, sn);
                                }
                            }
                        }
                        edges.add(new RenderEdge(
                                polyline,
                                camDistSqr,
                                span,
                                wireColor,
                                wireThickness,
                                wireSag,
                                stubOnly,
                                floorJumper,
                                conn.invisible(),
                                animateFlow,
                                packedLight,
                                recvNormalGlobal,
                                srcNormalGlobal
                        ));
                    }
                }
            }
        }

        com.exotria.createbrasswire.client.ClientTraceState.WorldPing activePing =
                com.exotria.createbrasswire.client.ClientTraceState.getActivePing();
        com.exotria.createbrasswire.client.ClientTraceState.MassOverlay activeMass =
                com.exotria.createbrasswire.client.ClientTraceState.getActiveMassOverlay();
        com.exotria.createbrasswire.content.tool.RulerMeasureData activeRuler = null;
        if (holdingTool && WiringToolItem.getMode(heldTool) == com.exotria.createbrasswire.core.tool.ToolgunMode.UTILITY
                && WiringToolItem.getSettings(heldTool).utilitySubMode()
                        == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.RULER) {
            var r = heldTool.get(ModDataComponents.RULER_STATE.get());
            if (r != null && r.hasPointA() && level.dimension().location().toString().equals(r.dimensionId())) {
                activeRuler = r;
            }
        }

        if (edges.isEmpty() && pending == null && activePing == null && activeMass == null && activeRuler == null) {
            return;
        }
        if (edges.size() > frameCap) {
            edges.sort(Comparator.comparingDouble(RenderEdge::camDistSqr));
            edges = edges.subList(0, frameCap);
        }

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        PoseStack.Pose pose = poseStack.last();

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        // Pass 1: all visible 3D cable tubes + live preview tube/pins in one batched draw call
        VertexConsumer quadConsumer = null;
        for (RenderEdge edge : edges) {
            if (edge.stubOnly || edge.invisibleGuide) {
                continue;
            }
            float alpha = computeAlpha(Math.max(Math.sqrt(edge.camDistSqr), edge.spanLength), fadeStart, cutoff);
            if (alpha > 0.02f) {
                if (quadConsumer == null) {
                    quadConsumer = buffers.getBuffer(RenderType.textBackground());
                }
                List<Vec3> renderPts = (edge.recvNormalGlobal != null || edge.srcNormalGlobal != null)
                        ? drawTerminalLugsAndBuildTrimmedPolyline(
                                quadConsumer, pose, edge.points,
                                edge.recvNormalGlobal, edge.srcNormalGlobal,
                                edge.colorRgb, alpha, edge.thickness, edge.packedLight)
                        : edge.points;
                drawPolylineTube(quadConsumer, pose, renderPts, edge.colorRgb, alpha,
                        edge.thickness, edge.sag, edge.camDistSqr, edge.sameBlockJumper, edge.packedLight);
                if (edge.animateFlow) {
                    drawFlowBeadsTube(quadConsumer, pose, edge.points, edge.colorRgb, alpha,
                            edge.thickness, edge.sag, edge.camDistSqr, edge.sameBlockJumper, edge.packedLight, animTimeMs);
                }
            }
        }
        List<Vec3> previewPts = null;
        WiringToolSettings previewSettings = null;
        int previewRgb = 0xFBBF24;
        if (pending != null && level.dimension().location().toString().equals(pending.dimensionId())) {
            previewSettings = WiringToolItem.getSettings(heldTool);
            previewPts = computePendingPreviewPoints(mc, level, player, pending, previewSettings);
            if (previewPts != null) {
                previewRgb = previewSettings.customColor() ? previewSettings.colorRgb() : 0xFBBF24;
                if (!previewSettings.invisible()) {
                    if (quadConsumer == null) {
                        quadConsumer = buffers.getBuffer(RenderType.textBackground());
                    }
                    drawPolylineTube(quadConsumer, pose, previewPts, previewRgb, 0.78f,
                            previewSettings.thickness(), previewSettings.sag(), 16.0, false, LightTexture.FULL_BRIGHT);
                }
                if (!pending.waypoints().isEmpty() && previewSettings.invisible()) {
                    if (quadConsumer == null) {
                        quadConsumer = buffers.getBuffer(RenderType.textBackground());
                    }
                    for (int i = 1; i < previewPts.size() - 1; i++) {
                        drawWaypointPin(quadConsumer, pose, previewPts.get(i), 0xF59E0B, LightTexture.FULL_BRIGHT);
                    }
                }
            }
        }
        if (quadConsumer != null) {
            buffers.endBatch(RenderType.textBackground());
        }

        // Pass 2: all stubs, invisible-wire tool/goggles guides, and invisible preview lines
        VertexConsumer lineConsumer = null;
        for (RenderEdge edge : edges) {
            if (!edge.stubOnly && !edge.invisibleGuide) {
                continue;
            }
            float alpha = computeAlpha(Math.max(Math.sqrt(edge.camDistSqr), edge.spanLength), fadeStart, cutoff);
            if (edge.stubOnly) {
                if (lineConsumer == null) {
                    lineConsumer = buffers.getBuffer(RenderType.lines());
                }
                Vec3 a = edge.points.get(0);
                Vec3 b = edge.points.get(Math.min(1, edge.points.size() - 1));
                drawStub(lineConsumer, pose, a, b, edge.colorRgb, edge.invisibleGuide ? 0.45f : 0.85f);
            } else if (alpha > 0.02f) {
                if (lineConsumer == null) {
                    lineConsumer = buffers.getBuffer(RenderType.lines());
                }
                drawPolylineLines(lineConsumer, pose, edge.points, edge.colorRgb, alpha * 0.48f,
                        edge.sag, edge.camDistSqr, edge.sameBlockJumper);
                if (edge.animateFlow) {
                    drawFlowBeadsLines(lineConsumer, pose, edge.points, edge.colorRgb,
                            Math.min(1.0f, alpha * 0.95f), edge.sag, edge.camDistSqr, edge.sameBlockJumper, animTimeMs);
                }
            }
        }
        if (previewPts != null && previewSettings != null && previewSettings.invisible()) {
            if (lineConsumer == null) {
                lineConsumer = buffers.getBuffer(RenderType.lines());
            }
            drawPolylineLines(lineConsumer, pose, previewPts, previewRgb, 0.72f, previewSettings.sag(), 16.0, false);
        }
        if (lineConsumer != null) {
            buffers.endBatch(RenderType.lines());
        }

        // Pass 3: Through-walls Trace Ping beacon, X-Ray Concealed-Wire Trace (Precision Lens), 3D Ruler beam, and RGB CoM crosshair
        boolean xrayConcealed = holdingTool
                && WiringToolItem.hasPrecisionLens(heldTool)
                && WiringToolItem.getSettings(heldTool).xrayConcealedWires();
        if (xrayConcealed && !edges.isEmpty()) {
            VertexConsumer xrayConsumer = null;
            for (RenderEdge edge : edges) {
                if (!edge.invisibleGuide || edge.stubOnly) {
                    continue;
                }
                float alpha = computeAlpha(Math.max(Math.sqrt(edge.camDistSqr), edge.spanLength), fadeStart, cutoff);
                if (alpha > 0.02f) {
                    if (xrayConsumer == null) {
                        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
                        xrayConsumer = buffers.getBuffer(RenderType.lines());
                    }
                    drawPolylineLines(xrayConsumer, pose, edge.points, edge.colorRgb, alpha * 0.62f,
                            edge.sag, edge.camDistSqr, edge.sameBlockJumper);
                }
            }
            if (xrayConsumer != null) {
                buffers.endBatch(RenderType.lines());
                com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
            }
        }
        if (activePing != null) {
            renderWorldPing(poseStack, buffers, level, activePing);
        }
        if (activeRuler != null) {
            renderRulerOverlay(poseStack, buffers, mc, level, activeRuler);
        }
        if (activeMass != null) {
            renderMassCenterOverlay(poseStack, buffers, activeMass);
        }
        poseStack.popPose();
    }

    private static void renderRulerOverlay(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            Minecraft mc,
            ClientLevel level,
            com.exotria.createbrasswire.content.tool.RulerMeasureData ruler
    ) {
        Vec3 ptA = new Vec3(ruler.pointA().x(), ruler.pointA().y(), ruler.pointA().z());
        Vec3 ptB = null;
        if (ruler.hasPointB()) {
            ptB = new Vec3(ruler.pointB().x(), ruler.pointB().y(), ruler.pointB().z());
        } else if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            ptB = SableHelper.projectToGlobal(level, bhr.getLocation());
        }

        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();

        double pin = 0.08;
        LevelRenderer.renderLineBox(poseStack, vc,
                ptA.x - pin, ptA.y - pin, ptA.z - pin,
                ptA.x + pin, ptA.y + pin, ptA.z + pin,
                0.98f, 0.75f, 0.14f, 0.95f);

        if (ptB != null) {
            LevelRenderer.renderLineBox(poseStack, vc,
                    ptB.x - pin, ptB.y - pin, ptB.z - pin,
                    ptB.x + pin, ptB.y + pin, ptB.z + pin,
                    0.22f, 0.74f, 0.97f, 0.95f);
            emitColoredLine(vc, pose, ptA, ptB, 0.22f, 0.74f, 0.97f, 0.95f);
        }

        buffers.endBatch(RenderType.lines());
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    private static void renderMassCenterOverlay(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            com.exotria.createbrasswire.client.ClientTraceState.MassOverlay mass
    ) {
        Vec3 c = new Vec3(mass.comWorld().x(), mass.comWorld().y(), mass.comWorld().z());
        long now = net.minecraft.Util.getMillis();
        float pulse = 0.75f + 0.25f * (float) Math.sin((now - mass.startMs()) * 0.009);
        double arm = mass.isSubLevel() ? 1.15 : 0.75;
        double core = 0.14 + 0.03 * pulse;

        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();

        // Subtle bounding-box frame for inspected Sable sublevels
        if (mass.isSubLevel()) {
            LevelRenderer.renderLineBox(poseStack, vc,
                    mass.boundsMin().x(), mass.boundsMin().y(), mass.boundsMin().z(),
                    mass.boundsMax().x(), mass.boundsMax().y(), mass.boundsMax().z(),
                    0.96f, 0.62f, 0.04f, 0.42f);
        }

        // Pulsing Center-of-Mass core cube
        LevelRenderer.renderLineBox(poseStack, vc,
                c.x - core, c.y - core, c.z - core,
                c.x + core, c.y + core, c.z + core,
                0.98f, 0.80f, 0.18f, 0.95f);

        // RGB X/Y/Z axis crosshair arms
        emitColoredLine(vc, pose, c.add(-arm, 0, 0), c.add(arm, 0, 0), 0.96f, 0.25f, 0.37f, 0.98f);
        emitColoredLine(vc, pose, c.add(0, -arm, 0), c.add(0, arm, 0), 0.20f, 0.85f, 0.45f, 0.98f);
        emitColoredLine(vc, pose, c.add(0, 0, -arm), c.add(0, 0, arm), 0.22f, 0.65f, 0.98f, 0.98f);

        buffers.endBatch(RenderType.lines());
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    private static void emitColoredLine(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Vec3 a,
            Vec3 b,
            float r,
            float g,
            float bl,
            float alpha
    ) {
        Vec3 dir = b.subtract(a);
        double len = dir.length();
        float nx = len > 1e-6 ? (float) (dir.x / len) : 0.0f;
        float ny = len > 1e-6 ? (float) (dir.y / len) : 1.0f;
        float nz = len > 1e-6 ? (float) (dir.z / len) : 0.0f;
        vc.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, bl, alpha).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(r, g, bl, alpha).setNormal(pose, nx, ny, nz);
    }

    private static void renderWorldPing(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            ClientLevel level,
            com.exotria.createbrasswire.client.ClientTraceState.WorldPing ping
    ) {
        Vec3 center;
        double half = 0.54;
        IWireNode cap = level.isLoaded(ping.pos()) ? BrasswireCapabilities.resolveAnySide(level, ping.pos(), null) : null;
        if (cap != null) {
            center = SableHelper.projectToGlobal(level, cap.getWireAnchorWorld(ping.pos(), ping.slot()));
            half = cap.getSlotCount() > 1 ? 0.22 : 0.54;
        } else {
            center = SableHelper.projectToGlobal(level, Vec3.atCenterOf(ping.pos()));
        }
        long now = net.minecraft.Util.getMillis();
        float pulse = 0.55f + 0.45f * (float) Math.sin((now - ping.startMs()) * 0.012);
        float expand = 0.04f * (1.0f - pulse);
        double r = half + expand;

        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(
                poseStack, vc,
                center.x - r, center.y - r, center.z - r,
                center.x + r, center.y + r, center.z + r,
                0.98f, 0.75f, 0.14f, 0.95f
        );
        buffers.endBatch(RenderType.lines());
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    @SuppressWarnings("unchecked")
    private static java.util.Set<com.exotria.createbrasswire.core.port.NodeAddr>[] computeClientSignalChains(
            ClientLevel level,
            com.exotria.createbrasswire.core.port.NodeAddr focus
    ) {
        java.util.Set<com.exotria.createbrasswire.core.port.NodeAddr> up = new java.util.HashSet<>();
        java.util.Set<com.exotria.createbrasswire.core.port.NodeAddr> down = new java.util.HashSet<>();
        up.add(focus);
        down.add(focus);

        // Build lightweight reverse adjacency from loaded client nodes (bounded)
        java.util.Map<com.exotria.createbrasswire.core.port.NodeAddr,
                java.util.List<com.exotria.createbrasswire.core.port.NodeAddr>> upAdj = new java.util.HashMap<>();
        java.util.Map<com.exotria.createbrasswire.core.port.NodeAddr,
                java.util.List<com.exotria.createbrasswire.core.port.NodeAddr>> downAdj = new java.util.HashMap<>();

        for (BlockPos pos : ClientWireRegistry.getNodes(level)) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            IWireNode cap = BrasswireCapabilities.resolveAnySide(level, pos, null);
            if (cap == null) {
                continue;
            }
            GridPos g = PosUtil.toGrid(pos);
            int slots = cap.getSlotCount();
            for (int s = 0; s < slots; s++) {
                if (!cap.isSlotOccupied(s)) continue;
                WireNode node = cap.getNodeForSlot(s);
                if (node == null || node.getInputConnections().isEmpty()) continue;
                com.exotria.createbrasswire.core.port.NodeAddr recv =
                        com.exotria.createbrasswire.core.port.NodeAddr.of(g, s);
                for (WireConnection conn : node.getInputConnections().values()) {
                    com.exotria.createbrasswire.core.port.NodeAddr src = conn.resolveSourceAddr(g);
                    upAdj.computeIfAbsent(recv, k -> new ArrayList<>()).add(src);
                    downAdj.computeIfAbsent(src, k -> new ArrayList<>()).add(recv);
                }
            }
        }

        // Bounded 6-hop BFS upstream & downstream
        bfsWalk(focus, upAdj, up, 6, 48);
        bfsWalk(focus, downAdj, down, 6, 48);
        return new java.util.Set[]{up, down};
    }

    private static void bfsWalk(
            com.exotria.createbrasswire.core.port.NodeAddr start,
            java.util.Map<com.exotria.createbrasswire.core.port.NodeAddr,
                    java.util.List<com.exotria.createbrasswire.core.port.NodeAddr>> adj,
            java.util.Set<com.exotria.createbrasswire.core.port.NodeAddr> visited,
            int maxHops,
            int maxNodes
    ) {
        java.util.ArrayDeque<com.exotria.createbrasswire.core.port.NodeAddr> q = new java.util.ArrayDeque<>();
        java.util.Map<com.exotria.createbrasswire.core.port.NodeAddr, Integer> depth = new java.util.HashMap<>();
        q.add(start);
        depth.put(start, 0);
        while (!q.isEmpty() && visited.size() < maxNodes) {
            var cur = q.poll();
            int d = depth.getOrDefault(cur, 0);
            if (d >= maxHops) continue;
            var neighbors = adj.get(cur);
            if (neighbors == null) continue;
            for (var nb : neighbors) {
                if (visited.add(nb)) {
                    depth.put(nb, d + 1);
                    q.add(nb);
                    if (visited.size() >= maxNodes) break;
                }
            }
        }
    }

    private static List<Vec3> computePendingPreviewPoints(
            Minecraft mc,
            ClientLevel level,
            Player player,
            PendingWireSelection pending,
            WiringToolSettings settings
    ) {
        BlockPos recvPos = pending.receiverPos();
        if (!level.isLoaded(recvPos)) {
            return null;
        }

        boolean smartMode = settings != null && settings.anchorMode() == WiringToolSettings.ANCHOR_SMART;
        BlockPos aimedWirePos = null;
        int aimedWireSlot = 0;
        IWireNode aimedWireCap = null;

        Vec3 rawTailGlobal;
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            BlockPos hitPos = bhr.getBlockPos();
            if (smartMode) {
                IWireNode hitCap = BrasswireCapabilities.resolveAnySide(level, hitPos, bhr.getDirection());
                if (hitCap != null) {
                    int slot = hitCap.resolveHitSlot(level.getBlockState(hitPos), level, hitPos, bhr.getLocation());
                    if (hitCap.getNodeForSlot(slot) != null) {
                        aimedWirePos = hitPos;
                        aimedWireSlot = slot;
                        aimedWireCap = hitCap;
                    }
                }
            }
            Vec3 hitLoc = aimedWireCap != null
                    ? aimedWireCap.getWireAnchorWorld(aimedWirePos, aimedWireSlot)
                    : bhr.getLocation().add(Vec3.atLowerCornerOf(bhr.getDirection().getNormal()).scale(0.035));
            rawTailGlobal = SableHelper.projectToGlobal(level, hitLoc);
        } else {
            rawTailGlobal = player.getEyePosition().add(player.getLookAngle().scale(3.0));
        }

        Vec3d computedRecvAnchor = null;
        Vec3 recvLocal;
        IWireNode recvCap = BrasswireCapabilities.resolveAnySide(level, recvPos, null);
        if (pending.receiverAnchor().isPresent()) {
            computedRecvAnchor = pending.receiverAnchor().get();
            recvLocal = anchorToWorld(recvPos, computedRecvAnchor);
        } else if (smartMode && recvCap != null) {
            Vec3d destRel;
            if (!pending.waypoints().isEmpty()) {
                destRel = pending.waypoints().get(0);
            } else {
                Vec3 tailInRecvFrame = SableHelper.projectGlobalToLocal(level, recvPos, rawTailGlobal);
                destRel = new Vec3d(
                        tailInRecvFrame.x - recvPos.getX(),
                        tailInRecvFrame.y - recvPos.getY(),
                        tailInRecvFrame.z - recvPos.getZ()
                );
            }
            List<Vec3d> existingRecv = collectExistingAnchorsClient(
                    level, recvPos, pending.receiverSlot(), recvCap,
                    recvPos, pending.receiverSlot(), pending.inputPortId()
            );
            computedRecvAnchor = recvCap.computeSmartEdgeAnchor(
                    level, recvPos, pending.receiverSlot(), pending.inputPortId(), destRel, existingRecv);
            recvLocal = anchorToWorld(recvPos, computedRecvAnchor);
        } else if (recvCap != null) {
            recvLocal = recvCap.getWireAnchorWorld(recvPos, pending.receiverSlot());
        } else {
            recvLocal = Vec3.atCenterOf(recvPos);
        }
        Vec3 recvGlobal = SableHelper.projectToGlobal(level, recvLocal);

        Vec3 tailGlobal = rawTailGlobal;
        if (smartMode && aimedWireCap != null && aimedWirePos != null) {
            Vec3d destRelToAimed;
            if (!pending.waypoints().isEmpty()) {
                Vec3d lastWp = pending.waypoints().get(pending.waypoints().size() - 1);
                Vec3 wpWorld = new Vec3(
                        recvPos.getX() + lastWp.x(),
                        recvPos.getY() + lastWp.y(),
                        recvPos.getZ() + lastWp.z()
                );
                Vec3 wpInAimedFrame = SableHelper.projectBetweenFrames(level, recvPos, wpWorld, aimedWirePos);
                destRelToAimed = new Vec3d(
                        wpInAimedFrame.x - aimedWirePos.getX(),
                        wpInAimedFrame.y - aimedWirePos.getY(),
                        wpInAimedFrame.z - aimedWirePos.getZ()
                );
            } else {
                Vec3 recvInAimedFrame = SableHelper.projectBetweenFrames(level, recvPos, recvLocal, aimedWirePos);
                destRelToAimed = new Vec3d(
                        recvInAimedFrame.x - aimedWirePos.getX(),
                        recvInAimedFrame.y - aimedWirePos.getY(),
                        recvInAimedFrame.z - aimedWirePos.getZ()
                );
            }
            List<Vec3d> existingAimed = collectExistingAnchorsClient(
                    level, aimedWirePos, aimedWireSlot, aimedWireCap,
                    recvPos, pending.receiverSlot(), pending.inputPortId()
            );
            if (aimedWirePos.equals(recvPos) && aimedWireSlot == pending.receiverSlot() && computedRecvAnchor != null) {
                existingAimed.add(computedRecvAnchor);
            }
            Vec3d aimedEdgeAnchor = aimedWireCap.computeSmartEdgeAnchor(
                    level, aimedWirePos, aimedWireSlot, "", destRelToAimed, existingAimed);
            tailGlobal = SableHelper.projectToGlobal(level, anchorToWorld(aimedWirePos, aimedEdgeAnchor));
        }

        return buildPolylineGlobal(level, recvPos, recvGlobal, tailGlobal, pending.waypoints());
    }

    private static List<Vec3d> collectExistingAnchorsClient(
            ClientLevel level,
            BlockPos nodePos,
            int nodeSlot,
            IWireNode nodeCap,
            BlockPos excludeRecvPos,
            int excludeRecvSlot,
            String excludeInputPortId
    ) {
        List<Vec3d> anchors = new ArrayList<>();
        Vec3 defaultLocal = nodeCap.getWireAnchorLocal(nodeSlot);
        Vec3d defaultAnchor = new Vec3d(defaultLocal.x, defaultLocal.y, defaultLocal.z);

        WireNode node = nodeCap.getNodeForSlot(nodeSlot);
        if (node != null) {
            for (Map.Entry<String, WireConnection> entry : node.getInputConnections().entrySet()) {
                if (nodePos.equals(excludeRecvPos) && nodeSlot == excludeRecvSlot
                        && entry.getKey().equals(excludeInputPortId)) {
                    continue;
                }
                WireConnection c = entry.getValue();
                anchors.add(c.receiverAnchor() != null ? c.receiverAnchor() : defaultAnchor);
            }
        }

        final double maxAnchorScanDistSqr = 48.0 * 48.0;
        for (BlockPos otherPos : ClientWireRegistry.getNodesNearGlobal(level, SableHelper.projectToGlobal(level, nodePos), 50.0)) {
            if (!level.isLoaded(otherPos)) {
                continue;
            }
            // Fast bounding-distance filter for megabases with 1,000+ wire blocks
            if (otherPos.distSqr(nodePos) > maxAnchorScanDistSqr
                    && SableHelper.distanceSquared(level, otherPos, nodePos) > maxAnchorScanDistSqr) {
                continue;
            }
            IWireNode otherCap = BrasswireCapabilities.resolveAnySide(level, otherPos, null);
            if (otherCap == null) {
                continue;
            }
            GridPos otherGrid = PosUtil.toGrid(otherPos);
            int slots = otherCap.getSlotCount();
            for (int s = 0; s < slots; s++) {
                if (!otherCap.isSlotOccupied(s)) {
                    continue;
                }
                WireNode otherNode = otherCap.getNodeForSlot(s);
                if (otherNode == null || otherNode.getInputConnections().isEmpty()) {
                    continue;
                }
                for (Map.Entry<String, WireConnection> entry : otherNode.getInputConnections().entrySet()) {
                    if (otherPos.equals(excludeRecvPos) && s == excludeRecvSlot
                            && entry.getKey().equals(excludeInputPortId)) {
                        continue;
                    }
                    WireConnection c = entry.getValue();
                    if (c.sourceSlot() == nodeSlot
                            && PosUtil.toBlock(c.resolveSourcePos(otherGrid)).equals(nodePos)) {
                        anchors.add(c.sourceAnchor() != null ? c.sourceAnchor() : defaultAnchor);
                    }
                }
            }
        }
        return anchors;
    }

    private static List<Vec3> buildPolylineGlobal(
            ClientLevel level,
            BlockPos receiverPos,
            Vec3 recvGlobal,
            Vec3 srcGlobal,
            List<Vec3d> relWaypoints
    ) {
        if (relWaypoints == null || relWaypoints.isEmpty()) {
            return List.of(recvGlobal, srcGlobal);
        }
        List<Vec3> pts = new ArrayList<>(relWaypoints.size() + 2);
        pts.add(recvGlobal);
        for (Vec3d wp : relWaypoints) {
            Vec3 worldWp = new Vec3(
                    receiverPos.getX() + wp.x(),
                    receiverPos.getY() + wp.y(),
                    receiverPos.getZ() + wp.z()
            );
            pts.add(SableHelper.projectToGlobal(level, worldWp));
        }
        pts.add(srcGlobal);
        return pts;
    }

    private static Vec3 anchorToWorld(BlockPos pos, Vec3d localAnchor) {
        return new Vec3(pos.getX() + localAnchor.x(), pos.getY() + localAnchor.y(), pos.getZ() + localAnchor.z());
    }

    private static ItemStack findHeldTool(Player player) {
        if (player.getMainHandItem().getItem() instanceof WiringToolItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof WiringToolItem) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    private static int sampleSoftLight(ClientLevel level, BlockPos pos) {
        int raw = LevelRenderer.getLightColor(level, pos);
        int block = Math.max(5, LightTexture.block(raw));
        int sky = Math.max(5, LightTexture.sky(raw));
        return LightTexture.pack(block, sky);
    }

    public static float computeAlpha(double distance, double fadeStart, double cutoff) {
        if (distance <= fadeStart) {
            return 1.0f;
        }
        if (distance >= cutoff || cutoff <= fadeStart) {
            return 0.0f;
        }
        return (float) (1.0 - (distance - fadeStart) / (cutoff - fadeStart));
    }

    public static int chooseLodSegments(double camDistSqr) {
        if (camDistSqr < 16.0 * 16.0) {
            return 10;
        }
        if (camDistSqr < 24.0 * 24.0) {
            return 6;
        }
        return 3;
    }

    public static void drawStub(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 anchor,
            Vec3 toward,
            int rgb,
            float alpha
    ) {
        Vec3 dir = toward.subtract(anchor);
        double len = dir.length();
        Vec3 tip = len > 1e-6 ? anchor.add(dir.scale(0.35 / len)) : anchor.add(0, 0.35, 0);
        emitLine(consumer, pose, anchor, tip, rgb, alpha);
    }

    public static void drawPolylineLines(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            List<Vec3> points,
            int rgb,
            float alpha,
            float sag,
            double camDistSqr,
            boolean sameBlockJumper
    ) {
        boolean multi = points.size() > 2;
        for (int s = 0; s < points.size() - 1; s++) {
            Vec3 a = points.get(s);
            Vec3 b = points.get(s + 1);
            int segs = chooseSegmentSubdivisions(a, b, sag, camDistSqr, sameBlockJumper && !multi, multi);
            drawWireCurveLines(consumer, pose, a, b, rgb, alpha, segs, sag, sameBlockJumper && !multi);
        }
    }

    public static void drawPolylineTube(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            List<Vec3> points,
            int rgb,
            float alpha,
            float thickness,
            float sag,
            double camDistSqr,
            boolean sameBlockJumper,
            int packedLight
    ) {
        double radius = Math.max(0.5f, Math.min(4.0f, thickness)) * 0.0085;
        if (points.size() < 2) {
            return;
        }
        // Filter accidental consecutive duplicate waypoints so brass elbows always form cleanly
        List<Vec3> cleanPoints = points;
        if (points.size() > 2) {
            List<Vec3> dedup = new ArrayList<>(points.size());
            dedup.add(points.get(0));
            for (int i = 1; i < points.size(); i++) {
                Vec3 p = points.get(i);
                if (p.distanceToSqr(dedup.get(dedup.size() - 1)) > 1e-6) {
                    dedup.add(p);
                }
            }
            cleanPoints = dedup;
        }
        int n = cleanPoints.size();
        if (n < 2) {
            return;
        }
        if (n == 2) {
            Vec3 a = cleanPoints.get(0);
            Vec3 b = cleanPoints.get(1);
            int segs = chooseSegmentSubdivisions(a, b, sag, camDistSqr, sameBlockJumper, false);
            drawWireCurveTube(consumer, pose, a, b, rgb, alpha, radius, segs, sag, sameBlockJumper, packedLight);
            return;
        }

        // Precompute brass conduit elbow fittings for every interior waypoint (1 .. n-2)
        com.exotria.createbrasswire.core.port.WireElbowMath.ElbowFitting[] fittings =
                new com.exotria.createbrasswire.core.port.WireElbowMath.ElbowFitting[n];
        for (int i = 1; i < n - 1; i++) {
            fittings[i] = com.exotria.createbrasswire.core.port.WireElbowMath.computeFitting(
                    toVec3d(cleanPoints.get(i - 1)),
                    toVec3d(cleanPoints.get(i)),
                    toVec3d(cleanPoints.get(i + 1)),
                    radius
            );
        }

        // Draw insulated cable spans trimmed cleanly into each brass compression collar mouth
        double seatOverlap = radius * 0.55;
        for (int s = 0; s < n - 1; s++) {
            Vec3 a = cleanPoints.get(s);
            if (s > 0 && fittings[s] != null) {
                var f = fittings[s];
                a = toVec3(f.exit().subtract(f.dirOut().scale(Math.min(seatOverlap, f.trimDistance() * 0.4))));
            }
            Vec3 b = cleanPoints.get(s + 1);
            if (s + 1 < n - 1 && fittings[s + 1] != null) {
                var f = fittings[s + 1];
                b = toVec3(f.entry().add(f.dirIn().scale(Math.min(seatOverlap, f.trimDistance() * 0.4))));
            }
            int segs = chooseSegmentSubdivisions(a, b, sag, camDistSqr, false, true);
            drawWireCurveTube(consumer, pose, a, b, rgb, alpha, radius, segs, sag, false, packedLight);
        }

        // Draw brass conduit elbows & compression collars at every interior waypoint
        for (int i = 1; i < n - 1; i++) {
            if (fittings[i] != null) {
                drawBrassElbowFitting(consumer, pose, fittings[i], radius, alpha, packedLight);
            }
        }
    }

    private static void drawFlowBeadsTube(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            List<Vec3> recvToSrcPoints,
            int rgb,
            float alpha,
            float thickness,
            float sag,
            double camDistSqr,
            boolean sameBlockJumper,
            int packedLight,
            long animTimeMs
    ) {
        double wireRadius = Math.max(0.5f, Math.min(4.0f, thickness)) * 0.0085;
        List<Vec3d> pts = new ArrayList<>(recvToSrcPoints.size());
        for (Vec3 p : recvToSrcPoints) {
            pts.add(toVec3d(p));
        }
        List<Vec3d> flowPath = com.exotria.createbrasswire.core.port.WireFlowBeadMath.sampleFlowPath(
                pts, sag, camDistSqr, sameBlockJumper, wireRadius);
        List<com.exotria.createbrasswire.core.port.WireFlowBeadMath.FlowBead> beads =
                com.exotria.createbrasswire.core.port.WireFlowBeadMath.computeBeads(flowPath, animTimeMs);
        if (beads.isEmpty()) {
            return;
        }
        int casingRgb = com.exotria.createbrasswire.core.port.WireFlowBeadMath.computeBeadCasingRgb(rgb);
        int highlightRgb = com.exotria.createbrasswire.core.port.WireFlowBeadMath.computeBeadHighlightRgb(rgb);
        float coreAlpha = Math.min(1.0f, alpha * 1.05f);
        float casingAlpha = alpha * 0.92f;
        for (var bead : beads) {
            for (var seg : bead.casing()) {
                emitTubeSegment(consumer, pose, toVec3(seg.start()), toVec3(seg.end()),
                        wireRadius * 1.15, casingRgb, casingAlpha, packedLight);
            }
            for (var seg : bead.core()) {
                emitTubeSegment(consumer, pose, toVec3(seg.start()), toVec3(seg.end()),
                        wireRadius * 1.28, highlightRgb, coreAlpha, LightTexture.FULL_BRIGHT);
            }
        }
    }

    private static void drawFlowBeadsLines(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            List<Vec3> recvToSrcPoints,
            int rgb,
            float alpha,
            float sag,
            double camDistSqr,
            boolean sameBlockJumper,
            long animTimeMs
    ) {
        List<Vec3d> pts = new ArrayList<>(recvToSrcPoints.size());
        for (Vec3 p : recvToSrcPoints) {
            pts.add(toVec3d(p));
        }
        List<Vec3d> flowPath = com.exotria.createbrasswire.core.port.WireFlowBeadMath.sampleFlowPath(
                pts, sag, camDistSqr, sameBlockJumper, 0.012);
        List<com.exotria.createbrasswire.core.port.WireFlowBeadMath.FlowBead> beads =
                com.exotria.createbrasswire.core.port.WireFlowBeadMath.computeBeads(flowPath, animTimeMs);
        if (beads.isEmpty()) {
            return;
        }
        int highlightRgb = com.exotria.createbrasswire.core.port.WireFlowBeadMath.computeBeadHighlightRgb(rgb);
        for (var bead : beads) {
            for (var seg : bead.core()) {
                emitLine(consumer, pose, toVec3(seg.start()), toVec3(seg.end()), highlightRgb, alpha);
            }
        }
    }

    private static void drawBrassElbowFitting(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            com.exotria.createbrasswire.core.port.WireElbowMath.ElbowFitting fitting,
            double wireRadius,
            float alpha,
            int packedLight
    ) {
        double bodyRadius = com.exotria.createbrasswire.core.port.WireElbowMath.elbowBodyRadius(wireRadius);
        double collarRadius = com.exotria.createbrasswire.core.port.WireElbowMath.collarRadius(wireRadius);
        double collarLen = com.exotria.createbrasswire.core.port.WireElbowMath.collarLength(wireRadius, fitting.trimDistance());
        int brassRgb = com.exotria.createbrasswire.core.port.WireElbowMath.ELBOW_BRASS_RGB;
        int collarRgb = com.exotria.createbrasswire.core.port.WireElbowMath.COLLAR_BRASS_RGB;

        // 1. Curved brass elbow body (or straight brass conduit sleeve for collinear wall anchors)
        List<Vec3d> samples = fitting.elbowSamples();
        for (int k = 0; k < samples.size() - 1; k++) {
            emitTubeSegment(
                    consumer,
                    pose,
                    toVec3(samples.get(k)),
                    toVec3(samples.get(k + 1)),
                    bodyRadius,
                    brassRgb,
                    alpha,
                    packedLight
            );
        }

        // 2. Threaded dark-brass compression collars at entry and exit mouths
        Vec3d entry = fitting.entry();
        Vec3d dirIn = fitting.dirIn();
        emitTubeSegment(
                consumer,
                pose,
                toVec3(entry.subtract(dirIn.scale(collarLen * 0.35))),
                toVec3(entry.add(dirIn.scale(collarLen * 0.65))),
                collarRadius,
                collarRgb,
                alpha,
                packedLight
        );

        Vec3d exit = fitting.exit();
        Vec3d dirOut = fitting.dirOut();
        emitTubeSegment(
                consumer,
                pose,
                toVec3(exit.subtract(dirOut.scale(collarLen * 0.65))),
                toVec3(exit.add(dirOut.scale(collarLen * 0.35))),
                collarRadius,
                collarRgb,
                alpha,
                packedLight
        );

        // 3. Subtle center mounting strap on straight inline clamps
        if (fitting.inlineClamp()) {
            Vec3d mid = fitting.corner();
            emitTubeSegment(
                    consumer,
                    pose,
                    toVec3(mid.subtract(dirIn.scale(collarLen * 0.5))),
                    toVec3(mid.add(dirIn.scale(collarLen * 0.5))),
                    collarRadius * 1.06,
                    brassRgb,
                    alpha,
                    packedLight
            );
        }
    }

    private static Vec3 projectNormalToGlobal(ClientLevel level, BlockPos blockPos, Vec3d localNormal) {
        Vec3 proj = SableHelper.localDirToGlobal(level, blockPos, new Vec3(localNormal.x(), localNormal.y(), localNormal.z()));
        double len = proj.length();
        return len > 1e-6 ? proj.scale(1.0 / len) : null;
    }

    private static List<Vec3> drawTerminalLugsAndBuildTrimmedPolyline(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            List<Vec3> points,
            Vec3 recvNormalGlobal,
            Vec3 srcNormalGlobal,
            int wireRgb,
            float alpha,
            float thickness,
            int packedLight
    ) {
        if (points.size() < 2) {
            return points;
        }
        double wireRadius = Math.max(0.5f, Math.min(4.0f, thickness)) * 0.0085;
        List<Vec3> adjusted = new ArrayList<>(points);
        if (recvNormalGlobal != null) {
            Vec3 exitPt = drawSingleTerminalLugAndStub(
                    consumer, pose, points.get(0), recvNormalGlobal, points.get(1),
                    wireRgb, alpha, wireRadius, packedLight
            );
            adjusted.set(0, exitPt);
        }
        if (srcNormalGlobal != null) {
            int last = points.size() - 1;
            Vec3 exitPt = drawSingleTerminalLugAndStub(
                    consumer, pose, points.get(last), srcNormalGlobal, points.get(last - 1),
                    wireRgb, alpha, wireRadius, packedLight
            );
            adjusted.set(last, exitPt);
        }
        return adjusted;
    }

    private static Vec3 drawSingleTerminalLugAndStub(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 anchor,
            Vec3 normal,
            Vec3 nextPoint,
            int wireRgb,
            float alpha,
            double wireRadius,
            int packedLight
    ) {
        double flangeRadius = Math.max(0.032, wireRadius * 3.1);
        double collarRadius = Math.max(0.020, wireRadius * 1.9);
        int flangeRgb = com.exotria.createbrasswire.core.port.WireElbowMath.COLLAR_BRASS_RGB;
        int collarRgb = com.exotria.createbrasswire.core.port.WireElbowMath.ELBOW_BRASS_RGB;

        // 1. Flush dark-brass mounting flange + raised brushed-brass terminal collar
        Vec3 fStart = anchor.add(normal.scale(com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.LUG_FLANGE_START));
        Vec3 fEnd = anchor.add(normal.scale(com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.LUG_FLANGE_END));
        Vec3 cEnd = anchor.add(normal.scale(com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.LUG_COLLAR_END));
        emitTubeSegment(consumer, pose, fStart, fEnd, flangeRadius, flangeRgb, alpha, packedLight);
        emitTubeSegment(consumer, pose, fEnd, cEnd, collarRadius, collarRgb, alpha, packedLight);

        // 2. Straight ~2.5 px insulated exit stub along normal + smooth 3-segment Bezier fillet
        com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.ExitStubPlan plan =
                com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.computeNormalExitStub(
                        toVec3d(anchor), toVec3d(normal), toVec3d(nextPoint));
        Vec3 stubStart = toVec3(plan.stubStart());
        Vec3 bendEnd = toVec3(plan.bendEnd());
        if (!plan.hasBend()) {
            return stubStart;
        }

        Vec3 bendStart = toVec3(plan.bendStart());
        Vec3 corner = toVec3(plan.stubCorner());
        if (bendStart.distanceToSqr(stubStart) > 1e-8) {
            emitTubeSegment(consumer, pose, stubStart, bendStart, wireRadius, wireRgb, alpha, packedLight);
        }
        Vec3 prev = bendStart;
        for (int i = 1; i <= 3; i++) {
            double t = i / 3.0;
            double omt = 1.0 - t;
            Vec3 cur = new Vec3(
                    omt * omt * bendStart.x + 2.0 * omt * t * corner.x + t * t * bendEnd.x,
                    omt * omt * bendStart.y + 2.0 * omt * t * corner.y + t * t * bendEnd.y,
                    omt * omt * bendStart.z + 2.0 * omt * t * corner.z + t * t * bendEnd.z
            );
            emitTubeSegment(consumer, pose, prev, cur, wireRadius, wireRgb, alpha, packedLight);
            prev = cur;
        }
        return bendEnd;
    }

    private static Vec3d toVec3d(Vec3 v) {
        return new Vec3d(v.x, v.y, v.z);
    }

    private static Vec3 toVec3(Vec3d v) {
        return new Vec3(v.x(), v.y(), v.z());
    }

    public static double computeVerticalBend(double dist, float sag, boolean floorJumper) {
        return com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(dist, sag, floorJumper);
    }

    private static int chooseSegmentSubdivisions(
            Vec3 a,
            Vec3 b,
            float sag,
            double camDistSqr,
            boolean floorJumper,
            boolean routedMultiSegment
    ) {
        return com.exotria.createbrasswire.core.port.WireCurveMath.chooseSegmentSubdivisions(
                a.distanceTo(b), sag, camDistSqr, floorJumper, routedMultiSegment);
    }

    public static void drawWireCurveLines(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 start,
            Vec3 end,
            int rgb,
            float alpha,
            int segments,
            float sag,
            boolean floorJumper
    ) {
        double dist = start.distanceTo(end);
        double verticalBend = computeVerticalBend(dist, sag, floorJumper);
        Vec3 prev = start;
        for (int i = 1; i <= segments; i++) {
            double t = (double) i / segments;
            Vec3 next = sampleCurve(start, end, verticalBend, t);
            emitLine(consumer, pose, prev, next, rgb, alpha);
            prev = next;
        }
    }

    public static void drawWireCurveTube(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 start,
            Vec3 end,
            int rgb,
            float alpha,
            double radius,
            int segments,
            float sag,
            boolean floorJumper,
            int packedLight
    ) {
        double dist = start.distanceTo(end);
        if (dist < 1e-5) {
            return;
        }
        double verticalBend = computeVerticalBend(dist, sag, floorJumper);
        Vec3 prev = start;
        for (int i = 1; i <= segments; i++) {
            double t = (double) i / segments;
            Vec3 next = sampleCurve(start, end, verticalBend, t);
            emitTubeSegment(consumer, pose, prev, next, radius, rgb, alpha, packedLight);
            prev = next;
        }
    }

    private static Vec3 sampleCurve(Vec3 start, Vec3 end, double verticalBend, double t) {
        double x = start.x + (end.x - start.x) * t;
        double y = start.y + (end.y - start.y) * t - verticalBend * 4.0 * t * (1.0 - t);
        double z = start.z + (end.z - start.z) * t;
        return new Vec3(x, y, z);
    }

    /**
     * Emits a 4-sided outward-wound 3D cable tube segment with subtle face shading and
     * slight endpoint overlap so bends along walls/waypoints join seamlessly.
     */
    private static void emitTubeSegment(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 a,
            Vec3 b,
            double radius,
            int rgb,
            float alpha,
            int packedLight
    ) {
        Vec3 delta = b.subtract(a);
        double len = delta.length();
        if (len < 1e-5) {
            return;
        }
        Vec3 tangent = delta.scale(1.0 / len);
        // Tiny overlap along tangent seals corners at waypoints & curve bends
        double overlap = Math.min(radius * 0.45, len * 0.25);
        Vec3 pA = a.subtract(tangent.scale(overlap));
        Vec3 pB = b.add(tangent.scale(overlap));

        Vec3 refUp = Math.abs(tangent.y) < 0.94 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 u = tangent.cross(refUp).normalize().scale(radius);
        Vec3 v = tangent.cross(u).normalize().scale(radius);

        Vec3 a0 = pA.subtract(u).subtract(v);
        Vec3 a1 = pA.add(u).subtract(v);
        Vec3 a2 = pA.add(u).add(v);
        Vec3 a3 = pA.subtract(u).add(v);

        Vec3 b0 = pB.subtract(u).subtract(v);
        Vec3 b1 = pB.add(u).subtract(v);
        Vec3 b2 = pB.add(u).add(v);
        Vec3 b3 = pB.subtract(u).add(v);

        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float bl = (rgb & 0xFF) / 255.0f;

        emitQuad(consumer, pose, a0, a1, b1, b0, r, g, bl, alpha, 1.00f, packedLight);
        emitQuad(consumer, pose, a1, a2, b2, b1, r, g, bl, alpha, 0.86f, packedLight);
        emitQuad(consumer, pose, a2, a3, b3, b2, r, g, bl, alpha, 0.72f, packedLight);
        emitQuad(consumer, pose, a3, a0, b0, b3, r, g, bl, alpha, 0.86f, packedLight);
    }

    private static void drawWaypointPin(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 center,
            int rgb,
            int packedLight
    ) {
        double s = 0.032;
        Vec3 a = new Vec3(center.x, center.y - s, center.z);
        Vec3 b = new Vec3(center.x, center.y + s, center.z);
        emitTubeSegment(consumer, pose, a, b, s, rgb, 0.92f, packedLight);
    }

    private static void emitQuad(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 v0,
            Vec3 v1,
            Vec3 v2,
            Vec3 v3,
            float r,
            float g,
            float b,
            float a,
            float shade,
            int packedLight
    ) {
        float cr = r * shade;
        float cg = g * shade;
        float cb = b * shade;
        consumer.addVertex(pose, (float) v0.x, (float) v0.y, (float) v0.z).setColor(cr, cg, cb, a).setLight(packedLight);
        consumer.addVertex(pose, (float) v1.x, (float) v1.y, (float) v1.z).setColor(cr, cg, cb, a).setLight(packedLight);
        consumer.addVertex(pose, (float) v2.x, (float) v2.y, (float) v2.z).setColor(cr, cg, cb, a).setLight(packedLight);
        consumer.addVertex(pose, (float) v3.x, (float) v3.y, (float) v3.z).setColor(cr, cg, cb, a).setLight(packedLight);
    }

    private static void emitLine(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 a,
            Vec3 b,
            int rgb,
            float alpha
    ) {
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float bl = (rgb & 0xFF) / 255.0f;
        float dx = (float) (b.x - a.x);
        float dy = (float) (b.y - a.y);
        float dz = (float) (b.z - a.z);
        float invLen = (float) (1.0 / Math.max(1e-5, Math.sqrt(dx * dx + dy * dy + dz * dz)));
        float nx = dx * invLen;
        float ny = dy * invLen;
        float nz = dz * invLen;

        consumer.addVertex(pose, (float) a.x, (float) a.y, (float) a.z)
                .setColor(r, g, bl, alpha)
                .setNormal(pose, nx, ny, nz);
        consumer.addVertex(pose, (float) b.x, (float) b.y, (float) b.z)
                .setColor(r, g, bl, alpha)
                .setNormal(pose, nx, ny, nz);
    }

    /** Result of a client-side raycast against rendered 3D Brasswire cables. */
    public record PickedWire(BlockPos receiverPos, int receiverSlot, String inputPortId, double rayDistance) {}

    /**
     * Picks the closest visible rendered wire intersected by the player's crosshair ray within
     * {@code maxReach} blocks (using exact catenary/waypoint polylines via {@link com.exotria.createbrasswire.core.port.WireRayHitTest}).
     */
    public static PickedWire pickAimedWire(ClientLevel level, Player player, double maxReach) {
        if (level == null || player == null || maxReach <= 0.0) {
            return null;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 rayEnd = eye.add(look.scale(maxReach));
        Vec3d rayStartD = new Vec3d(eye.x, eye.y, eye.z);
        Vec3d rayEndD = new Vec3d(rayEnd.x, rayEnd.y, rayEnd.z);

        ItemStack heldTool = findHeldTool(player);
        boolean canSeeInvisible = !heldTool.isEmpty() || GogglesItem.isWearingGoggles(player);
        double nodeSearchSq = (maxReach + 12.0) * (maxReach + 12.0);
        double hitRadius = 0.20;

        PickedWire best = null;
        double bestRayT = Double.MAX_VALUE;
        double bestDistSq = Double.MAX_VALUE;

        for (BlockPos receiverPos : ClientWireRegistry.getNodesNearGlobal(level, eye, (maxReach + 12.0) * 2.0 + 2.0)) {
            if (!level.isLoaded(receiverPos)) {
                continue;
            }
            IWireNode cap = BrasswireCapabilities.resolveAnySide(level, receiverPos, null);
            if (cap == null) {
                continue;
            }
            Vec3 recvGlobalCenter = SableHelper.projectToGlobal(level, Vec3.atCenterOf(receiverPos));
            if (eye.distanceToSqr(recvGlobalCenter) > nodeSearchSq * 4.0) {
                continue;
            }

            GridPos recvGrid = PosUtil.toGrid(receiverPos);
            int slotCount = cap.getSlotCount();
            net.minecraft.world.level.block.state.BlockState recvState = level.getBlockState(receiverPos);
            for (int recvSlot = 0; recvSlot < slotCount; recvSlot++) {
                if (!cap.isSlotOccupied(recvSlot)) {
                    continue;
                }
                WireNode recvNode = cap.getNodeForSlot(recvSlot);
                if (recvNode == null || recvNode.getInputConnections().isEmpty()) {
                    continue;
                }
                Vec3 defaultRecvWorld = cap.getWireAnchorWorld(receiverPos, recvSlot);

                for (Map.Entry<String, WireConnection> entry : recvNode.getInputConnections().entrySet()) {
                    WireConnection conn = entry.getValue();
                    if (conn == null || (conn.invisible() && !canSeeInvisible)) {
                        continue;
                    }
                    BlockPos srcPos = PosUtil.toBlock(conn.resolveSourcePos(recvGrid));
                    if (!level.isLoaded(srcPos)) {
                        continue;
                    }
                    Vec3 recvLocal = conn.receiverAnchor() != null
                            ? anchorToWorld(receiverPos, conn.receiverAnchor())
                            : defaultRecvWorld;
                    Vec3 endGlobal = SableHelper.projectToGlobal(level, recvLocal);

                    Vec3 srcLocal;
                    if (conn.sourceAnchor() != null) {
                        srcLocal = anchorToWorld(srcPos, conn.sourceAnchor());
                    } else {
                        IWireNode srcCap = BrasswireCapabilities.resolveAnySide(level, srcPos, null);
                        srcLocal = srcCap != null
                                ? srcCap.getWireAnchorWorld(srcPos, conn.sourceSlot())
                                : Vec3.atCenterOf(srcPos);
                    }
                    Vec3 startGlobal = SableHelper.projectToGlobal(level, srcLocal);

                    List<Vec3> controlPts = buildPolylineGlobal(level, receiverPos, endGlobal, startGlobal, conn.waypoints());
                    boolean floorJumper = srcPos.equals(receiverPos)
                            && conn.waypoints().isEmpty()
                            && recvState.hasProperty(AbstractWireBlock.FACE)
                            && recvState.getValue(AbstractWireBlock.FACE)
                            == net.minecraft.world.level.block.state.properties.AttachFace.FLOOR;
                    List<Vec3d> sampled = sampleWireForHitTest(controlPts, conn.sag(), floorJumper);
                    com.exotria.createbrasswire.core.port.WireRayHitTest.SegmentHit hit =
                            com.exotria.createbrasswire.core.port.WireRayHitTest.hitPolyline(rayStartD, rayEndD, sampled, hitRadius);
                    if (hit != null) {
                        if (hit.rayT() < bestRayT - 1e-3
                                || (Math.abs(hit.rayT() - bestRayT) <= 1e-3 && hit.distSq() < bestDistSq)) {
                            bestRayT = hit.rayT();
                            bestDistSq = hit.distSq();
                            best = new PickedWire(receiverPos.immutable(), recvSlot, entry.getKey(), hit.rayT() * maxReach);
                        }
                    }
                }
            }
        }
        return best;
    }

    private static List<Vec3d> sampleWireForHitTest(List<Vec3> controlPts, float sag, boolean floorJumper) {
        List<Vec3d> out = new ArrayList<>();
        if (controlPts.size() < 2) {
            return out;
        }
        out.add(new Vec3d(controlPts.get(0).x, controlPts.get(0).y, controlPts.get(0).z));
        for (int i = 0; i < controlPts.size() - 1; i++) {
            Vec3 a = controlPts.get(i);
            Vec3 b = controlPts.get(i + 1);
            double dist = a.distanceTo(b);
            double bend = com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(dist, sag, floorJumper);
            int sub = Math.abs(bend) > 1e-4 ? 6 : 1;
            for (int s = 1; s <= sub; s++) {
                double t = (double) s / (double) sub;
                double x = a.x + (b.x - a.x) * t;
                double y = a.y + (b.y - a.y) * t - 4.0 * t * (1.0 - t) * bend;
                double z = a.z + (b.z - a.z) * t;
                out.add(new Vec3d(x, y, z));
            }
        }
        return out;
    }
}
