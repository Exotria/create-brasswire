package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Ultra-low-lag {@link BlockEntityRenderer} for {@link WireScreenBlockEntity}.
 *
 * <p>FPS protection layers:
 * <ol>
 *     <li>Zero per-frame string formatting or Component allocation (reads pre-cached {@link WireScreenLayout.ScreenSnapshot}).</li>
 *     <li>Sable-aware distance culling ({@code screenRenderDistance}, default 32 blocks).</li>
 *     <li>Back-face camera plane culling (skips screens facing away from the player).</li>
 *     <li>Hard per-frame rendered screen budget ({@code maxRenderedScreensPerFrame}, default 64).</li>
 * </ol>
 */
public final class WireScreenRenderer implements BlockEntityRenderer<WireScreenBlockEntity> {

    private static int renderedThisFrame = 0;

    private final Font font;

    public WireScreenRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    public static void resetFrameBudget() {
        renderedThisFrame = 0;
    }

    @Override
    public int getViewDistance() {
        return BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? (int) Math.ceil(BrasswireConfig.CLIENT.screenRenderDistance.get())
                : 32;
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox(WireScreenBlockEntity be) {
        if (be != null && !be.isSpanSlave() && (be.getSpanWidth() > 1 || be.getSpanHeight() > 1)) {
            return com.exotria.createbrasswire.content.screen.ScreenSpanManager.computeSpanBoundsAabb(
                    be.getBlockPos(),
                    be.getBlockState(),
                    be.getSpanWidth(),
                    be.getSpanHeight(),
                    be.getSpanTileCol(),
                    be.getSpanTileRow()
            );
        }
        return new net.minecraft.world.phys.AABB(be != null ? be.getBlockPos() : net.minecraft.core.BlockPos.ZERO);
    }

    @Override
    public void render(
            WireScreenBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        if (be == null || be.isRemoved() || be.isSpanSlave()) {
            return;
        }
        int frameCap = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.maxRenderedScreensPerFrame.get()
                : 64;
        if (renderedThisFrame >= frameCap) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        net.minecraft.world.phys.AABB spanBounds = getRenderBoundingBox(be);
        Vec3 screenWorld = SableHelper.projectToGlobal(be.getLevel(), spanBounds.getCenter());
        double spanRadius = Math.sqrt(
                spanBounds.getXsize() * spanBounds.getXsize()
                        + spanBounds.getYsize() * spanBounds.getYsize()
                        + spanBounds.getZsize() * spanBounds.getZsize()
        ) * 0.5;
        double maxDist = (BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.screenRenderDistance.get()
                : 32.0) + spanRadius;
        if (camPos.distanceToSqr(screenWorld) > maxDist * maxDist) {
            return;
        }

        BlockState state = be.getBlockState();
        // Fast back-face cull for non-sublevel world blocks
        if (be.getLevel() != null && !SableHelper.isInSubLevel(be.getLevel(), be.getBlockPos())) {
            Vec3 normal = faceNormal(state);
            Vec3 toCam = camPos.subtract(screenWorld);
            if (toCam.x * normal.x + toCam.y * normal.y + toCam.z * normal.z < -0.15) {
                return;
            }
        }

        renderedThisFrame++;
        renderFaceContent(
                font, state, be.getMode(), be.getSnapshot(),
                be.getSpanWidth(), be.getSpanHeight(), be.getSpanTileCol(), be.getSpanTileRow(),
                poseStack, bufferSource
        );
    }

    /**
     * Renders pre-formatted screen content onto the front 14x14 display area of a flush 2px panel.
     * Shared by both stationary {@link WireScreenRenderer} and moving contraption actors.
     */
    public static void renderFaceContent(
            Font font,
            BlockState state,
            WireScreenLayout.ScreenMode mode,
            WireScreenLayout.ScreenSnapshot snap,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        renderFaceContent(font, state, mode, snap, 1, 1, 0, 0, poseStack, bufferSource);
    }

    public static void renderFaceContent(
            Font font,
            BlockState state,
            WireScreenLayout.ScreenMode mode,
            WireScreenLayout.ScreenSnapshot snap,
            int spanW,
            int spanH,
            int masterTileCol,
            int masterTileRow,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        if (font == null || state == null || snap == null) {
            return;
        }
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return;
        }

        poseStack.pushPose();
        alignToScreenFace(poseStack, state.getValue(AbstractWireBlock.FACE), state.getValue(AbstractWireBlock.FACING));

        // Work in a clean 120x120 virtual pixel coordinate system across the 14/16 block inner glass
        float scale = (14.0f / 16.0f) / 120.0f;
        poseStack.scale(scale, -scale, scale);

        if (spanW > 1 || spanH > 1) {
            com.exotria.createbrasswire.core.screen.ScreenSpanLayout.VirtualCanvasRect rect =
                    com.exotria.createbrasswire.core.screen.ScreenSpanLayout.computeVirtualCanvasRect(
                            spanW, spanH, masterTileCol, masterTileRow,
                            com.exotria.createbrasswire.core.screen.ScreenSpanLayout.ScaleMode.STRETCH
                    );
            poseStack.translate(rect.originX(), rect.originY(), 0.0f);
            // Bridge interior bezels with a solid dark glass backdrop
            drawFlatRect(bufferSource, poseStack.last().pose(), 0, 0, rect.fullW(), rect.fullH(), 0xFF0A0F18);
            float fit = Math.min(rect.fullW(), rect.fullH()) / 120.0f;
            float cxOff = (rect.fullW() - 120.0f * fit) * 0.5f;
            float cyOff = (rect.fullH() - 120.0f * fit) * 0.5f;
            poseStack.translate(cxOff, cyOff, 0.02f);
            poseStack.scale(fit, fit, 1.0f);
        } else {
            poseStack.translate(-60.0f, -60.0f, 0.0f);
        }

        int accent = snap.accentRgb() | 0xFF000000;
        int dimAccent = dimColor(snap.accentRgb()) | 0xFF000000;
        int fullBright = LightTexture.FULL_BRIGHT;
        Matrix4f mat = poseStack.last().pose();

        boolean hasHeader = !snap.header().isEmpty();
        if (hasHeader) {
            // Top header bar + thin separator line
            drawCentered(font, snap.header(), 60, 6, 1.0f, dimAccent, poseStack, bufferSource, fullBright);
            drawFlatRect(bufferSource, mat, 4, 18, 116, 19.5f, dimAccent);
        }

        switch (mode) {
            case SINGLE_VALUE -> {
                String main = snap.line1();
                int w = Math.max(1, font.width(main));
                float maxScale = hasHeader ? 2.6f : 3.2f;
                float textScale = Math.min(maxScale, 108.0f / w);
                int centerY = hasHeader ? 56 : (snap.line2().isEmpty() ? 60 : 50);
                drawCentered(font, main, 60, centerY - (int) (4.5f * textScale), textScale, accent, poseStack, bufferSource, fullBright);
                if (!snap.line2().isEmpty()) {
                    drawCentered(font, snap.line2(), 60, 96, 1.05f, 0xFF94A3B8, poseStack, bufferSource, fullBright);
                }
            }
            case DUAL_VALUE -> {
                if (hasHeader) {
                    drawFittedLeft(font, snap.line1(), 6, 30, 108, 1.45f, accent, poseStack, bufferSource, fullBright);
                    drawFlatRect(bufferSource, mat, 6, 62, 114, 63.0f, 0xFF1E293B);
                    drawFittedLeft(font, snap.line2(), 6, 74, 108, 1.45f, accent, poseStack, bufferSource, fullBright);
                } else {
                    drawFittedLeft(font, snap.line1(), 6, 20, 108, 1.65f, accent, poseStack, bufferSource, fullBright);
                    drawFlatRect(bufferSource, mat, 6, 58, 114, 59.5f, 0xFF1E293B);
                    drawFittedLeft(font, snap.line2(), 6, 72, 108, 1.65f, accent, poseStack, bufferSource, fullBright);
                }
            }
            case QUAD_TELEMETRY -> {
                int y0 = hasHeader ? 25 : 12;
                int step = hasHeader ? 23 : 27;
                float scaleMax = hasHeader ? 1.05f : 1.15f;
                drawFittedLeft(font, snap.line1(), 6, y0, 108, scaleMax, accent, poseStack, bufferSource, fullBright);
                drawFittedLeft(font, snap.line2(), 6, y0 + step, 108, scaleMax, accent, poseStack, bufferSource, fullBright);
                drawFittedLeft(font, snap.line3(), 6, y0 + step * 2, 108, scaleMax, accent, poseStack, bufferSource, fullBright);
                drawFittedLeft(font, snap.line4(), 6, y0 + step * 3, 108, scaleMax, accent, poseStack, bufferSource, fullBright);
            }
            case ANALOG_BAR -> {
                int valY = hasHeader ? 28 : 16;
                int pctY = hasHeader ? 31 : 19;
                int barTop = hasHeader ? 58 : 48;
                int barBot = hasHeader ? 82 : 76;
                // Numeric value + percentage
                drawFittedLeft(font, snap.line1(), 6, valY, 72, 1.45f, accent, poseStack, bufferSource, fullBright);
                drawFittedLeft(font, snap.line2(), 80, pctY, 34, 1.15f, 0xFFE2E8F0, poseStack, bufferSource, fullBright);
                // Bar background track + filled gauge
                drawFlatRect(bufferSource, mat, 6, barTop, 114, barBot, 0xFF1E293B);
                float fillW = (float) (104.0 * Math.max(0.0, Math.min(1.0, snap.barFraction())));
                if (fillW > 0.5f) {
                    drawFlatRect(bufferSource, mat, 8, barTop + 2, 8 + fillW, barBot - 2, accent);
                }
                if (!snap.line3().isEmpty()) {
                    drawCentered(font, snap.line3(), 60, hasHeader ? 94 : 90, 1.05f, 0xFF94A3B8, poseStack, bufferSource, fullBright);
                }
            }
        }

        poseStack.popPose();
    }

