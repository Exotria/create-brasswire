package com.exotria.createbrasswire.content.base;

import com.exotria.createbrasswire.client.render.ClientWireRegistry;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireLinkMode;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Base {@link BlockEntity} for all Create: Brasswire 3x3 micro-chip nodes.
 *
 * <p>Provides multi-slot lifecycle, dynamic per-slot {@link SlotVisual} {@link ModelData} for
 * {@code ChipGridBakedModel}, single-chip removal, relative-offset wire persistence, Create
 * {@link TransformableBlockEntity} rotation/mirroring, and Jade hooks.
 */
public abstract class AbstractWireBlockEntity extends BlockEntity
        implements com.exotria.createbrasswire.api.IWireNode, TransformableBlockEntity {

    private static final int VISUAL_SYNC_MIN_INTERVAL_TICKS = 4; // <= 5 Hz visual sync

    protected final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    protected final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    protected final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    protected final Map<String, WireValue> outputs = new LinkedHashMap<>();

    protected String customLabel = "";
    private long lastVisualSyncTick = Long.MIN_VALUE;
    private boolean pendingDeferredVisualSync = false;
    private boolean writingClientUpdateTag = false;
    private SlotVisual[] lastClientVisuals = null;

    protected final boolean isWritingClientUpdateTag() {
        return writingClientUpdateTag;
    }

    /** Invalidates NeoForge BlockCapability caches when this block's dynamic slots or ports change. */
    protected final void invalidateWireCapability() {
        if (level != null) {
            level.invalidateCapabilities(worldPosition);
        }
    }

    protected AbstractWireBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
    }

    // ---- Multi-slot 3x3 grid hooks ----

    public int getSlotCount() {
        return 1;
    }

    public int getOccupiedMask() {
        int mask = 0;
        int n = Math.min(ChipGridGeometry.MAX_SLOTS, getSlotCount());
        for (int s = 0; s < n; s++) {
            if (isSlotOccupied(s)) {
                mask |= (1 << s);
            }
        }
        return mask;
    }

    public int getOccupiedCount() {
        return ChipGridGeometry.countOccupied(getOccupiedMask());
    }

    public boolean isSlotOccupied(int slot) {
        return slot == 0;
    }

    public WireNode getNodeForSlot(int slot) {
        return slot == 0 ? this : null;
    }

    /**
     * Called when this block is freshly placed to initialize only the clicked 3x3 cell.
     */
    public void initInitialSlot(int slot, ItemStack placedStack) {
        // Subclasses hosting 3x3 multi-slot grids override this.
    }

    /**
     * Attempts to add a new chip into an empty 3x3 cell of an already-placed block.
     */
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        return false;
    }

    /**
     * Removes a single occupied chip from this block and returns its drop {@link ItemStack}.
     */
    public ItemStack removeChipSlot(int slot) {
        return ItemStack.EMPTY;
    }

    /**
     * Returns the item drop corresponding to a single occupied slot.
     */
    public ItemStack getDropForSlot(int slot) {
        return isSlotOccupied(slot) ? createPreservedDropForSlot(slot) : ItemStack.EMPTY;
    }

    /**
     * Returns the Blank Chip substrate tier required for this occupied 3x3 slot.
     * Dedicated 3x3 blocks resolve automatically via {@link com.exotria.createbrasswire.core.tool.ChipCatalog};
     * multi-kind boards ({@code WireGateBlockEntity}) override per slot.
     */
    public com.exotria.createbrasswire.core.tool.ChipTier getSlotChipTier(int slot) {
        String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(getBlockState().getBlock())
                .getPath();
        return com.exotria.createbrasswire.core.tool.ChipCatalog.tierForDedicatedBlock(path);
    }

    /**
     * True when the chip in {@code slot} carries user configuration or custom state and should be
     * preserved as a configured item rather than auto-reclaimed into a Blank Chip.
     */
    public boolean isSlotStateful(int slot) {
        return com.exotria.createbrasswire.core.tool.ChipStatePolicy.hasCustomLabel(customLabel);
    }

    /**
     * Captures portable configuration for {@code slot} (excluding world wire links) so it can be
     * preserved on a dropped item stack and restored on placement. Returns {@code null} if stateless.
     */
    @javax.annotation.Nullable
    public com.exotria.createbrasswire.content.tool.SavedChipData createSavedChipData(int slot) {
        if (!isSlotOccupied(slot) || !isSlotStateful(slot)) {
            return null;
        }
        String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(getBlockState().getBlock())
                .getPath();
        return com.exotria.createbrasswire.content.tool.SavedChipData.of("block:" + path, customLabel, new CompoundTag());
    }

    /**
     * Restores portable configuration saved via {@link #createSavedChipData(int)} onto {@code slot}.
     */
    public void applySavedChipData(int slot, @javax.annotation.Nullable com.exotria.createbrasswire.content.tool.SavedChipData data) {
        if (data == null || data.isEmpty()) {
            return;
        }
        if (!data.label().isEmpty()) {
            this.customLabel = data.label();
            setChanged();
            syncToClientsImmediate();
        }
    }

    /** Returns the editable custom label for {@code slot} (overridden by multi-slot boards). */
    public String getSlotCustomLabel(int slot) {
        return customLabel == null ? "" : customLabel;
    }

    /** Updates the custom label for {@code slot} and syncs to clients (overridden by multi-slot boards). */
    public void setSlotCustomLabel(int slot, String newLabel) {
        this.customLabel = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
        setChanged();
        syncToClientsImmediate();
    }

    /**
     * Builds the item drop for {@code slot}, attaching {@code SAVED_CHIP_CONFIG} when stateful.
     */
    public ItemStack createPreservedDropForSlot(int slot) {
        if (!isSlotOccupied(slot)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(getBlockState().getBlock().asItem());
        com.exotria.createbrasswire.content.tool.SavedChipData saved = createSavedChipData(slot);
        if (saved != null && !saved.isEmpty()) {
            stack.set(com.exotria.createbrasswire.registry.ModDataComponents.SAVED_CHIP_CONFIG.get(), saved);
        }
        return stack;
    }

    /**
     * Collects item drops for every occupied slot on this block.
     */
    public List<ItemStack> collectAllSlotDrops() {
        List<ItemStack> drops = new ArrayList<>();
        int n = Math.min(ChipGridGeometry.MAX_SLOTS, getSlotCount());
        for (int s = 0; s < n; s++) {
            if (isSlotOccupied(s)) {
                ItemStack drop = getDropForSlot(s);
                if (!drop.isEmpty()) {
                    drops.add(drop);
                }
            }
        }
        return drops;
    }

    /** Returns the item stack produced by Creative Pick Block for {@code slot}. */
    public ItemStack getCloneItemForSlot(int slot) {
        return getDropForSlot(slot);
    }

    /**
     * Returns the visual icon & tint for a single 3x3 cell so {@code ChipGridBakedModel} can
     * render per-function / per-state textures directly into the baked chunk mesh.
     */
    public SlotVisual getSlotVisual(int slot) {
        if (!isSlotOccupied(slot)) {
            return SlotVisual.EMPTY;
        }
        return SlotVisual.of("gate_add");
    }

    private SlotVisual[] snapshotSlotVisuals() {
        SlotVisual[] visuals = new SlotVisual[ChipGridGeometry.MAX_SLOTS];
        for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
            visuals[s] = isSlotOccupied(s) ? getSlotVisual(s) : SlotVisual.EMPTY;
        }
        return visuals;
    }

    @Override
    public ModelData getModelData() {
        SlotVisual[] visuals = snapshotSlotVisuals();
        if (level != null && level.isClientSide) {
            lastClientVisuals = visuals;
        }
        return ModelData.builder().with(SlotVisual.MODEL_DATA_PROPERTY, visuals).build();
    }

    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (slot == 0) {
            setConnection(inputPortId, connection);
        }
    }

    public boolean removeConnection(int slot, String inputPortId) {
        return slot == 0 && removeConnection(inputPortId);
    }

    public void removeConnectionInternal(int slot, String inputPortId) {
        if (slot == 0) {
            removeConnectionInternal(inputPortId);
        }
    }

    /**
     * Recolors either a single named incoming wire ({@code inputPortId} non-empty) or all incoming
     * wires on {@code slot} to {@code colorRgb}. Returns how many connections changed color.
     */
    public int recolorConnections(int slot, String inputPortId, int colorRgb) {
        WireNode node = getNodeForSlot(slot);
        if (node == null) {
            return 0;
        }
        int targetRgb = colorRgb & 0xFFFFFF;
        if (inputPortId != null && !inputPortId.isEmpty()) {
            WireConnection existing = node.getInputConnections().get(inputPortId);
            if (existing == null || (existing.colorRgb() & 0xFFFFFF) == targetRgb) {
                return 0;
            }
            setConnection(slot, inputPortId, existing.withColor(targetRgb));
            return 1;
        }
        int changed = 0;
        for (Map.Entry<String, WireConnection> entry : new ArrayList<>(node.getInputConnections().entrySet())) {
            WireConnection existing = entry.getValue();
            if (existing != null && (existing.colorRgb() & 0xFFFFFF) != targetRgb) {
                setConnection(slot, entry.getKey(), existing.withColor(targetRgb));
                changed++;
            }
        }
        return changed;
    }

    /**
     * Captures copyable configuration for Toolgun Copy/Paste mode (even for default/unmodified slots)
     * without copying world-specific wire links. Subclasses with richer slot state override this.
     */
    @javax.annotation.Nullable
    public com.exotria.createbrasswire.content.tool.SavedChipData createCopyableChipData(int slot) {
        if (!isSlotOccupied(slot)) {
            return null;
        }
        com.exotria.createbrasswire.content.tool.SavedChipData saved = createSavedChipData(slot);
        if (saved != null && !saved.isEmpty()) {
            return saved;
        }
        String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(getBlockState().getBlock())
                .getPath();
        return com.exotria.createbrasswire.content.tool.SavedChipData.of("block:" + path, customLabel, new CompoundTag());
    }

    /**
     * Applies a copied Toolgun config onto {@code slot} only if the target matches the copied chip type,
     * preserving existing wire connections where ports remain valid.
     */
    public boolean applyCopiedChipData(int slot, com.exotria.createbrasswire.content.tool.SavedChipData data) {
        if (data == null || !isSlotOccupied(slot)) {
            return false;
        }
        String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(getBlockState().getBlock())
                .getPath();
        if (!("block:" + path).equals(data.entryId())) {
            return false;
        }
        applySavedChipData(slot, data);
        return true;
    }

    /**
     * Toggles concealed/invisible visibility on a single named incoming wire, a single slot's wires,
     * or every incoming wire across all slots of this block. Returns signed count (+N hidden, -N revealed, 0 none).
     */
    public int toggleConcealConnections(int slot, String inputPortId, boolean wholeBlock) {
        List<int[]> targets = collectTargetSlots(slot, wholeBlock);
        boolean anyVisible = false;
        for (int[] t : targets) {
            WireNode node = getNodeForSlot(t[0]);
            if (node == null) continue;
            if (!wholeBlock && inputPortId != null && !inputPortId.isEmpty()) {
                WireConnection c = node.getInputConnections().get(inputPortId);
                if (c != null && !c.invisible()) anyVisible = true;
            } else {
                for (WireConnection c : node.getInputConnections().values()) {
                    if (c != null && !c.invisible()) {
                        anyVisible = true;
                        break;
                    }
                }
            }
        }
        boolean targetHidden = anyVisible;
        int changed = 0;
        for (int[] t : targets) {
            int s = t[0];
            WireNode node = getNodeForSlot(s);
            if (node == null) continue;
            if (!wholeBlock && inputPortId != null && !inputPortId.isEmpty()) {
                WireConnection c = node.getInputConnections().get(inputPortId);
                if (c != null && c.invisible() != targetHidden) {
                    setConnection(s, inputPortId, c.withInvisible(targetHidden));
                    changed++;
                }
            } else {
                for (Map.Entry<String, WireConnection> e : new ArrayList<>(node.getInputConnections().entrySet())) {
                    WireConnection c = e.getValue();
                    if (c != null && c.invisible() != targetHidden) {
                        setConnection(s, e.getKey(), c.withInvisible(targetHidden));
                        changed++;
                    }
                }
            }
        }
        return targetHidden ? changed : -changed;
    }

    /** Restyles aimed wire(s) using the Toolgun's active thickness, sag, and custom color settings. */
    public int restyleConnections(
            int slot,
            String inputPortId,
            boolean wholeBlock,
            com.exotria.createbrasswire.content.tool.WiringToolSettings settings
    ) {
        int changed = 0;
        for (int[] t : collectTargetSlots(slot, wholeBlock)) {
            int s = t[0];
            WireNode node = getNodeForSlot(s);
            if (node == null) continue;
            if (!wholeBlock && inputPortId != null && !inputPortId.isEmpty()) {
                WireConnection c = node.getInputConnections().get(inputPortId);
                if (c != null) {
                    int rgb = settings.customColor() ? settings.colorRgb() : c.colorRgb();
                    setConnection(s, inputPortId, c.withStyle(rgb, settings.thickness(), settings.sag()));
                    changed++;
                }
            } else {
                for (Map.Entry<String, WireConnection> e : new ArrayList<>(node.getInputConnections().entrySet())) {
                    WireConnection c = e.getValue();
                    if (c != null) {
                        int rgb = settings.customColor() ? settings.colorRgb() : c.colorRgb();
                        setConnection(s, e.getKey(), c.withStyle(rgb, settings.thickness(), settings.sag()));
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /** Bulk-clears all incoming wires on the aimed slot or whole block. */
    public int clearIncomingConnections(int slot, boolean wholeBlock) {
        int removed = 0;
        for (int[] t : collectTargetSlots(slot, wholeBlock)) {
            int s = t[0];
            WireNode node = getNodeForSlot(s);
            if (node == null) continue;
            for (String portId : new ArrayList<>(node.getInputConnections().keySet())) {
                if (removeConnection(s, portId)) {
                    removed++;
                }
            }
        }
        return removed;
    }

    /**
     * One-time bounded 3D Manhattan/A* conduit routing ({@link com.exotria.createbrasswire.core.port.WireTidyRouter})
     * baking 90-degree surface-hugging waypoints with deterministic parallel braiding onto target wire(s).
     * Returns {@code int[]{routedCount, fallbackCount}}.
     */
    public int[] tidyConnections(int slot, String inputPortId, boolean wholeBlock) {
        if (level == null) {
            return new int[]{0, 0};
        }
        GridPos recvGrid = PosUtil.toGrid(worldPosition);
        java.util.function.Predicate<GridPos> isSolid = gp -> {
            BlockPos bp = PosUtil.toBlock(gp);
            return level.isLoaded(bp) && level.getBlockState(bp).isCollisionShapeFullBlock(level, bp);
        };
        int routed = 0;
        int fallbacks = 0;
        int braidIdx = 0;

        for (int[] t : collectTargetSlots(slot, wholeBlock)) {
            int s = t[0];
            WireNode node = getNodeForSlot(s);
            if (node == null) continue;
            List<Map.Entry<String, WireConnection>> entries = new ArrayList<>();
            if (!wholeBlock && inputPortId != null && !inputPortId.isEmpty()) {
                WireConnection c = node.getInputConnections().get(inputPortId);
                if (c != null) {
                    entries.add(Map.entry(inputPortId, c));
                }
            } else {
                entries.addAll(node.getInputConnections().entrySet());
            }
            for (Map.Entry<String, WireConnection> e : entries) {
                WireConnection c = e.getValue();
                if (c == null) continue;
                GridPos srcGrid = c.resolveSourcePos(recvGrid);
                com.exotria.createbrasswire.core.port.WireTidyRouter.RouteResult res =
                        com.exotria.createbrasswire.core.port.WireTidyRouter.route(recvGrid, srcGrid, isSolid, braidIdx++);
                setConnection(s, e.getKey(), c.withWaypointsAndSag(res.waypoints(), 0.0f));
                routed++;
                if (res.usedFallback()) {
                    fallbacks++;
                }
            }
        }
        return new int[]{routed, fallbacks};
    }

    private List<int[]> collectTargetSlots(int slot, boolean wholeBlock) {
        List<int[]> out = new ArrayList<>();
        if (wholeBlock) {
            int max = Math.min(ChipGridGeometry.MAX_SLOTS, getSlotCount());
            for (int i = 0; i < max; i++) {
                if (isSlotOccupied(i)) {
                    out.add(new int[]{i});
                }
            }
        } else if (isSlotOccupied(slot)) {
            out.add(new int[]{slot});
        }
        return out;
    }

    /**
     * Transforms all {@link WireLinkMode#LOCAL_RELATIVE} connection offsets, custom anchors, and
     * routing waypoints across every occupied slot.
     * Multi-slot block entities override this to transform each slot's connection map.
     */
    protected boolean transformAllSlotConnections(
            UnaryOperator<GridPos> offsetTransform,
            UnaryOperator<com.exotria.createbrasswire.core.value.Vec3d> centeredVecTransform
    ) {
        return OffsetTransformUtil.transformConnectionMap(inputConnections, offsetTransform, centeredVecTransform);
    }

    /**
     * Remaps internal 3x3 chip slot indices (and same-block jumper {@code sourceSlot} refs) when
     * this block is rotated or mirrored via {@link #transform(BlockEntity, StructureTransform)}.
     * Multi-slot block entities override this to relocate their slot entries.
     */
    protected boolean remapSlots(int[] oldToNewSlot) {
        return false;
    }

    /**
     * Resolves the occupied 3x3 chip slot currently targeted by {@code player} (or the nearest
     * player within interaction reach when {@code player} is {@code null}, e.g., Create's
     * {@code ClipboardCloneable#writeToClipboard}), falling back to {@code firstOccupiedSlot}.
     */
    protected int resolveAimedSlot(net.minecraft.world.entity.player.Player player) {
        int mask = getOccupiedMask();
        int fallback = ChipGridGeometry.firstOccupiedSlot(mask);
        if (getSlotCount() <= 1 || level == null) {
            return fallback;
        }
        BlockState state = getBlockState();
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return fallback;
        }
        net.minecraft.world.entity.player.Player targetPlayer = player;
        if (targetPlayer == null) {
            targetPlayer = level.getNearestPlayer(
                    worldPosition.getX() + 0.5,
                    worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5,
                    7.0,
                    false
            );
        }
        if (targetPlayer == null) {
            return fallback;
        }
        double reach = targetPlayer.blockInteractionRange() + 1.0;
        net.minecraft.world.phys.HitResult hit = targetPlayer.pick(reach, 0.0f, false);
        if (hit instanceof net.minecraft.world.phys.BlockHitResult bhr && bhr.getBlockPos().equals(worldPosition)) {
            return ChipGridGeometry.getHitSlot(
                    state.getValue(AbstractWireBlock.FACE),
                    state.getValue(AbstractWireBlock.FACING),
                    mask,
                    worldPosition,
                    bhr.getLocation()
            );
        }
        return fallback;
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) {
            return;
        }
        UnaryOperator<com.exotria.createbrasswire.core.value.Vec3d> centeredVecTransform = vec -> {
            Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
            return new com.exotria.createbrasswire.core.value.Vec3d(r.x, r.y, r.z);
        };
        boolean changed = false;
        if (getSlotCount() > 1) {
            com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface afterSurface = toEdgeSurface(getBlockState());
            com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface beforeSurface =
                    OffsetTransformUtil.findBeforeSurface(afterSurface, centeredVecTransform);
            int[] slotRemap = OffsetTransformUtil.computeSlotRemap(beforeSurface, afterSurface, centeredVecTransform);
            if (!OffsetTransformUtil.isIdentitySlotRemap(slotRemap)) {
                changed |= remapSlots(slotRemap);
            }
        }
        changed |= transformAllSlotConnections(
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                centeredVecTransform
        );
        if (changed) {
            setChanged();
            syncToClientsImmediate();
        }
    }

    public void onGraphOutputsUpdated(int slot) {
        onGraphOutputsUpdated();
    }

    public String getInspectTitle(int slot) {
        return getInspectTitle();
    }

    public String getExtraStatusBadge(int slot) {
        return getExtraStatusBadge();
    }

    public Vec3 getWireAnchorLocal(int slot) {
        BlockState state = getBlockState();
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return new Vec3(0.5, 0.5, 0.5);
        }
        return ChipGridGeometry.getSlotAnchorLocal(state, slot);
    }

    @Override
    public int resolveHitSlot(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, Vec3 hitWorldPos) {
        return AbstractWireBlock.resolveHitSlot(state, level, pos, hitWorldPos);
    }

    @Override
    public Vec3 getWireAnchorWorld(BlockPos pos, int slot) {
        return getWireAnchorWorld(slot);
    }

    public Vec3 getWireAnchorWorld(int slot) {
        Vec3 local = getWireAnchorLocal(slot);
        return new Vec3(
                worldPosition.getX() + local.x,
                worldPosition.getY() + local.y,
                worldPosition.getZ() + local.z
        );
    }

    public static com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface toEdgeSurface(BlockState state) {
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return null;
        }
        net.minecraft.world.level.block.state.properties.AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == net.minecraft.world.level.block.state.properties.AttachFace.FLOOR) {
            return com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.FLOOR;
        }
        if (face == net.minecraft.world.level.block.state.properties.AttachFace.CEILING) {
            return com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.CEILING;
        }
        return switch (state.getValue(AbstractWireBlock.FACING)) {
            case NORTH -> com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.WALL_NORTH;
            case SOUTH -> com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.WALL_SOUTH;
            case WEST -> com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.WALL_WEST;
            default -> com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.WALL_EAST;
        };
    }

    /**
     * Computes the block-local {@code [0, 1]^3} Smart anchor on the closest unoccupied spot along
     * this chip slot's outer perimeter edge toward {@code targetRelToBlock} (avoiding crowding
     * against {@code existingAnchors}). Subclasses with non-3x3 footprints (such as Wire Screens)
     * override this with their own perimeter box.
     */
    public com.exotria.createbrasswire.core.value.Vec3d computeSmartEdgeAnchor(
            int slot,
            com.exotria.createbrasswire.core.value.Vec3d targetRelToBlock,
            List<com.exotria.createbrasswire.core.value.Vec3d> existingAnchors
    ) {
        com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface surface = toEdgeSurface(getBlockState());
        if (surface == null) {
            Vec3 fallback = getWireAnchorLocal(slot);
            return new com.exotria.createbrasswire.core.value.Vec3d(fallback.x, fallback.y, fallback.z);
        }
        return com.exotria.createbrasswire.core.port.NodeEdgeAnchor.closestEdgeAnchor(
                surface,
                com.exotria.createbrasswire.core.port.NodeEdgeAnchor.chipSlotBox(slot),
                targetRelToBlock,
                existingAnchors
        );
    }

    @Override
    public com.exotria.createbrasswire.core.value.Vec3d computeSmartEdgeAnchor(
            net.minecraft.world.level.Level level,
            BlockPos pos,
            int slot,
            String portId,
            com.exotria.createbrasswire.core.value.Vec3d targetRelToBlock,
            List<com.exotria.createbrasswire.core.value.Vec3d> existingAnchors
    ) {
        return computeSmartEdgeAnchor(slot, portId, targetRelToBlock, existingAnchors);
    }

    // ---- Single-slot WireNode default implementation ----

    public String getCustomLabel() {
        return customLabel;
    }

    public void setCustomLabel(String label) {
        String clean = WireValue.truncateString(label == null ? "" : label.trim(), 48);
        if (!Objects.equals(this.customLabel, clean)) {
            this.customLabel = clean;
            syncToClientsImmediate();
        }
    }

    @Override
    public WireValue getOutputValue(String portId) {
        WireValue v = outputs.get(portId);
        if (v != null) {
            return v;
        }
        PortSpec spec = findPort(portId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    protected boolean setOutputValue(String portId, WireValue newValue) {
        WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
        WireValue prev = outputs.put(portId, sanitized);
        return !Objects.equals(prev, sanitized);
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) {
        return cachedInputs.get(inputPortId);
    }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) {
            cachedInputs.remove(inputPortId);
        } else {
            cachedInputs.put(inputPortId, value);
        }
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) {
        return constantOverrides.get(inputPortId);
    }

    public Map<String, WireValue> getConstantOverrides() {
        return Collections.unmodifiableMap(constantOverrides);
    }

    public void setConstantOverride(String inputPortId, WireValue value) {
        if (value == null) {
            constantOverrides.remove(inputPortId);
        } else {
            constantOverrides.put(inputPortId, value);
        }
        markDirtyAndSchedule();
        syncToClientsImmediate();
    }

    public void setConnection(String inputPortId, WireConnection connection) {
        if (connection == null) {
            inputConnections.remove(inputPortId);
            cachedInputs.remove(inputPortId);
        } else {
            inputConnections.put(inputPortId, connection);
        }
        registerInHost();
        markDirtyAndSchedule();
        syncToClientsImmediate();
        onConnectionsMutated();
    }

    public boolean removeConnection(String inputPortId) {
        WireConnection removed = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (removed != null) {
            registerInHost();
            markDirtyAndSchedule();
            syncToClientsImmediate();
            onConnectionsMutated();
            return true;
        }
        return false;
    }

    public void removeConnectionInternal(String inputPortId) {
        if (inputConnections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            setChanged();
            syncToClientsImmediate();
            onConnectionsMutated();
        }
    }

    /** Hook invoked whenever this node's incoming wire connection map changes. */
    protected void onConnectionsMutated() {
    }

    public void onGraphOutputsUpdated() {
        // Disk persistence only; subclasses explicitly invoke syncVisualThrottled() when client-visible state changes.
        setChanged();
    }

    public void markDirtyAndSchedule() {
        markDirtyAndSchedule(0);
    }

    public void markDirtyAndSchedule(int slot) {
        setChanged();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().scheduleDirty(NodeAddr.of(PosUtil.toGrid(worldPosition), slot));
        }
    }

    public void notifyOutputsChanged() {
        notifyOutputsChanged(0);
    }

    public void notifyOutputsChanged(int slot) {
        setChanged();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(NodeAddr.of(PosUtil.toGrid(worldPosition), slot));
        }
    }

    protected void registerInHost() {
        if (level instanceof ServerLevel sl) {
            GridPos gp = PosUtil.toGrid(worldPosition);
            for (int s = 0; s < getSlotCount(); s++) {
                WireNode node = getNodeForSlot(s);
                if (node != null && isSlotOccupied(s)) {
                    LevelWireGraphHost.get(sl).engine().registerNode(NodeAddr.of(gp, s), node);
                } else {
                    LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(gp, s));
                }
            }
        }
    }

    protected void unregisterFromHost() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost host = LevelWireGraphHost.get(sl);
            host.cancelActiveTick(worldPosition);
            host.unregisterPoll(worldPosition);
            GridPos gp = PosUtil.toGrid(worldPosition);
            for (int s = 0; s < getSlotCount(); s++) {
                host.engine().unregisterNode(NodeAddr.of(gp, s));
            }
        }
    }

    /**
     * Called by {@link LevelWireGraphHost} on ticks where this block entity requested an active
     * wake-up via {@link #requestActiveTick()}. Return {@code true} to keep ticking next tick, or
     * {@code false} to go back to sleep at zero CPU cost.
     */
    public boolean onScheduledActiveTick() {
        return false;
    }

    /**
     * Called by {@link LevelWireGraphHost} on staggered poll intervals registered via
     * {@link #registerScheduledPoll(int)}.
     */
    public void onScheduledPoll(long gameTime) {
        // Subclasses that perform periodic polling override this.
    }

    protected void requestActiveTick() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).requestActiveTick(worldPosition);
        }
    }

    protected void cancelActiveTick() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).cancelActiveTick(worldPosition);
        }
    }

    protected void registerScheduledPoll(int intervalTicks) {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).registerPoll(worldPosition, intervalTicks);
        }
    }

    protected void unregisterScheduledPoll() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).unregisterPoll(worldPosition);
        }
    }

    public void syncToClientsImmediate() {
        pendingDeferredVisualSync = false;
        setChanged();
        if (level != null && !level.isClientSide) {
            lastVisualSyncTick = level.getGameTime();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public void syncVisualThrottled() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        long now = sl.getGameTime();
        if (lastVisualSyncTick == Long.MIN_VALUE || now - lastVisualSyncTick >= VISUAL_SYNC_MIN_INTERVAL_TICKS) {
            pendingDeferredVisualSync = false;
            lastVisualSyncTick = now;
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        } else if (!pendingDeferredVisualSync) {
            pendingDeferredVisualSync = true;
            LevelWireGraphHost.get(sl).scheduleDeferredVisualSync(worldPosition);
        }
    }

    public boolean tryFlushDeferredVisualSync(long now) {
        if (!pendingDeferredVisualSync || level == null || level.isClientSide || isRemoved()) {
            pendingDeferredVisualSync = false;
            return true;
        }
        if (lastVisualSyncTick == Long.MIN_VALUE || now - lastVisualSyncTick >= VISUAL_SYNC_MIN_INTERVAL_TICKS) {
            pendingDeferredVisualSync = false;
            lastVisualSyncTick = now;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            return true;
        }
        return false;
    }

    protected void refreshClientModel() {
        if (level != null && level.isClientSide) {
            SlotVisual[] current = snapshotSlotVisuals();
            if (lastClientVisuals != null && java.util.Arrays.equals(lastClientVisuals, current)) {
                return;
            }
            lastClientVisuals = current;
            requestModelDataUpdate();
            // Schedule async chunk remesh rather than UPDATE_ALL_IMMEDIATE to avoid main-thread stalls on blinking chips
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public String getInspectTitle() {
        return customLabel.isEmpty() ? getBlockState().getBlock().getName().getString() : customLabel;
    }

    public String getExtraStatusBadge() {
        return "";
    }

    public void appendJadeSummary(List<Component> lines, int slot) {
        if (!customLabel.isEmpty()) {
            lines.add(Component.literal("Label: " + customLabel).withStyle(ChatFormatting.GRAY));
        }
        WireNode node = getNodeForSlot(slot);
        if (node != null) {
            StringBuilder sb = new StringBuilder();
            int shown = 0;
            for (PortSpec spec : node.getPorts()) {
                if (spec.direction() == PortDirection.OUTPUT && shown < 2) {
                    if (shown > 0) sb.append(" | ");
                    sb.append(spec.displayName()).append(": ").append(node.getOutputValue(spec.id()).formatCompact());
                    shown++;
                }
            }
            if (sb.length() > 0) {
                lines.add(Component.literal(sb.toString()).withStyle(ChatFormatting.AQUA));
            }
        }
    }

    private boolean chunkUnloading = false;

    @Override
    public void onLoad() {
        super.onLoad();
        chunkUnloading = false;
        if (level != null) {
            if (level.isClientSide) {
                ClientWireRegistry.register(level, worldPosition);
                requestModelDataUpdate();
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost host = LevelWireGraphHost.get(sl);
                GridPos gp = PosUtil.toGrid(worldPosition);
                for (int s = 0; s < getSlotCount(); s++) {
                    if (isSlotOccupied(s)) {
                        WireNode node = getNodeForSlot(s);
                        if (node != null) {
                            NodeAddr addr = NodeAddr.of(gp, s);
                            host.engine().registerNodeWithGrace(addr, node);
                            host.engine().scheduleDirty(addr);
                            // Wake any loaded downstream subscribers waiting on this partner (chunk reload or Schematicannon layer print)
                            host.engine().notifyOutputsChanged(addr);
                        }
                    }
                }
            }
        }
    }

    @Override
    public void setRemoved() {
        if (level != null) {
            if (level.isClientSide) {
                ClientWireRegistry.unregister(level, worldPosition);
            } else if (!chunkUnloading) {
                unregisterFromHost();
            }
        }
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloading = true;
        if (level != null) {
            if (level.isClientSide) {
                ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost host = LevelWireGraphHost.get(sl);
                host.cancelActiveTick(worldPosition);
                host.unregisterPoll(worldPosition);
                GridPos gp = PosUtil.toGrid(worldPosition);
                for (int s = 0; s < getSlotCount(); s++) {
                    host.engine().unloadNode(NodeAddr.of(gp, s));
                }
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider lookupProvider) {
        super.onDataPacket(net, pkt, lookupProvider);
        refreshClientModel();
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        super.handleUpdateTag(tag, lookupProvider);
        refreshClientModel();
    }

    // ---- Shared NBT helpers ----

    public static ListTag writeConnectionsTag(Map<String, WireConnection> map) {
        ListTag connList = new ListTag();
        for (Map.Entry<String, WireConnection> entry : map.entrySet()) {
            WireConnection c = entry.getValue();
            CompoundTag ct = new CompoundTag();
            ct.putString("InPort", entry.getKey());
            ct.putInt("Ox", c.sourceOffset().x());
            ct.putInt("Oy", c.sourceOffset().y());
            ct.putInt("Oz", c.sourceOffset().z());
            if (c.sourceSlot() != 0) {
                ct.putInt("SrcSlot", c.sourceSlot());
            }
            ct.putString("SrcPort", c.sourcePort());
            ct.putInt("Color", c.colorRgb());
            ct.putString("Mode", c.linkMode().serializedName());
            if (c.linkMode() == WireLinkMode.CROSS_FRAME && c.absoluteSourcePos() != null) {
                ct.putString("Dim", c.dimensionId());
                ct.putInt("Ax", c.absoluteSourcePos().x());
                ct.putInt("Ay", c.absoluteSourcePos().y());
                ct.putInt("Az", c.absoluteSourcePos().z());
            }
            if (c.invisible()) {
                ct.putBoolean("Invisible", true);
            }
            if (Math.abs(c.thickness() - 1.0f) > 1e-4f) {
                ct.putFloat("Thickness", c.thickness());
            }
            if (Math.abs(c.sag() - 1.0f) > 1e-4f) {
                ct.putFloat("Sag", c.sag());
            }
            if (c.receiverAnchor() != null) {
                ct.put("RecvAnchor", writeVec3d(c.receiverAnchor()));
            }
            if (c.sourceAnchor() != null) {
                ct.put("SrcAnchor", writeVec3d(c.sourceAnchor()));
            }
            if (!c.waypoints().isEmpty()) {
                ListTag wps = new ListTag();
                for (com.exotria.createbrasswire.core.value.Vec3d wp : c.waypoints()) {
                    wps.add(writeVec3d(wp));
                }
                ct.put("Waypoints", wps);
            }
            connList.add(ct);
        }
        return connList;
    }

    public static void readConnectionsTag(CompoundTag parent, String key, Map<String, WireConnection> out) {
        out.clear();
        if (!parent.contains(key, Tag.TAG_LIST)) {
            return;
        }
        ListTag connList = parent.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < connList.size(); i++) {
            CompoundTag ct = connList.getCompound(i);
            String inPort = ct.getString("InPort");
            GridPos offset = new GridPos(ct.getInt("Ox"), ct.getInt("Oy"), ct.getInt("Oz"));
            int srcSlot = Math.max(0, ct.getInt("SrcSlot"));
            String srcPort = ct.getString("SrcPort");
            int color = ct.getInt("Color");
            WireLinkMode mode = WireLinkMode.byName(ct.getString("Mode"));
            String dim = ct.getString("Dim");
            GridPos abs = mode == WireLinkMode.CROSS_FRAME && ct.contains("Ax")
                    ? new GridPos(ct.getInt("Ax"), ct.getInt("Ay"), ct.getInt("Az"))
                    : null;
            boolean invisible = ct.getBoolean("Invisible");
            float thickness = ct.contains("Thickness") ? ct.getFloat("Thickness") : 1.0f;
            float sag = ct.contains("Sag") ? ct.getFloat("Sag") : 1.0f;
            com.exotria.createbrasswire.core.value.Vec3d recvAnchor =
                    ct.contains("RecvAnchor", Tag.TAG_COMPOUND) ? readVec3d(ct.getCompound("RecvAnchor")) : null;
            com.exotria.createbrasswire.core.value.Vec3d srcAnchor =
                    ct.contains("SrcAnchor", Tag.TAG_COMPOUND) ? readVec3d(ct.getCompound("SrcAnchor")) : null;
            List<com.exotria.createbrasswire.core.value.Vec3d> waypoints = List.of();
            if (ct.contains("Waypoints", Tag.TAG_LIST)) {
                ListTag wps = ct.getList("Waypoints", Tag.TAG_COMPOUND);
                List<com.exotria.createbrasswire.core.value.Vec3d> parsed = new ArrayList<>(wps.size());
                for (int j = 0; j < Math.min(WireConnection.MAX_WAYPOINTS, wps.size()); j++) {
                    parsed.add(readVec3d(wps.getCompound(j)));
                }
                waypoints = parsed;
            }
            out.put(inPort, new WireConnection(
                    offset, srcSlot, srcPort, color, mode, dim, abs,
                    invisible, thickness, sag, recvAnchor, srcAnchor, waypoints
            ));
        }
    }

    private static CompoundTag writeVec3d(com.exotria.createbrasswire.core.value.Vec3d v) {
        CompoundTag t = new CompoundTag();
        t.putDouble("x", v.x());
        t.putDouble("y", v.y());
        t.putDouble("z", v.z());
        return t;
    }

    private static com.exotria.createbrasswire.core.value.Vec3d readVec3d(CompoundTag t) {
        return new com.exotria.createbrasswire.core.value.Vec3d(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
    }

    public static CompoundTag writeValueMapTag(Map<String, WireValue> map) {
        CompoundTag out = new CompoundTag();
        for (Map.Entry<String, WireValue> entry : map.entrySet()) {
            out.put(entry.getKey(), WireValueCodecs.toTag(entry.getValue()));
        }
        return out;
    }

    public static void readValueMapTag(CompoundTag parent, String key, Map<String, WireValue> out) {
        out.clear();
        if (!parent.contains(key, Tag.TAG_COMPOUND)) {
            return;
        }
        CompoundTag tag = parent.getCompound(key);
        for (String k : tag.getAllKeys()) {
            out.put(k, WireValueCodecs.fromTag(tag.getCompound(k)));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!customLabel.isEmpty()) {
            tag.putString("Label", customLabel);
        }
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", writeConnectionsTag(inputConnections));
        }
        if (!constantOverrides.isEmpty()) {
            tag.put("Constants", writeValueMapTag(constantOverrides));
        }
        if (!isWritingClientUpdateTag()) {
            if (!cachedInputs.isEmpty()) {
                tag.put("CachedInputs", writeValueMapTag(cachedInputs));
            }
            if (!outputs.isEmpty()) {
                tag.put("Outputs", writeValueMapTag(outputs));
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        customLabel = tag.getString("Label");
        readConnectionsTag(tag, "Connections", inputConnections);
        readValueMapTag(tag, "CachedInputs", cachedInputs);
        readValueMapTag(tag, "Constants", constantOverrides);
        readValueMapTag(tag, "Outputs", outputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        writingClientUpdateTag = true;
        try {
            return saveWithoutMetadata(registries);
        } finally {
            writingClientUpdateTag = false;
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
