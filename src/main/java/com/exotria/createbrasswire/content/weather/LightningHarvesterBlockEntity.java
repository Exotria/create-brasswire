package com.exotria.createbrasswire.content.weather;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.weather.LightningHarvesterLogic;
import com.exotria.createbrasswire.core.weather.LightningHarvesterLogic.HarvesterStep;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Priority 6 {@code Atmospheric Lightning Harvester & Storm Battery} block entity.
 *
 * <p>Polls sky weather at {@code 1 Hz} (every 20 ticks), charges during rain/thunderstorms,
 * vents safely when {@code Ground = 1}, and bottles {@code Bottled Storm-Charge} either by hand
 * (right-click with a Glass Bottle) or automatically via its 2-slot {@link IItemHandler}.
 */
public class LightningHarvesterBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Ground", 0.0),
            PortSpec.numberInput("AutoBottle", 1.0).asAdvanced(),

            PortSpec.numberOutput("Charge"),
            PortSpec.numberOutput("ChargeRatio"),
            PortSpec.numberOutput("SurgePower"),
            PortSpec.numberOutput("BottleReady"),
            PortSpec.numberOutput("Overload"),
            PortSpec.numberOutput("StormActive").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final ItemStackHandler inventory = new ItemStackHandler(2) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot == 0 && stack.is(Items.GLASS_BOTTLE);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    private double charge = 0.0;
    private boolean grounded = false;
    private boolean autoBottle = true;
    private boolean overloaded = false;
    private boolean stormActive = false;
    private double surgePower = 0.0;
    private boolean chunkUnloaded = false;

    public LightningHarvesterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.LIGHTNING_HARVESTER.get(), pos, state);
    }

    public IItemHandler getItemHandler() {
        return inventory;
    }

    public boolean tryBottleByHand(Player player, ItemStack bottleStack) {
        if (!(level instanceof ServerLevel sl) || charge < LightningHarvesterLogic.BOTTLE_COST) {
            if (level instanceof ServerLevel) {
                player.displayClientMessage(Component.translatable("message.create_brasswire.harvester_low_charge"), true);
            }
            return false;
        }
        charge = LightningHarvesterLogic.deductBottleCharge(charge);
        if (!player.getAbilities().instabuild) {
            bottleStack.shrink(1);
        }
        ItemStack stormBottle = new ItemStack(ModItems.BOTTLED_STORM_CHARGE.get(), 1);
        if (!player.getInventory().add(stormBottle)) {
            player.drop(stormBottle, false);
        }
        sl.playSound(null, worldPosition, SoundEvents.BOTTLE_FILL_DRAGONBREATH, SoundSource.BLOCKS, 0.7f, 1.35f);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5,
                10, 0.25, 0.25, 0.25, 0.05);
        updateChargedBlockState(sl);
        setChanged();
        syncClient();
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        return true;
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if ((sl.getGameTime() + worldPosition.hashCode()) % 20L != 0L) {
            return;
        }

        boolean skyVisible = sl.canSeeSky(worldPosition.above());
        boolean raining = sl.isRaining();
        boolean thundering = sl.isThundering();
        stormActive = skyVisible && thundering;

        // Occasional atmospheric capture burst during active thunderstorms
        boolean strikeBurst = stormActive && !grounded && sl.random.nextInt(15) == 0;
        HarvesterStep step = LightningHarvesterLogic.step(
                charge, grounded, skyVisible, raining, thundering, strikeBurst, 1.0);

        boolean chargeChanged = Math.abs(step.nextCharge() - charge) > 0.05
                || overloaded != step.overloaded();
        charge = step.nextCharge();
        overloaded = step.overloaded();
        surgePower = step.surgePower();

        if (strikeBurst) {
            sl.playSound(null, worldPosition, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.BLOCKS, 0.35f, 1.6f);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    worldPosition.getX() + 0.5, worldPosition.getY() + 1.25, worldPosition.getZ() + 0.5,
                    16, 0.3, 0.4, 0.3, 0.08);
        } else if (overloaded) {
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5,
                    6, 0.35, 0.25, 0.35, 0.04);
        }

        // Automated bottling when Glass Bottles are supplied in Slot 0
        if (autoBottle && charge >= LightningHarvesterLogic.BOTTLE_COST) {
            ItemStack in = inventory.getStackInSlot(0);
            ItemStack out = inventory.getStackInSlot(1);
            if (!in.isEmpty() && in.is(Items.GLASS_BOTTLE)
                    && (out.isEmpty() || (out.is(ModItems.BOTTLED_STORM_CHARGE.get()) && out.getCount() < out.getMaxStackSize()))) {
                charge = LightningHarvesterLogic.deductBottleCharge(charge);
                in.shrink(1);
                inventory.setStackInSlot(0, in);
                if (out.isEmpty()) {
                    inventory.setStackInSlot(1, new ItemStack(ModItems.BOTTLED_STORM_CHARGE.get(), 1));
                } else {
                    out.grow(1);
                    inventory.setStackInSlot(1, out);
                }
                chargeChanged = true;
            }
        }

        updateChargedBlockState(sl);
        if (chargeChanged) {
            setChanged();
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    private void updateChargedBlockState(ServerLevel sl) {
        boolean ready = charge >= LightningHarvesterLogic.BOTTLE_COST;
        BlockState st = getBlockState();
        if (st.hasProperty(LightningHarvesterBlock.CHARGED) && st.getValue(LightningHarvesterBlock.CHARGED) != ready) {
            sl.setBlock(worldPosition, st.setValue(LightningHarvesterBlock.CHARGED, ready), Block.UPDATE_CLIENTS);
        }
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level == null) return;
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(nodeAddr());
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                LevelWireGraphHost.get(sl).engine().unregisterNode(nodeAddr());
            }
        }
        super.setRemoved();
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) return;
        boolean changed = OffsetTransformUtil.transformConnectionMap(
                inputConnections,
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                vec -> {
                    Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
                    return new Vec3d(r.x, r.y, r.z);
                }
        );
        if (changed) { setChanged(); syncClient(); }
    }

    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public WireValue getOutputValue(String id) {
        WireValue v = outputs.get(id);
        if (v != null) return v;
        PortSpec spec = findPort(id, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }
    @Override public Map<String, WireConnection> getInputConnections() { return Collections.unmodifiableMap(inputConnections); }
    @Override public WireValue getCachedInputValue(String id) { return cachedInputs.get(id); }
    @Override public void setCachedInputValue(String id, WireValue v) { if (v == null) cachedInputs.remove(id); else cachedInputs.put(id, v); }
    @Override public WireValue getConstantOverride(String id) { return constantOverrides.get(id); }
    @Override public void setConnection(int slot, String id, WireConnection c) {
        if (c == null) { inputConnections.remove(id); cachedInputs.remove(id); } else { inputConnections.put(id, c); }
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
        setChanged(); syncClient();
    }
    @Override public boolean removeConnection(int slot, String id) {
        if (inputConnections.remove(id) != null) {
            cachedInputs.remove(id);
            setChanged(); syncClient();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return true;
        }
        return false;
    }
    @Override public void removeConnectionInternal(int slot, String id) {
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); }
    }

    @Override
    public boolean evaluate(WireEvaluationContext ctx) {
        grounded = ctx.getInput("Ground").asBoolean();
        autoBottle = ctx.getInput("AutoBottle").asBoolean();

        boolean changed = false;
        changed |= putOut("Charge", WireValue.ofNumber(Math.round(charge * 10.0) / 10.0));
        changed |= putOut("ChargeRatio", WireValue.ofNumber(charge / LightningHarvesterLogic.MAX_CHARGE));
        changed |= putOut("SurgePower", WireValue.ofNumber(surgePower));
        changed |= putOut("BottleReady", WireValue.ofBoolean(charge >= LightningHarvesterLogic.BOTTLE_COST));
        changed |= putOut("Overload", WireValue.ofBoolean(overloaded));
        changed |= putOut("StormActive", WireValue.ofBoolean(stormActive));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Atmospheric Lightning Harvester"; }
    @Override public String getExtraStatusBadge(int slot) {
        if (grounded) return "[GROUNDED]";
        if (overloaded) return "[OVERLOAD!]";
        return String.format(Locale.ROOT, "[%.0f/%.0f]", charge, LightningHarvesterLogic.MAX_CHARGE);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Atmospheric Lightning Harvester").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                        "    Charge: %.0f / %.0f (%s)", charge, LightningHarvesterLogic.MAX_CHARGE,
                        grounded ? "GROUNDED" : (overloaded ? "OVERLOAD" : (stormActive ? "HARVESTING" : "IDLE"))))
                .withStyle(overloaded ? ChatFormatting.RED : ChatFormatting.AQUA));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putDouble("Charge", charge);
        tag.put("Inventory", inventory.serializeNBT(r));
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        charge = tag.getDouble("Charge");
        if (tag.contains("Inventory")) inventory.deserializeNBT(r, tag.getCompound("Inventory"));
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("Charge", charge);
        tag.putBoolean("Grounded", grounded);
        tag.putBoolean("Overloaded", overloaded);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        charge = tag.getDouble("Charge");
        grounded = tag.getBoolean("Grounded");
        overloaded = tag.getBoolean("Overloaded");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}
