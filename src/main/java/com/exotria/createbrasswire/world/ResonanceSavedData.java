package com.exotria.createbrasswire.world;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.Set;

/**
 * Per-dimension sparse {@link SavedData} tracking depleted Latent Resonant Vein cell IDs and
 * looted Makers Cache / Harmonic Vault sector IDs (Priority 5B).
 */
public class ResonanceSavedData extends SavedData {

    private static final String DATA_NAME = "create_brasswire_resonance";

    private final Set<Long> depletedVeins = new HashSet<>();
    private final Set<Long> lootedBeacons = new HashSet<>();

    public static ResonanceSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(ResonanceSavedData::new, ResonanceSavedData::load, null),
                DATA_NAME
        );
    }

    public boolean isVeinDepleted(long cellId) {
        return depletedVeins.contains(cellId);
    }

    public void markVeinDepleted(long cellId) {
        if (depletedVeins.add(cellId)) {
            setDirty();
        }
    }

    public boolean isBeaconLooted(long sectorId) {
        return lootedBeacons.contains(sectorId);
    }

    public void markBeaconLooted(long sectorId) {
        if (lootedBeacons.add(sectorId)) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("DepletedVeins", toLongArray(depletedVeins));
        tag.putLongArray("LootedBeacons", toLongArray(lootedBeacons));
        return tag;
    }

    private static ResonanceSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        ResonanceSavedData data = new ResonanceSavedData();
        for (long id : tag.getLongArray("DepletedVeins")) {
            data.depletedVeins.add(id);
        }
        for (long id : tag.getLongArray("LootedBeacons")) {
            data.lootedBeacons.add(id);
        }
        return data;
    }

    private static long[] toLongArray(Set<Long> set) {
        long[] arr = new long[set.size()];
        int i = 0;
        for (Long v : set) {
            arr[i++] = v;
        }
        return arr;
    }
}