    public static boolean tryConsumeFrameBudget() {
        int frameCap = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.maxRenderedScreensPerFrame.get()
                : 64;
        if (renderedThisFrame >= frameCap) {
            return false;
        }
        renderedThisFrame++;
        return true;
    }

    public static void alignToScreenFace(PoseStack poseStack, AttachFace face, Direction facing) {
        alignToScreenFace(poseStack, face, facing, -0.371f);
    }

    public static void alignToScreenFace(PoseStack poseStack, AttachFace face, Direction facing, float frontSurfaceZ) {
        poseStack.translate(0.5, 0.5, 0.5);
        switch (face) {
            case FLOOR -> {
                float yRot = switch (facing) {
                    case SOUTH -> 180.0f;
                    case WEST -> 90.0f;
                    case EAST -> -90.0f;
                    default -> 0.0f;
                };
                poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
                poseStack.mulPose(Axis.XP.rotationDegrees(-90.0f));
                poseStack.translate(0.0, 0.0, frontSurfaceZ);
            }
            case CEILING -> {
                float yRot = switch (facing) {
                    case SOUTH -> 0.0f;
                    case WEST -> -90.0f;
                    case EAST -> 90.0f;
                    default -> 180.0f;
                };
                poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
                poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                poseStack.translate(0.0, 0.0, frontSurfaceZ);
            }
            case WALL -> {
                float yRot = switch (facing) {
                    case NORTH -> 180.0f;
                    case WEST -> -90.0f;
                    case EAST -> 90.0f;
                    default -> 0.0f; // SOUTH
                };
                poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
                // Panel sits 2px (0.125) from back wall => front surface is at z = -0.5 + 0.125 = -0.375
                poseStack.translate(0.0, 0.0, frontSurfaceZ);
            }
        }
    }

