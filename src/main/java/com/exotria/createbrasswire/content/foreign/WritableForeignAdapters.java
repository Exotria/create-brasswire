package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.core.compat.CompatQuarantine;
import com.exotria.createbrasswire.core.foreign.WritableForeignMath;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import java.util.List;

/**
 * Curated zero-mixin writable {@code DataAttachment} {@code IWireNode} adapters for Vanilla
 * ({@code Sign}, {@code Hanging Sign}, {@code Bell}, {@code Crafter}, {@code Hopper}) and
 * soft-dep Create ({@code Rotational Speed Controller}, {@code Nixie Tube}, {@code Cart Assembler}).
 */
public final class WritableForeignAdapters {

    private static final List<PortSpec> SIGN_PORTS = List.of(
            PortSpec.stringInput("Line_1"),
            PortSpec.stringInput("Line_2"),
            PortSpec.stringInput("Line_3"),
            PortSpec.stringInput("Line_4"),
            PortSpec.numberInput("Glowing", 0.0),
            PortSpec.stringOutput("Text"),
            PortSpec.stringOutput("Line_1_Out"),
            PortSpec.stringOutput("Line_2_Out"),
            PortSpec.stringOutput("Line_3_Out"),
            PortSpec.stringOutput("Line_4_Out")
    );

    private static final List<PortSpec> BELL_PORTS = List.of(
            PortSpec.numberInput("Ring", 0.0),
            PortSpec.numberOutput("Ringing")
    );

    private static final List<PortSpec> CRAFTER_WRITABLE_PORTS = List.of(
            PortSpec.numberInput("DisableMask", 0.0),
            PortSpec.numberOutput("FilledSlots"),
            PortSpec.numberOutput("DisabledSlots"),
            PortSpec.numberOutput("OccupiedMask"),
            PortSpec.numberOutput("Triggered"),
            PortSpec.numberOutput("DisabledMask")
    );

    private static final List<PortSpec> HOPPER_WRITABLE_PORTS = List.of(
            PortSpec.numberInput("Enabled", 1.0),
            PortSpec.numberOutput("FillRatio"),
            PortSpec.numberOutput("TotalItems"),
            PortSpec.numberOutput("EnabledState")
    );

    private static final List<PortSpec> SPEED_CONTROLLER_PORTS = List.of(
            PortSpec.numberInput("TargetRPM", 0.0),
            PortSpec.numberOutput("Speed"),
            PortSpec.numberOutput("Target")
    );

    private static final List<PortSpec> NIXIE_TUBE_PORTS = List.of(
            PortSpec.stringInput("Text"),
            PortSpec.stringOutput("CurrentText")
    );

    private static final List<PortSpec> CART_ASSEMBLER_PORTS = List.of(
            PortSpec.numberInput("Assemble", 0.0),
            PortSpec.numberInput("LockRotation", 0.0),
            PortSpec.numberOutput("Assembled"),
            PortSpec.numberOutput("RotationLocked")
    );

    private WritableForeignAdapters() {}

