package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.display.DisplayTextFormatter;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Objects;

/**
 * Block entity for {@link WireDisplaySourceBlock}: formats incoming Brasswire values
 * and pushes rate-limited updates to attached Create Display Links.
 */
public class WireDisplaySourceBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    private static final int MIN_NOTIFY_INTERVAL_TICKS = 4; // <= 5 Hz push to Display Links

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("In"),
            PortSpec.stringInput("Label")
    );

    private String staticPrefix = "";
    private int decimals = 2;
    private DisplayTextFormatter.TemplateMode templateMode = DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE;
    private String formattedLine = "0.00";
    private long lastNotifyTick = Long.MIN_VALUE;
    private boolean pendingNotify = false;

    public WireDisplaySourceBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_DISPLAY_SOURCE.get(), pos, state);
    }

    public String getStaticPrefix() {
        return staticPrefix;
    }

    public int getDecimals() {
        return decimals;
    }

    public DisplayTextFormatter.TemplateMode getTemplateMode() {
        return templateMode;
    }

    public String getFormattedLine() {
        return formattedLine;
    }

    public void configure(String staticPrefix, int decimals, DisplayTextFormatter.TemplateMode mode, String label) {
        this.staticPrefix = WireValue.truncateString(staticPrefix == null ? "" : staticPrefix.trim(), 32);
        this.decimals = Math.max(0, Math.min(4, decimals));
        this.templateMode = mode == null ? DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE : mode;
        this.customLabel = WireValue.truncateString(label == null ? "" : label.trim(), 48);
        markDirtyAndSchedule();
        syncToClientsImmediate();
    }

    public void serverTick() {
        if (pendingNotify && level != null && !level.isClientSide) {
            long now = level.getGameTime();
            if (lastNotifyTick == Long.MIN_VALUE || now - lastNotifyTick >= MIN_NOTIFY_INTERVAL_TICKS) {
                pendingNotify = false;
                lastNotifyTick = now;
                DisplayLinkBlock.notifyGatherers(level, worldPosition);
            }
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        WireValue inVal = context.getInput("In");
        String dynLabel = context.getInput("Label").asString();
        String next = DisplayTextFormatter.format(inVal, dynLabel, staticPrefix, decimals, templateMode);
        if (!Objects.equals(formattedLine, next)) {
            formattedLine = next;
            setChanged();
            syncVisualThrottled();
            if (level != null && !level.isClientSide) {
                long now = level.getGameTime();
                if (lastNotifyTick == Long.MIN_VALUE || now - lastNotifyTick >= MIN_NOTIFY_INTERVAL_TICKS) {
                    lastNotifyTick = now;
                    pendingNotify = false;
                    DisplayLinkBlock.notifyGatherers(level, worldPosition);
                } else {
                    pendingNotify = true;
                }
            }
        }
        return false;
    }

    @Override
    public String getInspectTitle() {
        return customLabel.isEmpty() ? "Display Source" : customLabel + " [Display Source]";
    }

    @Override
    public void appendJadeSummary(List<Component> lines, int slot) {
        if (!customLabel.isEmpty()) {
            lines.add(Component.literal("Label: " + customLabel).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.literal("Display: " + WireValue.truncateString(formattedLine, 36))
                .withStyle(ChatFormatting.GOLD));
    }

    @Override
    public String getClipboardKey() {
        return "create_brasswire_display_source";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        tag.putString("Prefix", staticPrefix);
        tag.putInt("Decimals", decimals);
        tag.putString("Template", templateMode.serializedName());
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
        if (!tag.contains("Template")) {
            return false;
        }
        if (!simulate) {
            configure(
                    tag.getString("Prefix"),
                    tag.getInt("Decimals"),
                    DisplayTextFormatter.TemplateMode.byName(tag.getString("Template")),
                    tag.getString("Label")
            );
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!staticPrefix.isEmpty()) {
            tag.putString("Prefix", staticPrefix);
        }
        tag.putInt("Decimals", decimals);
        tag.putString("Template", templateMode.serializedName());
        tag.putString("Formatted", formattedLine);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        staticPrefix = tag.getString("Prefix");
        decimals = tag.contains("Decimals") ? Math.max(0, Math.min(4, tag.getInt("Decimals"))) : 2;
        templateMode = DisplayTextFormatter.TemplateMode.byName(tag.getString("Template"));
        formattedLine = tag.contains("Formatted") ? tag.getString("Formatted") : "0.00";
    }
}
