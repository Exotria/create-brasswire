package com.exotria.createbrasswire.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Overworld {@link SavedData} tracking whether the {@code Brasswire: Flatgrass Showcase}
 * ("Wire Convention" Museum) has already been auto-stamped on initial world creation so subsequent
 * reloads never overwrite player edits (while {@code /brasswire showcase [aisle]} remains available
 * on demand).
 */
public final class ShowcaseSavedData extends SavedData {

    public static final String DATA_NAME = "create_brasswire_showcase";
    public static final int SCHEMA_VERSION = 1;

    private static final SavedData.Factory<ShowcaseSavedData> FACTORY =
            new SavedData.Factory<>(ShowcaseSavedData::new, ShowcaseSavedData::load);

    private boolean autoStamped = false;
    private BlockPos originPos = BlockPos.ZERO;

    public ShowcaseSavedData() {}

    public static ShowcaseSavedData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public static ShowcaseSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        ShowcaseSavedData data = new ShowcaseSavedData();
        data.autoStamped = tag.getBoolean("AutoStamped");
        if (tag.contains("OriginX")) {
            data.originPos = new BlockPos(tag.getInt("OriginX"), tag.getInt("OriginY"), tag.getInt("OriginZ"));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Schema", SCHEMA_VERSION);
        tag.putBoolean("AutoStamped", autoStamped);
        tag.putInt("OriginX", originPos.getX());
        tag.putInt("OriginY", originPos.getY());
        tag.putInt("OriginZ", originPos.getZ());
        return tag;
    }

    public boolean isAutoStamped() {
        return autoStamped;
    }

    public BlockPos getOriginPos() {
        return originPos;
    }

    public void markAutoStamped(BlockPos origin) {
        this.autoStamped = true;
        this.originPos = origin == null ? BlockPos.ZERO : origin.immutable();
        setDirty();
    }
}
