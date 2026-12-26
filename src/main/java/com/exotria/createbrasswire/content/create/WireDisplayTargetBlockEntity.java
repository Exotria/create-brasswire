package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.display.DisplayTextParser;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.List;

/**
 * Block entity for {@link WireDisplayTargetBlock}: stores up to 4 Create Display Link lines,
 * parses numeric telemetry via {@link DisplayTextParser}, and emits outputs into Brasswire.
 */
public class WireDisplayTargetBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringOutput("Text"),
            PortSpec.numberOutput("Number"),
            PortSpec.numberOutput("Valid"),
            PortSpec.numberOutput("Updated")
    );

    private final String[] lines = new String[]{"", "", "", ""};
    private int selectedLine = 0; // 0..3, or -1 to join all non-empty lines
    private int tokenIndex = 0;
    private String regexPattern = "";
    private boolean pulsePendingClear = false;

    public WireDisplayTargetBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_DISPLAY_TARGET.get(), pos, state);
    }

    public int getSelectedLine() {
        return selectedLine;
    }

    public int getTokenIndex() {
        return tokenIndex;
    }

    public String getRegexPattern() {
        return regexPattern;
    }

    public String getActiveText() {
        if (selectedLine < 0) {
            StringBuilder sb = new StringBuilder();
            for (String line : lines) {
                if (!line.isEmpty()) {
                    if (sb.length() > 0) sb.append(" ");
                    sb.append(line);
                }
            }
            return sb.toString();
        }
        return lines[Math.max(0, Math.min(3, selectedLine))];
    }

    public void configure(int selectedLine, int tokenIndex, String regexPattern, String label) {
        this.selectedLine = selectedLine < 0 ? -1 : Math.min(3, selectedLine);
        this.tokenIndex = Math.max(0, Math.min(7, tokenIndex));
        this.regexPattern = WireValue.truncateString(regexPattern == null ? "" : regexPattern.trim(),
                DisplayTextParser.MAX_REGEX_LENGTH);
        this.customLabel = WireValue.truncateString(label == null ? "" : label.trim(), 48);
        recomputeOutputs(false);
        syncToClientsImmediate();
    }

    public void acceptDisplayLines(int startLine, List<String> incoming) {
        if (level == null || level.isClientSide) {
            return;
        }
        int maxLen = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxStringLength.get() : 1024;
        int base = Math.max(0, Math.min(3, startLine));
        if (incoming.isEmpty()) {
            lines[base] = "";
        } else {
            for (int i = 0; i < incoming.size() && (base + i) < lines.length; i++) {
                String clean = WireValue.truncateString(incoming.get(i) == null ? "" : incoming.get(i).trim(), maxLen);
                lines[base + i] = clean;
            }
        }
        recomputeOutputs(true);
    }

    private void recomputeOutputs(boolean triggerPulse) {
        int maxLen = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxStringLength.get() : 1024;
        String activeText = WireValue.truncateString(getActiveText(), maxLen);
        DisplayTextParser.ParseResult parsed = DisplayTextParser.parse(activeText, tokenIndex, regexPattern);

        boolean changed = false;
        changed |= setOutputValue("Text", WireValue.ofString(activeText));
        changed |= setOutputValue("Number", WireValue.ofNumber(parsed.number()));
        changed |= setOutputValue("Valid", WireValue.ofBoolean(parsed.valid()));
        if (triggerPulse) {
            changed |= setOutputValue("Updated", WireValue.ONE);
            pulsePendingClear = true;
        }
        if (changed) {
            notifyOutputsChanged();
            syncVisualThrottled();
        }
    }

    public void serverTick() {
        if (pulsePendingClear) {
            pulsePendingClear = false;
            if (setOutputValue("Updated", WireValue.ZERO)) {
                notifyOutputsChanged();
            }
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return false;
    }

    @Override
    public String getInspectTitle() {
        return customLabel.isEmpty() ? "Display Target" : customLabel + " [Display Target]";
    }

    @Override
    public void appendJadeSummary(List<Component> outLines, int slot) {
        if (!customLabel.isEmpty()) {
            outLines.add(Component.literal("Label: " + customLabel).withStyle(ChatFormatting.GRAY));
        }
        String text = getActiveText();
        outLines.add(Component.literal("Text: " + (text.isEmpty() ? "(empty)" : WireValue.truncateString(text, 32)))
                .withStyle(ChatFormatting.GOLD));
        boolean valid = getOutputValue("Valid").asBoolean();
        if (valid) {
            outLines.add(Component.literal("Number: " + getOutputValue("Number").formatCompact())
                    .withStyle(ChatFormatting.AQUA));
        }
    }

    @Override
    public String getClipboardKey() {
        return "create_brasswire_display_target";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        tag.putInt("SelectedLine", selectedLine);
        tag.putInt("TokenIndex", tokenIndex);
        tag.putString("Regex", regexPattern);
        tag.putString("Label", customLabel);
        return true;
    }

    @Override
    public boolean readFromClipboard(
            HolderLookup.Provider registries,
            CompoundTag tag,
            Player player,
            Direction side,
            boolean simulate
    ) {
        if (!tag.contains("SelectedLine")) {
            return false;
        }
        if (!simulate) {
            configure(tag.getInt("SelectedLine"), tag.getInt("TokenIndex"), tag.getString("Regex"), tag.getString("Label"));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("SelectedLine", selectedLine);
        tag.putInt("TokenIndex", tokenIndex);
        if (!regexPattern.isEmpty()) {
            tag.putString("Regex", regexPattern);
        }
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].isEmpty()) {
                tag.putString("Line" + i, lines[i]);
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        selectedLine = tag.contains("SelectedLine") ? tag.getInt("SelectedLine") : 0;
        tokenIndex = Math.max(0, Math.min(7, tag.getInt("TokenIndex")));
        regexPattern = tag.getString("Regex");
        Arrays.fill(lines, "");
        for (int i = 0; i < lines.length; i++) {
            lines[i] = tag.getString("Line" + i);
        }
    }
}
