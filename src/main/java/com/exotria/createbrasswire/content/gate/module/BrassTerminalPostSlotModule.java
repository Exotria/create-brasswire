package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * 3x3 {@code Brass Terminal Post} module: wire span extender with a right-click
 * Isolation Breaker ({@code Out} drops to {@code 0} when open) and an always-live
 * {@code TestTap} diagnostic port.
 */
public final class BrassTerminalPostSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("In"),
            PortSpec.output("Out", PortType.ANY),
            PortSpec.output("TestTap", PortType.ANY),
            PortSpec.numberOutput("Closed").asAdvanced()
    );

    private boolean closed = true;
    private WireValue lastIn = WireValue.ZERO;

    public boolean isClosed() {
        return closed;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.TERMINAL_POST;
    }

    @Override
    public String catalogEntryId() {
        return "chip:terminal_post";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_GATE.get();
    }

    @Override
    public boolean hasDedicatedBlockItem() {
        return false;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.terminalPost(closed);
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isTerminalPostStateful(label, closed);
    }

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        WireValue incoming = context.getInput("In");
        this.lastIn = incoming == null ? WireValue.ZERO : incoming;
        return publishOutputs(host, slotIndex);
    }

    private boolean publishOutputs(ChipModuleHost host, int slotIndex) {
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "TestTap", lastIn);
        changed |= host.setSlotOutput(slotIndex, "Out", closed ? lastIn : WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Closed", WireValue.ofBoolean(closed));
        return changed;
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        Level level = host.hostLevel();
        if (level == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        closed = !closed;
        level.playSound(null, host.hostPos(), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.55f, closed ? 1.15f : 0.75f);
        player.displayClientMessage(Component.translatable(closed
                ? "message.create_brasswire.terminal_post_closed"
                : "message.create_brasswire.terminal_post_open"), true);
        if (publishOutputs(host, slotIndex)) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return InteractionResult.CONSUME;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Closed", closed);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        closed = !tag.contains("Closed", Tag.TAG_ANY_NUMERIC) || tag.getBoolean("Closed");
        publishOutputs(host, slotIndex);
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        return false;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "Terminal Post (" + (closed ? "Closed" : "Isolated") + ")";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return closed ? "" : "ISOLATED";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal("Brass Terminal Post" + slotTag + " - " + (closed ? "CLOSED" : "ISOLATED"))
                .withStyle(closed ? ChatFormatting.GREEN : ChatFormatting.RED));
        lines.add(Component.literal("TestTap: " + lastIn.formatCompact() + " (Always live)")
                .withStyle(ChatFormatting.AQUA));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}
