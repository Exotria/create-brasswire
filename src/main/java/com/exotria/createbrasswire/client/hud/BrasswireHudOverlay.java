package com.exotria.createbrasswire.client.hud;

import com.exotria.createbrasswire.client.ClientToolgunInput;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.network.InspectValuesPayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.simibubi.create.content.equipment.goggles.GogglesItem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.InputEvent;

import java.util.List;

/**
 * Renders the Toolgun active mode pill, Shift+Right-click radial hold indicator, crosshair-adjacent
 * Port Selector (in {@link ToolgunMode#WIRE} mode) or Configure prompt (in {@link ToolgunMode#CONFIGURE}),
 * and Live Inspection telemetry panel (when holding the Wiring Tool OR wearing Create's Engineer's Goggles),
 * with full per-slot support for multi-chip {@link WireGateBlock} surfaces.
 */
public final class BrasswireHudOverlay {

    private record AimedTarget(BlockPos pos, int slot, AbstractWireBlockEntity be, WireNode node) {}

    private static final com.exotria.createbrasswire.core.tool.OscilloscopeBuffer SCOPE_BUFFER =
            new com.exotria.createbrasswire.core.tool.OscilloscopeBuffer();
    private static final float[] SCOPE_SCRATCH =
            new float[com.exotria.createbrasswire.core.tool.OscilloscopeBuffer.CAPACITY];

    public record SnifferSnapshot(boolean hasSignal, double distance, String bearing, int nodeCount) {
        public static final SnifferSnapshot EMPTY = new SnifferSnapshot(false, 0.0, "--", 0);

        public String formatCompact() {
            if (!hasSignal) {
                return "SNIFF: 0 nodes";
            }
            return String.format(java.util.Locale.ROOT, "SNIFF: %.0fm %s (%d)", distance, bearing, nodeCount);
        }
    }

    private static SnifferSnapshot cachedSniffer = SnifferSnapshot.EMPTY;
    private static int snifferTickCounter = 0;

    private BrasswireHudOverlay() {}

    public static com.exotria.createbrasswire.core.tool.OscilloscopeBuffer getScopeBuffer() {
        return SCOPE_BUFFER;
    }

