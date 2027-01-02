package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.api.IStockNetworkBackend;
import com.exotria.createbrasswire.compat.create.CreateLogisticsStockBackend;
import com.exotria.createbrasswire.content.foreign.UniversalCapabilityWireNode;
import com.exotria.createbrasswire.core.logistics.NetworkStockLinkLogic;
import com.exotria.createbrasswire.core.logistics.StockNetworkKey;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Fallback read-only {@link IStockNetworkBackend} supporting any NeoForge
 * {@link Capabilities.ItemHandler#BLOCK} container (chests, barrels, hoppers, Create Item Vaults,
 * modded storage drawers).
 *
 * <p>Uses {@link UniversalCapabilityWireNode#resolveBestCapability} so unsided ({@code null})
 * handlers are probed before directional wrappers, exposing full container contents.
 */
public final class NeoForgeItemHandlerStockBackend implements IStockNetworkBackend {

    public static final String BACKEND_ID = "item_handler";
    public static final int PRIORITY = 50;

    @Override
    public String backendId() {
        return BACKEND_ID;
    }

    @Override
    public int priority() {
        return PRIORITY;
    }

    @Override
    @Nullable
    public ResolvedStockNetwork resolve(ServerLevel level, BlockPos targetPos, Direction attachedFace) {
        BlockPos keyPos = ModList.get().isLoaded("create")
                ? CreateLogisticsStockBackend.resolveCanonicalContainerPos(level, targetPos)
                : targetPos;
        IItemHandler probe = UniversalCapabilityWireNode.resolveBestCapability(
                level, keyPos, Capabilities.ItemHandler.BLOCK, attachedFace);
        if (probe == null) {
            return null;
        }
        String displayLabel = level.getBlockState(keyPos).getBlock().getName().getString();
        StockNetworkKey key = new StockNetworkKey(BACKEND_ID, Long.toString(keyPos.asLong()));
        return new ResolvedStockNetwork(
                key,
                displayLabel,
                () -> captureSnapshot(level, keyPos, attachedFace, displayLabel)
        );
    }

    private static StockNetworkSnapshot captureSnapshot(
            ServerLevel level,
            BlockPos keyPos,
            Direction attachedFace,
            String displayLabel
    ) {
        if (!level.isLoaded(keyPos)) {
            return StockNetworkSnapshot.OFFLINE;
        }
        IItemHandler handler = UniversalCapabilityWireNode.resolveBestCapability(
                level, keyPos, Capabilities.ItemHandler.BLOCK, attachedFace);
        if (handler == null) {
            return StockNetworkSnapshot.OFFLINE;
        }
        StockNetworkSnapshot.Builder builder = new StockNetworkSnapshot.Builder(BACKEND_ID, displayLabel, true);
        Map<Item, Set<String>> tagCache = new IdentityHashMap<>();
        int slots = Math.min(handler.getSlots(), NetworkStockLinkLogic.MAX_SCANNED_SLOTS);
        for (int i = 0; i < slots; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }
            Item item = stack.getItem();
            String itemId = BuiltInRegistries.ITEM.getKey(item).toString();
            Set<String> tags = tagCache.computeIfAbsent(item, NeoForgeItemHandlerStockBackend::collectTags);
            builder.add(itemId, tags, stack.getCount(), false, false);
        }
        return builder.build();
    }

    public static Set<String> collectTags(Item item) {
        Set<String> tags = new HashSet<>();
        item.builtInRegistryHolder().tags().forEach(tagKey -> tags.add(tagKey.location().toString()));
        return tags.isEmpty() ? Set.of() : Set.copyOf(tags);
    }
}
