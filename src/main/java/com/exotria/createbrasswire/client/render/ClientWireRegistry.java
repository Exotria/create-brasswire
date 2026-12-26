package com.exotria.createbrasswire.client.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight client-side spatial cache of loaded Brasswire nodes so {@link WireLevelRenderer}
 * can draw catenary cables without frustum-culling pop-out or scanning every chunk block entity.
 */
public final class ClientWireRegistry {

    private static final WeakHashMap<Level, Set<BlockPos>> LOADED_NODES = new WeakHashMap<>();

    private ClientWireRegistry() {}

    public static synchronized void register(Level level, BlockPos pos) {
        if (level == null || !level.isClientSide) {
            return;
        }
        LOADED_NODES.computeIfAbsent(level, ignored -> ConcurrentHashMap.newKeySet()).add(pos.immutable());
    }

    public static synchronized void unregister(Level level, BlockPos pos) {
        if (level == null || !level.isClientSide) {
            return;
        }
        Set<BlockPos> set = LOADED_NODES.get(level);
        if (set != null) {
            set.remove(pos);
        }
    }

    public static synchronized Set<BlockPos> getNodes(Level level) {
        Set<BlockPos> set = LOADED_NODES.get(level);
        return set == null ? Collections.emptySet() : set;
    }

    public static synchronized void clear(Level level) {
        LOADED_NODES.remove(level);
    }
}
