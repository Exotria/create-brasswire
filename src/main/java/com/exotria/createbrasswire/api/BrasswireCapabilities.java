package com.exotria.createbrasswire.api;

import com.exotria.createbrasswire.CreateBrasswire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapability;

import javax.annotation.Nullable;

/**
 * Public NeoForge capability registry holder for Create: Brasswire wire-graph endpoints.
 */
public final class BrasswireCapabilities {

    public static final BlockCapability<IWireNode, Direction> WIRE_NODE =
            BlockCapability.createSided(
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "wire_node"),
                    IWireNode.class
            );

    public static final BlockCapability<IHarmonicFieldProvider, Direction> HARMONIC_FIELD =
            BlockCapability.createSided(
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "harmonic_field"),
                    IHarmonicFieldProvider.class
            );

    public static final BlockCapability<IHarmonicFieldConsumer, Direction> HARMONIC_FIELD_CONSUMER =
            BlockCapability.createSided(
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "harmonic_field_consumer"),
                    IHarmonicFieldConsumer.class
            );

    private BrasswireCapabilities() {}

    /** Resolves an {@link IWireNode} at {@code pos} without force-loading chunks. */
    @Nullable
    public static IWireNode resolve(Level level, BlockPos pos) {
        return resolve(level, pos, null);
    }

    /**
     * Resolves an {@link IWireNode} at {@code pos}, preferring {@code side} when provided and
     * falling back to unsided ({@code null}). Never force-loads chunks.
     */
    @Nullable
    public static IWireNode resolve(Level level, BlockPos pos, @Nullable Direction side) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        if (side != null) {
            IWireNode sided = level.getCapability(WIRE_NODE, pos, side);
            if (sided != null) {
                return sided;
            }
        }
        return level.getCapability(WIRE_NODE, pos, null);
    }

    /**
     * Resolves an {@link IWireNode} at {@code pos}, checking {@code preferredSide}, {@code null},
     * and finally any remaining face so sided-only third-party capability providers work smoothly.
     */
    @Nullable
    public static IWireNode resolveAnySide(Level level, BlockPos pos, @Nullable Direction preferredSide) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        IWireNode found = resolve(level, pos, preferredSide);
        if (found != null) {
            return found;
        }
        for (Direction dir : Direction.values()) {
            if (dir == preferredSide) {
                continue;
            }
            found = level.getCapability(WIRE_NODE, pos, dir);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** Resolves an {@link IHarmonicFieldProvider} at {@code pos} without force-loading chunks. */
    @Nullable
    public static IHarmonicFieldProvider resolveHarmonicField(Level level, BlockPos pos) {
        return resolveHarmonicField(level, pos, null);
    }

    /** Resolves an {@link IHarmonicFieldProvider} at {@code pos}, checking {@code side} then {@code null}. */
    @Nullable
    public static IHarmonicFieldProvider resolveHarmonicField(Level level, BlockPos pos, @Nullable Direction side) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        if (side != null) {
            IHarmonicFieldProvider sided = level.getCapability(HARMONIC_FIELD, pos, side);
            if (sided != null) {
                return sided;
            }
        }
        return level.getCapability(HARMONIC_FIELD, pos, null);
    }

    /** Resolves an {@link IHarmonicFieldConsumer} at {@code pos} without force-loading chunks. */
    @Nullable
    public static IHarmonicFieldConsumer resolveHarmonicConsumer(Level level, BlockPos pos) {
        return resolveHarmonicConsumer(level, pos, null);
    }

    /** Resolves an {@link IHarmonicFieldConsumer} at {@code pos}, checking {@code side} then {@code null}. */
    @Nullable
    public static IHarmonicFieldConsumer resolveHarmonicConsumer(Level level, BlockPos pos, @Nullable Direction side) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        if (side != null) {
            IHarmonicFieldConsumer sided = level.getCapability(HARMONIC_FIELD_CONSUMER, pos, side);
            if (sided != null) {
                return sided;
            }
        }
        return level.getCapability(HARMONIC_FIELD_CONSUMER, pos, null);
    }
}
