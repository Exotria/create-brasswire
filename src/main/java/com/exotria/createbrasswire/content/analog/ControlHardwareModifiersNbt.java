package com.exotria.createbrasswire.content.analog;

import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Schema-versioned NBT helper and key-matching bridge for {@link ControlHardwareModifiers}.
 */
public final class ControlHardwareModifiersNbt {

    public static final int SCHEMA_VERSION = 1;

    public static final String KEY_VERSION = "HwModVer";
    public static final String KEY_SAFETY_GUARD = "HwGuard";
    public static final String KEY_SPRING_RETURN = "HwSpring";
    public static final String KEY_THROTTLE_DETENTS = "HwDetents";
    public static final String KEY_KEYED_LOCK = "HwKeyed";
    public static final String KEY_LOCK_KEY = "HwKey";

    public static final String KEY_GUARD_OPEN = "HwGuardOpen";
    public static final String KEY_UNLOCKED = "HwUnlocked";

    private ControlHardwareModifiersNbt() {}

    public static void save(CompoundTag tag, ControlHardwareModifiers mods) {
        if (tag == null) {
            return;
        }
        ControlHardwareModifiers safe = mods == null ? ControlHardwareModifiers.NONE : mods;
        tag.putInt(KEY_VERSION, SCHEMA_VERSION);
        tag.putBoolean(KEY_SAFETY_GUARD, safe.safetyGuard());
        tag.putBoolean(KEY_SPRING_RETURN, safe.springReturn());
        tag.putInt(KEY_THROTTLE_DETENTS, safe.throttleDetents());
        tag.putBoolean(KEY_KEYED_LOCK, safe.keyedLock());
        tag.putString(KEY_LOCK_KEY, safe.lockKey());
    }

    public static ControlHardwareModifiers load(CompoundTag tag) {
        if (tag == null) {
            return ControlHardwareModifiers.NONE;
        }
        boolean guard = tag.contains(KEY_SAFETY_GUARD, Tag.TAG_ANY_NUMERIC) && tag.getBoolean(KEY_SAFETY_GUARD);
        boolean spring = tag.contains(KEY_SPRING_RETURN, Tag.TAG_ANY_NUMERIC) && tag.getBoolean(KEY_SPRING_RETURN);
        int detents = tag.contains(KEY_THROTTLE_DETENTS, Tag.TAG_ANY_NUMERIC) ? tag.getInt(KEY_THROTTLE_DETENTS) : 0;
        boolean keyed = tag.contains(KEY_KEYED_LOCK, Tag.TAG_ANY_NUMERIC) && tag.getBoolean(KEY_KEYED_LOCK);
        String key = tag.contains(KEY_LOCK_KEY, Tag.TAG_STRING) ? tag.getString(KEY_LOCK_KEY) : "";
        return new ControlHardwareModifiers(guard, spring, detents, keyed, key);
    }

    public static void stripTransientKeys(CompoundTag tag) {
        if (tag != null) {
            tag.remove(KEY_GUARD_OPEN);
            tag.remove(KEY_UNLOCKED);
        }
    }

    public static boolean isHoldingMatchingKey(Player player, ControlHardwareModifiers mods) {
        if (player == null || mods == null || !mods.keyedLock()) {
            return false;
        }
        return matchesItemStack(player.getMainHandItem(), mods)
                || matchesItemStack(player.getOffhandItem(), mods);
    }

    public static boolean matchesItemStack(ItemStack stack, ControlHardwareModifiers mods) {
        if (stack == null || stack.isEmpty() || mods == null || !mods.keyedLock()) {
            return false;
        }
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String customName = stack.has(DataComponents.CUSTOM_NAME) ? stack.getHoverName().getString() : "";
        return mods.matchesKey(itemId, customName, stack.is(Items.TRIPWIRE_HOOK));
    }
}
