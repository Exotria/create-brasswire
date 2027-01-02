package com.exotria.createbrasswire.compat.jade;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Optional Jade integration (loaded only when Jade is present at runtime).
 *
 * <p>Resolves the exact hovered chip slot (0..8) on EVERY 3x3 Brasswire surface block so Jade
 * always reports the specific chip type, gate function/mode, custom label, and live output.
 */
@WailaPlugin
public class BrasswireJadePlugin implements IWailaPlugin {

    public static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "wire_node_info");

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(WireNodeProvider.INSTANCE, AbstractWireBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(WireNodeProvider.INSTANCE, AbstractWireBlock.class);
    }

    private enum WireNodeProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public ResourceLocation getUid() {
            return UID;
        }

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (!(accessor.getBlockEntity() instanceof AbstractWireBlockEntity wireBe)) {
                return;
            }
            int slotCount = Math.min(ChipGridGeometry.MAX_SLOTS, wireBe.getSlotCount());
            for (int s = 0; s < slotCount; s++) {
                if (!wireBe.isSlotOccupied(s)) {
                    continue;
                }
                List<Component> lines = new ArrayList<>();
                wireBe.appendJadeSummary(lines, s);
                ListTag list = new ListTag();
                for (Component c : lines) {
                    list.add(StringTag.valueOf(Component.Serializer.toJson(c, accessor.getLevel().registryAccess())));
                }
                data.put("SlotLines_" + s, list);
            }
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            int slot = AbstractWireBlock.resolveHitSlot(
                    accessor.getBlockState(),
                    accessor.getLevel(),
                    accessor.getPosition(),
                    accessor.getHitResult().getLocation()
            );
            CompoundTag serverData = accessor.getServerData();
            String key = "SlotLines_" + slot;
            if (serverData.contains(key, Tag.TAG_LIST)) {
                appendSerializedLines(tooltip, serverData.getList(key, Tag.TAG_STRING), accessor);
            } else if (accessor.getBlockEntity() instanceof AbstractWireBlockEntity wireBe) {
                List<Component> fallback = new ArrayList<>();
                wireBe.appendJadeSummary(fallback, slot);
                tooltip.addAll(fallback);
            }

            if (accessor.showDetails() && accessor.getBlockEntity() instanceof AbstractWireBlockEntity wireBe) {
                String docId = resolveSlotDocId(wireBe, slot);
                if (docId != null) {
                    String summary = Component.translatable("tooltip.create_brasswire." + docId + ".summary").getString();
                    for (String line : com.exotria.createbrasswire.content.base.BrasswireItemDocs.wrapLines(summary, 42)) {
                        tooltip.add(Component.literal(line).withStyle(net.minecraft.ChatFormatting.GRAY));
                    }
                    String tip = Component.translatable("tooltip.create_brasswire." + docId + ".tip").getString();
                    for (String line : com.exotria.createbrasswire.content.base.BrasswireItemDocs.wrapLines(tip, 42)) {
                        tooltip.add(Component.literal(line).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
                    }
                }
            }
        }

        private static String resolveSlotDocId(AbstractWireBlockEntity wireBe, int slot) {
            if (wireBe instanceof com.exotria.createbrasswire.content.gate.WireGateBlockEntity gateBe) {
                com.exotria.createbrasswire.content.gate.WireGateBlockEntity.ChipSlot cs = gateBe.getSlot(slot);
                if (cs.isOccupied()) {
                    return switch (cs.getKind()) {
                        case GATE -> "wire_gate";
                        case CONSTANT -> "constant_value";
                        case BUTTON -> "wire_button";
                        case INDICATOR -> "wire_indicator";
                        case LABEL_PLATE -> "chip_label_plate";
                        case REDSTONE_BRIDGE -> "redstone_bridge";
                        case FX_EMITTER -> "fx_emitter";
                        case SABLE_VEHICLE_SENSOR -> "sable_vehicle_sensor";
                        case BLACK_BOX_LOGGER -> "black_box_logger";
                        case MICRO_SLIDER -> "micro_slider";
                        case MICRO_LEVER -> "micro_lever";
                        case MICRO_ROTARY -> "micro_rotary";
                        case TERMINAL_POST -> "terminal_post";
                        case KEYPAD -> "keypad";
                        case MINI_DIGITS -> "mini_digits";
                        case MICRO_DIAL -> "micro_dial";
                        case MICRO_BARGRAPH -> "micro_bargraph";
                        case MICRO_SCOPE -> "micro_scope";
                        case ANNUNCIATOR_LAMP -> "annunciator_lamp";
                        case ANNUNCIATOR_CHIME -> "annunciator_chime";
                        case POD_CONTROLLER -> "pod_controller";
                        case PACKAGER_ROUTER -> "packager_router";
                        case SCHEMATICANNON_CONTROLLER -> "schematicannon_controller";
                        case MANIFEST_CHIP -> "manifest_chip";
                        case BLOCK_READER -> "block_reader";
                        case CAM_SEQUENCER -> "cam_sequencer";
                        case CURVE_LUT -> "curve_lut";
                        case FILTER_COUPLER -> "filter_coupler";
                        case SPLINE_TRACK -> "spline_track";
                        case CHRONOMETER -> "chronometer";
                        case WEATHER_SENSOR -> "weather_sensor";
                        case ACCELEROMETER -> "accelerometer";
                        case TARGET_INSPECT -> "target_inspect";
                        case RESONANCE_TAG -> "resonance_tag";
                        case TAG_SENSOR -> "tag_sensor";
                        case GPS_COMPASS -> "gps_compass";
                        case WIRELESS_TRANSCEIVER -> "wireless_transceiver";
                        case BREACH_DETECTOR -> "breach_detector";
                        case ZONE_CENSUS -> "zone_census";
                        case SUBLEVEL_PROXIMITY -> "sublevel_proximity";
                        case ULTRASONIC_RANGEFINDER -> "ultrasonic_rangefinder";
                        case APPLY_FORCE -> "apply_force";
                        case APPLY_ANG_FORCE -> "apply_ang_force";
                        case KEEP_UPRIGHT -> "keep_upright";
                        case SABLE_DIRECTORY -> "sable_directory";
                        case MEMORY_BANK -> "memory_bank";
                        case BATCH_READER -> "batch_reader";
                        case ACTION_BROADCASTER -> "action_broadcaster";
                        case BRASS_IC -> "brass_ic";
                    };
                }
            }
            return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(wireBe.getBlockState().getBlock()).getPath();
        }

        private static void appendSerializedLines(ITooltip tooltip, ListTag list, BlockAccessor accessor) {
            for (int i = 0; i < list.size(); i++) {
                Component parsed = Component.Serializer.fromJson(list.getString(i), accessor.getLevel().registryAccess());
                if (parsed != null) {
                    tooltip.add(parsed);
                }
            }
        }
    }
}
