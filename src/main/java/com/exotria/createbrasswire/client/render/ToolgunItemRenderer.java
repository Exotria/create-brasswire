package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.client.hud.BrasswireHudOverlay;
import com.exotria.createbrasswire.client.hud.LiveInspectState;
import com.exotria.createbrasswire.content.tool.SavedChipData;
import com.exotria.createbrasswire.content.tool.ToolgunMagazine;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipMagazineMath;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.OscilloscopeBuffer;
import com.exotria.createbrasswire.core.tool.ToolgunCrtLayout;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.core.tool.ToolgunScreenView;
import com.exotria.createbrasswire.network.InspectValuesPayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Custom 3D item renderer ({@link BlockEntityWithoutLevelRenderer}) for the Brass Toolgun.
 *
 * <p>Renders the baked 3D Toolgun model and then projects the live, full-bright Configurable
 * Diegetic CRT display (Persistent Mode Header, Diagnostics, Chip Magazine, 4-Channel Telemetry,
 * and Precision Lens Pocket Oscilloscope + Spectrum Sniffer) directly onto the angled glass face
 * of {@code top_crt_screen} on the 3D model itself.
 */
public final class ToolgunItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static ToolgunItemRenderer instance;
    private static volatile BakedModel baseModel;

    private final float[] scopeScratch = new float[OscilloscopeBuffer.CAPACITY];

    private ToolgunItemRenderer(BlockEntityRenderDispatcher dispatcher, EntityModelSet modelSet) {
        super(dispatcher, modelSet);
    }

    public static ToolgunItemRenderer getInstance() {
        if (instance == null) {
            Minecraft mc = Minecraft.getInstance();
            instance = new ToolgunItemRenderer(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
        }
        return instance;
    }

    public static void setBaseModel(BakedModel model) {
        baseModel = model;
    }

    /**
     * Cancels vanilla walking view-bobbing ({@code GameRenderer#bobView}) exclusively for the
     * held Brass Toolgun so its 3D CRT screen stays rock-steady while walking, without affecting
     * the world camera, offhand items, or other held tools.
     *
     * <p>Called from {@code IClientItemExtensions#applyForgeHandTransform} inside
     * {@code ItemInHandRenderer#renderArmWithItem}'s isolated {@code pushPose/popPose} block.
     */
    public static void cancelViewBob(
            PoseStack poseStack,
            net.minecraft.client.player.LocalPlayer player,
            float partialTick
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (player == null || !mc.options.bobView().get() || mc.getCameraEntity() != player) {
            return;
        }
        // Mirror GameRenderer#bobView exact formula
        float walkDelta = player.walkDist - player.walkDistO;
        float walkPhase = -(player.walkDist + walkDelta * partialTick);
        float bobAmp = net.minecraft.util.Mth.lerp(partialTick, player.oBob, player.bob);
        if (Math.abs(bobAmp) < 1e-6f) {
            return;
        }
        float bobTx = net.minecraft.util.Mth.sin(walkPhase * (float) Math.PI) * bobAmp * 0.5f;
        float bobTy = -Math.abs(net.minecraft.util.Mth.cos(walkPhase * (float) Math.PI) * bobAmp);
        float bobRz = net.minecraft.util.Mth.sin(walkPhase * (float) Math.PI) * bobAmp * 3.0f;
        float bobRx = Math.abs(net.minecraft.util.Mth.cos(walkPhase * (float) Math.PI - 0.2f) * bobAmp) * 5.0f;

        // Mirror ItemInHandRenderer#renderHandsWithItems pre-applied camera-lag sway
        float xBob = net.minecraft.util.Mth.lerp(partialTick, player.xBobO, player.xBob);
        float yBob = net.minecraft.util.Mth.lerp(partialTick, player.yBobO, player.yBob);
        float swayX = (player.getViewXRot(partialTick) - xBob) * 0.1f;
        float swayY = (player.getViewYRot(partialTick) - yBob) * 0.1f;

        // 1. Unwind look-lag sway, 2. Undo bobView in exact reverse matrix order, 3. Re-apply look-lag sway
        poseStack.mulPose(Axis.YP.rotationDegrees(-swayY));
        poseStack.mulPose(Axis.XP.rotationDegrees(-swayX));
        poseStack.mulPose(Axis.XP.rotationDegrees(-bobRx));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-bobRz));
        poseStack.translate(-bobTx, -bobTy, 0.0f);
        poseStack.mulPose(Axis.XP.rotationDegrees(swayX));
        poseStack.mulPose(Axis.YP.rotationDegrees(swayY));
    }

    /**
     * Wraps the baked {@code wiring_tool#inventory} model so {@link ItemRenderer} delegates to
     * {@link ToolgunItemRenderer} while preserving all JSON display transforms and lighting flags.
     */
    public static final class CustomBakedModel extends BakedModelWrapper<BakedModel> {
        public CustomBakedModel(BakedModel originalModel) {
            super(originalModel);
        }

        @Override
        public boolean isCustomRenderer() {
            return true;
        }

        @Override
        public BakedModel applyTransform(
                ItemDisplayContext cameraTransformType,
                PoseStack poseStack,
                boolean applyLeftHandTransform
        ) {
            // Apply the original model's JSON display transform, then return THIS wrapper so
            // ItemRenderer still sees isCustomRenderer() == true!
            originalModel.applyTransform(cameraTransformType, poseStack, applyLeftHandTransform);
            return this;
        }
    }

    @Override
    public void renderByItem(
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = baseModel;
        if (model != null) {
            ItemRenderer itemRenderer = mc.getItemRenderer();
            for (BakedModel pass : model.getRenderPasses(stack, true)) {
                for (RenderType renderType : pass.getRenderTypes(stack, true)) {
                    VertexConsumer vc = ItemRenderer.getFoilBufferDirect(
                            bufferSource, renderType, true, stack.hasFoil());
                    itemRenderer.renderModelLists(pass, stack, packedLight, packedOverlay, poseStack, vc);
                }
            }
        }

        if (displayContext == ItemDisplayContext.GROUND) {
            return;
        }

        renderCrtScreen(mc, stack, displayContext, poseStack, bufferSource);
    }

    private void renderCrtScreen(
            Minecraft mc,
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        Font font = mc.font;
        if (font == null) {
            return;
        }

        WiringToolSettings settings = WiringToolItem.getSettings(stack);
        ToolgunMode mode = settings.mode();
        boolean hasLens = WiringToolItem.hasPrecisionLens(stack);
        ToolgunScreenView view = settings.screenView().resolveAvailable(hasLens);

        poseStack.pushPose();
        // Align to top_crt_screen's exact pivot & -22.5 deg X tilt in [0..1] model space
        poseStack.translate(
                ToolgunCrtLayout.PIVOT_X / 16.0f,
                ToolgunCrtLayout.PIVOT_Y / 16.0f,
                ToolgunCrtLayout.PIVOT_Z / 16.0f
        );
        poseStack.mulPose(Axis.XP.rotationDegrees(ToolgunCrtLayout.TILT_X_DEGREES));
        float dx = (ToolgunCrtLayout.innerLeftUnits() - ToolgunCrtLayout.PIVOT_X) / 16.0f;
        float dy = (ToolgunCrtLayout.innerTopUnits() - ToolgunCrtLayout.PIVOT_Y) / 16.0f;
        float dz = (ToolgunCrtLayout.MODEL_TO_Z - ToolgunCrtLayout.PIVOT_Z) / 16.0f
                + ToolgunCrtLayout.SURFACE_Z_OFFSET;
        poseStack.translate(dx, dy, dz);
        // Virtual canvas: (0,0) top-left -> (CANVAS_W, CANVAS_H) bottom-right, +Z outward toward viewer
        poseStack.scale(ToolgunCrtLayout.scaleX(), -ToolgunCrtLayout.scaleY(), ToolgunCrtLayout.scaleX());

        Matrix4f mat = poseStack.last().pose();
        int W = ToolgunCrtLayout.CANVAS_W;
        int H = ToolgunCrtLayout.CANVAS_H;
        int accent = 0xFF000000 | mode.accentRgb();

        // Fast lightweight hotbar/GUI preview: dark phosphor glass + mode accent glow bar
        if (displayContext == ItemDisplayContext.GUI) {
            drawRect(bufferSource, mat, 0, 0, W, H, 0.01f, 0xEE061017);
            drawRect(bufferSource, mat, 0, 0, W, 24, 0.02f, accent);
            if (hasLens) {
                drawRect(bufferSource, mat, 10, 44, W - 10, 56, 0.02f, 0xFF34D399);
            }
            poseStack.popPose();
            return;
        }

        // 1. Deep dark CRT phosphor backdrop (glass scanline texture sits underneath)
        drawRect(bufferSource, mat, 0, 0, W, H, 0.0f, 0xEC050E15);

        // 2. Always-On Persistent Mode Header
        int headerH = ToolgunCrtLayout.HEADER_H;
        drawRect(bufferSource, mat, 0, 0, W, headerH, 0.35f, 0xF8101C2A);
        drawRect(bufferSource, mat, 0, headerH - 1.5f, W, headerH, 0.65f, accent);
        // Mode status LED pip
        drawRect(bufferSource, mat, 5, 6, 11, 14, 0.65f, accent);

        String modeTag = shortModeLabel(mode);
        drawText(font, modeTag, 15, 5, 1.35f, accent, poseStack, bufferSource, 1.35f);

        String rightTag = hasLens ? "[LENS]" : shortViewLabel(view);
        int rightColor = hasLens ? 0xFFC084FC : 0xFFCBD5E1;
        float rightScale = 1.0f;
        float rightW = font.width(rightTag) * rightScale;
        drawText(font, rightTag, W - rightW - 5, 7, rightScale, rightColor, poseStack, bufferSource, 1.35f);

        // 3. User-selectable main CRT view body
        Player player = mc.player;
        boolean liveLocalFeed = displayContext.firstPerson()
                || (player != null && (player.getMainHandItem() == stack || player.getOffhandItem() == stack));

        switch (view) {
            case DIAGNOSTICS -> renderDiagnosticsBody(font, stack, settings, mode, player, liveLocalFeed, poseStack, bufferSource, mat);
            case MAGAZINE -> renderMagazineBody(font, stack, settings, player, poseStack, bufferSource, mat);
            case TELEMETRY -> renderTelemetryBody(font, settings, liveLocalFeed, poseStack, bufferSource, mat);
            case OSCILLOSCOPE -> renderOscilloscopeBody(font, liveLocalFeed, poseStack, bufferSource, mat);
        }

        poseStack.popPose();
    }

    private void renderDiagnosticsBody(
            Font font,
            ItemStack stack,
            WiringToolSettings settings,
            ToolgunMode mode,
            Player player,
            boolean liveLocalFeed,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        int pad = ToolgunCrtLayout.PAD;
        int maxW = ToolgunCrtLayout.CANVAS_W - pad * 2;
        int y = ToolgunCrtLayout.HEADER_H + 6;

        String line1 = "";
        int line1Color = 0xFFE2E8F0;
        String line2 = "";
        int line2Color = 0xFF94A3B8;

        switch (mode) {
            case WIRE -> {
                String vis = settings.invisible() ? "HIDDEN" : "VISIBLE";
                String col = settings.customColor()
                        ? String.format(Locale.ROOT, "#%06X", settings.colorRgb())
                        : "AUTO";
                line1 = "WIRE: " + vis;
                line1Color = 0xFFFBBF24;
                line2 = "COLOR: " + col;
                line2Color = settings.customColor() ? (0xFF000000 | settings.colorRgb()) : 0xFFCBD5E1;
                // Render a crisp color swatch box on the right
                int swatchRgb = settings.customColor() ? (0xFF000000 | settings.colorRgb()) : 0xFFD97706;
                drawRect(buffers, mat, ToolgunCrtLayout.CANVAS_W - 24, y + 18, ToolgunCrtLayout.CANVAS_W - 7, y + 31, 0.55f, swatchRgb);
                drawOutline(buffers, mat, ToolgunCrtLayout.CANVAS_W - 24, y + 18, 17, 13, 1.0f, 0.85f, 0xCC94A3B8);
            }
            case CHIP_PLACER -> {
                ChipCatalogEntry entry = ChipCatalog.getOrDefault(settings.selectedChipId());
                int avail = player != null
                        ? ToolgunMagazine.getTotalAvailableCount(player, stack, entry.tier())
                        : ToolgunMagazine.getTierCount(stack, entry.tier());
                String stock = (player != null && player.getAbilities().instabuild) ? "INF" : String.valueOf(avail);
                line1 = entry.displayName();
                line1Color = 0xFF000000 | entry.tier().accentRgb();
                line2 = "TIER " + entry.tier().shortBadge() + "  STOCK: " + stock;
                line2Color = (player != null && !player.getAbilities().instabuild && avail <= 0)
                        ? 0xFFF87171 : 0xFFE2E8F0;
            }
            case CONCEAL, TIDY -> {
                line1 = settings.wholeBlockScope() ? "SCOPE: WHOLE BLOCK" : "SCOPE: SINGLE WIRE";
                line1Color = mode == ToolgunMode.TIDY ? 0xFFFBBF24 : 0xFFCBD5E1;
                line2 = "Shift+Scroll: Scope";
            }
            case COPY_PASTE -> {
                SavedChipData copied = stack.get(ModDataComponents.COPIED_CHIP_CONFIG.get());
                String tag = (copied != null && !copied.isEmpty())
                        ? (!copied.label().isEmpty() ? copied.label() : ChipCatalog.getOrDefault(copied.entryId()).displayName())
                        : "EMPTY";
                line1 = settings.pasteMode() ? "ACTION: PASTE" : "ACTION: COPY";
                line1Color = settings.pasteMode() ? 0xFF2DD4BF : 0xFF38BDF8;
                line2 = "BUF: " + tag;
            }
            case UTILITY -> {
                var sub = settings.utilitySubMode();
                line1 = "[" + sub.shortBadge() + "] " + Component.translatable(sub.nameTranslationKey()).getString();
                line1Color = 0xFF000000 | sub.accentRgb();
                line2 = switch (sub) {
                    case DUPLICATOR -> {
                        var bp = stack.get(ModDataComponents.COPIED_CIRCUIT_BOARD.get());
                        yield (bp != null && !bp.isEmpty())
                                ? (bp.slotCount() + "x " + bp.formatCostCompact())
                                : "No board copied";
                    }
                    case RULER -> {
                        var r = stack.get(ModDataComponents.RULER_STATE.get());
                        if (r != null && r.hasCompleteMeasurement()) {
                            yield String.format(Locale.ROOT, "DIST: %.2fm", r.computeMeasurement().distance());
                        }
                        yield (r != null && r.hasPointA()) ? "Point A locked" : "Click Point A";
                    }
                    case LINKER -> {
                        var lnk = stack.get(ModDataComponents.LINKED_TARGET.get());
                        yield (lnk != null && lnk.isValid()) ? lnk.target().formatCompact() : "No target linked";
                    }
                    default -> "Shift+Scroll: Sub-tool";
                };
            }
            case CONFIGURE -> {
                line1 = "DIRECT CONFIGURE";
                line1Color = 0xFF38BDF8;
                line2 = "R-Click any chip";
            }
            case TRACE -> {
                line1 = "FLOWCHART TRACE";
                line1Color = 0xFFA855F7;
                line2 = "R-Click to inspect";
            }
        }

        drawFittedText(font, line1, pad, y, maxW, 1.25f, line1Color, poseStack, buffers, 1.35f);
        drawFittedText(font, line2, pad, y + 18, maxW - (mode == ToolgunMode.WIRE ? 24 : 0), 1.05f, line2Color, poseStack, buffers, 1.35f);

        // Bottom live target box (shows aimed chip's live primary reading if aiming at a Brasswire node)
        int boxY = 68;
        int boxH = 38;
        drawRect(buffers, mat, pad, boxY, ToolgunCrtLayout.CANVAS_W - pad, boxY + boxH, 0.35f, 0xCC0A1922);
        drawOutline(buffers, mat, pad, boxY, maxW, boxH, 1.0f, 0.65f, 0x6638BDF8);

        InspectValuesPayload snap = liveLocalFeed ? LiveInspectState.getLatest() : null;
        if (snap != null) {
            drawFittedText(font, snap.title(), pad + 4, boxY + 5, maxW - 8, 1.05f, 0xFFFBBF24, poseStack, buffers, 1.35f);
            String valLine = "ACTIVE NODE";
            int valColor = 0xFF34D399;
            if (!snap.outputs().isEmpty()) {
                var out = snap.outputs().get(0);
                valLine = out.name() + ": " + out.valueText();
                valColor = 0xFF000000 | (out.colorRgb() & 0xFFFFFF);
            } else if (!snap.inputs().isEmpty()) {
                var in = snap.inputs().get(0);
                valLine = in.name() + ": " + in.valueText();
                valColor = 0xFF000000 | (in.colorRgb() & 0xFFFFFF);
            }
            drawFittedText(font, valLine, pad + 4, boxY + 20, maxW - 8, 1.1f, valColor, poseStack, buffers, 1.35f);
        } else {
            drawFittedText(font, "STANDBY", pad + 4, boxY + 6, maxW - 8, 1.05f, 0xFF94A3B8, poseStack, buffers, 1.35f);
            drawFittedText(font, "Shift+R: Wheel / Config", pad + 4, boxY + 21, maxW - 8, 0.95f, 0xFFCBD5E1, poseStack, buffers, 1.35f);
        }
    }

    private void renderMagazineBody(
            Font font,
            ItemStack stack,
            WiringToolSettings settings,
            Player player,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        int pad = ToolgunCrtLayout.PAD;
        int W = ToolgunCrtLayout.CANVAS_W;
        ChipTier[] tiers = ChipTier.values();
        int maxPerTier = ChipMagazineMath.SLOTS_PER_TIER * 64;
        boolean creative = player != null && player.getAbilities().instabuild;

        if (!settings.magazineBarGraph()) {
            int y = ToolgunCrtLayout.HEADER_H + 8;
            drawFittedText(font, "CHIP MAGAZINE STOCK", pad, y, W - pad * 2, 1.0f, 0xFF94A3B8, poseStack, buffers, 1.35f);
            for (int i = 0; i < tiers.length; i++) {
                ChipTier tier = tiers[i];
                int rowY = y + 18 + i * 21;
                int mag = ToolgunMagazine.getTierCount(stack, tier);
                int tot = player != null ? ToolgunMagazine.getTotalAvailableCount(player, stack, tier) : mag;
                int col = 0xFF000000 | tier.accentRgb();
                drawText(font, tier.shortBadge(), pad, rowY, 1.25f, col, poseStack, buffers, 1.35f);
                String num = creative ? "INF" : (mag + "  (Tot " + tot + ")");
                drawFittedText(font, num, pad + 30, rowY + 1, W - pad * 2 - 32, 1.15f, 0xFFE2E8F0, poseStack, buffers, 1.35f);
            }
            return;
        }

        int barLeft = pad + 26;
        int barW = W - barLeft - 42;
        for (int i = 0; i < tiers.length; i++) {
            ChipTier tier = tiers[i];
            int rowY = ToolgunCrtLayout.HEADER_H + 10 + i * 26;
            int mag = ToolgunMagazine.getTierCount(stack, tier);
            int tot = player != null ? ToolgunMagazine.getTotalAvailableCount(player, stack, tier) : mag;
            int col = 0xFF000000 | tier.accentRgb();

            drawText(font, tier.shortBadge(), pad, rowY + 3, 1.2f, col, poseStack, buffers, 1.35f);
            drawRect(buffers, mat, barLeft, rowY + 2, barLeft + barW, rowY + 15, 0.35f, 0xFF142230);
            float ratio = creative ? 1.0f : Math.max(0.0f, Math.min(1.0f, (float) mag / (float) maxPerTier));
            float fillW = (barW - 2) * ratio;
            if (fillW > 0.5f) {
                drawRect(buffers, mat, barLeft + 1, rowY + 3, barLeft + 1 + fillW, rowY + 14, 0.70f, col);
            }
            drawOutline(buffers, mat, barLeft, rowY + 2, barW, 13, 1.0f, 0.95f, 0x8894A3B8);

            String num = creative ? "INF" : (mag + "/" + tot);
            drawFittedText(font, num, barLeft + barW + 4, rowY + 4, 35, 1.0f, 0xFFE2E8F0, poseStack, buffers, 1.35f);
        }
    }

    private void renderTelemetryBody(
            Font font,
            WiringToolSettings settings,
            boolean liveLocalFeed,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        int pad = ToolgunCrtLayout.PAD;
        int W = ToolgunCrtLayout.CANVAS_W;
        int style = settings.telemetryDisplayStyle();
        InspectValuesPayload snap = liveLocalFeed ? LiveInspectState.getLatest() : null;

        if (snap == null || (snap.outputs().isEmpty() && snap.inputs().isEmpty())) {
            int y = ToolgunCrtLayout.HEADER_H + 12;
            drawFittedText(font, "TELEMETRY [" + WiringToolSettings.telemetryStyleLabel(style) + "]",
                    pad, y, W - pad * 2, 1.05f, 0xFF38BDF8, poseStack, buffers, 1.35f);
            drawRect(buffers, mat, pad, y + 18, W - pad, y + 54, 0.35f, 0xCC0A1922);
            drawOutline(buffers, mat, pad, y + 18, W - pad * 2, 36, 1.0f, 0.65f, 0x6638BDF8);
            drawFittedText(font, "Aim at chip to monitor", pad + 5, y + 25, W - pad * 2 - 10, 1.0f, 0xFFE2E8F0, poseStack, buffers, 1.35f);
            drawFittedText(font, "4 live channels standby", pad + 5, y + 39, W - pad * 2 - 10, 0.95f, 0xFF94A3B8, poseStack, buffers, 1.35f);
            return;
        }

        List<InspectValuesPayload.PortLine> lines = new ArrayList<>(4);
        lines.addAll(snap.outputs());
        lines.addAll(snap.inputs());
        int shown = Math.min(4, lines.size());
        for (int i = 0; i < shown; i++) {
            var pl = lines.get(i);
            int rowY = ToolgunCrtLayout.HEADER_H + 6 + i * 21;
            int col = 0xFF000000 | (pl.colorRgb() & 0xFFFFFF);
            drawFittedText(font, pl.name(), pad, rowY + 3, 50, 1.05f, col, poseStack, buffers, 1.35f);

            Double num = BrasswireHudOverlay.parseLeadingNumber(pl.valueText());
            switch (style) {
                case WiringToolSettings.TELEMETRY_BARGRAPH -> {
                    int bx = pad + 54;
                    int bw = 60;
                    float frac = num == null ? 0.0f : ToolgunCrtLayout.telemetryBarFraction(num);
                    drawRect(buffers, mat, bx, rowY + 3, bx + bw, rowY + 13, 0.35f, 0xFF142230);
                    if (frac > 0.01f) {
                        drawRect(buffers, mat, bx + 1, rowY + 4, bx + 1 + (bw - 2) * frac, rowY + 12, 0.70f, col);
                    }
                    drawOutline(buffers, mat, bx, rowY + 3, bw, 10, 0.8f, 0.95f, 0x6694A3B8);
                    drawFittedText(font, pl.valueText(), bx + bw + 3, rowY + 3, W - (bx + bw + 3) - pad, 0.95f, 0xFFE2E8F0, poseStack, buffers, 1.35f);
                }
                case WiringToolSettings.TELEMETRY_LAMP -> {
                    boolean lit = num != null
                            ? Math.abs(num) > 1e-6
                            : (!pl.valueText().isBlank() && !"0".equals(pl.valueText()));
                    drawRect(buffers, mat, pad + 56, rowY + 2, pad + 68, rowY + 13, 0.55f, lit ? 0xFF22C55E : 0xFF334155);
                    drawOutline(buffers, mat, pad + 56, rowY + 2, 12, 11, 0.9f, 0.85f, 0xAA94A3B8);
                    drawFittedText(font, lit ? "ACTIVE" : "IDLE", pad + 74, rowY + 3, 66, 1.05f, lit ? 0xFF4ADE80 : 0xFF64748B, poseStack, buffers, 1.35f);
                }
                default -> drawFittedText(font, pl.valueText(), pad + 54, rowY + 3, W - pad * 2 - 54, 1.1f, 0xFFE2E8F0, poseStack, buffers, 1.35f);
            }
        }
    }

    private void renderOscilloscopeBody(
            Font font,
            boolean liveLocalFeed,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        int sx = ToolgunCrtLayout.SCOPE_X;
        int sy = ToolgunCrtLayout.SCOPE_Y;
        int sw = ToolgunCrtLayout.SCOPE_W;
        int sh = ToolgunCrtLayout.SCOPE_H;

        // Recessed phosphor oscilloscope tube backdrop
        drawRect(buffers, mat, sx, sy, sx + sw, sy + sh, 0.30f, 0xFF031114);
        drawOutline(buffers, mat, sx, sy, sw, sh, 1.1f, 0.55f, 0xCC22D3EE);

        // Graticule grid (4 vertical divisions + center horizontal axis + quarter lines)
        for (int div = 1; div <= 3; div++) {
            float gx = sx + (sw * div) / 4.0f;
            drawRect(buffers, mat, gx - 0.4f, sy + 1, gx + 0.4f, sy + sh - 1, 0.50f, 0x2622D3EE);
        }
        drawRect(buffers, mat, sx + 1, sy + sh * 0.25f, sx + sw - 1, sy + sh * 0.25f + 0.7f, 0.50f, 0x2222D3EE);
        drawRect(buffers, mat, sx + 1, sy + sh * 0.75f, sx + sw - 1, sy + sh * 0.75f + 0.7f, 0.50f, 0x2222D3EE);
        drawRect(buffers, mat, sx + 1, sy + sh * 0.50f - 0.5f, sx + sw - 1, sy + sh * 0.50f + 0.5f, 0.50f, 0x4D22D3EE);

        OscilloscopeBuffer buffer = BrasswireHudOverlay.getScopeBuffer();
        int count = liveLocalFeed ? buffer.copyNormalized(scopeScratch) : 0;
        if (count >= 2) {
            int cap = OscilloscopeBuffer.CAPACITY;
            float prevX = ToolgunCrtLayout.scopePointX(0, cap);
            float prevY = ToolgunCrtLayout.scopePointY(scopeScratch[0]);
            for (int i = 1; i < count; i++) {
                float curX = ToolgunCrtLayout.scopePointX(i, cap);
                float curY = ToolgunCrtLayout.scopePointY(scopeScratch[i]);
                // Soft outer phosphor bloom + crisp bright emerald beam core
                drawLineSegment(buffers, mat, prevX, prevY, curX, curY, 2.2f, 0.80f, 0x4434D399);
                drawLineSegment(buffers, mat, prevX, prevY, curX, curY, 1.15f, 1.05f, 0xFF34D399);
                prevX = curX;
                prevY = curY;
            }
            // Bright phosphor electron-beam lead dot at newest sample
            drawRect(buffers, mat, prevX - 2.2f, prevY - 2.2f, prevX + 2.2f, prevY + 2.2f, 1.25f, 0xFFA7F3D0);
        } else {
            // Standby baseline trace when empty or displayed in an item frame
            float midY = sy + sh * 0.5f;
            drawRect(buffers, mat, sx + 3, midY - 0.8f, sx + sw - 3, midY + 0.8f, 0.90f, 0x8834D399);
        }

        // Readout rows below the oscilloscope screen
        int pad = ToolgunCrtLayout.PAD;
        int maxW = ToolgunCrtLayout.CANVAS_W - pad * 2;
        String valLine = liveLocalFeed
                ? String.format(Locale.ROOT, "VAL: %.2f  [%.1f..%.1f]", buffer.latest(), buffer.min(), buffer.max())
                : "SCOPE STANDBY";
        drawFittedText(font, valLine, pad + 1, sy + sh + 4, maxW, 1.0f, 0xFF34D399, poseStack, buffers, 1.35f);

        String snifferLine = liveLocalFeed
                ? BrasswireHudOverlay.getSnifferSnapshot().formatCompact()
                : "SNIFF: READY";
        drawFittedText(font, snifferLine, pad + 1, sy + sh + 16, maxW, 1.0f, 0xFFC084FC, poseStack, buffers, 1.35f);
    }

    private static String shortModeLabel(ToolgunMode mode) {
        return switch (mode) {
            case WIRE -> "WIRE";
            case CHIP_PLACER -> "PLACER";
            case CONFIGURE -> "CONFIG";
            case TRACE -> "TRACE";
            case CONCEAL -> "CONCEAL";
            case TIDY -> "TIDY";
            case COPY_PASTE -> "COPY";
            case UTILITY -> "UTILITY";
        };
    }

    private static String shortViewLabel(ToolgunScreenView view) {
        return switch (view) {
            case DIAGNOSTICS -> "DIAG";
            case MAGAZINE -> "MAG";
            case TELEMETRY -> "TEL";
            case OSCILLOSCOPE -> "SCOPE";
        };
    }

    private static void drawText(
            Font font,
            String text,
            float x,
            float y,
            float scale,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            float z
    ) {
        if (text == null || text.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.scale(scale, scale, 1.0f);
        font.drawInBatch(
                text,
                0,
                0,
                argb,
                false,
                poseStack.last().pose(),
                buffers,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
        );
        poseStack.popPose();
    }

    private static void drawFittedText(
            Font font,
            String text,
            float x,
            float y,
            float maxWidth,
            float maxScale,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            float z
    ) {
        if (text == null || text.isEmpty() || maxWidth <= 2.0f) {
            return;
        }
        int rawW = Math.max(1, font.width(text));
        float scale = Math.min(maxScale, maxWidth / rawW);
        drawText(font, text, x, y, scale, argb, poseStack, buffers, z);
    }

    private static void drawRect(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float y0,
            float x1,
            float y1,
            float z,
            int argb
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.textBackground());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        // CCW winding when viewed from +Z under Y-flipped virtual canvas
        vc.addVertex(mat, x0, y1, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1, y1, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1, y0, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x0, y0, z).setColor(r, g, b, a).setLight(light);
    }

    private static void drawOutline(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x,
            float y,
            float w,
            float h,
            float t,
            float z,
            int argb
    ) {
        drawRect(buffers, mat, x, y, x + w, y + t, z, argb);
        drawRect(buffers, mat, x, y + h - t, x + w, y + h, z, argb);
        drawRect(buffers, mat, x, y + t, x + t, y + h - t, z, argb);
        drawRect(buffers, mat, x + w - t, y + t, x + w, y + h - t, z, argb);
    }

    private static void drawLineSegment(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float y0,
            float x1,
            float y1,
            float halfWidth,
            float z,
            int argb
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1e-4f) {
            drawRect(buffers, mat, x0 - halfWidth, y0 - halfWidth, x0 + halfWidth, y0 + halfWidth, z, argb);
            return;
        }
        float nx = (-dy / len) * halfWidth;
        float ny = (dx / len) * halfWidth;

        VertexConsumer vc = buffers.getBuffer(RenderType.textBackground());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;

        // CCW winding when viewed from +Z under Y-flipped virtual canvas
        vc.addVertex(mat, x0 + nx, y0 + ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1 + nx, y1 + ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1 - nx, y1 - ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x0 - nx, y0 - ny, z).setColor(r, g, b, a).setLight(light);
    }
}
