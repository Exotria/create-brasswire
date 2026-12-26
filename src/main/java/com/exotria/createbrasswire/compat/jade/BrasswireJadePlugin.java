package com.exotria.createbrasswire.compat.jade;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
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
 * <p>Resolves the exact hovered chip slot on multi-slot {@link WireGateBlock} surfaces so Jade
 * always reports which specific gate type/category/value the player is looking at, plus live
 * status lines for all other Brasswire blocks.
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
            if (wireBe instanceof WireGateBlockEntity gateBe) {
                // Pack per-slot summaries for all occupied slots so sweeping the crosshair across
                // the 2x2 grid updates Jade instantaneously without waiting for a server roundtrip.
                for (int s = 0; s < WireGateBlock.MAX_SLOTS; s++) {
                    if (!gateBe.isSlotOccupied(s)) {
                        continue;
                    }
                    List<Component> lines = new ArrayList<>();
                    gateBe.appendJadeSummary(lines, s);
                    ListTag list = new ListTag();
                    for (Component c : lines) {
                        list.add(StringTag.valueOf(Component.Serializer.toJson(c, accessor.getLevel().registryAccess())));
                    }
                    data.put("SlotLines_" + s, list);
                }
            } else {
                List<Component> lines = new ArrayList<>();
                wireBe.appendJadeSummary(lines, 0);
                ListTag list = new ListTag();
                for (Component c : lines) {
                    list.add(StringTag.valueOf(Component.Serializer.toJson(c, accessor.getLevel().registryAccess())));
                }
                data.put("NodeLines", list);
            }
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag serverData = accessor.getServerData();
            if (accessor.getBlockState().getBlock() instanceof WireGateBlock) {
                int slot = WireGateBlock.getHitSlot(
                        accessor.getBlockState(),
                        accessor.getPosition(),
                        accessor.getHitResult().getLocation()
                );
                String key = "SlotLines_" + slot;
                if (serverData.contains(key, Tag.TAG_LIST)) {
                    appendSerializedLines(tooltip, serverData.getList(key, Tag.TAG_STRING), accessor);
                    return;
                }
                // Client-side fallback (always accurate because GateId/Label sync via BE update packet)
                if (accessor.getBlockEntity() instanceof WireGateBlockEntity gateBe) {
                    List<Component> fallback = new ArrayList<>();
                    gateBe.appendJadeSummary(fallback, slot);
                    tooltip.addAll(fallback);
                }
                return;
            }

            if (serverData.contains("NodeLines", Tag.TAG_LIST)) {
                appendSerializedLines(tooltip, serverData.getList("NodeLines", Tag.TAG_STRING), accessor);
            } else if (accessor.getBlockEntity() instanceof AbstractWireBlockEntity wireBe) {
                List<Component> fallback = new ArrayList<>();
                wireBe.appendJadeSummary(fallback, 0);
                tooltip.addAll(fallback);
            }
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
