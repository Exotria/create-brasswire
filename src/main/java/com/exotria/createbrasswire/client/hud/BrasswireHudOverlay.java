package com.exotria.createbrasswire.client.hud;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.network.InspectValuesPayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.InputEvent;

import java.util.List;

/**
 * Renders the crosshair-adjacent Port Selector and Live Inspection tooltip panel when aiming
 * at a Brasswire node while holding the Wiring Tool.
 */
public final class BrasswireHudOverlay {

    private BrasswireHudOverlay() {}

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            LiveInspectState.clear();
            return;
        }
        boolean holdingTool = isHoldingWiringTool(player);
        if (!holdingTool) {
            LiveInspectState.setTarget(null);
            return;
        }
        BlockPos aimed = getAimedWireNodePos(mc);
        LiveInspectState.setTarget(aimed);
    }

    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.screen != null || !isHoldingWiringTool(player)) {
            return;
        }
        BlockPos pos = getAimedWireNodePos(mc);
        if (pos == null || !(mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity node)) {
            return;
        }
        ItemStack tool = getHeldWiringTool(player);
        PendingWireSelection pending = tool.get(ModDataComponents.PENDING_WIRE.get());
        PortDirection dir = (pending == null || player.isShiftKeyDown()) ? PortDirection.INPUT : PortDirection.OUTPUT;
        PortSelectorState.ensureTarget(pos, dir);
        List<PortSpec> ports = PortSelectorState.getPortsFor(node, dir, pending, mc.level);
        if (ports.size() > 1) {
            int delta = event.getScrollDeltaY() > 0 ? -1 : 1;
            PortSelectorState.scroll(delta, ports.size());
            event.setCanceled(true);
        }
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.options.hideGui || !isHoldingWiringTool(player)) {
            return;
        }
        BlockPos pos = getAimedWireNodePos(mc);
        if (pos == null || !(mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity node)) {
            return;
        }

        Font font = mc.font;
        int centerX = graphics.guiWidth() / 2;
        int centerY = graphics.guiHeight() / 2;

        // 1. Port selector list (right of crosshair)
        ItemStack tool = getHeldWiringTool(player);
        PendingWireSelection pending = tool.get(ModDataComponents.PENDING_WIRE.get());
        PortDirection dir = (pending == null || player.isShiftKeyDown()) ? PortDirection.INPUT : PortDirection.OUTPUT;
        PortSelectorState.ensureTarget(pos, dir);
        List<PortSpec> ports = PortSelectorState.getPortsFor(node, dir, pending, mc.level);
        int selectedIdx = PortSelectorState.getSelectedIndex(ports.size());

        int px = centerX + 14;
        int py = centerY - 24;
        String header = dir == PortDirection.INPUT ? "Select Input (Scroll):" : "Select Output (Scroll):";
        graphics.fill(px - 4, py - 4, px + 145, py + 12 + Math.max(1, ports.size()) * 11 + 4, 0xB0121418);
        graphics.drawString(font, header, px, py, 0xF59E0B, false);
        py += 12;
        if (ports.isEmpty()) {
            graphics.drawString(font, "(none compatible)", px, py, 0x94A3B8, false);
        } else {
            for (int i = 0; i < ports.size(); i++) {
                PortSpec spec = ports.get(i);
                boolean sel = (i == selectedIdx);
                if (sel) {
                    graphics.fill(px - 2, py - 1, px + 141, py + 9, 0x50FBBF24);
                }
                String prefix = sel ? "> " : "  ";
                graphics.drawString(font, prefix + spec.displayName(), px, py, spec.type().colorRgb(), false);
                py += 11;
            }
        }

        // 2. Live Inspection HUD (left of crosshair)
        InspectValuesPayload snap = LiveInspectState.getLatest();
        if (snap != null && snap.pos().equals(pos)) {
            int lineCount = 1 + snap.inputs().size() + snap.outputs().size() + (snap.badges().isEmpty() ? 0 : 1);
            int boxW = 178;
            int ix = Math.max(6, centerX - 14 - boxW);
            int iy = centerY - 24;
            graphics.fill(ix - 4, iy - 4, ix + boxW, iy + lineCount * 11 + 6, 0xB0121418);
            graphics.drawString(font, snap.title(), ix, iy, 0xF8FAFC, false);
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

    private static BlockPos getAimedWireNodePos(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult bhr && mc.level != null) {
            BlockPos pos = bhr.getBlockPos();
            if (mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity) {
                return pos;
            }
        }
        return null;
    }
}
