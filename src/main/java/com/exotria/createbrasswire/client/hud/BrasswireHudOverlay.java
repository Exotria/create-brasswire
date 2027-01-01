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

    private BrasswireHudOverlay() {}

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            LiveInspectState.clear();
            return;
        }
        boolean canInspect = isHoldingWiringTool(player) || GogglesItem.isWearingGoggles(player);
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
    }

    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.screen != null || !player.isShiftKeyDown()) {
            return;
        }
        ItemStack tool = getHeldWiringTool(player);
        if (tool.isEmpty()) {
            return;
        }
        ToolgunMode mode = WiringToolItem.getMode(tool);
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
            return;
        }
        if (mode != ToolgunMode.WIRE) {
            return;
        }
        AimedTarget aimed = getAimedTarget(mc);
        if (aimed == null || com.exotria.createbrasswire.core.tool.PortPickerModel.shouldUseSplitPicker(aimed.node())) {
            return;
        }
        PendingWireSelection pending = tool.get(ModDataComponents.PENDING_WIRE.get());
        PortDirection dir = (pending == null) ? PortDirection.INPUT : PortDirection.OUTPUT;
        PortSelectorState.ensureTarget(aimed.pos(), aimed.slot(), dir);
        List<PortSpec> ports = PortSelectorState.getPortsFor(aimed.node(), dir, pending, mc.level);
        if (ports.size() > 1) {
            int delta = event.getScrollDeltaY() > 0 ? -1 : 1;
            PortSelectorState.scroll(delta, ports.size());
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

        // 0. Always-visible Toolgun mode badge + radial-hold progress indicator when holding Toolgun
        if (holdingTool && mc.screen == null) {
            renderToolgunModeBadge(graphics, font, mode, tool, player);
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
                if (com.exotria.createbrasswire.core.tool.PortPickerModel.shouldUseSplitPicker(aimed.node())) {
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

                    int px = centerX + 14;
                    int py = centerY - 24;
                    String header = Component.translatable(dir == PortDirection.INPUT
                            ? "hud.create_brasswire.select_input"
                            : "hud.create_brasswire.select_output").getString();
                    int boxW = Math.max(152, font.width(header) + 10);
                    graphics.fill(px - 4, py - 4, px - 4 + boxW, py + 12 + Math.max(1, ports.size()) * 11 + 4, 0xCC121418);
                    graphics.renderOutline(px - 4, py - 4, boxW, 12 + Math.max(1, ports.size()) * 11 + 8, 0x99D97706);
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
        String modeLine = "[" + mode.shortGlyph() + "] "
                + Component.translatable(mode.nameTranslationKey()).getString();
        String subLine = null;
        int subColor = 0xFFE2E8F0;
        String hintLine = Component.translatable("hud.create_brasswire.toolgun_hint").getString();

        if (mode == ToolgunMode.CHIP_PLACER) {
            com.exotria.createbrasswire.content.tool.WiringToolSettings s = WiringToolItem.getSettings(tool);
            com.exotria.createbrasswire.core.tool.ChipCatalogEntry entry =
                    com.exotria.createbrasswire.core.tool.ChipCatalog.getOrDefault(s.selectedChipId());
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
            boolean whole = WiringToolItem.getSettings(tool).wholeBlockScope();
            subLine = Component.translatable(whole
                    ? "hud.create_brasswire.scope_whole_block"
                    : "hud.create_brasswire.scope_single_wire").getString();
            subColor = 0xFFCBD5E1;
            hintLine = Component.translatable("hud.create_brasswire.conceal_hint").getString();
        } else if (mode == ToolgunMode.TIDY) {
            boolean whole = WiringToolItem.getSettings(tool).wholeBlockScope();
            subLine = Component.translatable(whole
                    ? "hud.create_brasswire.scope_whole_block"
                    : "hud.create_brasswire.scope_single_wire").getString();
            subColor = 0xFFFBBF24;
            hintLine = Component.translatable("hud.create_brasswire.tidy_hint").getString();
        } else if (mode == ToolgunMode.COPY_PASTE) {
            boolean paste = WiringToolItem.getSettings(tool).pasteMode();
            com.exotria.createbrasswire.content.tool.SavedChipData copied =
                    tool.get(ModDataComponents.COPIED_CHIP_CONFIG.get());
            String copiedTag = (copied != null && !copied.isEmpty())
                    ? (!copied.label().isEmpty() ? copied.label()
                    : com.exotria.createbrasswire.core.tool.ChipCatalog.getOrDefault(copied.entryId()).displayName())
                    : "Empty";
            subLine = (paste ? "Paste" : "Copy") + " [" + copiedTag + "]";
            subColor = paste ? 0xFF2DD4BF : 0xFF38BDF8;
            hintLine = Component.translatable("hud.create_brasswire.copypaste_hint").getString();
        } else if (mode == ToolgunMode.UTILITY) {
            var sub = WiringToolItem.getSettings(tool).utilitySubMode();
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
        }

        int maxW = Math.max(font.width(modeLine), font.width(hintLine));
        if (subLine != null) {
            maxW = Math.max(maxW, font.width(subLine));
        }
        int boxW = maxW + 12;
        int boxH = subLine != null ? 37 : 26;
        int x = Math.max(6, graphics.guiWidth() - boxW - 8);
        int y = Math.max(6, graphics.guiHeight() - boxH - 8);
        int accent = mode.accentRgb();
        graphics.fill(x, y, x + boxW, y + boxH, 0xCC121418);
        graphics.renderOutline(x, y, boxW, boxH, 0xCC000000 | accent);
        graphics.drawString(font, modeLine, x + 6, y + 4, 0xFF000000 | accent, false);
        if (subLine != null) {
            graphics.drawString(font, subLine, x + 6, y + 15, subColor, false);
            graphics.drawString(font, hintLine, x + 6, y + 26, 0xFF94A3B8, false);
        } else {
            graphics.drawString(font, hintLine, x + 6, y + 15, 0xFF94A3B8, false);
        }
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
