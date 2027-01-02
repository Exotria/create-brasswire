package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.core.foreign.BlockReaderLogic;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.DiscoveredField;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.FieldSegment;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.IndexSegment;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.LengthSegment;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.PathSegment;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Bounded BlockState and NBT path evaluator &amp; live field discoverer used by
 * {@code BlockReaderSlotModule}.
 */
public final class BlockReaderNbtWalker {

    private BlockReaderNbtWalker() {}

    public static WireValue evaluateFieldPath(BlockState state, @Nullable CompoundTag nbt, String fieldPath) {
        if (fieldPath == null || fieldPath.isBlank()) {
            return WireValue.ZERO;
        }
        if (BlockReaderLogic.isStatePath(fieldPath)) {
            String propName = BlockReaderLogic.stripPrefix(fieldPath);
            if (state == null || propName.isEmpty()) {
                return WireValue.ZERO;
            }
            for (Property<?> prop : state.getProperties()) {
                if (prop.getName().equalsIgnoreCase(propName)) {
                    String rawVal = getPropertyValueName(state, prop);
                    return BlockReaderLogic.parseStatePropertyValue(rawVal);
                }
            }
            return WireValue.ZERO;
        }
        if (BlockReaderLogic.isNbtPath(fieldPath) && nbt != null) {
            List<PathSegment> segments = BlockReaderLogic.parseNbtPath(fieldPath);
            if (segments.isEmpty()) {
                return WireValue.ZERO;
            }
            Tag current = nbt;
            for (PathSegment seg : segments) {
                if (current == null) {
                    return WireValue.ZERO;
                }
                if (seg instanceof FieldSegment fs) {
                    if (!(current instanceof CompoundTag ct)) {
                        return WireValue.ZERO;
                    }
                    current = findFieldIgnoreCase(ct, fs.name());
                } else if (seg instanceof IndexSegment idxSeg) {
                    if (!(current instanceof CollectionTag<?> col)) {
                        return WireValue.ZERO;
                    }
                    int idx = idxSeg.index();
                    if (idx < 0 || idx >= col.size()) {
                        return WireValue.ZERO;
                    }
                    current = col.get(idx);
                } else if (seg instanceof LengthSegment) {
                    if (current instanceof CollectionTag<?> col) {
                        return WireValue.ofNumber(col.size());
                    }
                    if (current instanceof CompoundTag ct) {
                        return WireValue.ofNumber(ct.size());
                    }
                    return WireValue.ZERO;
                }
            }
            return tagToWireValue(current);
        }
        return WireValue.ZERO;
    }

    @Nullable
    private static Tag findFieldIgnoreCase(CompoundTag ct, String name) {
        if (ct.contains(name)) {
            return ct.get(name);
        }
        for (String key : ct.getAllKeys()) {
            if (key.equalsIgnoreCase(name)) {
                return ct.get(key);
            }
        }
        return null;
    }

    private static WireValue tagToWireValue(@Nullable Tag tag) {
        if (tag == null) {
            return WireValue.ZERO;
        }
        if (tag instanceof NumericTag num) {
            return WireValue.ofNumber(num.getAsDouble());
        }
        if (tag instanceof StringTag str) {
            return WireValue.ofString(str.getAsString());
        }
        if (tag instanceof CollectionTag<?> col) {
            return WireValue.ofNumber(col.size());
        }
        if (tag instanceof CompoundTag ct) {
            return WireValue.ofString("{...:" + ct.size() + "}");
        }
        return WireValue.ZERO;
    }

    public static List<DiscoveredField> discoverLiveFields(ServerLevel level, BlockPos targetPos) {
        if (level == null || targetPos == null || !level.isLoaded(targetPos)) {
            return List.of();
        }
        List<DiscoveredField> out = new ArrayList<>();
        BlockState state = level.getBlockState(targetPos);
        for (Property<?> prop : state.getProperties()) {
            if (out.size() >= BlockReaderLogic.MAX_DISCOVERED_FIELDS) {
                break;
            }
            String valStr = getPropertyValueName(state, prop);
            WireValue parsed = BlockReaderLogic.parseStatePropertyValue(valStr);
            boolean numeric = parsed instanceof WireValue.NumberValue;
            out.add(new DiscoveredField(BlockReaderLogic.PREFIX_STATE + prop.getName(), valStr, numeric));
        }

        BlockEntity be = level.getBlockEntity(targetPos);
        if (be != null && out.size() < BlockReaderLogic.MAX_DISCOVERED_FIELDS) {
            CompoundTag nbt = be.saveWithoutMetadata(level.registryAccess());
            walkCompound(nbt, "", 0, out);
        }
        return List.copyOf(out);
    }

    private static void walkCompound(CompoundTag ct, String prefix, int depth, List<DiscoveredField> out) {
        if (ct == null || depth >= BlockReaderLogic.MAX_NBT_WALK_DEPTH
                || out.size() >= BlockReaderLogic.MAX_DISCOVERED_FIELDS) {
            return;
        }
        for (String key : ct.getAllKeys()) {
            if (out.size() >= BlockReaderLogic.MAX_DISCOVERED_FIELDS) {
                return;
            }
            Tag val = ct.get(key);
            if (val == null) {
                continue;
            }
            String path = prefix.isEmpty() ? key : prefix + "." + key;
            String fullPath = BlockReaderLogic.PREFIX_NBT + path;
            if (val instanceof NumericTag num) {
                out.add(new DiscoveredField(fullPath, formatPreviewNumber(num.getAsDouble()), true));
            } else if (val instanceof StringTag str) {
                out.add(new DiscoveredField(fullPath, str.getAsString(), false));
            } else if (val instanceof CollectionTag<?> col) {
                int size = col.size();
                if (size > 0 && out.size() < BlockReaderLogic.MAX_DISCOVERED_FIELDS) {
                    out.add(new DiscoveredField(fullPath + ".length", String.valueOf(size), true));
                }
                int walkCount = Math.min(size, BlockReaderLogic.MAX_LIST_ELEMENTS_WALKED);
                for (int i = 0; i < walkCount && out.size() < BlockReaderLogic.MAX_DISCOVERED_FIELDS; i++) {
                    Tag elem = col.get(i);
                    String elemPath = path + "[" + i + "]";
                    if (elem instanceof NumericTag num) {
                        out.add(new DiscoveredField(BlockReaderLogic.PREFIX_NBT + elemPath,
                                formatPreviewNumber(num.getAsDouble()), true));
                    } else if (elem instanceof StringTag str) {
                        out.add(new DiscoveredField(BlockReaderLogic.PREFIX_NBT + elemPath, str.getAsString(), false));
                    } else if (elem instanceof CompoundTag childCt) {
                        walkCompound(childCt, elemPath, depth + 1, out);
                    }
                }
            } else if (val instanceof CompoundTag childCt) {
                walkCompound(childCt, path, depth + 1, out);
            }
        }
    }

    private static String formatPreviewNumber(double value) {
        if (!Double.isFinite(value)) {
            return "0";
        }
        if (value == Math.rint(value) && Math.abs(value) < 1e12) {
            return Long.toString((long) value);
        }
        return WireValue.formatNumberCompact(value);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String getPropertyValueName(BlockState state, Property<T> prop) {
        return prop.getName(state.getValue(prop));
    }
}
