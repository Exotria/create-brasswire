package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireLinkMode;
import com.exotria.createbrasswire.world.PosUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client-side wire renderer for Brasswire actors mounted on moving Create contraptions.
 *
 * <p>Renders each actor's incoming {@link WireLinkMode#LOCAL_RELATIVE} connections directly in
 * contraption-local coordinates using {@link ContraptionMatrices#getModelViewProjection()},
 * honoring {@link BrasswireConfig.WireVisibilityMode}, distance fade, visual cutoff, and
 * same-block jumper arcs.
 */
public final class ContraptionWireRenderer {

    private ContraptionWireRenderer() {}

    public static void renderActorWires(
            MovementContext context,
            ContraptionMatrices matrices,
            MultiBufferSource buffer
    ) {
        if (context == null || context.contraption == null || context.blockEntityData == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) {
            return;
        }

        BrasswireConfig.WireVisibilityMode mode = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.wireVisibilityMode.get()
                : BrasswireConfig.WireVisibilityMode.NORMAL;
        if (mode == BrasswireConfig.WireVisibilityMode.HIDDEN) {
            return;
        }

        boolean holdingTool = player.getMainHandItem().getItem() instanceof WiringToolItem
                || player.getOffhandItem().getItem() instanceof WiringToolItem;
        if (mode == BrasswireConfig.WireVisibilityMode.TOOL_ONLY && !holdingTool) {
            return;
        }

        double fadeStart = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.wireFadeStart.get() : 24.0;
        double cutoff = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.wireVisualCutoff.get() : 32.0;

        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 actorWorldPos = context.position != null
                ? SableHelper.projectToGlobal(context.world, context.position)
                : camPos;
        double actorCamDistSqr = camPos.distanceToSqr(actorWorldPos);

        // Render live Wire Screen face on moving contraptions (strictly distance & frame-capped!)
        if (context.state != null
                && context.state.getBlock() instanceof com.exotria.createbrasswire.content.screen.WireScreenBlock) {
            double screenDist = BrasswireConfig.CLIENT_SPEC.isLoaded()
                    ? BrasswireConfig.CLIENT.screenRenderDistance.get()
                    : 32.0;
            if (actorCamDistSqr <= screenDist * screenDist && WireScreenRenderer.tryConsumeFrameBudget()) {
                CompoundTag nbt = context.blockEntityData;
                com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenMode screenMode =
                        com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenMode.byName(nbt.getString("ScreenMode"));
                com.exotria.createbrasswire.core.screen.WireScreenLayout.PhosphorTheme theme =
                        com.exotria.createbrasswire.core.screen.WireScreenLayout.PhosphorTheme.byName(nbt.getString("Theme"));
                com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenSnapshot snap =
                        com.exotria.createbrasswire.content.screen.WireScreenBlockEntity.readSnapshotTag(nbt, theme.primaryRgb());

                PoseStack mvpScreen = matrices.getModelViewProjection();
                mvpScreen.pushPose();
                mvpScreen.translate(context.localPos.getX(), context.localPos.getY(), context.localPos.getZ());
                WireScreenRenderer.renderFaceContent(mc.font, context.state, screenMode, snap, mvpScreen, buffer);
                mvpScreen.popPose();
            }
        }

        if (actorCamDistSqr > cutoff * cutoff) {
            return;
        }

        CompoundTag nbt = context.blockEntityData;
        Map<Integer, Map<String, WireConnection>> bySlot = extractConnectionsBySlot(nbt);
        if (bySlot.isEmpty()) {
            return;
        }

        PoseStack mvp = matrices.getModelViewProjection();
        PoseStack.Pose pose = mvp.last();
        VertexConsumer consumer = buffer.getBuffer(RenderType.lines());

        BlockPos recvLocalPos = context.localPos;
        GridPos recvGrid = PosUtil.toGrid(recvLocalPos);
        Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = context.contraption.getBlocks();

        for (Map.Entry<Integer, Map<String, WireConnection>> slotEntry : bySlot.entrySet()) {
            int recvSlot = slotEntry.getKey();
            Vec3 endLocal = anchorInContraption(recvLocalPos, context.state, recvSlot);

            for (WireConnection conn : slotEntry.getValue().values()) {
                if (conn.linkMode() != WireLinkMode.LOCAL_RELATIVE) {
                    continue;
                }
                BlockPos srcLocalPos = PosUtil.toBlock(conn.resolveSourcePos(recvGrid));
                StructureTemplate.StructureBlockInfo srcInfo = blocks.get(srcLocalPos);
                if (srcInfo == null) {
                    continue;
                }
                Vec3 startLocal = anchorInContraption(srcLocalPos, srcInfo.state(), conn.sourceSlot());
                double span = startLocal.distanceTo(endLocal);
                if (span > cutoff) {
                    if (holdingTool) {
                        WireLevelRenderer.drawStub(consumer, pose, endLocal, startLocal, conn.colorRgb(), 0.85f);
                    }
                    continue;
                }

                float alpha = WireLevelRenderer.computeAlpha(
                        Math.max(Math.sqrt(actorCamDistSqr), span),
                        fadeStart,
                        cutoff
                );
                if (mode == BrasswireConfig.WireVisibilityMode.STUBS_ONLY) {
                    WireLevelRenderer.drawStub(consumer, pose, endLocal, startLocal, conn.colorRgb(), 0.85f);
                } else if (alpha > 0.02f) {
                    boolean sameBlock = srcLocalPos.equals(recvLocalPos);
                    int segments = sameBlock ? 6 : WireLevelRenderer.chooseLodSegments(actorCamDistSqr);
                    WireLevelRenderer.drawWireCurve(
                            consumer,
                            pose,
                            startLocal,
                            endLocal,
                            conn.colorRgb(),
                            alpha,
                            segments,
                            sameBlock
                    );
                }
            }
        }
    }

    private static Vec3 anchorInContraption(BlockPos localPos, BlockState state, int slot) {
        Vec3 offset = (state != null && state.hasProperty(AbstractWireBlock.FACE) && state.hasProperty(AbstractWireBlock.FACING))
                ? ChipGridGeometry.getSlotAnchorLocal(state, slot)
                : new Vec3(0.5, 0.5, 0.5);
        return new Vec3(
                localPos.getX() + offset.x,
                localPos.getY() + offset.y,
                localPos.getZ() + offset.z
        );
    }

    private static Map<Integer, Map<String, WireConnection>> extractConnectionsBySlot(CompoundTag nbt) {
        Map<Integer, Map<String, WireConnection>> out = new LinkedHashMap<>();
        if (nbt.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = nbt.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                if (st.contains("Connections", Tag.TAG_LIST)) {
                    int slot = ChipGridGeometry.clampSlot(st.getInt("Slot"));
                    Map<String, WireConnection> map = new LinkedHashMap<>();
                    AbstractWireBlockEntity.readConnectionsTag(st, "Connections", map);
                    if (!map.isEmpty()) {
                        out.put(slot, map);
                    }
                }
            }
        }
        if (nbt.contains("Connections", Tag.TAG_LIST)) {
            Map<String, WireConnection> map = new LinkedHashMap<>();
            AbstractWireBlockEntity.readConnectionsTag(nbt, "Connections", map);
            if (!map.isEmpty()) {
                out.put(0, map);
            }
        }
        return out;
    }
}
