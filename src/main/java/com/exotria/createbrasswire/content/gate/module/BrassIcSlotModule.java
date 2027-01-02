package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.ic.BrassIcEngine;
import com.exotria.createbrasswire.core.ic.BrassIcEngine.IcBlueprint;
import com.exotria.createbrasswire.core.ic.BrassIcEngine.IcNode;
import com.exotria.createbrasswire.core.ic.BrassIcEngine.IcWire;
import com.exotria.createbrasswire.core.ic.BrassIcEngine.ValidationResult;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tier 3 3×3 Editable &amp; Nestable {@code Etched Brass IC} ({@code chip:brass_ic}).
 *
 * <p>Encapsulates a bounded sub-circuit (strict max nesting depth {@value BrassIcEngine#DEFAULT_MAX_NESTING_DEPTH},
 * max flattened internal nodes {@value BrassIcEngine#DEFAULT_MAX_FLATTENED_NODES}) behind a single
 * 3×3 chip with a master {@code Enable (0/1)} power pin ({@code 0} CPU cost when disabled) and up
 * to 8 typed external inputs/outputs.
 */
public final class BrassIcSlotModule implements ChipSlotModule {

    private static final int IC_CARD_STRIPE_RGB = 0xE6B84C;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.anyInput("In_1"),
            PortSpec.anyInput("In_2"),
            PortSpec.anyInput("In_3"),
            PortSpec.anyInput("In_4"),
            PortSpec.anyInput("In_5").asAdvanced(),
            PortSpec.anyInput("In_6").asAdvanced(),
            PortSpec.anyInput("In_7").asAdvanced(),
            PortSpec.anyInput("In_8").asAdvanced(),

            PortSpec.anyOutput("Out_1"),
            PortSpec.anyOutput("Out_2"),
            PortSpec.anyOutput("Out_3"),
            PortSpec.anyOutput("Out_4"),
            PortSpec.anyOutput("Out_5").asAdvanced(),
            PortSpec.anyOutput("Out_6").asAdvanced(),
            PortSpec.anyOutput("Out_7").asAdvanced(),
            PortSpec.anyOutput("Out_8").asAdvanced(),
            PortSpec.numberOutput("Depth").asAdvanced(),
            PortSpec.numberOutput("Active").asAdvanced()
    );

    private static final List<IcBlueprint> PRESET_BLUEPRINTS = List.of(
            IcBlueprint.DEFAULT_PASSTHROUGH,
            new IcBlueprint(
                    "LinearLerp",
                    List.of("In_1", "In_2", "In_3"),
                    List.of("Out_1"),
                    List.of(IcNode.gate("n0", "lerp", Map.of())),
                    List.of(
                            new IcWire("$IN", "In_1", "n0", "A"),
                            new IcWire("$IN", "In_2", "n0", "B"),
                            new IcWire("$IN", "In_3", "n0", "T"),
                            new IcWire("n0", "Out", "$OUT", "Out_1")
                    )
            ),
            new IcBlueprint(
                    "DeadzoneScale",
                    List.of("In_1", "In_2"),
                    List.of("Out_1"),
                    List.of(
                            IcNode.gate("n0", "deadzone", Map.of("Threshold", WireValue.ofNumber(0.1))),
                            IcNode.gate("n1", "multiply", Map.of())
                    ),
                    List.of(
                            new IcWire("$IN", "In_1", "n0", "Value"),
                            new IcWire("n0", "Out", "n1", "A"),
                            new IcWire("$IN", "In_2", "n1", "B"),
                            new IcWire("n1", "Out", "$OUT", "Out_1")
                    )
            )
    );

    private int presetIndex = 0;
    private String icName = PRESET_BLUEPRINTS.getFirst().name();
    private boolean enabled = true;
    private int depth = 1;
    private final Map<String, GateState> stateBank = new LinkedHashMap<>();

    private IcBlueprint activeBlueprint() {
        return PRESET_BLUEPRINTS.get(Math.floorMod(presetIndex, PRESET_BLUEPRINTS.size()));
    }

    @Override public ChipSlotKind kind() { return ChipSlotKind.BRASS_IC; }
    @Override public String catalogEntryId() { return "chip:brass_ic"; }
    @Override public ChipTier chipTier() { return ChipTier.TIER_3; }
    @Override public Item dropItem() { return ModItems.WIRE_GATE.get(); }
    @Override public boolean hasDedicatedBlockItem() { return false; }
    @Override public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return enabled
                ? new SlotVisual(true, "brass_ic_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("brass_ic_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || presetIndex != 0;
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        ItemStack held = player.getMainHandItem();
        if (held.getItem() instanceof BrassPunchcardItem) {
            if (host.hostLevel() instanceof ServerLevel sl) {
                PunchcardData card = BrassPunchcardItem.getCardData(held);
                if (card.isBlank()) {
                    PunchcardData stamped = new PunchcardData(
                            PunchcardData.SCHEMA_VERSION,
                            PunchcardData.CardKind.PUNCHED,
                            "IC: " + icName,
                            IC_CARD_STRIPE_RGB,
                            List.of(WireValue.ofNumber(presetIndex), WireValue.ofString(icName)),
                            2, 0, PunchcardData.CorruptionMode.OFFSET, 0.0
                    );
                    BrassPunchcardItem.setCardData(held, stamped);
                    sl.playSound(null, host.hostPos(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.5f, 1.35f);
                    player.displayClientMessage(Component.translatable("message.create_brasswire.ic_exported", icName), true);
                } else if (card.kind() == PunchcardData.CardKind.PUNCHED && !card.values().isEmpty()) {
                    presetIndex = Math.floorMod((int) Math.rint(card.values().get(0).asNumber()), PRESET_BLUEPRINTS.size());
                    icName = activeBlueprint().name();
                    stateBank.clear();
                    host.markPersistenceDirty();
                    host.syncClientsImmediate();
                    host.registerAndScheduleSlot(slotIndex);
                    sl.playSound(null, host.hostPos(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.55f, 1.4f);
                    player.displayClientMessage(Component.translatable("message.create_brasswire.ic_loaded", icName), true);
                }
            }
            return InteractionResult.sidedSuccess(host.hostLevel() != null && host.hostLevel().isClientSide);
        }
        if (held.isEmpty() && player.isShiftKeyDown()) {
            if (host.hostLevel() instanceof ServerLevel sl) {
                presetIndex = (presetIndex + 1) % PRESET_BLUEPRINTS.size();
                icName = activeBlueprint().name();
                stateBank.clear();
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                host.registerAndScheduleSlot(slotIndex);
                sl.playSound(null, host.hostPos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.45f, 1.25f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.ic_loaded", icName), true);
            }
            return InteractionResult.sidedSuccess(host.hostLevel() != null && host.hostLevel().isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean nextEnabled = context.getInput("Enable").asBoolean();
        boolean visualChanged = nextEnabled != enabled;
        enabled = nextEnabled;

        IcBlueprint bp = activeBlueprint();
        ValidationResult check = BrassIcEngine.validate(bp);
        depth = check.nestingDepth();

        boolean changed = false;
        if (!enabled || !check.valid()) {
            for (int i = 1; i <= 8; i++) {
                changed |= host.setSlotOutput(slotIndex, "Out_" + i, WireValue.ZERO);
            }
        } else {
            Map<String, WireValue> extIn = new LinkedHashMap<>();
            for (int i = 1; i <= 8; i++) {
                extIn.put("In_" + i, context.getInput("In_" + i));
            }
            Map<String, WireValue> results = BrassIcEngine.evaluate(bp, true, context.currentTick(), extIn, stateBank);
            for (int i = 1; i <= 8; i++) {
                String outPin = "Out_" + i;
                changed |= host.setSlotOutput(slotIndex, outPin, results.getOrDefault(outPin, WireValue.ZERO));
            }
        }
        changed |= host.setSlotOutput(slotIndex, "Depth", WireValue.ofNumber(depth));
        changed |= host.setSlotOutput(slotIndex, "Active", WireValue.ofBoolean(enabled && check.valid()));
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("IcPreset", presetIndex);
        tag.putString("IcName", icName);
        tag.putBoolean("IcEnabled", enabled);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        presetIndex = Math.floorMod(tag.getInt("IcPreset"), PRESET_BLUEPRINTS.size());
        icName = tag.contains("IcName", Tag.TAG_STRING) ? tag.getString("IcName") : activeBlueprint().name();
        enabled = !tag.contains("IcEnabled") || tag.getBoolean("IcEnabled");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("IcEnabled");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        boolean changed = false;
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            changed = true;
        }
        if (config.contains("IcPreset", Tag.TAG_INT)) {
            presetIndex = Math.floorMod(config.getInt("IcPreset"), PRESET_BLUEPRINTS.size());
            icName = activeBlueprint().name();
            stateBank.clear();
            changed = true;
        }
        if (changed) {
            host.registerAndScheduleSlot(slotIndex);
        }
        return changed;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return (label == null || label.isEmpty())
                ? slotPrefix + "Etched Brass IC [" + icName + "]"
                : slotPrefix + "IC [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(slotTag + "Etched Brass IC (" + icName + ")").withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("Depth: " + depth + "/" + BrassIcEngine.DEFAULT_MAX_NESTING_DEPTH
                        + (enabled ? " [ACTIVE]" : " [SLEEP 0 CPU]"))
                .withStyle(enabled ? ChatFormatting.AQUA : ChatFormatting.DARK_GRAY));
    }
}
