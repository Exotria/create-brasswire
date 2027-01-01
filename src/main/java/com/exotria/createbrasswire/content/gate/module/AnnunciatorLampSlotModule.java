package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.readout.MiniReadoutMath;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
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
 * 3x3 Annunciator Lamp (raised jewel warning light) supporting steady illumination, flashing
 * caution alerts, and Ack latch reset (either by rising {@code Ack} wire edge or right-click).
 */
public final class AnnunciatorLampSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("Active"),
            PortSpec.anyInput("Flash"),
            PortSpec.anyInput("Ack"),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(MiniReadoutMath.DEFAULT_ANNUNCIATOR_RGB)),
            PortSpec.numberOutput("Lit")
    );

    private boolean active = false;
    private boolean flash = false;
    private boolean acked = false;
    private boolean lastAckInput = false;
    private boolean blinkPhaseOn = false;
    private int blinkCountdown = 0;
    private int tintRgb = MiniReadoutMath.DEFAULT_ANNUNCIATOR_RGB;

    public boolean isVisiblyLit() {
        return switch (MiniReadoutMath.evaluateAnnunciatorState(active, flash, acked)) {
            case OFF -> false;
            case STEADY -> true;
            case FLASHING -> blinkPhaseOn;
        };
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.ANNUNCIATOR_LAMP;
    }

    @Override
    public String catalogEntryId() {
        return "chip:annunciator_lamp";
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
        boolean lit = isVisiblyLit();
        return new SlotVisual(
                true,
                lit ? "annunciator_on" : "annunciator_off",
                lit ? (tintRgb & 0xFFFFFF) : 0xFFFFFF,
                SlotVisual.ShapeStyle.INDICATOR_LAMP,
                lit
        );
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isReadoutStateful(label, constants);
    }

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        host.setSlotOutput(slotIndex, "Lit", WireValue.ZERO);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (MiniReadoutMath.evaluateAnnunciatorState(active, flash, acked) == MiniReadoutMath.AnnunciatorState.FLASHING) {
            host.requestHostActiveTick();
        }
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean prevLit = isVisiblyLit();
        boolean nextActive = context.getInput("Active").asBoolean();
        boolean nextFlash = context.getInput("Flash").asBoolean();
        boolean nextAckIn = context.getInput("Ack").asBoolean();
        int nextColor = context.isConnected("Color")
                ? WireColor.decodeRgb(context.getInput("Color"), MiniReadoutMath.DEFAULT_ANNUNCIATOR_RGB)
                : MiniReadoutMath.DEFAULT_ANNUNCIATOR_RGB;

        MiniReadoutMath.AnnunciatorState prevState = MiniReadoutMath.evaluateAnnunciatorState(active, flash, acked);
        boolean ackRising = nextAckIn && !lastAckInput;
        lastAckInput = nextAckIn;

        if (!nextActive || !nextFlash) {
            acked = false;
        } else if (ackRising) {
            acked = true;
        }

        boolean colorChanged = nextColor != tintRgb;
        active = nextActive;
        flash = nextFlash;
        tintRgb = nextColor;

        MiniReadoutMath.AnnunciatorState nextState = MiniReadoutMath.evaluateAnnunciatorState(active, flash, acked);
        if (nextState == MiniReadoutMath.AnnunciatorState.FLASHING) {
            if (prevState != MiniReadoutMath.AnnunciatorState.FLASHING) {
                blinkPhaseOn = true;
                blinkCountdown = MiniReadoutMath.ANNUNCIATOR_HALF_PERIOD_TICKS;
            }
            host.requestHostActiveTick();
        } else {
            blinkPhaseOn = false;
            blinkCountdown = 0;
        }

        boolean nextLit = isVisiblyLit();
        if (prevLit != nextLit || colorChanged) {
            host.syncClientsImmediate();
        } else {
            host.markPersistenceDirty();
        }
        return host.setSlotOutput(slotIndex, "Lit", WireValue.ofBoolean(nextLit));
    }

    @Override
    public boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        if (MiniReadoutMath.evaluateAnnunciatorState(active, flash, acked) != MiniReadoutMath.AnnunciatorState.FLASHING) {
            return false;
        }
        blinkCountdown--;
        if (blinkCountdown <= 0) {
            blinkCountdown = MiniReadoutMath.ANNUNCIATOR_HALF_PERIOD_TICKS;
            blinkPhaseOn = !blinkPhaseOn;
            host.syncClientsImmediate();
            if (host.setSlotOutput(slotIndex, "Lit", WireValue.ofBoolean(blinkPhaseOn))) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
        return true;
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        if (MiniReadoutMath.evaluateAnnunciatorState(active, flash, acked) != MiniReadoutMath.AnnunciatorState.FLASHING) {
            return InteractionResult.PASS;
        }
        Level level = host.hostLevel();
        if (level == null || level.isClientSide) {
            return InteractionResult.sidedSuccess(level != null && level.isClientSide);
        }
        acked = true;
        blinkPhaseOn = false;
        blinkCountdown = 0;
        level.playSound(null, host.hostPos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.5f, 1.3f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.annunciator_acked"), true);
        host.syncClientsImmediate();
        if (host.setSlotOutput(slotIndex, "Lit", WireValue.ofBoolean(true))) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Active", active);
        tag.putBoolean("Flash", flash);
        tag.putBoolean("Acked", acked);
        tag.putBoolean("BlinkOn", blinkPhaseOn);
        tag.putInt("TintRgb", tintRgb);
        if (!clientSync) {
            tag.putBoolean("LastAckIn", lastAckInput);
            tag.putInt("BlinkTimer", blinkCountdown);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        active = tag.getBoolean("Active");
        flash = tag.getBoolean("Flash");
        acked = tag.getBoolean("Acked");
        blinkPhaseOn = tag.getBoolean("BlinkOn");
        tintRgb = tag.contains("TintRgb")
                ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("TintRgb"))
                : MiniReadoutMath.DEFAULT_ANNUNCIATOR_RGB;
        lastAckInput = tag.getBoolean("LastAckIn");
        blinkCountdown = tag.getInt("BlinkTimer");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        if (config.contains("Label")) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            host.syncClientsImmediate();
        }
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        MiniReadoutMath.AnnunciatorState st = MiniReadoutMath.evaluateAnnunciatorState(active, flash, acked);
        String base = "Annunciator [" + st.name() + "]";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        MiniReadoutMath.AnnunciatorState st = MiniReadoutMath.evaluateAnnunciatorState(active, flash, acked);
        ChatFormatting color = switch (st) {
            case OFF -> ChatFormatting.GRAY;
            case STEADY -> ChatFormatting.GOLD;
            case FLASHING -> ChatFormatting.RED;
        };
        lines.add(Component.literal("Annunciator Lamp" + slotTag + ": " + st.name()).withStyle(color));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}
