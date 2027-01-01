package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Map;

/**
 * NBT persistence helpers for {@link GateState}.
 */
public final class GateStateCodec {
    private GateStateCodec() {}

    public static CompoundTag toTag(GateState state) {
        CompoundTag root = new CompoundTag();
        if (!state.allDoubles().isEmpty()) {
            CompoundTag d = new CompoundTag();
            for (Map.Entry<String, Double> e : state.allDoubles().entrySet()) {
                d.putDouble(e.getKey(), e.getValue());
            }
            root.put("Doubles", d);
        }
        if (!state.allLongs().isEmpty()) {
            CompoundTag l = new CompoundTag();
            for (Map.Entry<String, Long> e : state.allLongs().entrySet()) {
                l.putLong(e.getKey(), e.getValue());
            }
            root.put("Longs", l);
        }
        if (!state.allBooleans().isEmpty()) {
            CompoundTag b = new CompoundTag();
            for (Map.Entry<String, Boolean> e : state.allBooleans().entrySet()) {
                b.putBoolean(e.getKey(), e.getValue());
            }
            root.put("Booleans", b);
        }
        if (!state.allValues().isEmpty()) {
            CompoundTag v = new CompoundTag();
            for (Map.Entry<String, WireValue> e : state.allValues().entrySet()) {
                v.put(e.getKey(), WireValueCodecs.toTag(e.getValue()));
            }
            root.put("Values", v);
        }
        if (!state.delayBuffer().isEmpty()) {
            ListTag list = new ListTag();
            for (WireValue val : state.delayBuffer()) {
                list.add(WireValueCodecs.toTag(val));
            }
            root.put("DelayBuf", list);
        }
        return root;
    }

    /**
     * Serializes only the client-visible subset of {@code state} for {@code getUpdateTag()}.
     */
    public static CompoundTag toClientSyncTag(String gateId, GateState state) {
        if (state == null || state.isEmpty()) {
            return new CompoundTag();
        }
        return toTag(state.copyClientVisibleState(gateId));
    }

    public static void fromTag(GateState state, CompoundTag root, int maxDelayTicks) {
        state.clear();
        if (root == null || root.isEmpty()) {
            return;
        }
        if (root.contains("Doubles", Tag.TAG_COMPOUND)) {
            CompoundTag d = root.getCompound("Doubles");
            for (String key : d.getAllKeys()) {
                state.putDouble(key, d.getDouble(key));
            }
        }
        if (root.contains("Longs", Tag.TAG_COMPOUND)) {
            CompoundTag l = root.getCompound("Longs");
            for (String key : l.getAllKeys()) {
                state.putLong(key, l.getLong(key));
            }
        }
        if (root.contains("Booleans", Tag.TAG_COMPOUND)) {
            CompoundTag b = root.getCompound("Booleans");
            for (String key : b.getAllKeys()) {
                state.putBoolean(key, b.getBoolean(key));
            }
        }
        if (root.contains("Values", Tag.TAG_COMPOUND)) {
            CompoundTag v = root.getCompound("Values");
            for (String key : v.getAllKeys()) {
                state.putValue(key, WireValueCodecs.fromTag(v.getCompound(key)));
            }
        }
        if (root.contains("DelayBuf", Tag.TAG_LIST)) {
            ListTag list = root.getList("DelayBuf", Tag.TAG_COMPOUND);
            int limit = Math.max(1, maxDelayTicks) + 1;
            int start = Math.max(0, list.size() - limit);
            for (int i = start; i < list.size(); i++) {
                state.delayBuffer().addLast(WireValueCodecs.fromTag(list.getCompound(i)));
            }
        }
    }
}
