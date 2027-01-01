package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig.RelativeSide;
import com.exotria.createbrasswire.network.RedstoneBridgeConfigPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * Configuration screen for a single 3x3 Analog Redstone Bridge slot on either the unified
 * {@link WireGateBlockEntity} circuit board or a legacy {@link RedstoneBridgeBlockEntity}.
 */
public class RedstoneBridgeScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 356;
    private static final int PANEL_H = 224;

    @Nullable
    private final WireGateBlockEntity gateBe;
    @Nullable
    private final RedstoneBridgeBlockEntity legacyBe;
    private final BlockPos blockPos;
    private final int slot;

    private RedstoneBridgeBlockEntity.DirectionMode dirMode;
    private boolean comparatorMode;
    private boolean strongPower;
    private int inputSidesMask;
    private int outputSidesMask;
    private AnalogScaleMode inScaleMode;
    private AnalogScaleMode outScaleMode;

    private EditBox inMinBox;
    private EditBox inMaxBox;
    private EditBox outMinBox;
    private EditBox outMaxBox;
    private EditBox hystBox;
    private EditBox labelBox;

    private final Button[] inSideButtons = new Button[RelativeSide.values().length];
    private final Button[] outSideButtons = new Button[RelativeSide.values().length];

    public RedstoneBridgeScreen(WireGateBlockEntity gateBe, int slot) {
        super(Component.translatable("screen.create_brasswire.redstone_bridge"));
        this.gateBe = gateBe;
        this.legacyBe = null;
        this.blockPos = gateBe.getBlockPos();
        this.slot = slot;
        WireGateBlockEntity.ChipSlot cs = gateBe.getSlot(slot);
        this.dirMode = cs.getRedstoneDirectionMode();
        this.comparatorMode = cs.isRedstoneComparatorMode();
        this.strongPower = cs.isRedstoneStrongPower();
        this.inputSidesMask = cs.getRedstoneInputSidesMask();
        this.outputSidesMask = cs.getRedstoneOutputSidesMask();
        this.inScaleMode = cs.getRedstoneInputScaler().mode();
        this.outScaleMode = cs.getRedstoneOutputScaler().mode();
    }

    public RedstoneBridgeScreen(RedstoneBridgeBlockEntity legacyBe, int slot) {
        super(Component.translatable("screen.create_brasswire.redstone_bridge"));
        this.gateBe = null;
        this.legacyBe = legacyBe;
        this.blockPos = legacyBe.getBlockPos();
        this.slot = slot;
        RedstoneBridgeBlockEntity.BridgeSlot bs = legacyBe.getSlot(slot);
        this.dirMode = bs.getDirectionMode();
        this.comparatorMode = bs.isComparatorMode();
        this.strongPower = bs.isStrongPower();
        this.inputSidesMask = bs.getInputSidesMask();
        this.outputSidesMask = bs.getOutputSidesMask();
        this.inScaleMode = bs.getInputScaler().mode();
        this.outScaleMode = bs.getOutputScaler().mode();
    }

    private BlockState currentBlockState() {
        return gateBe != null ? gateBe.getBlockState() : legacyBe.getBlockState();
    }

    private String currentLabel() {
        return gateBe != null ? gateBe.getSlot(slot).getLabel() : legacyBe.getSlot(slot).getLabel();
    }

    private AnalogScaler currentInputScaler() {
        return gateBe != null ? gateBe.getSlot(slot).getRedstoneInputScaler() : legacyBe.getSlot(slot).getInputScaler();
    }

    private AnalogScaler currentOutputScaler() {
        return gateBe != null ? gateBe.getSlot(slot).getRedstoneOutputScaler() : legacyBe.getSlot(slot).getOutputScaler();
    }

    private int currentLastInputStrength() {
        return gateBe != null ? gateBe.getSlot(slot).getRedstoneLastInputStrength() : legacyBe.getSlot(slot).getLastInputStrength();
    }

    private int currentEmittedStrength() {
        return gateBe != null ? gateBe.getSlot(slot).getRedstoneEmittedStrength() : legacyBe.getSlot(slot).getEmittedStrength();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        String existingLabel = labelBox != null ? labelBox.getValue() : currentLabel();
        labelBox = new EditBox(font, left + 48, top + 18, PANEL_W - 58, 14, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(existingLabel);
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(Component.literal("Mode: " + modeDisplayName(dirMode)), btn -> {
            dirMode = dirMode.next();
            onModeChanged();
            btn.setMessage(Component.literal("Mode: " + modeDisplayName(dirMode)));
            refreshSideButtons();
        }).bounds(left + 10, top + 36, 118, 16).build());

        addRenderableWidget(Button.builder(Component.literal("Comparator: " + (comparatorMode ? "ON" : "OFF")), btn -> {
            comparatorMode = !comparatorMode;
            btn.setMessage(Component.literal("Comparator: " + (comparatorMode ? "ON" : "OFF")));
        }).bounds(left + 132, top + 36, 108, 16).build());

        addRenderableWidget(Button.builder(Component.literal("Strong: " + (strongPower ? "ON" : "OFF")), btn -> {
            strongPower = !strongPower;
            btn.setMessage(Component.literal("Strong: " + (strongPower ? "ON" : "OFF")));
        }).bounds(left + 244, top + 36, 102, 16).build());

        // Configurable Redstone Input & Output Sides (6 relative sides with live world compass letters)
        RelativeSide[] allSides = RelativeSide.values();
        int btnW = 54;
        int gap = 2;
        int sideStartX = left + 10;
        for (int i = 0; i < allSides.length; i++) {
            RelativeSide side = allSides[i];
            int bx = sideStartX + i * (btnW + gap);
            inSideButtons[i] = Button.builder(Component.empty(), btn -> {
                inputSidesMask = RedstoneSideConfig.toggleSide(inputSidesMask, side);
                refreshSideButtons();
            }).bounds(bx, top + 66, btnW, 16).build();
            addRenderableWidget(inSideButtons[i]);

            outSideButtons[i] = Button.builder(Component.empty(), btn -> {
                outputSidesMask = RedstoneSideConfig.toggleSide(outputSidesMask, side);
                refreshSideButtons();
            }).bounds(bx, top + 95, btnW, 16).build();
            addRenderableWidget(outSideButtons[i]);
        }
        refreshSideButtons();

        // Analog scaling & hysteresis rows
        addRenderableWidget(Button.builder(Component.literal("In Scale: " + inScaleMode.serializedName()), btn -> {
            inScaleMode = inScaleMode.next();
            btn.setMessage(Component.literal("In Scale: " + inScaleMode.serializedName()));
        }).bounds(left + 10, top + 124, 152, 16).build());

        String prevInMin = inMinBox != null ? inMinBox.getValue() : String.valueOf(currentInputScaler().min());
        inMinBox = new EditBox(font, left + 170, top + 125, 82, 14, Component.literal("In Min"));
        inMinBox.setValue(prevInMin);
        addRenderableWidget(inMinBox);

        String prevInMax = inMaxBox != null ? inMaxBox.getValue() : String.valueOf(currentInputScaler().max());
        inMaxBox = new EditBox(font, left + 260, top + 125, 86, 14, Component.literal("In Max"));
        inMaxBox.setValue(prevInMax);
        addRenderableWidget(inMaxBox);

        addRenderableWidget(Button.builder(Component.literal("Out Scale: " + outScaleMode.serializedName()), btn -> {
            outScaleMode = outScaleMode.next();
            btn.setMessage(Component.literal("Out Scale: " + outScaleMode.serializedName()));
        }).bounds(left + 10, top + 144, 152, 16).build());

        String prevOutMin = outMinBox != null ? outMinBox.getValue() : String.valueOf(currentOutputScaler().min());
        outMinBox = new EditBox(font, left + 170, top + 145, 82, 14, Component.literal("Out Min"));
        outMinBox.setValue(prevOutMin);
        addRenderableWidget(outMinBox);

        String prevOutMax = outMaxBox != null ? outMaxBox.getValue() : String.valueOf(currentOutputScaler().max());
        outMaxBox = new EditBox(font, left + 260, top + 145, 86, 14, Component.literal("Out Max"));
        outMaxBox.setValue(prevOutMax);
        addRenderableWidget(outMaxBox);

        String prevHyst = hystBox != null ? hystBox.getValue() : String.valueOf(currentOutputScaler().hysteresisDeadband());
        hystBox = new EditBox(font, left + 170, top + 165, 82, 14, Component.literal("Hysteresis"));
        hystBox.setValue(prevHyst);
        addRenderableWidget(hystBox);

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 84, top + 198, 90, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 182, top + 198, 90, 18).build());
    }

    private void onModeChanged() {
        switch (dirMode) {
            case READ -> {
                if (inputSidesMask == RedstoneSideConfig.MASK_NONE) {
                    inputSidesMask = RedstoneSideConfig.MASK_ALL;
                }
            }
            case WRITE -> {
                if (outputSidesMask == RedstoneSideConfig.MASK_NONE) {
                    outputSidesMask = RedstoneSideConfig.MASK_ALL;
                }
            }
            case DIRECTIONAL_SPLIT -> {
                if (inputSidesMask == RedstoneSideConfig.MASK_NONE) {
                    inputSidesMask = RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK;
                }
                if (outputSidesMask == RedstoneSideConfig.MASK_NONE) {
                    outputSidesMask = RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK;
                }
                if (inputSidesMask == RedstoneSideConfig.MASK_ALL && outputSidesMask == RedstoneSideConfig.MASK_ALL) {
                    inputSidesMask = RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK;
                    outputSidesMask = RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK;
                }
            }
        }
    }

    private void refreshSideButtons() {
        BlockState state = currentBlockState();
        boolean canRead = dirMode != RedstoneBridgeBlockEntity.DirectionMode.WRITE;
        boolean canWrite = dirMode != RedstoneBridgeBlockEntity.DirectionMode.READ;
        RelativeSide[] allSides = RelativeSide.values();
        for (int i = 0; i < allSides.length; i++) {
            RelativeSide side = allSides[i];
            Direction worldDir = RedstoneBridgeBlockEntity.resolveWorldDirection(state, side);
            String compass = RedstoneBridgeBlockEntity.toWorldSide(worldDir).compassLetter();
            String baseText = side.shortLabel() + "(" + compass + ")";

            boolean inActive = RedstoneSideConfig.hasSide(inputSidesMask, side);
            inSideButtons[i].active = canRead;
            inSideButtons[i].setMessage(Component.literal(inActive ? "[" + baseText + "]" : baseText)
                    .withStyle(inActive && canRead ? ChatFormatting.GREEN : ChatFormatting.GRAY));

            boolean outActive = RedstoneSideConfig.hasSide(outputSidesMask, side);
            outSideButtons[i].active = canWrite;
            outSideButtons[i].setMessage(Component.literal(outActive ? "[" + baseText + "]" : baseText)
                    .withStyle(outActive && canWrite ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        }
    }

    private static String modeDisplayName(RedstoneBridgeBlockEntity.DirectionMode mode) {
        return switch (mode) {
            case READ -> "Read Only";
            case WRITE -> "Write Only";
            case DIRECTIONAL_SPLIT -> "Read + Write";
        };
    }

    private void applyAndClose() {
        AnalogScaler inScaler = new AnalogScaler(
                inScaleMode, parseDouble(inMinBox.getValue(), 0.0), parseDouble(inMaxBox.getValue(), 15.0), 0.0);
        AnalogScaler outScaler = new AnalogScaler(
                outScaleMode,
                parseDouble(outMinBox.getValue(), 0.0),
                parseDouble(outMaxBox.getValue(), 15.0),
                parseDouble(hystBox.getValue(), 0.25)
        );
        PacketDistributor.sendToServer(new RedstoneBridgeConfigPayload(
                blockPos,
                slot,
                dirMode,
                comparatorMode,
                strongPower,
                inputSidesMask,
                outputSidesMask,
                inScaler,
                outScaler,
                labelBox.getValue()
        ));
        onClose();
    }

    private static double parseDouble(String raw, double def) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        graphics.drawString(font, "Analog Redstone Bridge [#" + (slot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 21, 0xCBD5E1, false);

        int inHeaderColor = dirMode == RedstoneBridgeBlockEntity.DirectionMode.WRITE ? 0x64748B : 0x4ADE80;
        graphics.drawString(font, "Redstone Input Sides:", left + 10, top + 56, inHeaderColor, false);

        int outHeaderColor = dirMode == RedstoneBridgeBlockEntity.DirectionMode.READ ? 0x64748B : 0xFBBF24;
        graphics.drawString(font, "Redstone Output Sides (strongest wins if multiple bridges):", left + 10, top + 85, outHeaderColor, false);

        graphics.drawString(font, "Min", left + 172, top + 115, 0x94A3B8, false);
        graphics.drawString(font, "Max", left + 262, top + 115, 0x94A3B8, false);
        graphics.drawString(font, "Out Hysteresis (0.0-0.49):", left + 10, top + 168, 0xCBD5E1, false);
        graphics.drawString(
                font,
                "Live In: " + currentLastInputStrength() + "   Live Out: " + currentEmittedStrength(),
                left + 10,
                top + 184,
                0xF59E0B,
                false
        );
    }
}