    public static void registerVanillaWritable(RegisterCapabilitiesEvent event) {
        // 1) Vanilla Signs & Hanging Signs -> Writable Line_1..4 & Glowing (respects waxed signs)!
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.SIGN,
                (be, side) -> new SignWritableNode(be.getLevel(), be.getBlockPos(), be)
        );
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.HANGING_SIGN,
                (be, side) -> new SignWritableNode(be.getLevel(), be.getBlockPos(), be)
        );

        // 2) Vanilla Bell -> Writable Ring trigger!
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.BELL,
                (be, side) -> new BellWritableNode(be.getLevel(), be.getBlockPos(), be)
        );

        // 3) Vanilla 1.21 Crafter -> Writable 9-bit DisableMask (0..511)!
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.CRAFTER,
                (be, side) -> new CrafterWritableNode(be.getLevel(), be.getBlockPos(), be)
        );

        // 4) Vanilla Hopper -> Writable Enabled gate + FillRatio / TotalItems!
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.HOPPER,
                (be, side) -> new HopperWritableNode(be.getLevel(), be.getBlockPos(), be)
        );
    }

    public static void registerCreateWritable(RegisterCapabilitiesEvent event) {
        CompatQuarantine.guardCall("create", "Registering writable Create DataAttachment adapters", () -> {
            CreateWritableBridge.register(event);
        });
    }

    private static final class SignWritableNode extends AbstractWritableForeignNode<SignBlockEntity> {
        SignWritableNode(Level level, BlockPos pos, SignBlockEntity be) {
            super(level, pos, be, "Wired Sign", SIGN_PORTS);
        }

        @Override
        protected WireValue readOutput(String outputPortId) {
            SignText ft = blockEntity.getFrontText();
            if ("Line_1_Out".equals(outputPortId)) return WireValue.ofString(ft.getMessage(0, false).getString());
            if ("Line_2_Out".equals(outputPortId)) return WireValue.ofString(ft.getMessage(1, false).getString());
            if ("Line_3_Out".equals(outputPortId)) return WireValue.ofString(ft.getMessage(2, false).getString());
            if ("Line_4_Out".equals(outputPortId)) return WireValue.ofString(ft.getMessage(3, false).getString());
            if ("Text".equals(outputPortId)) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 4; i++) {
                    String l = ft.getMessage(i, false).getString();
                    if (!l.isEmpty()) {
                        if (!sb.isEmpty()) sb.append('\n');
                        sb.append(l);
                    }
                }
                return WireValue.ofString(sb.toString());
            }
            return WireValue.ZERO;
        }

        @Override
        protected boolean applyInputs(WireEvaluationContext ctx) {
            if (level == null || level.isClientSide || blockEntity.isWaxed()) return false;
            var conns = attachment().inputConnections();
            var ovs = attachment().constantOverrides();
            boolean anyWired = false;
            String[] lines = new String[4];
            for (int i = 0; i < 4; i++) {
                String pid = "Line_" + (i + 1);
                if (conns.containsKey(pid) || ovs.containsKey(pid)) {
                    lines[i] = WritableForeignMath.sanitizeSignLine(ctx.getInput(pid).asString());
                    anyWired = true;
                }
            }
            boolean glowWired = conns.containsKey("Glowing") || ovs.containsKey("Glowing");
            boolean glowVal = glowWired && ctx.getInput("Glowing").asBoolean();
            if (!anyWired && !glowWired) return false;
            blockEntity.updateText(text -> {
                SignText next = text;
                for (int i = 0; i < 4; i++) {
                    if (lines[i] != null) {
                        next = next.setMessage(i, Component.literal(lines[i]));
                    }
                }
                if (glowWired) {
                    next = next.setHasGlowingText(glowVal);
                }
                return next;
            }, true);
            blockEntity.setChanged();
            level.sendBlockUpdated(pos, blockEntity.getBlockState(), blockEntity.getBlockState(), Block.UPDATE_CLIENTS);
            return true;
        }
    }

    private static final class BellWritableNode extends AbstractWritableForeignNode<BellBlockEntity> {
        BellWritableNode(Level level, BlockPos pos, BellBlockEntity be) {
            super(level, pos, be, "Wired Bell", BELL_PORTS);
        }

        @Override
        protected WireValue readOutput(String outputPortId) {
            return "Ringing".equals(outputPortId) ? WireValue.ofBoolean(blockEntity.shaking) : WireValue.ZERO;
        }

        @Override
        protected boolean applyInputs(WireEvaluationContext ctx) {
            boolean ring = ctx.getInput("Ring").asBoolean();
            WireValue prevVal = attachment().cachedInputs().get("_prevRing");
            boolean prev = prevVal != null && prevVal.asBoolean();
            attachment().cachedInputs().put("_prevRing", WireValue.ofBoolean(ring));
            if (ring && !prev && level != null && !level.isClientSide) {
                blockEntity.onHit(Direction.NORTH);
                level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0f, 1.0f);
                return true;
            }
            return false;
        }
    }

    private static final class CrafterWritableNode extends AbstractWritableForeignNode<CrafterBlockEntity> {
        CrafterWritableNode(Level level, BlockPos pos, CrafterBlockEntity be) {
            super(level, pos, be, "Wired Crafter", CRAFTER_WRITABLE_PORTS);
        }

        @Override
        protected WireValue readOutput(String outputPortId) {
            if ("DisabledMask".equals(outputPortId)) {
                boolean[] disabled = new boolean[9];
                for (int i = 0; i < 9; i++) disabled[i] = blockEntity.isSlotDisabled(i);
                return WireValue.ofNumber(WritableForeignMath.encodeCrafterDisableMask(disabled));
            }
            if ("DisabledSlots".equals(outputPortId)) {
                int count = 0;
                for (int i = 0; i < 9; i++) {
                    if (blockEntity.isSlotDisabled(i)) count++;
                }
                return WireValue.ofNumber(count);
            }
            if ("OccupiedMask".equals(outputPortId)) {
                int mask = 0;
                for (int i = 0; i < 9; i++) {
                    if (!blockEntity.getItem(i).isEmpty()) mask |= (1 << i);
                }
                return WireValue.ofNumber(mask);
            }
            if ("Triggered".equals(outputPortId)) {
                var st = blockEntity.getBlockState();
                boolean trig = st.hasProperty(net.minecraft.world.level.block.CrafterBlock.TRIGGERED)
                        && st.getValue(net.minecraft.world.level.block.CrafterBlock.TRIGGERED);
                return WireValue.ofBoolean(trig);
            }
            if ("FilledSlots".equals(outputPortId)) {
                int filled = 0;
                for (int i = 0; i < 9; i++) {
                    if (!blockEntity.getItem(i).isEmpty()) filled++;
                }
                return WireValue.ofNumber(filled);
            }
            return WireValue.ZERO;
        }

        @Override
        protected boolean applyInputs(WireEvaluationContext ctx) {
            if (level == null || level.isClientSide) return false;
            if (!attachment().inputConnections().containsKey("DisableMask")
                    && !attachment().constantOverrides().containsKey("DisableMask")) {
                return false;
            }
            int mask = WritableForeignMath.clampCrafterDisableMask(ctx.getInput("DisableMask").asNumber());
            boolean changed = false;
            for (int i = 0; i < 9; i++) {
                boolean shouldDisable = WritableForeignMath.isCrafterSlotDisabled(mask, i);
                if (blockEntity.isSlotDisabled(i) != shouldDisable) {
                    blockEntity.setSlotState(i, !shouldDisable);
                    changed = true;
                }
            }
            if (changed) {
                blockEntity.setChanged();
            }
            return changed;
        }
    }

    private static final class HopperWritableNode extends AbstractWritableForeignNode<HopperBlockEntity> {
        HopperWritableNode(Level level, BlockPos pos, HopperBlockEntity be) {
            super(level, pos, be, "Wired Hopper", HOPPER_WRITABLE_PORTS);
        }

        @Override
        protected WireValue readOutput(String outputPortId) {
            if ("EnabledState".equals(outputPortId)) {
                var st = blockEntity.getBlockState();
                boolean en = !st.hasProperty(HopperBlock.ENABLED) || st.getValue(HopperBlock.ENABLED);
                return WireValue.ofBoolean(en);
            }
            int size = blockEntity.getContainerSize();
            int total = 0;
            double fillSum = 0.0;
            for (int i = 0; i < size; i++) {
                var stack = blockEntity.getItem(i);
                if (!stack.isEmpty()) {
                    total += stack.getCount();
                    fillSum += (double) stack.getCount() / Math.max(1, stack.getMaxStackSize());
                }
            }
            if ("TotalItems".equals(outputPortId)) {
                return WireValue.ofNumber(total);
            }
            if ("FillRatio".equals(outputPortId)) {
                return WireValue.ofNumber(size > 0 ? fillSum / size : 0.0);
            }
            return WireValue.ZERO;
        }

        @Override
        protected boolean applyInputs(WireEvaluationContext ctx) {
            if (level == null || level.isClientSide) return false;
            if (!attachment().inputConnections().containsKey("Enabled")
                    && !attachment().constantOverrides().containsKey("Enabled")) {
                return false;
            }
            var st = blockEntity.getBlockState();
            if (!st.hasProperty(HopperBlock.ENABLED)) return false;
            boolean wantEnabled = ctx.getInput("Enabled").asBoolean();
            if (st.getValue(HopperBlock.ENABLED) != wantEnabled) {
                level.setBlock(pos, st.setValue(HopperBlock.ENABLED, wantEnabled), Block.UPDATE_CLIENTS);
                return true;
            }
            return false;
        }
    }

    /** Isolated inner class so Create classes are only loaded when Create is installed. */
    private static final class CreateWritableBridge {
        static void register(RegisterCapabilitiesEvent event) {
            event.registerBlockEntity(
                    BrasswireCapabilities.WIRE_NODE,
                    com.simibubi.create.AllBlockEntityTypes.ROTATION_SPEED_CONTROLLER.get(),
                    (be, side) -> new AbstractWritableForeignNode<>(
                            be.getLevel(), be.getBlockPos(), be, "Wired Speed Controller", SPEED_CONTROLLER_PORTS) {
                        @Override
                        protected WireValue readOutput(String outputPortId) {
                            return switch (outputPortId) {
                                case "Speed" -> WireValue.ofNumber(blockEntity.getSpeed());
                                case "Target" -> WireValue.ofNumber(blockEntity.targetSpeed != null ? blockEntity.targetSpeed.getValue() : 0);
                                default -> WireValue.ZERO;
                            };
                        }

                        @Override
                        protected boolean applyInputs(WireEvaluationContext ctx) {
                            if (level == null || level.isClientSide || blockEntity.targetSpeed == null) return false;
                            if (!attachment().inputConnections().containsKey("TargetRPM")
                                    && !attachment().constantOverrides().containsKey("TargetRPM")) {
                                return false;
                            }
                            int rpm = WritableForeignMath.clampCreateSpeedControllerRpm(ctx.getInput("TargetRPM").asNumber());
                            if (blockEntity.targetSpeed.getValue() != rpm) {
                                blockEntity.targetSpeed.setValue(rpm);
                                return true;
                            }
                            return false;
                        }
                    }
            );

            event.registerBlockEntity(
                    BrasswireCapabilities.WIRE_NODE,
                    com.simibubi.create.AllBlockEntityTypes.NIXIE_TUBE.get(),
                    (be, side) -> new AbstractWritableForeignNode<>(
                            be.getLevel(), be.getBlockPos(), be, "Wired Nixie Tube", NIXIE_TUBE_PORTS) {
                        @Override
                        protected WireValue readOutput(String outputPortId) {
                            if ("CurrentText".equals(outputPortId)) {
                                var t = blockEntity.getFullText();
                                return WireValue.ofString(t == null ? "" : t.getString());
                            }
                            return WireValue.ZERO;
                        }

                        @Override
                        protected boolean applyInputs(WireEvaluationContext ctx) {
                            if (level == null || level.isClientSide) return false;
                            if (!attachment().inputConnections().containsKey("Text")
                                    && !attachment().constantOverrides().containsKey("Text")) {
                                return false;
                            }
                            String txt = WritableForeignMath.sanitizeNixieText(ctx.getInput("Text").asString());
                            if (txt.isEmpty()) {
                                blockEntity.clearCustomText();
                            } else {
                                blockEntity.displayCustomText(txt, 0);
                            }
                            return true;
                        }
                    }
            );

            event.registerBlockEntity(
                    BrasswireCapabilities.WIRE_NODE,
                    com.simibubi.create.AllBlockEntityTypes.CART_ASSEMBLER.get(),
                    (be, side) -> new AbstractWritableForeignNode<>(
                            be.getLevel(), be.getBlockPos(), be, "Wired Cart Assembler", CART_ASSEMBLER_PORTS) {
                        @Override
                        protected WireValue readOutput(String outputPortId) {
                            if ("Assembled".equals(outputPortId)) {
                                var st = blockEntity.getBlockState();
                                boolean p = st.hasProperty(com.simibubi.create.content.contraptions.mounted.CartAssemblerBlock.POWERED)
                                        && st.getValue(com.simibubi.create.content.contraptions.mounted.CartAssemblerBlock.POWERED);
                                return WireValue.ofBoolean(p);
                            }
                            if ("RotationLocked".equals(outputPortId)) {
                                var mode = blockEntity.getBehaviour(
                                        com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour.TYPE);
                                if (mode == null) return WireValue.ZERO;
                                int lockedOrd = com.simibubi.create.content.contraptions.mounted.CartAssemblerBlockEntity.CartMovementMode.ROTATION_LOCKED.ordinal();
                                return WireValue.ofBoolean(mode.getValue() == lockedOrd);
                            }
                            return WireValue.ZERO;
                        }

                        @Override
                        protected boolean applyInputs(WireEvaluationContext ctx) {
                            if (level == null || level.isClientSide) return false;
                            boolean changed = false;
                            if (attachment().inputConnections().containsKey("Assemble")
                                    || attachment().constantOverrides().containsKey("Assemble")) {
                                var st = blockEntity.getBlockState();
                                if (st.hasProperty(com.simibubi.create.content.contraptions.mounted.CartAssemblerBlock.POWERED)) {
                                    boolean wantPowered = ctx.getInput("Assemble").asBoolean();
                                    if (st.getValue(com.simibubi.create.content.contraptions.mounted.CartAssemblerBlock.POWERED) != wantPowered) {
                                        level.setBlock(pos, st.setValue(
                                                com.simibubi.create.content.contraptions.mounted.CartAssemblerBlock.POWERED,
                                                wantPowered), Block.UPDATE_ALL);
                                        changed = true;
                                    }
                                }
                            }
                            if (attachment().inputConnections().containsKey("LockRotation")
                                    || attachment().constantOverrides().containsKey("LockRotation")) {
                                var mode = blockEntity.getBehaviour(
                                        com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour.TYPE);
                                if (mode != null) {
                                    int want = ctx.getInput("LockRotation").asBoolean()
                                            ? com.simibubi.create.content.contraptions.mounted.CartAssemblerBlockEntity.CartMovementMode.ROTATION_LOCKED.ordinal()
                                            : com.simibubi.create.content.contraptions.mounted.CartAssemblerBlockEntity.CartMovementMode.ROTATE.ordinal();
                                    if (mode.getValue() != want) {
                                        mode.setValue(want);
                                        changed = true;
                                    }
                                }
                            }
                            return changed;
                        }
                    }
            );
        }
    }
}