    public static SnifferSnapshot getSnifferSnapshot() {
        return cachedSniffer;
    }

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            LiveInspectState.clear();
            SCOPE_BUFFER.clear();
            cachedSniffer = SnifferSnapshot.EMPTY;
            return;
        }
        ItemStack heldTool = getHeldWiringTool(player);
        boolean canInspect = !heldTool.isEmpty() || GogglesItem.isWearingGoggles(player);
        if (!canInspect) {
            LiveInspectState.setTarget(null, 0);
            return;
        }
        AimedTarget aimed = getAimedTarget(mc);
        if (aimed == null) {
            LiveInspectState.setTarget(null, 0);
        } else {
            LiveInspectState.setTarget(aimed.pos(), aimed.slot());
        }

        // Feed Pocket Oscilloscope ring buffer & 5 Hz Spectrum Sniffer cache while viewing Oscilloscope with Precision Lens
        if (!heldTool.isEmpty()
                && WiringToolItem.hasPrecisionLens(heldTool)
                && WiringToolItem.getSettings(heldTool).screenView()
                        == com.exotria.createbrasswire.core.tool.ToolgunScreenView.OSCILLOSCOPE) {
            SCOPE_BUFFER.push(samplePrimaryNumericValue());
            if ((snifferTickCounter++ % 4) == 0) {
                cachedSniffer = computeSnifferSnapshot(player);
            }
        }
    }

    private static SnifferSnapshot computeSnifferSnapshot(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return SnifferSnapshot.EMPTY;
        }
        var nodes = com.exotria.createbrasswire.client.render.ClientWireRegistry.getNodes(mc.level);
        if (nodes.isEmpty()) {
            return SnifferSnapshot.EMPTY;
        }
        BlockPos nearest = null;
        double bestDistSqr = Double.MAX_VALUE;
        net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
        for (BlockPos p : nodes) {
            double d2 = p.distToCenterSqr(eye.x, eye.y, eye.z);
            if (d2 < bestDistSqr) {
                bestDistSqr = d2;
                nearest = p;
            }
        }
        if (nearest == null) {
            return SnifferSnapshot.EMPTY;
        }
        double dist = Math.sqrt(bestDistSqr);
        String dir = com.exotria.createbrasswire.core.tool.ToolgunReachMath.compassBearing(
                nearest.getX() + 0.5 - eye.x, nearest.getZ() + 0.5 - eye.z);
        return new SnifferSnapshot(true, dist, dir, nodes.size());
    }

    private static double samplePrimaryNumericValue() {
        InspectValuesPayload snap = LiveInspectState.getLatest();
        if (snap == null) {
            return 0.0;
        }
        for (InspectValuesPayload.PortLine out : snap.outputs()) {
            Double parsed = parseLeadingNumber(out.valueText());
            if (parsed != null) return parsed;
        }
        for (InspectValuesPayload.PortLine in : snap.inputs()) {
            Double parsed = parseLeadingNumber(in.valueText());
            if (parsed != null) return parsed;
        }
        return 0.0;
    }

    public static Double parseLeadingNumber(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim();
        if (t.startsWith("(") && t.contains(",")) {
            t = t.substring(1, t.indexOf(',')).trim();
        }
        try {
            double v = Double.parseDouble(t);
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static boolean shouldUseSplitPicker(WireNode node) {
        return com.exotria.createbrasswire.config.BrasswireConfig.CLIENT_SPEC.isLoaded()
                && com.exotria.createbrasswire.config.BrasswireConfig.CLIENT.useSplitPortPicker.get()
                && com.exotria.createbrasswire.core.tool.PortPickerModel.shouldUseSplitPicker(node);
    }

    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) {
            return;
        }
        ItemStack tool = getHeldWiringTool(player);
        if (tool.isEmpty()) {
            return;
        }
        ToolgunMode mode = WiringToolItem.getMode(tool);

        // Wire mode is privileged to capture plain scrollwheel whenever hovering over any wireable block/chip
        // so players can select ports instantly without holding Shift or accidentally swapping hotbar items.
        if (mode == ToolgunMode.WIRE) {
            AimedTarget aimed = getAimedTarget(mc);
            if (aimed == null || shouldUseSplitPicker(aimed.node())) {
                return;
            }
            PendingWireSelection pending = tool.get(ModDataComponents.PENDING_WIRE.get());
            PortDirection dir = (pending == null) ? PortDirection.INPUT : PortDirection.OUTPUT;
            PortSelectorState.ensureTarget(aimed.pos(), aimed.slot(), dir);
            List<PortSpec> ports = PortSelectorState.getPortsFor(aimed.node(), dir, pending, mc.level);
            if (ports.size() > 1) {
                int delta = event.getScrollDeltaY() > 0 ? -1 : 1;
                PortSelectorState.scroll(delta, ports.size());
            }
            event.setCanceled(true);
            return;
        }

        // Other Toolgun modes keep Shift+Scroll so plain scrollwheel still switches hotbar slots normally.
        if (!(player.isShiftKeyDown() || mc.options.keyShift.isDown())) {
            return;
        }
        if (mode == ToolgunMode.CHIP_PLACER) {
            int delta = event.getScrollDeltaY() > 0 ? -1 : 1;
            com.exotria.createbrasswire.content.tool.WiringToolSettings cur = WiringToolItem.getSettings(tool);
            String nextId = com.exotria.createbrasswire.core.tool.ChipMagazineMath.cycleFavorite(
                    cur.favoriteChipIds(), cur.selectedChipId(), delta);
            if (!nextId.equals(cur.selectedChipId())) {
                com.exotria.createbrasswire.content.tool.WiringToolSettings next = cur.withSelectedChip(nextId);
                tool.set(ModDataComponents.TOOL_SETTINGS.get(), next);
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new com.exotria.createbrasswire.network.ToolSettingsPayload(next));
                com.exotria.createbrasswire.core.tool.ChipCatalogEntry entry =
                        com.exotria.createbrasswire.core.tool.ChipCatalog.getOrDefault(nextId);
                player.playSound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.35f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.favorite_selected",
                        entry.displayName(),
                        entry.tier().shortBadge()), true);
            }
            event.setCanceled(true);
            return;
        }
        if (mode == ToolgunMode.CONCEAL || mode == ToolgunMode.TIDY) {
            com.exotria.createbrasswire.content.tool.WiringToolSettings cur = WiringToolItem.getSettings(tool);
            com.exotria.createbrasswire.content.tool.WiringToolSettings next = cur.withWholeBlockScope(!cur.wholeBlockScope());
            tool.set(ModDataComponents.TOOL_SETTINGS.get(), next);
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.exotria.createbrasswire.network.ToolSettingsPayload(next));
            player.playSound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.3f);
            player.displayClientMessage(Component.translatable(
                    next.wholeBlockScope()
                            ? "message.create_brasswire.scope_whole_block"
                            : "message.create_brasswire.scope_single_wire"), true);
            event.setCanceled(true);
            return;
        }
        if (mode == ToolgunMode.COPY_PASTE) {
            com.exotria.createbrasswire.content.tool.WiringToolSettings cur = WiringToolItem.getSettings(tool);
            com.exotria.createbrasswire.content.tool.WiringToolSettings next = cur.withPasteMode(!cur.pasteMode());
            tool.set(ModDataComponents.TOOL_SETTINGS.get(), next);
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.exotria.createbrasswire.network.ToolSettingsPayload(next));
            player.playSound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.3f);
            player.displayClientMessage(Component.translatable(
                    next.pasteMode()
                            ? "message.create_brasswire.submode_paste"
                            : "message.create_brasswire.submode_copy"), true);
            event.setCanceled(true);
            return;
        }
        if (mode == ToolgunMode.UTILITY) {
            int delta = event.getScrollDeltaY() > 0 ? -1 : 1;
            com.exotria.createbrasswire.content.tool.WiringToolSettings cur = WiringToolItem.getSettings(tool);
            com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode nextSub = cur.utilitySubMode().step(delta);
            com.exotria.createbrasswire.content.tool.WiringToolSettings next = cur.withUtilitySubMode(nextSub);
            tool.set(ModDataComponents.TOOL_SETTINGS.get(), next);
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.exotria.createbrasswire.network.ToolSettingsPayload(next));
            player.playSound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.35f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.utility_submode_switched",
                    Component.translatable(nextSub.nameTranslationKey())), true);
            event.setCanceled(true);
        }
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        ItemStack tool = getHeldWiringTool(player);
        boolean holdingTool = !tool.isEmpty();
        boolean wearingGoggles = GogglesItem.isWearingGoggles(player);
        if (!holdingTool && !wearingGoggles) {
            return;
        }

        Font font = mc.font;
        int centerX = graphics.guiWidth() / 2;
        int centerY = graphics.guiHeight() / 2;
        ToolgunMode mode = holdingTool ? WiringToolItem.getMode(tool) : ToolgunMode.WIRE;

        // 0. Optional accessibility 2D mirror (off by default — the live screen renders directly on the 3D Toolgun CRT)
        if (holdingTool && mc.screen == null) {
            if (com.exotria.createbrasswire.config.BrasswireConfig.CLIENT_SPEC.isLoaded()
                    && com.exotria.createbrasswire.config.BrasswireConfig.CLIENT.toolgunHudMirror.get()) {
                renderToolgunModeBadge(graphics, font, mode, tool, player);
            }
            float holdProgress = ClientToolgunInput.getHoldProgress();
            if (holdProgress > 0.0f) {
                int barW = 32;
                int bx = centerX - barW / 2;
                int by = centerY + 11;
                graphics.fill(bx - 1, by - 1, bx + barW + 1, by + 4, 0xCC0F172A);
                int fillW = Math.max(1, Math.round(barW * holdProgress));
                graphics.fill(bx, by, bx + fillW, by + 3, 0xFFF59E0B);
            }
        }

        AimedTarget aimed = getAimedTarget(mc);
        if (aimed == null) {
            return;
        }

        // 1. Mode-specific crosshair panel (right of crosshair, only when holding Wiring Tool)
        if (holdingTool) {
            if (mode == ToolgunMode.WIRE) {
                PendingWireSelection pending = tool.get(ModDataComponents.PENDING_WIRE.get());
                if (shouldUseSplitPicker(aimed.node())) {
                    int px = centerX + 14;
                    int py = centerY - 14;
                    String title = Component.translatable("hud.create_brasswire.split_picker_title",
                            aimed.node().getPorts().size()).getString();
                    String action = Component.translatable(pending == null
                            ? "hud.create_brasswire.split_picker_action_in"
                            : "hud.create_brasswire.split_picker_action_out").getString();
                    int boxW = Math.max(font.width(title), font.width(action)) + 12;
                    graphics.fill(px - 4, py - 4, px - 4 + boxW, py + 22, 0xCC121418);
                    graphics.renderOutline(px - 4, py - 4, boxW, 26, 0xCCD97706);
                    graphics.drawString(font, title, px, py, 0xFFF59E0B, false);
                    graphics.drawString(font, action, px, py + 11, 0xFFE2E8F0, false);
                } else {
                    PortDirection dir = (pending == null) ? PortDirection.INPUT : PortDirection.OUTPUT;
                    PortSelectorState.ensureTarget(aimed.pos(), aimed.slot(), dir);
                    List<PortSpec> ports = PortSelectorState.getPortsFor(aimed.node(), dir, pending, mc.level);
                    int selectedIdx = PortSelectorState.getSelectedIndex(ports.size());

                    String header = Component.translatable(dir == PortDirection.INPUT
                            ? "hud.create_brasswire.select_input"
                            : "hud.create_brasswire.select_output").getString();
                    int boxW = Math.max(152, font.width(header) + 10);
                    for (PortSpec spec : ports) {
                        boxW = Math.max(boxW, font.width("> " + spec.displayName()) + 12);
                    }
                    int boxH = 12 + Math.max(1, ports.size()) * 11 + 8;
                    int px = centerX + 14;
                    int py = Math.max(8, Math.min(graphics.guiHeight() - boxH - 8, centerY - boxH / 2 + 4));
                    graphics.fill(px - 4, py - 4, px - 4 + boxW, py - 4 + boxH, 0xCC121418);
                    graphics.renderOutline(px - 4, py - 4, boxW, boxH, 0x99D97706);
                    graphics.drawString(font, header, px, py, 0xF59E0B, false);
                    py += 12;
                    if (ports.isEmpty()) {
                        graphics.drawString(font, Component.translatable("hud.create_brasswire.no_compatible_ports"), px, py, 0x94A3B8, false);
                    } else {
                        for (int i = 0; i < ports.size(); i++) {
                            PortSpec spec = ports.get(i);
                            boolean sel = (i == selectedIdx);
                            if (sel) {
                                graphics.fill(px - 2, py - 1, px - 4 + boxW - 2, py + 9, 0x55FBBF24);
                            }
                            String prefix = sel ? "> " : "  ";
                            graphics.drawString(font, prefix + spec.displayName(), px, py, spec.type().colorRgb(), false);
                            py += 11;
                        }
                    }
                }
            } else if (mode == ToolgunMode.CONFIGURE) {
                int px = centerX + 14;
                int py = centerY - 14;
                String title = Component.translatable("hud.create_brasswire.configure_title").getString();
                String action = Component.translatable("hud.create_brasswire.configure_action").getString();
                int boxW = Math.max(font.width(title), font.width(action)) + 12;
                graphics.fill(px - 4, py - 4, px - 4 + boxW, py + 22, 0xCC121418);
                graphics.renderOutline(px - 4, py - 4, boxW, 26, 0xCC38BDF8);
                graphics.drawString(font, title, px, py, 0x38BDF8, false);
                graphics.drawString(font, action, px, py + 11, 0xE2E8F0, false);
            } else if (mode == ToolgunMode.TRACE) {
                int px = centerX + 14;
                int py = centerY - 14;
                String title = Component.translatable("hud.create_brasswire.trace_title").getString();
                String action = Component.translatable("hud.create_brasswire.trace_action").getString();
                int boxW = Math.max(font.width(title), font.width(action)) + 12;
                graphics.fill(px - 4, py - 4, px - 4 + boxW, py + 22, 0xCC121418);
                graphics.renderOutline(px - 4, py - 4, boxW, 26, 0xCCA855F7);
                graphics.drawString(font, title, px, py, 0xFFA855F7, false);
                graphics.drawString(font, action, px, py + 11, 0xFFE2E8F0, false);
            }
        }

        // 2. Live Inspection HUD (left of crosshair, for both Wiring Tool & Create Engineer's Goggles)
        InspectValuesPayload snap = LiveInspectState.getLatest();
        if (snap != null && snap.pos().equals(aimed.pos()) && snap.slot() == aimed.slot()) {
            int lineCount = 1 + snap.inputs().size() + snap.outputs().size() + (snap.badges().isEmpty() ? 0 : 1);
            int boxW = 186;
            int ix = holdingTool ? Math.max(6, centerX - 14 - boxW) : centerX + 14;
            int iy = centerY - 24;
            int boxH = lineCount * 11 + 10;
            graphics.fill(ix - 4, iy - 4, ix + boxW, iy - 4 + boxH, 0xCC121418);
            graphics.renderOutline(ix - 4, iy - 4, boxW + 4, boxH, 0x99D97706);
            graphics.drawString(font, trimWidth(font, snap.title(), boxW - 4), ix, iy, 0xFBBF24, false);
            iy += 12;
            for (InspectValuesPayload.PortLine in : snap.inputs()) {
                String txt = "IN " + in.name() + ": " + in.valueText() + (in.sourceInfo().isEmpty() ? "" : " " + in.sourceInfo());
                graphics.drawString(font, trimWidth(font, txt, boxW - 4), ix, iy, in.colorRgb(), false);
                iy += 11;
            }
            for (InspectValuesPayload.PortLine out : snap.outputs()) {
                String txt = "OUT " + out.name() + ": " + out.valueText();
                graphics.drawString(font, trimWidth(font, txt, boxW - 4), ix, iy, out.colorRgb(), false);
                iy += 11;
            }
            if (!snap.badges().isEmpty()) {
                String badgeText = String.join(" | ", snap.badges());
                graphics.drawString(font, trimWidth(font, badgeText, boxW - 4), ix, iy, 0xF87171, false);
            }
        }
    }

    private static void renderToolgunModeBadge(
            GuiGraphics graphics,
            Font font,
            ToolgunMode mode,
            ItemStack tool,
            Player player
    ) {
        com.exotria.createbrasswire.content.tool.WiringToolSettings settings = WiringToolItem.getSettings(tool);
        boolean hasLens = WiringToolItem.hasPrecisionLens(tool);
        com.exotria.createbrasswire.core.tool.ToolgunScreenView view =
                settings.screenView().resolveAvailable(hasLens);

        String modeLine = "[" + mode.shortGlyph() + "] "
                + Component.translatable(mode.nameTranslationKey()).getString();
        String lensBadge = hasLens ? " [LENS]" : "";
        String subLine = null;
        int subColor = 0xFFE2E8F0;
        String hintLine = Component.translatable("hud.create_brasswire.toolgun_hint").getString();

        if (mode == ToolgunMode.CHIP_PLACER) {
            com.exotria.createbrasswire.core.tool.ChipCatalogEntry entry =
                    com.exotria.createbrasswire.core.tool.ChipCatalog.getOrDefault(settings.selectedChipId());
            int avail = com.exotria.createbrasswire.content.tool.ToolgunMagazine
                    .getTotalAvailableCount(player, tool, entry.tier());
            String stockStr = player.getAbilities().instabuild
                    ? Component.translatable("ui.create_brasswire.chip_browser.creative_free").getString()
                    : String.valueOf(avail);
            subLine = entry.displayName() + " [" + entry.tier().shortBadge() + ": " + stockStr + "]";
            subColor = (!player.getAbilities().instabuild && avail <= 0)
                    ? 0xFFF87171
                    : (0xFF000000 | entry.tier().accentRgb());
            hintLine = Component.translatable("hud.create_brasswire.placer_hint").getString();
        } else if (mode == ToolgunMode.CONCEAL) {
            subLine = Component.translatable(settings.wholeBlockScope()
                    ? "hud.create_brasswire.scope_whole_block"
                    : "hud.create_brasswire.scope_single_wire").getString();
            subColor = 0xFFCBD5E1;
            hintLine = Component.translatable("hud.create_brasswire.conceal_hint").getString();
        } else if (mode == ToolgunMode.TIDY) {
            subLine = Component.translatable(settings.wholeBlockScope()
                    ? "hud.create_brasswire.scope_whole_block"
                    : "hud.create_brasswire.scope_single_wire").getString();
            subColor = 0xFFFBBF24;
            hintLine = Component.translatable("hud.create_brasswire.tidy_hint").getString();
        } else if (mode == ToolgunMode.COPY_PASTE) {
            com.exotria.createbrasswire.content.tool.SavedChipData copied =
                    tool.get(ModDataComponents.COPIED_CHIP_CONFIG.get());
            String copiedTag = (copied != null && !copied.isEmpty())
                    ? (!copied.label().isEmpty() ? copied.label()
                    : com.exotria.createbrasswire.core.tool.ChipCatalog.getOrDefault(copied.entryId()).displayName())
                    : "Empty";
            subLine = (settings.pasteMode() ? "Paste" : "Copy") + " [" + copiedTag + "]";
            subColor = settings.pasteMode() ? 0xFF2DD4BF : 0xFF38BDF8;
            hintLine = Component.translatable("hud.create_brasswire.copypaste_hint").getString();
        } else if (mode == ToolgunMode.UTILITY) {
            var sub = settings.utilitySubMode();
            String subName = Component.translatable(sub.nameTranslationKey()).getString();
            String detail = "";
            switch (sub) {
                case DUPLICATOR -> {
                    var bp = tool.get(ModDataComponents.COPIED_CIRCUIT_BOARD.get());
                    detail = (bp != null && !bp.isEmpty())
                            ? " [" + bp.slotCount() + "x " + bp.formatCostCompact() + "]"
                            : " [Empty]";
                }
                case RULER -> {
                    var r = tool.get(ModDataComponents.RULER_STATE.get());
                    if (r != null && r.hasCompleteMeasurement()) {
                        detail = String.format(java.util.Locale.ROOT, " [%.2fm]", r.computeMeasurement().distance());
                    } else if (r != null && r.hasPointA()) {
                        detail = " [A set]";
                    }
                }
                case LINKER -> {
                    var lnk = tool.get(ModDataComponents.LINKED_TARGET.get());
                    if (lnk != null && lnk.isValid()) {
                        detail = " [" + lnk.target().formatCompact() + "]";
                    }
                }
                default -> {}
            }
            subLine = "[" + sub.shortBadge() + "] " + subName + detail;
            subColor = 0xFF000000 | sub.accentRgb();
            hintLine = Component.translatable(sub.hintTranslationKey()).getString();
        } else if (mode == ToolgunMode.WIRE) {
            String colorStr = settings.customColor()
                    ? String.format(java.util.Locale.ROOT, "#%06X", settings.colorRgb())
                    : "Auto";
            subLine = "Wire: " + (settings.invisible() ? "Hidden" : "Visible") + " | " + colorStr;
            subColor = settings.customColor() ? (0xFF000000 | settings.colorRgb()) : 0xFFE2E8F0;
        }

        int bodyH = switch (view) {
            case DIAGNOSTICS -> (subLine != null ? 24 : 13);
            case MAGAZINE -> settings.magazineBarGraph() ? 42 : 24;
            case TELEMETRY -> 48;
            case OSCILLOSCOPE -> 54;
        };
        int headerH = 15;
        int minW = switch (view) {
            case DIAGNOSTICS -> Math.max(font.width(modeLine + lensBadge), font.width(hintLine)) + 14;
            case MAGAZINE, TELEMETRY, OSCILLOSCOPE -> 196;
        };
        if (subLine != null && view == com.exotria.createbrasswire.core.tool.ToolgunScreenView.DIAGNOSTICS) {
            minW = Math.max(minW, font.width(subLine) + 14);
        }
        int boxW = Math.max(160, Math.min(graphics.guiWidth() - 12, minW));
        int boxH = headerH + bodyH + 4;
        int x = Math.max(6, graphics.guiWidth() - boxW - 8);
        int hotbarRight = graphics.guiWidth() / 2 + 95;
        int bottomMargin = (x < hotbarRight) ? 28 : 8;
        int y = Math.max(6, graphics.guiHeight() - boxH - bottomMargin);

        int accent = mode.accentRgb();
        // Riveted brass diegetic screen housing
        graphics.fill(x - 1, y - 1, x + boxW + 1, y + boxH + 1, 0xCC78521D);
        graphics.fill(x, y, x + boxW, y + boxH, 0xDC0F141B);
        graphics.renderOutline(x, y, boxW, boxH, 0xE6D9A441);

        // Always-On Persistent Mode Header strip
        graphics.fill(x + 1, y + 1, x + boxW - 1, y + headerH, 0xEE1A212B);
        graphics.fill(x + 1, y + headerH, x + boxW - 1, y + headerH + 1, 0x99D9A441);
        graphics.fill(x + 4, y + 5, x + 8, y + 10, 0xFF000000 | accent);
        graphics.drawString(font, modeLine, x + 11, y + 4, 0xFF000000 | accent, false);
        if (hasLens) {
            int lw = font.width("[LENS]");
            graphics.drawString(font, "[LENS]", x + boxW - lw - 5, y + 4, 0xFFA855F7, false);
        } else {
            String viewTag = Component.translatable(view.nameTranslationKey()).getString();
            int vw = font.width(viewTag);
            if (11 + font.width(modeLine) + 8 + vw < boxW) {
                graphics.drawString(font, viewTag, x + boxW - vw - 5, y + 4, 0xFF94A3B8, false);
            }
        }

        int bodyY = y + headerH + 3;
        switch (view) {
            case DIAGNOSTICS -> {
                if (subLine != null) {
                    graphics.drawString(font, trimWidth(font, subLine, boxW - 10), x + 5, bodyY, subColor, false);
                    graphics.drawString(font, trimWidth(font, hintLine, boxW - 10), x + 5, bodyY + 11, 0xFF94A3B8, false);
                } else {
                    graphics.drawString(font, trimWidth(font, hintLine, boxW - 10), x + 5, bodyY, 0xFF94A3B8, false);
                }
            }
            case MAGAZINE -> renderMagazineScreenBody(graphics, font, tool, player, x + 5, bodyY, boxW - 10, settings.magazineBarGraph());
            case TELEMETRY -> renderTelemetryScreenBody(graphics, font, x + 5, bodyY, boxW - 10, settings.telemetryDisplayStyle());
            case OSCILLOSCOPE -> renderOscilloscopeScreenBody(graphics, font, player, x + 5, bodyY, boxW - 10);
        }
    }

    private static void renderMagazineScreenBody(
            GuiGraphics graphics,
            Font font,
            ItemStack tool,
            Player player,
            int x,
            int y,
            int w,
            boolean barGraph
    ) {
        var tiers = com.exotria.createbrasswire.core.tool.ChipTier.values();
        int maxPerTier = com.exotria.createbrasswire.core.tool.ChipMagazineMath.SLOTS_PER_TIER * 64;
        if (!barGraph) {
            int t1 = com.exotria.createbrasswire.content.tool.ToolgunMagazine.getTierCount(tool, tiers[0]);
            int t2 = com.exotria.createbrasswire.content.tool.ToolgunMagazine.getTierCount(tool, tiers[1]);
            int t3 = com.exotria.createbrasswire.content.tool.ToolgunMagazine.getTierCount(tool, tiers[2]);
            String line1 = "Mag  T1:" + t1 + "  T2:" + t2 + "  T3:" + t3;
            int tot1 = com.exotria.createbrasswire.content.tool.ToolgunMagazine.getTotalAvailableCount(player, tool, tiers[0]);
            int tot2 = com.exotria.createbrasswire.content.tool.ToolgunMagazine.getTotalAvailableCount(player, tool, tiers[1]);
            int tot3 = com.exotria.createbrasswire.content.tool.ToolgunMagazine.getTotalAvailableCount(player, tool, tiers[2]);
            String line2 = player.getAbilities().instabuild
                    ? "Total: Creative (Unlimited)"
                    : "Total T1:" + tot1 + "  T2:" + tot2 + "  T3:" + tot3;
            graphics.drawString(font, trimWidth(font, line1, w), x, y, 0xFFFBBF24, false);
            graphics.drawString(font, trimWidth(font, line2, w), x, y + 11, 0xFF94A3B8, false);
            return;
        }
        int barLeft = x + 22;
        int barW = Math.max(40, w - 58);
        for (int i = 0; i < tiers.length; i++) {
            var tier = tiers[i];
            int rowY = y + i * 13;
            int magCount = com.exotria.createbrasswire.content.tool.ToolgunMagazine.getTierCount(tool, tier);
            int totalCount = com.exotria.createbrasswire.content.tool.ToolgunMagazine.getTotalAvailableCount(player, tool, tier);
            graphics.drawString(font, tier.shortBadge(), x, rowY + 1, 0xFF000000 | tier.accentRgb(), false);
            graphics.fill(barLeft, rowY + 1, barLeft + barW, rowY + 9, 0xFF1E293B);
            float ratio = Math.max(0.0f, Math.min(1.0f, (float) magCount / (float) maxPerTier));
            int fillW = Math.round(barW * ratio);
            if (fillW > 0) {
                graphics.fill(barLeft, rowY + 1, barLeft + fillW, rowY + 9, 0xEE000000 | tier.accentRgb());
            }
            graphics.renderOutline(barLeft, rowY + 1, barW, 8, 0x6694A3B8);
            String num = player.getAbilities().instabuild ? "INF" : (magCount + "/" + totalCount);
            graphics.drawString(font, num, barLeft + barW + 4, rowY + 1, 0xFFE2E8F0, false);
        }
    }

    private static void renderTelemetryScreenBody(
            GuiGraphics graphics,
            Font font,
            int x,
            int y,
            int w,
            int style
    ) {
        InspectValuesPayload snap = LiveInspectState.getLatest();
        if (snap == null || (snap.outputs().isEmpty() && snap.inputs().isEmpty())) {
            graphics.drawString(font, "Telemetry [" + com.exotria.createbrasswire.content.tool.WiringToolSettings.telemetryStyleLabel(style) + "]",
                    x, y, 0xFF38BDF8, false);
            graphics.drawString(font, "Aim at chip or pair transceiver", x, y + 12, 0xFF94A3B8, false);
            graphics.drawString(font, "4 live channels standby...", x, y + 24, 0xFF64748B, false);
            return;
        }
        java.util.List<InspectValuesPayload.PortLine> lines = new java.util.ArrayList<>();
        lines.addAll(snap.outputs());
        lines.addAll(snap.inputs());
        int shown = Math.min(4, lines.size());
        for (int i = 0; i < shown; i++) {
            var pl = lines.get(i);
            int rowY = y + i * 11;
            int col = 0xFF000000 | (pl.colorRgb() & 0xFFFFFF);
            String name = trimWidth(font, pl.name(), 54);
            graphics.drawString(font, name, x, rowY, col, false);

            Double num = parseLeadingNumber(pl.valueText());
            switch (style) {
                case com.exotria.createbrasswire.content.tool.WiringToolSettings.TELEMETRY_BARGRAPH -> {
                    int bx = x + 58;
                    int bw = Math.max(30, w - 92);
                    double val = num == null ? 0.0 : num;
                    double frac = Math.max(0.0, Math.min(1.0, Math.abs(val) <= 1.0 ? Math.abs(val) : (Math.abs(val) / (Math.abs(val) + 10.0))));
                    graphics.fill(bx, rowY + 1, bx + bw, rowY + 8, 0xFF1E293B);
                    graphics.fill(bx, rowY + 1, bx + Math.round((float) (bw * frac)), rowY + 8, col);
                    graphics.drawString(font, trimWidth(font, pl.valueText(), 32), bx + bw + 3, rowY, 0xFFE2E8F0, false);
                }
                case com.exotria.createbrasswire.content.tool.WiringToolSettings.TELEMETRY_LAMP -> {
                    boolean lit = num != null ? Math.abs(num) > 1e-6 : !pl.valueText().isBlank() && !"0".equals(pl.valueText());
                    graphics.fill(x + 58, rowY + 1, x + 66, rowY + 8, lit ? 0xFF22C55E : 0xFF334155);
                    graphics.drawString(font, lit ? "ACTIVE" : "IDLE", x + 70, rowY, lit ? 0xFF4ADE80 : 0xFF64748B, false);
                }
                default -> graphics.drawString(font, trimWidth(font, pl.valueText(), w - 60), x + 58, rowY, 0xFFE2E8F0, false);
            }
        }
    }

    private static void renderOscilloscopeScreenBody(
            GuiGraphics graphics,
            Font font,
            Player player,
            int x,
            int y,
            int w
    ) {
        int plotH = 30;
        graphics.fill(x, y, x + w, y + plotH, 0xFF071318);
        graphics.renderOutline(x, y, w, plotH, 0xAA22D3EE);
        // Midline graticule
        graphics.fill(x + 1, y + plotH / 2, x + w - 1, y + plotH / 2 + 1, 0x3322D3EE);

        int count = SCOPE_BUFFER.copyNormalized(SCOPE_SCRATCH);
        if (count >= 2) {
            int cap = com.exotria.createbrasswire.core.tool.OscilloscopeBuffer.CAPACITY;
            for (int i = 0; i < count; i++) {
                int px = x + 2 + (i * (w - 4)) / Math.max(1, cap - 1);
                int py = y + plotH - 3 - Math.round(SCOPE_SCRATCH[i] * (plotH - 6));
                graphics.fill(px, py - 1, px + 2, py + 1, 0xFF34D399);
            }
        }
        String rangeTxt = String.format(java.util.Locale.ROOT, "Val:%.2f [%.1f..%.1f]",
                SCOPE_BUFFER.latest(), SCOPE_BUFFER.min(), SCOPE_BUFFER.max());
        graphics.drawString(font, trimWidth(font, rangeTxt, w), x, y + plotH + 3, 0xFF34D399, false);

        // Spectrum Sniffer: nearest loaded Brasswire node bearing & distance
        String sniffer = buildSpectrumSnifferLine(player);
        graphics.drawString(font, trimWidth(font, sniffer, w), x, y + plotH + 13, 0xFFA855F7, false);
    }

    private static String buildSpectrumSnifferLine(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return "Sniffer: No signal";
        }
        var nodes = com.exotria.createbrasswire.client.render.ClientWireRegistry.getNodes(mc.level);
        if (nodes.isEmpty()) {
            return "Sniffer: 0 active nodes";
        }
        BlockPos nearest = null;
        double bestDistSqr = Double.MAX_VALUE;
        net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
        for (BlockPos p : nodes) {
            double d2 = p.distToCenterSqr(eye.x, eye.y, eye.z);
            if (d2 < bestDistSqr) {
                bestDistSqr = d2;
                nearest = p;
            }
        }
        if (nearest == null) {
            return "Sniffer: 0 active nodes";
        }
        double dist = Math.sqrt(bestDistSqr);
        String dir = com.exotria.createbrasswire.core.tool.ToolgunReachMath.compassBearing(
                nearest.getX() + 0.5 - eye.x, nearest.getZ() + 0.5 - eye.z);
        return String.format(java.util.Locale.ROOT, "Sniffer: %.0fm %s (%d nodes)", dist, dir, nodes.size());
    }

    private static String trimWidth(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        return font.plainSubstrByWidth(text, maxWidth - 8) + "...";
    }

    private static boolean isHoldingWiringTool(Player player) {
        return !getHeldWiringTool(player).isEmpty();
    }

    private static ItemStack getHeldWiringTool(Player player) {
        if (player.getMainHandItem().getItem() instanceof WiringToolItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof WiringToolItem) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    private static AimedTarget getAimedTarget(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult bhr && mc.level != null) {
            BlockPos pos = bhr.getBlockPos();
            if (mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
                BlockState state = mc.level.getBlockState(pos);
                int slot = com.exotria.createbrasswire.content.base.AbstractWireBlock.resolveHitSlot(
                        state, mc.level, pos, bhr.getLocation());
                WireNode node = be.getNodeForSlot(slot);
                if (node != null) {
                    return new AimedTarget(pos, slot, be, node);
                }
            }
        }
        return null;
    }
}
