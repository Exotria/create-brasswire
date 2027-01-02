package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath.SunReading;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Tier 1 3x3 {@code World / Weather / Astronomical & Hydro Sensor} ({@code chip:weather_sensor}).
 *
 * <p>Polls at {@code 2 Hz} (10 ticks) with instant {@code 0}-cost dry early-out on {@code WaterDepth}
 * (bounded 64-block upward scan strictly checking {@code isLoaded}) and 3x3x3 {@code NearbyFire}.
 */
public final class WeatherSensorSlotModule implements ChipSlotModule {

    private static final int POLL_INTERVAL_TICKS = 10;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberOutput("IsRaining"),
            PortSpec.numberOutput("IsThundering"),
            PortSpec.numberOutput("CanSeeSky"),
            PortSpec.numberOutput("TimeOfDay"),
            PortSpec.numberOutput("MoonPhase"),
            PortSpec.numberOutput("BlockLight"),
            PortSpec.numberOutput("SkyLight"),
            PortSpec.numberOutput("SunElevation"),
            PortSpec.vectorOutput("SunVec"),
            PortSpec.numberOutput("Submerged"),
            PortSpec.stringOutput("FluidId"),
            PortSpec.numberOutput("WaterDepth"),
            PortSpec.numberOutput("NearbyFire")
    );

    private boolean raining = false;
    private boolean submerged = false;
    private boolean nearbyFire = false;
    private int waterDepth = 0;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.WEATHER_SENSOR; }

    @Override
    public String catalogEntryId() { return "chip:weather_sensor"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_1; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return (submerged || nearbyFire || raining)
                ? new SlotVisual(true, "weather_sensor_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("weather_sensor_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            return sampleAndEmit(host, slotIndex, sl);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        return host.isContraptionHost() ? 0 : POLL_INTERVAL_TICKS;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            if (sampleAndEmit(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean sampleAndEmit(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        BlockPos pos = host.hostPos();
        if (!sl.isLoaded(pos)) {
            return false;
        }
        boolean nextRain = sl.isRaining();
        boolean nextThunder = sl.isThundering();
        boolean canSeeSky = sl.canSeeSky(pos);
        int tod = (int) Math.floorMod(sl.getDayTime(), CompactSensorMath.TICKS_PER_DAY);
        int moonPhase = sl.getMoonPhase();
        int blockLight = sl.getBrightness(LightLayer.BLOCK, pos);
        int skyLight = sl.getBrightness(LightLayer.SKY, pos);
        SunReading sun = CompactSensorMath.computeSun(tod);

        FluidState fs = sl.getFluidState(pos);
        boolean nextSubmerged = !fs.isEmpty();
        String fluidId = nextSubmerged ? BuiltInRegistries.FLUID.getKey(fs.getType()).toString() : "";
        int depth = 0;
        if (nextSubmerged) {
            depth = 1;
            BlockPos.MutableBlockPos cursor = pos.mutable();
            for (int dy = 1; dy < CompactSensorMath.MAX_WATER_DEPTH_SCAN; dy++) {
                cursor.set(pos.getX(), pos.getY() + dy, pos.getZ());
                if (!sl.isLoaded(cursor) || sl.getFluidState(cursor).isEmpty()) {
                    break;
                }
                depth++;
            }
        }

        boolean nextFire = detectNearbyFire(sl, pos);

        boolean visualChanged = (raining != nextRain) || (submerged != nextSubmerged) || (nearbyFire != nextFire);
        raining = nextRain;
        submerged = nextSubmerged;
        nearbyFire = nextFire;
        waterDepth = depth;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "IsRaining", WireValue.ofBoolean(nextRain));
        changed |= host.setSlotOutput(slotIndex, "IsThundering", WireValue.ofBoolean(nextThunder));
        changed |= host.setSlotOutput(slotIndex, "CanSeeSky", WireValue.ofBoolean(canSeeSky));
        changed |= host.setSlotOutput(slotIndex, "TimeOfDay", WireValue.ofNumber(tod));
        changed |= host.setSlotOutput(slotIndex, "MoonPhase", WireValue.ofNumber(moonPhase));
        changed |= host.setSlotOutput(slotIndex, "BlockLight", WireValue.ofNumber(blockLight));
        changed |= host.setSlotOutput(slotIndex, "SkyLight", WireValue.ofNumber(skyLight));
        changed |= host.setSlotOutput(slotIndex, "SunElevation", WireValue.ofNumber(sun.elevationDeg()));
        changed |= host.setSlotOutput(slotIndex, "SunVec", WireValue.ofVector(sun.sunUnitVec()));
        changed |= host.setSlotOutput(slotIndex, "Submerged", WireValue.ofBoolean(nextSubmerged));
        changed |= host.setSlotOutput(slotIndex, "FluidId", WireValue.ofString(fluidId));
        changed |= host.setSlotOutput(slotIndex, "WaterDepth", WireValue.ofNumber(depth));
        changed |= host.setSlotOutput(slotIndex, "NearbyFire", WireValue.ofBoolean(nextFire));

        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    private static boolean detectNearbyFire(ServerLevel sl, BlockPos center) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!sl.isLoaded(cursor)) {
                        continue;
                    }
                    BlockState st = sl.getBlockState(cursor);
                    if (st.is(BlockTags.FIRE) || st.is(Blocks.LAVA) || st.is(BlockTags.CAMPFIRES)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Rain", raining);
        tag.putBoolean("Sub", submerged);
        tag.putBoolean("Fire", nearbyFire);
        tag.putInt("Depth", waterDepth);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        raining = tag.getBoolean("Rain");
        submerged = tag.getBoolean("Sub");
        nearbyFire = tag.getBoolean("Fire");
        waterDepth = Math.max(0, tag.getInt("Depth"));
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return slotPrefix + ((label == null || label.isBlank()) ? "Weather / Hydro Sensor" : label);
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (nearbyFire) return "[FIRE]";
        if (submerged) return "[Depth " + waterDepth + "m]";
        return raining ? "[Rain]" : "[Clear]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Weather / Hydro Sensor" : label;
        String status = nearbyFire ? "FIRE" : (submerged ? "Submerged (" + waterDepth + "m)" : (raining ? "Raining" : "Clear"));
        ChatFormatting col = nearbyFire ? ChatFormatting.RED : (submerged ? ChatFormatting.AQUA : ChatFormatting.GREEN);
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[" + status + "]").withStyle(col)));
    }
}
