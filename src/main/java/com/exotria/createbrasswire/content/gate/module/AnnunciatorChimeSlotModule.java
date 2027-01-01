package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.readout.MiniReadoutMath;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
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
 * 3x3 Brass Annunciator Chime module: rising-edge panel chime/alert buzzer built from vanilla
 * note-block bell/chime sounds (distinct from the full-block {@code WireSpeaker}).
 */
public final class AnnunciatorChimeSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("Trigger"),
            PortSpec.numberInput("Pitch", 1.0),
            PortSpec.numberInput("Volume", 0.7),
            PortSpec.numberInput("Style", 0.0),
            PortSpec.numberOutput("Active")
    );

    private boolean lastTrigger = false;
    private int ringTicksRemaining = 0;
    private long lastChimeTick = Long.MIN_VALUE / 4;
    private float pitch = 1.0f;
    private float volume = 0.7f;
    private MiniReadoutMath.ChimeStyle style = MiniReadoutMath.ChimeStyle.CHIME;

    public boolean isRinging() {
        return ringTicksRemaining > 0;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.ANNUNCIATOR_CHIME;
    }

    @Override
    public String catalogEntryId() {
        return "chip:annunciator_chime";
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
        boolean ringing = isRinging();
        return new SlotVisual(
                true,
                ringing ? "chime_ring" : "chime_idle",
                0xFFFFFF,
                SlotVisual.ShapeStyle.CHIP,
                ringing
        );
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isReadoutStateful(label, constants);
    }

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        host.setSlotOutput(slotIndex, "Active", WireValue.ZERO);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (ringTicksRemaining > 0) {
            host.requestHostActiveTick();
        }
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean nextTrigger = context.getInput("Trigger").asBoolean();
        pitch = MiniReadoutMath.clampPitch(context.getInput("Pitch").asNumber());
        volume = MiniReadoutMath.clampVolume(context.getInput("Volume").asNumber());
        style = MiniReadoutMath.ChimeStyle.fromNumber(context.getInput("Style").asNumber());

        boolean rising = nextTrigger && !lastTrigger;
        lastTrigger = nextTrigger;
        if (rising) {
            return fireChime(host, slotIndex);
        }
        return false;
    }

    private boolean fireChime(ChipModuleHost host, int slotIndex) {
        Level level = host.hostLevel();
        if (level == null || level.isClientSide) {
            return false;
        }
        long now = level.getGameTime();
        if (now >= lastChimeTick && now - lastChimeTick < MiniReadoutMath.CHIME_COOLDOWN_TICKS) {
            return false;
        }
        lastChimeTick = now;

        SoundEvent sound = resolveSound(style);
        level.playSound(null, host.hostPos(), sound, SoundSource.BLOCKS, volume, pitch);
        boolean wasRinging = ringTicksRemaining > 0;
        ringTicksRemaining = MiniReadoutMath.CHIME_PULSE_TICKS;
        host.requestHostActiveTick();
        if (!wasRinging) {
            host.syncClientsImmediate();
        } else {
            host.markPersistenceDirty();
        }
        return host.setSlotOutput(slotIndex, "Active", WireValue.ONE);
    }

    private static SoundEvent resolveSound(MiniReadoutMath.ChimeStyle style) {
        return switch (style) {
            case CHIME -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case BELL -> SoundEvents.NOTE_BLOCK_BELL.value();
            case ALERT -> SoundEvents.NOTE_BLOCK_IRON_XYLOPHONE.value();
            case PING -> SoundEvents.NOTE_BLOCK_PLING.value();
        };
    }

    @Override
    public boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        if (ringTicksRemaining <= 0) {
            return false;
        }
        ringTicksRemaining--;
        if (ringTicksRemaining <= 0) {
            host.syncClientsImmediate();
            if (host.setSlotOutput(slotIndex, "Active", WireValue.ZERO)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
            return false;
        }
        return true;
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        Level level = host.hostLevel();
        if (level == null || level.isClientSide) {
            return InteractionResult.sidedSuccess(level != null && level.isClientSide);
        }
        if (fireChime(host, slotIndex)) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        player.displayClientMessage(Component.translatable("message.create_brasswire.chime_tested", style.label()), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Ringing", isRinging());
        if (!clientSync) {
            tag.putBoolean("LastTrig", lastTrigger);
            tag.putInt("RingTicks", ringTicksRemaining);
            tag.putFloat("Pitch", pitch);
            tag.putFloat("Volume", volume);
            tag.putByte("Style", (byte) style.id());
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        ringTicksRemaining = tag.contains("RingTicks")
                ? Math.max(0, tag.getInt("RingTicks"))
                : (tag.getBoolean("Ringing") ? MiniReadoutMath.CHIME_PULSE_TICKS : 0);
        lastTrigger = tag.getBoolean("LastTrig");
        pitch = tag.contains("Pitch") ? MiniReadoutMath.clampPitch(tag.getFloat("Pitch")) : 1.0f;
        volume = tag.contains("Volume") ? MiniReadoutMath.clampVolume(tag.getFloat("Volume")) : 0.7f;
        style = tag.contains("Style")
                ? MiniReadoutMath.ChimeStyle.fromNumber(tag.getByte("Style") & 0xFF)
                : MiniReadoutMath.ChimeStyle.CHIME;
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
        String base = "Annunciator Chime [" + style.label() + (isRinging() ? " RING" : "") + "]";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(
                "Brass Chime" + slotTag + ": " + style.label() + (isRinging() ? " [RINGING]" : ""))
                .withStyle(isRinging() ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}
