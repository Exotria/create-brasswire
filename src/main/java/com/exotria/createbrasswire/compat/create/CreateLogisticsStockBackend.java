package com.exotria.createbrasswire.compat.create;

import com.exotria.createbrasswire.api.IStockNetworkBackend;
import com.exotria.createbrasswire.content.create.WireLogisticsBridgeBlockEntity;
import com.exotria.createbrasswire.content.logistics.NeoForgeItemHandlerStockBackend;
import com.exotria.createbrasswire.core.logistics.StockNetworkKey;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.packagerLink.PackagerLinkBlockEntity;
import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dedicated Create 6.0 Logistics read-only {@link IStockNetworkBackend} reading from the shared
 * 1-snapshot/sec {@link InventorySummary} cached in {@link LevelWireGraphHost}.
 *
 * <p>Only instantiated/registered behind {@code ModCreateCompat} when Create is loaded.
 */
public final class CreateLogisticsStockBackend implements IStockNetworkBackend {

    public static final String BACKEND_ID = "create_logistics";
    public static final int PRIORITY = 150;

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
        UUID freqId = resolveNetworkId(level.getBlockEntity(targetPos));
        if (freqId == null) {
            return null;
        }
        String displayLabel = level.getBlockState(targetPos).getBlock().getName().getString();
        StockNetworkKey key = new StockNetworkKey(BACKEND_ID, freqId.toString());
        return new ResolvedStockNetwork(
                key,
                displayLabel,
                () -> captureSnapshot(level, freqId, displayLabel)
        );
    }

    @Nullable
    private static UUID resolveNetworkId(@Nullable BlockEntity be) {
        if (be == null) {
            return null;
        }
        if (be instanceof PackagerLinkBlockEntity link && link.behaviour != null && link.behaviour.freqId != null) {
            return link.behaviour.freqId;
        }
        if (be instanceof SmartBlockEntity smartBe) {
            LogisticallyLinkedBehaviour lb = smartBe.getBehaviour(LogisticallyLinkedBehaviour.TYPE);
            if (lb != null && lb.freqId != null) {
                return lb.freqId;
            }
        }
        if (be instanceof WireLogisticsBridgeBlockEntity bridgeBe) {
            int count = bridgeBe.getSlotCount();
            for (int i = 0; i < count; i++) {
                WireLogisticsBridgeBlockEntity.LogisticsSlot slot = bridgeBe.getSlot(i);
                if (slot != null && slot.isOccupied() && slot.getNetworkId() != null) {
                    return slot.getNetworkId();
                }
            }
        }
        return null;
    }

    private static StockNetworkSnapshot captureSnapshot(ServerLevel level, UUID freqId, String displayLabel) {
        InventorySummary summary = LevelWireGraphHost.get(level)
                .getCachedStorageSnapshot(freqId, () -> LogisticsManager.getSummaryOfNetwork(freqId, false));
        if (summary == null) {
            return new StockNetworkSnapshot.Builder(BACKEND_ID, displayLabel, false).build();
        }
        boolean online = summary.contributingLinks > 0;
        StockNetworkSnapshot.Builder builder = new StockNetworkSnapshot.Builder(BACKEND_ID, displayLabel, online);
        Map<Item, Set<String>> tagCache = new IdentityHashMap<>();
        for (BigItemStack bigStack : summary.getStacksByCount()) {
            if (bigStack == null || bigStack.stack.isEmpty() || bigStack.count <= 0) {
                continue;
            }
            Item item = bigStack.stack.getItem();
            String itemId = BuiltInRegistries.ITEM.getKey(item).toString();
            Set<String> tags = tagCache.computeIfAbsent(item, NeoForgeItemHandlerStockBackend::collectTags);
            builder.add(itemId, tags, bigStack.count, false, false);
        }
        return builder.build();
    }

    /**
     * Maps any block of a multi-block Create Item Vault to its canonical controller position so
     * multiple stock links attached to different faces of the same vault share one cached snapshot.
     */
    public static BlockPos resolveCanonicalContainerPos(ServerLevel level, BlockPos targetPos) {
        if (level.getBlockEntity(targetPos) instanceof ItemVaultBlockEntity vault) {
            ItemVaultBlockEntity controller = vault.getControllerBE();
            if (controller != null) {
                return controller.getBlockPos();
            }
        }
        return targetPos;
    }
}