    static Vec3 faceNormal(BlockState state) {
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return new Vec3(0, 1, 0);
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) return new Vec3(0, 1, 0);
        if (face == AttachFace.CEILING) return new Vec3(0, -1, 0);
        Direction d = state.getValue(AbstractWireBlock.FACING);
        return new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    private static void drawCentered(
            Font font,
            String text,
            int centerX,
            int y,
            float scale,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int light
    ) {
        if (text == null || text.isEmpty()) return;
        poseStack.pushPose();
        poseStack.translate(centerX, y, 0.05f);
        poseStack.scale(scale, scale, 1.0f);
        float halfW = font.width(text) * 0.5f;
        font.drawInBatch(text, -halfW, 0, argb, false, poseStack.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        poseStack.popPose();
    }

    private static void drawFittedLeft(
            Font font,
            String text,
            int x,
            int y,
            float maxWidth,
            float maxScale,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int light
    ) {
        if (text == null || text.isEmpty()) return;
        int w = Math.max(1, font.width(text));
        float scale = Math.min(maxScale, maxWidth / w);
        poseStack.pushPose();
        poseStack.translate(x, y, 0.05f);
        poseStack.scale(scale, scale, 1.0f);
        font.drawInBatch(text, 0, 0, argb, false, poseStack.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        poseStack.popPose();
    }

    private static void drawFlatRect(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float y0,
            float x1,
            float y1,
            int argb
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.textBackground());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        vc.addVertex(mat, x0, y1, 0.02f).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1, y1, 0.02f).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1, y0, 0.02f).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x0, y0, 0.02f).setColor(r, g, b, a).setLight(light);
    }

    private static int dimColor(int rgb) {
        int r = (((rgb >> 16) & 0xFF) * 180) / 255;
        int g = (((rgb >> 8) & 0xFF) * 180) / 255;
        int b = ((rgb & 0xFF) * 180) / 255;
        return (r << 16) | (g << 8) | b;
    }
}
