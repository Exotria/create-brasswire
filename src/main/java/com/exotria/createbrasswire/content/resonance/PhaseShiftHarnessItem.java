package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.HarnessTickResult;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Priority 5B Endgame Reward — {@code Phase-Shift Harness} ({@code phase_shift_harness}).
 *
 * <p>Wearable chestplate/harness providing survival "Observer Mode" for inspecting and wiring
 * inside sealed ship hulls with the {@code Brass Toolgun}. Powered by a Resonant Cell
 * ({@code ModDataComponents.RESONANT_CHARGE}, recharged with {@code Bottled Storm-Charge} or
 * {@code Sonic Charge}), bounded by a {@code 32m} Phase Anchor tether and accelerated drain inside
 * solid blocks. Zero server overhead when no players are actively phased.
 */
public class PhaseShiftHarnessItem extends Item implements Equipable {

    private record ActivePhaseState(String dimId, Vec3d anchorPos) {}

    private static final Map<UUID, ActivePhaseState> ACTIVE_HARNESSES = new ConcurrentHashMap<>();

    public PhaseShiftHarnessItem(Properties properties) {
        super(properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.CHEST;
    }

    public static int getCharge(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        Integer c = stack.get(ModDataComponents.RESONANT_CHARGE.get());
        return c == null ? PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE : Math.max(0, Math.min(PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE, c));
    }

    public static void setCharge(ItemStack stack, int charge) {
        if (stack == null || stack.isEmpty()) return;
        stack.set(ModDataComponents.RESONANT_CHARGE.get(),
                Math.max(0, Math.min(PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE, charge)));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);

        // Recharge with Bottled Storm-Charge or Sonic Charge in offhand
        if (other.is(ModItems.BOTTLED_STORM_CHARGE.get()) || other.is(ModItems.SONIC_CHARGE.get())) {
            int cur = getCharge(stack);
            if (cur < PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE) {
                if (!level.isClientSide) {
                    int refill = other.is(ModItems.BOTTLED_STORM_CHARGE.get())
                            ? PhaseAndLeviathanLogic.STORM_CHARGE_REFILL
                            : PhaseAndLeviathanLogic.SONIC_CHARGE_REFILL;
                    int next = PhaseAndLeviathanLogic.rechargeHarness(cur, refill);
                    setCharge(stack, next);
                    if (!player.getAbilities().instabuild) {
                        other.shrink(1);
                    }
                    player.displayClientMessage(Component.literal(
                            "Phase-Shift Harness recharged: " + next + "/" + PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE), true);
                    level.playSound(null, player.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.7f, 1.4f);
                }
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
            }
        }

        // Shift+Right-Click toggles survival Phase-Shift mode directly!
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                togglePhaseMode(sp, stack);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        return swapWithEquipmentSlot(this, level, player, hand);
    }

    public static void togglePhaseMode(ServerPlayer player, ItemStack harnessStack) {
        UUID id = player.getUUID();
        if (ACTIVE_HARNESSES.containsKey(id)) {
            disengage(player, false, "Phase-Shift disengaged.");
            return;
        }
        int charge = getCharge(harnessStack);
        if (charge <= 0) {
            player.displayClientMessage(Component.literal("Phase-Shift Harness depleted — recharge with Bottled Storm-Charge!"), true);
            return;
        }
        Vec3 pos = player.position();
        ACTIVE_HARNESSES.put(id, new ActivePhaseState(
                player.serverLevel().dimension().location().toString(),
                new Vec3d(pos.x, pos.y, pos.z)
        ));
        if (!player.isCreative() && !player.isSpectator()) {
            player.getAbilities().mayfly = true;
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
        player.noPhysics = true;
        player.displayClientMessage(Component.literal("Phase-Shift ENGAGED (32m anchor tether · Shift+Right-Click to exit)"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.6f);
    }

    private static void disengage(ServerPlayer player, boolean snapToAnchor, String message) {
        ActivePhaseState state = ACTIVE_HARNESSES.remove(player.getUUID());
        player.noPhysics = false;
        if (!player.isCreative() && !player.isSpectator()) {
            player.getAbilities().flying = false;
            player.getAbilities().mayfly = false;
            player.onUpdateAbilities();
        }
        if (snapToAnchor && state != null) {
            player.teleportTo(state.anchorPos().x(), state.anchorPos().y(), state.anchorPos().z());
        }
        player.fallDistance = 0.0f;
        player.displayClientMessage(Component.literal(message), true);
    }

    /**
     * Ticked from {@code CreateBrasswire#onServerTickPost}. Zero cost when nobody is phased!
     */
    public static void tickActivePlayers(MinecraftServer server) {
        if (ACTIVE_HARNESSES.isEmpty()) return;
        if ((server.getTickCount() % 5) != 0) return; // 4 Hz

        Iterator<Map.Entry<UUID, ActivePhaseState>> it = ACTIVE_HARNESSES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActivePhaseState> e = it.next();
            ServerPlayer sp = server.getPlayerList().getPlayer(e.getKey());
            if (sp == null || !sp.isAlive()) {
                it.remove();
                continue;
            }
            ItemStack harness = findHarness(sp);
            if (harness.isEmpty()) {
                disengage(sp, true, "Phase-Shift Harness unequipped — returning to Phase Anchor!");
                continue;
            }
            ActivePhaseState state = e.getValue();
            if (!sp.serverLevel().dimension().location().toString().equals(state.dimId())) {
                disengage(sp, false, "Dimension changed — Phase-Shift disengaged.");
                continue;
            }
            BlockPos eyePos = BlockPos.containing(sp.getX(), sp.getEyeY(), sp.getZ());
            boolean insideSolid = sp.serverLevel().getBlockState(eyePos).isSolidRender(sp.serverLevel(), eyePos);
            HarnessTickResult res = PhaseAndLeviathanLogic.stepPhaseHarness(
                    getCharge(harness),
                    state.anchorPos(),
                    new Vec3d(sp.getX(), sp.getY(), sp.getZ()),
                    insideSolid,
                    0.25
            );
            setCharge(harness, res.nextCharge());
            if (!res.stayPhased()) {
                disengage(sp, res.snapBackToAnchor(), res.warning());
                continue;
            }
            sp.noPhysics = true;
            if (sp.serverLevel() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.END_ROD, sp.getX(), sp.getY() + 1.0, sp.getZ(), 1, 0.25, 0.4, 0.25, 0.0);
            }
        }
    }

    public static void clearAll() {
        ACTIVE_HARNESSES.clear();
    }

    private static ItemStack findHarness(ServerPlayer sp) {
        ItemStack chest = sp.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.getItem() instanceof PhaseShiftHarnessItem) return chest;
        if (sp.getMainHandItem().getItem() instanceof PhaseShiftHarnessItem) return sp.getMainHandItem();
        if (sp.getOffhandItem().getItem() instanceof PhaseShiftHarnessItem) return sp.getOffhandItem();
        return ItemStack.EMPTY;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return getCharge(stack) < PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0f * getCharge(stack) / (float) PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xF59E0B;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Resonant Cell: " + getCharge(stack) + "/" + PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE)
                .withStyle(ChatFormatting.GOLD));
        BrasswireItemDocs.appendItemTooltip("phase_shift_harness", tooltip);
    }
}
