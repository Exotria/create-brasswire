package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.INBTSerializable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Zero-Mixin NeoForge {@code DataAttachment} payload attached directly to writable Vanilla &amp;
 * third-party {@link net.minecraft.world.level.block.entity.BlockEntity} instances.
 *
 * <p>Persists incoming {@link WireConnection}s, constant overrides, and cached input values right
 * inside the host block entity's standard NeoForge attachment NBT—surviving world reloads,
 * Create Contraption/Schematic moves, and even temporary compat module quarantines cleanly!
 */
public final class ForeignWireInputData implements INBTSerializable<CompoundTag> {

    public static final int SCHEMA_VERSION = 1;

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();

    public Map<String, WireConnection> inputConnections() { return inputConnections; }
    public Map<String, WireValue> constantOverrides() { return constantOverrides; }
    public Map<String, WireValue> cachedInputs() { return cachedInputs; }

    public boolean isEmpty() {
        return inputConnections.isEmpty() && constantOverrides.isEmpty() && cachedInputs.isEmpty();
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Schema", SCHEMA_VERSION);
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        if (!constantOverrides.isEmpty()) {
            tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        }
        if (!cachedInputs.isEmpty()) {
            tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
        }
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        inputConnections.clear();
        constantOverrides.clear();
        cachedInputs.clear();
        if (tag == null) return;
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }
}
