package com.exotria.createbrasswire.world;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.drone.BrassDroneDockBlockEntity;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassCardDeckBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.content.screen.ISpannableScreen;
import com.exotria.createbrasswire.content.screen.ScreenSpanManager;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.content.sensor.BrassGimbalAimerBlock;
import com.exotria.createbrasswire.content.sensor.BrassGimbalAimerBlockEntity;
import com.exotria.createbrasswire.content.sensor.BrassTripwireHookBlock;
import com.exotria.createbrasswire.content.sensor.SpunBrassWireBlock;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireCurveMath;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.screen.WireScreenLayout.PhosphorTheme;
import com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenConfig;
import com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenMode;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog.AisleId;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog.DronePersonalityCard;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * In-world stamper &amp; programmatic live pre-wirer for Priority 5C's
 * {@code Brasswire: Flatgrass Showcase} Interactive "Wire Convention" Museum
 * ({@code /brasswire showcase [all|entrance|aisle1..aisle7]} and automatic first-load stamping on
 * {@code create_brasswire:flatgrass_showcase} worlds).
 */
public final class ShowcaseMuseumBuilder {

    /** Transient flag armed only during initial load of an unstamped Flatgrass Showcase Overworld. */
    private static volatile boolean pendingOverworldAutoStamp = false;
    private static volatile boolean freshlyAutoStampedSession = false;

    private ShowcaseMuseumBuilder() {}

    // ---- First-Load Auto-Stamping Lifecycle ----

    public static boolean isFlatgrassShowcaseOverworld(ServerLevel sl) {
        if (sl == null || sl.dimension() != Level.OVERWORLD) {
            return false;
        }
        ChunkGenerator gen = sl.getChunkSource().getGenerator();
        if (!(gen instanceof FlatLevelSource flat)) {
            return false;
        }
        FlatLevelGeneratorSettings settings = flat.settings();
        List<FlatLayerInfo> layers = settings.getLayersInfo();
        List<String> blockIds = new ArrayList<>(layers.size());
        List<Integer> heights = new ArrayList<>(layers.size());
        for (FlatLayerInfo info : layers) {
            blockIds.add(BuiltInRegistries.BLOCK.getKey(info.getBlockState().getBlock()).toString());
            heights.add(info.getHeight());
        }
        boolean hasStructureOverrides = settings.structureOverrides().isPresent()
                && settings.structureOverrides().get().size() > 0;
        return ShowcaseCatalog.isShowcaseFlatLayerSignature(blockIds, heights, hasStructureOverrides);
    }

    public static void onServerLevelLoad(ServerLevel sl) {
        if (!isFlatgrassShowcaseOverworld(sl)) {
            return;
        }
        ShowcaseSavedData saved = ShowcaseSavedData.get(sl);
        if (saved.isAutoStamped()) {
            pendingOverworldAutoStamp = false;
            return;
        }
        int surfaceY = resolveFlatSurfaceY(sl);
        // Aim world spawn right at the foot of the Entrance Boulevard facing +Z (0 deg yaw)
        sl.setDefaultSpawnPos(new BlockPos(0, surfaceY, -6), 0.0f);
        pendingOverworldAutoStamp = true;
    }

    public static void onServerLevelTick(ServerLevel sl) {
        if (!pendingOverworldAutoStamp || sl.dimension() != Level.OVERWORLD) {
            return;
        }
        pendingOverworldAutoStamp = false;
        if (!isFlatgrassShowcaseOverworld(sl)) {
            return;
        }
        ShowcaseSavedData saved = ShowcaseSavedData.get(sl);
        if (saved.isAutoStamped()) {
            return;
        }
        int surfaceY = resolveFlatSurfaceY(sl);
        BlockPos origin = new BlockPos(0, surfaceY, 0);
        // Mark persisted flag before stamping so even an unexpected error can never re-loop
        saved.markAutoStamped(origin);
        freshlyAutoStampedSession = true;
        sl.setDefaultSpawnPos(new BlockPos(0, surfaceY, -6), 0.0f);
        stampShowcase(sl, origin, null);
        CreateBrasswire.LOGGER.info("[Brasswire] Auto-stamped live-wired Wire Convention Museum at {} for Flatgrass Showcase world.", origin);

        for (ServerPlayer sp : sl.players()) {
            nudgeArrivalPlayerIfInsideFootprint(sp, origin);
        }
    }

    public static void onPlayerJoinShowcase(ServerPlayer sp) {
        if (!freshlyAutoStampedSession || !(sp.level() instanceof ServerLevel sl) || sl.dimension() != Level.OVERWORLD) {
            return;
        }
        ShowcaseSavedData saved = ShowcaseSavedData.get(sl);
        if (saved.isAutoStamped()) {
            nudgeArrivalPlayerIfInsideFootprint(sp, saved.getOriginPos());
            freshlyAutoStampedSession = false;
        }
    }

    private static void nudgeArrivalPlayerIfInsideFootprint(ServerPlayer sp, BlockPos origin) {
        // Vanilla randomizes initial singleplayer spawn by +-10 blocks around (0, 0), which can drop
        // a newly joining player behind or inside an entrance pedestal instead of facing the marquee.
        if (Math.abs(sp.getX() - origin.getX()) <= 16.0
                && sp.getZ() >= origin.getZ() - 16.0
                && sp.getZ() <= origin.getZ() + 20.0) {
            sp.teleportTo(
                    sp.serverLevel(),
                    origin.getX() + 0.5,
                    origin.getY(),
                    origin.getZ() - 5.5,
                    0.0f,
                    0.0f
            );
        }
    }

    private static int resolveFlatSurfaceY(ServerLevel sl) {
        int h = sl.getChunkSource().getGenerator().getFirstOccupiedHeight(
                0, 0, Heightmap.Types.WORLD_SURFACE_WG, sl, sl.getChunkSource().randomState());
        // getFirstOccupiedHeight returns the Y of the top solid block (e.g. -1 on 64-layer flatgrass), not the air block above it.
        return (h <= sl.getMinBuildHeight()) ? 0 : h + 1;
    }

    // ---- Programmatic Live Pre-Wiring & Exhibit Helpers ----

    /**
     * Connects {@code (srcPos, srcSlot, srcPort)} to {@code (dstPos, dstSlot, dstPort)} with natural
     * port color, smart surface/chip-edge anchors, and immediate wire-graph registration &amp; dirty
     * scheduling. Logs a clear warning and returns {@code false} if either endpoint or port is missing.
     */
    public static boolean wire(
            ServerLevel sl,
            BlockPos srcPos,
            int srcSlot,
            String srcPort,
            BlockPos dstPos,
            int dstSlot,
            String dstPort
    ) {
        IWireNode srcCap = resolveWireCapability(sl, srcPos);
        IWireNode dstCap = resolveWireCapability(sl, dstPos);
        if (srcCap == null || dstCap == null) {
            CreateBrasswire.LOGGER.warn("[Brasswire Showcase] wire() missing capability: src={} ({}) dst={} ({})",
                    srcPos, srcCap != null, dstPos, dstCap != null);
            return false;
        }
        WireNode srcNode = srcCap.getNodeForSlot(srcSlot);
        WireNode dstNode = dstCap.getNodeForSlot(dstSlot);
        if (srcNode == null || dstNode == null) {
            CreateBrasswire.LOGGER.warn("[Brasswire Showcase] wire() unoccupied slot: src={}#{} dst={}#{}",
                    srcPos, srcSlot, dstPos, dstSlot);
            return false;
        }
        PortSpec outSpec = srcNode.findPort(srcPort, PortDirection.OUTPUT);
        PortSpec inSpec = dstNode.findPort(dstPort, PortDirection.INPUT);
        if (outSpec == null || inSpec == null) {
            CreateBrasswire.LOGGER.warn("[Brasswire Showcase] wire() port mismatch: {}:{} ({}) -> {}:{} ({})",
                    srcPos, srcPort, outSpec != null, dstPos, dstPort, inSpec != null);
            return false;
        }

        LevelWireGraphHost host = LevelWireGraphHost.get(sl);
        NodeAddr srcAddr = NodeAddr.of(PosUtil.toGrid(srcPos), srcSlot);
        NodeAddr dstAddr = NodeAddr.of(PosUtil.toGrid(dstPos), dstSlot);
        host.engine().registerNodeWithGrace(srcAddr, srcNode);
        host.engine().registerNodeWithGrace(dstAddr, dstNode);

        Vec3 srcWorld = srcCap.getWireAnchorWorld(srcPos, srcSlot);
        Vec3 dstWorld = dstCap.getWireAnchorWorld(dstPos, dstSlot);
        Vec3d relToRecv = new Vec3d(
                srcWorld.x - dstPos.getX(),
                srcWorld.y - dstPos.getY(),
                srcWorld.z - dstPos.getZ()
        );
        Vec3d recvAnchor = dstCap.computeSmartEdgeAnchor(sl, dstPos, dstSlot, inSpec.id(), relToRecv, List.of());

        Vec3d relToSrc = new Vec3d(
                dstWorld.x - srcPos.getX(),
                dstWorld.y - srcPos.getY(),
                dstWorld.z - srcPos.getZ()
        );
        Vec3d srcAnchor = srcCap.computeSmartEdgeAnchor(sl, srcPos, srcSlot, outSpec.id(), relToSrc, List.of());

        int colorRgb = outSpec.type().colorRgb();
        WireConnection conn = WireConnection.local(dstAddr, srcAddr, outSpec.id(), colorRgb)
                .withVisuals(false, 1.5f, WireCurveMath.DEFAULT_SAG, recvAnchor, srcAnchor, List.of());

        dstCap.setConnection(dstSlot, inSpec.id(), conn);
        host.engine().scheduleDirty(srcAddr);
        host.engine().scheduleDirty(dstAddr);
        return true;
    }

    @Nullable
    private static IWireNode resolveWireCapability(ServerLevel sl, BlockPos pos) {
        IWireNode cap = sl.getCapability(BrasswireCapabilities.WIRE_NODE, pos, null);
        if (cap != null) {
            return cap;
        }
        BlockEntity be = sl.getBlockEntity(pos);
        return (be instanceof IWireNode node) ? node : null;
    }

    @Nullable
    public static WireGateBlockEntity placeChipBoard(
            ServerLevel sl,
            BlockPos pos,
            AttachFace face,
            Direction facing
    ) {
        BlockState st = ModBlocks.WIRE_GATE.get().defaultBlockState()
                .setValue(AbstractWireBlock.FACE, face)
                .setValue(AbstractWireBlock.FACING, facing);
        sl.setBlock(pos, st, Block.UPDATE_ALL);
        if (sl.getBlockEntity(pos) instanceof WireGateBlockEntity board) {
            // Clear default center slot so callers populate exact slot indices 0..8 deterministically
            for (int i = 0; i < 9; i++) {
                if (board.isSlotOccupied(i)) {
                    board.removeChipSlot(i);
                }
            }
            return board;
        }
        return null;
    }

    public static void addGate(
            @Nullable WireGateBlockEntity board,
            int slot,
            String gateId,
            Map<String, WireValue> constants,
            String label
    ) {
        if (board == null) return;
        if (!board.isSlotOccupied(slot)) {
            board.addGateSlot(slot, gateId);
        }
        board.configureSlot(slot, gateId, constants, label);
    }

    public static void addModule(
            @Nullable WireGateBlockEntity board,
            int slot,
            ChipSlotKind kind,
            String label
    ) {
        if (board == null) return;
        if (!board.isSlotOccupied(slot)) {
            board.addChipSlot(slot, kind);
        }
        if (label != null && !label.isEmpty()) {
            net.minecraft.nbt.CompoundTag cfg = new net.minecraft.nbt.CompoundTag();
            cfg.putString("Label", label);
            board.applyClientModuleConfig(slot, kind.serializedName(), cfg, null);
        }
    }

    /**
     * Stamps a wall-mounted multi-block {@code WireScreen} with a solid polished-deepslate backing
     * wall, auto-spans all tiles into one seamless monitor, configures the resolved span master, and
     * returns the master {@link BlockPos} ready for {@link #wire}.
     */
    public static BlockPos placeSpannedWallScreen(
            ServerLevel sl,
            List<BlockPos> screenTilePositions,
            Direction facingViewer,
            ScreenMode mode,
            PhosphorTheme theme,
            String title,
            List<String> channelLabels
    ) {
        Direction backDir = facingViewer.getOpposite();
        BlockState screenState = ModBlocks.WIRE_SCREEN.get().defaultBlockState()
                .setValue(AbstractWireBlock.FACE, AttachFace.WALL)
                .setValue(AbstractWireBlock.FACING, facingViewer);

        for (BlockPos p : screenTilePositions) {
            sl.setBlock(p.relative(backDir), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        }
        for (BlockPos p : screenTilePositions) {
            sl.setBlock(p, screenState, Block.UPDATE_ALL);
        }
        BlockPos seedPos = screenTilePositions.get(0);
        ScreenSpanManager.recomputeCluster(sl, seedPos);

        BlockPos masterPos = seedPos;
        if (sl.getBlockEntity(seedPos) instanceof ISpannableScreen span && span.isSpanSlave()) {
            masterPos = seedPos.offset(span.getSpanMasterOffset());
        }
        if (sl.getBlockEntity(masterPos) instanceof WireScreenBlockEntity masterScreen) {
            List<String> labels = new ArrayList<>(ScreenConfig.DEFAULT.channelLabels());
            if (channelLabels != null) {
                for (int i = 0; i < Math.min(labels.size(), channelLabels.size()); i++) {
                    labels.set(i, channelLabels.get(i));
                }
            }
            masterScreen.configure(
                    mode,
                    theme,
                    title,
                    labels.get(0),
                    labels.get(1),
                    labels.get(2),
                    labels.get(3),
                    1,
                    0.0,
                    100.0
            );
            ScreenSpanManager.recomputeCluster(sl, masterPos);
            if (sl.getBlockEntity(masterPos) instanceof ISpannableScreen post && post.isSpanSlave()) {
                masterPos = masterPos.offset(post.getSpanMasterOffset());
            }
        }
        return masterPos;
    }

    /**
     * Places a waxed, glowing high-contrast dark-oak wall sign placard on the {@code facingViewer}
     * face of {@code supportPos} so visitors cannot accidentally open an edit dialog on click.
     */
    public static void placeWallPlacard(
            ServerLevel sl,
            BlockPos supportPos,
            Direction facingViewer,
            String line0,
            String line1,
            String line2,
            String line3
    ) {
        if (sl.getBlockState(supportPos).isAir()) {
            sl.setBlock(supportPos, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        }
        BlockPos signPos = supportPos.relative(facingViewer);
        BlockState signState = Blocks.DARK_OAK_WALL_SIGN.defaultBlockState()
                .setValue(WallSignBlock.FACING, facingViewer);
        sl.setBlock(signPos, signState, Block.UPDATE_ALL);
        if (sl.getBlockEntity(signPos) instanceof SignBlockEntity sign) {
            sign.updateText(t -> t
                    .setMessage(0, Component.literal(line0 == null ? "" : line0))
                    .setMessage(1, Component.literal(line1 == null ? "" : line1))
                    .setMessage(2, Component.literal(line2 == null ? "" : line2))
                    .setMessage(3, Component.literal(line3 == null ? "" : line3))
                    .setColor(DyeColor.YELLOW)
                    .setHasGlowingText(true), true);
            sign.setWaxed(true);
            sign.setChanged();
            sl.sendBlockUpdated(signPos, signState, signState, Block.UPDATE_ALL);
        }
    }

    /**
     * Places a readable museum guidebook lectern pre-loaded with a resolved written book.
     */
    public static void placeGuideLectern(
            ServerLevel sl,
            BlockPos pos,
            Direction facingViewer,
            String title,
            List<String> pages
    ) {
        BlockState st = Blocks.LECTERN.defaultBlockState()
                .setValue(LecternBlock.FACING, facingViewer)
                .setValue(LecternBlock.HAS_BOOK, true);
        sl.setBlock(pos, st, Block.UPDATE_ALL);
        if (sl.getBlockEntity(pos) instanceof LecternBlockEntity lectern) {
            ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
            List<Filterable<Component>> contentPages = new ArrayList<>();
            if (pages != null) {
                for (String p : pages) {
                    contentPages.add(Filterable.passThrough(Component.literal(p)));
                }
            }
            book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                    Filterable.passThrough(title),
                    "Wire Convention Curator",
                    0,
                    contentPages,
                    true
            ));
            lectern.setBook(book);
            lectern.setChanged();
        }
    }

    /**
     * Stamps a wall-mounted multi-block {@code WireTouchscreen} with polished deepslate backing,
     * auto-spans all tiles into one seamless Bento canvas, and returns the span master position.
     */
    public static BlockPos placeSpannedWallTouchscreen(
            ServerLevel sl,
            List<BlockPos> tiles,
            Direction facingViewer
    ) {
        Direction backDir = facingViewer.getOpposite();
        BlockState tsState = ModBlocks.WIRE_TOUCHSCREEN.get().defaultBlockState()
                .setValue(AbstractWireBlock.FACE, AttachFace.WALL)
                .setValue(AbstractWireBlock.FACING, facingViewer);
        for (BlockPos p : tiles) {
            sl.setBlock(p.relative(backDir), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        }
        for (BlockPos p : tiles) {
            sl.setBlock(p, tsState, Block.UPDATE_ALL);
        }
        BlockPos seedPos = tiles.get(0);
        ScreenSpanManager.recomputeCluster(sl, seedPos);
        if (sl.getBlockEntity(seedPos) instanceof ISpannableScreen span && span.isSpanSlave()) {
            return seedPos.offset(span.getSpanMasterOffset());
        }
        return seedPos;
    }

    /**
     * Mounts every {@link ChipCatalog} {@code wire_gate}-board chip assigned to {@code aisle}
     * (packed 9 per wall-mounted 3×3 {@code WireGateBlock}, unwired for 0 idle TPS).
     */
    public static void placeChipSpecimenWall(
            ServerLevel sl,
            AisleId aisle,
            List<BlockPos> wallPositions,
            Direction facingViewer
    ) {
        List<ChipCatalogEntry> chips = new ArrayList<>();
        for (ChipCatalogEntry entry : ChipCatalog.all()) {
            if (entry.isWireGateBoardChip() && ShowcaseCatalog.classifyChipAisle(entry) == aisle) {
                chips.add(entry);
            }
        }
        if (chips.isEmpty()) {
            return;
        }
        Direction backDir = facingViewer.getOpposite();
        int idx = 0;
        for (BlockPos pos : wallPositions) {
            if (idx >= chips.size()) {
                break;
            }
            sl.setBlock(pos.relative(backDir), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
            WireGateBlockEntity board = placeChipBoard(sl, pos, AttachFace.WALL, facingViewer);
            if (board != null) {
                for (int slot = 0; slot < 9 && idx < chips.size(); slot++, idx++) {
                    ChipCatalogEntry entry = chips.get(idx);
                    if (entry.isGateOp()) {
                        board.addGateSlot(slot, entry.gateId());
                    } else {
                        board.addChipSlot(slot, ChipSlotKind.byName(entry.slotKindId()));
                    }
                }
            }
        }
        if (idx < chips.size()) {
            CreateBrasswire.LOGGER.warn("[Brasswire Showcase] Aisle {} specimen wall ran out of slots ({}/{} chips placed).",
                    aisle.cliName(), idx, chips.size());
        }
    }

    private static void placeExhibitOnPedestalFacing(ServerLevel sl, BlockPos pedestalPos, Block exhibit, Direction facing) {
        sl.setBlock(pedestalPos, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        BlockState st = exhibit.defaultBlockState();
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && facing.getAxis().isHorizontal()) {
            st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        } else if (st.hasProperty(BlockStateProperties.FACING)) {
            st = st.setValue(BlockStateProperties.FACING, facing);
        }
        sl.setBlock(pedestalPos.above(), st, Block.UPDATE_ALL);
    }

    private static void placeWallWireBlock(ServerLevel sl, BlockPos pos, Block block, Direction facingViewer) {
        sl.setBlock(pos.relative(facingViewer.getOpposite()), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        BlockState st = block.defaultBlockState();
        if (st.hasProperty(AbstractWireBlock.FACE) && st.hasProperty(AbstractWireBlock.FACING)) {
            st = st.setValue(AbstractWireBlock.FACE, AttachFace.WALL)
                    .setValue(AbstractWireBlock.FACING, facingViewer);
        }
        sl.setBlock(pos, st, Block.UPDATE_ALL);
    }

    // ---- Main Showcase Stamping Entrypoint ----

    /**
     * Configures clean recording-ready gamerules (clear daylight, no random rain or slime photobombs)
     * and stamps either the complete museum or a single named aisle at {@code origin}.
     */
    public static int stampShowcase(ServerLevel sl, BlockPos origin, AisleId onlyAisle) {
        // Recording-ready lighting & zero-mob-photobomb hygiene
        sl.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, sl.getServer());
        sl.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, sl.getServer());
        sl.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, sl.getServer());
        sl.setDayTime(6000L);
        sl.setWeatherParameters(100000, 0, false, false);

        int stamped = 0;
        if (onlyAisle == null) {
            for (AisleId a : AisleId.values()) {
                stamped += stampAisle(sl, origin, a);
            }
        } else {
            stamped += stampAisle(sl, origin, onlyAisle);
        }
        // Flush one wire-graph evaluation pass so all newly pre-wired screens & radios latch live state immediately!
        LevelWireGraphHost.get(sl).tickServer();
        LevelWireGraphHost.get(sl).tickServer();
        return stamped;
    }

    private static int stampAisle(ServerLevel sl, BlockPos origin, AisleId aisle) {
        int zStart = origin.getZ() + aisle.zOffset();
        int y = origin.getY();
        int cx = origin.getX();

        // Lay wide 7-block-wide boardwalk deck (dx = -3..+3) + exhibition aprons out to dx = +-9
        for (int dz = 0; dz < 14; dz++) {
            for (int dx = -9; dx <= 9; dx++) {
                BlockPos floorPos = new BlockPos(cx + dx, y - 1, zStart + dz);
                boolean border = Math.abs(dx) == 4;
                boolean centerDeck = Math.abs(dx) <= 3;
                Block floorBlock = border ? Blocks.POLISHED_ANDESITE : (centerDeck ? Blocks.SMOOTH_STONE : Blocks.GRASS_BLOCK);
                sl.setBlock(floorPos, floorBlock.defaultBlockState(), Block.UPDATE_ALL);
                for (int dy = 0; dy < ShowcaseCatalog.BOARDWALK_VERTICAL_CLEARANCE + 2; dy++) {
                    sl.setBlock(floorPos.above(dy + 1), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }

        switch (aisle) {
            case ENTRANCE -> buildEntrance(sl, cx, y, zStart);
            case AISLE_1_CHIPS -> buildAisle1Chips(sl, cx, y, zStart);
            case AISLE_2_MEDIA -> buildAisle2Media(sl, cx, y, zStart);
            case AISLE_3_SCREENS -> buildAisle3Screens(sl, cx, y, zStart);
            case AISLE_4_KINETICS -> buildAisle4Kinetics(sl, cx, y, zStart);
            case AISLE_5_FRANK -> buildFrankBooth(sl, cx, y, zStart);
            case AISLE_6_ACOUSTICS -> buildAisle6Acoustics(sl, cx, y, zStart);
            case AISLE_7_BRAIN -> buildBrainRoom(sl, origin, cx, y, zStart);
        }
        return 1;
    }

    // ---- Centerpiece 1: Live-Wired Entrance Archway, Welcome Marquee & Tour Drone Dock ----

    private static void buildEntrance(ServerLevel sl, int cx, int y, int z) {
        // 1. Archway pillars outside the 7-block flight corridor (dx = -4 and dx = +4), leaving
        //    5 full vertical blocks (y .. y+4) clear below the 3x2 spanned Welcome Marquee!
        for (int dy = 0; dy <= 6; dy++) {
            sl.setBlock(new BlockPos(cx - 4, y + dy, z + 2), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
            sl.setBlock(new BlockPos(cx + 4, y + dy, z + 2), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
            sl.setBlock(new BlockPos(cx - 4, y + dy, z + 3), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
            sl.setBlock(new BlockPos(cx + 4, y + dy, z + 3), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        }
        for (int dx = -3; dx <= 3; dx++) {
            sl.setBlock(new BlockPos(cx + dx, y + 5, z + 3), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
            sl.setBlock(new BlockPos(cx + dx, y + 6, z + 3), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        }

        List<BlockPos> marqueeTiles = new ArrayList<>(6);
        for (int dy = 5; dy <= 6; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                marqueeTiles.add(new BlockPos(cx + dx, y + dy, z + 2));
            }
        }
        BlockPos marqueeMaster = placeSpannedWallScreen(
                sl, marqueeTiles, Direction.NORTH,
                ScreenMode.SINGLE_VALUE, PhosphorTheme.AMBER,
                "WIRE CONVENTION WELCOME", List.of("Greeting", "", "", "")
        );

        // 2. Strung Redstone-silent Brass Tripwire across the archway (dx = -3 .. +3 at z + 2)
        BlockPos leftHookPos = new BlockPos(cx - 3, y, z + 2);
        BlockPos rightHookPos = new BlockPos(cx + 3, y, z + 2);
        sl.setBlock(leftHookPos, ModBlocks.BRASS_TRIPWIRE_HOOK.get().defaultBlockState()
                .setValue(BrassTripwireHookBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        sl.setBlock(rightHookPos, ModBlocks.BRASS_TRIPWIRE_HOOK.get().defaultBlockState()
                .setValue(BrassTripwireHookBlock.FACING, Direction.WEST), Block.UPDATE_ALL);
        BlockState spunWire = ModBlocks.SPUN_BRASS_WIRE.get().defaultBlockState()
                .setValue(SpunBrassWireBlock.AXIS, Direction.Axis.X)
                .setValue(SpunBrassWireBlock.ATTACHED, true);
        for (int dx = -2; dx <= 2; dx++) {
            sl.setBlock(new BlockPos(cx + dx, y, z + 2), spunWire, Block.UPDATE_ALL);
        }
        BrassTripwireHookBlock.recalculateLine(sl, leftHookPos, sl.getBlockState(leftHookPos));

        // 3. Brass Pressure Plate welcome pad just past the archway
        BlockPos platePos = new BlockPos(cx, y, z + 4);
        sl.setBlock(platePos, ModBlocks.BRASS_PRESSURE_PLATE.get().defaultBlockState(), Block.UPDATE_ALL);

        // 4. Live-Wired Welcome Logic Board on left pedestal (Tripwire / Plate -> String Format -> 3x2 Marquee + Chime)
        BlockPos welcomeBoardPos = new BlockPos(cx - 5, y + 1, z + 4);
        sl.setBlock(welcomeBoardPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity welcomeBoard = placeChipBoard(sl, welcomeBoardPos, AttachFace.FLOOR, Direction.EAST);
        if (welcomeBoard != null) {
            addGate(welcomeBoard, 0, "or", Map.of(), "WelcomeTrig");
            addGate(welcomeBoard, 1, "mux2", Map.of(), "SensorName");
            addModule(welcomeBoard, 2, ChipSlotKind.CONSTANT, "DefaultGuest");
            welcomeBoard.configureConstantSlot(2, List.of(
                    WireValue.ofString("Engineer"),
                    WireValue.ZERO, WireValue.ZERO, WireValue.ZERO
            ), "DefaultGuest");
            addGate(welcomeBoard, 3, "mux2", Map.of(), "ActiveGuest");
            addGate(welcomeBoard, 4, "format", Map.of(
                    "Template", WireValue.ofString("Welcome, {0}!")
            ), "MarqueeFmt");
            addModule(welcomeBoard, 5, ChipSlotKind.ANNUNCIATOR_CHIME, "WelcomeChime");

            // Tripwire OR Pressure Plate triggers greeting & chime
            wire(sl, leftHookPos, 0, "Triggered", welcomeBoardPos, 0, "A");
            wire(sl, platePos, 0, "Pressed", welcomeBoardPos, 0, "B");
            wire(sl, welcomeBoardPos, 0, "Out", welcomeBoardPos, 5, "Trigger");

            // Pick visitor name from whichever sensor triggered (falling back to "Engineer" when idle)
            wire(sl, platePos, 0, "Pressed", welcomeBoardPos, 1, "Sel");
            wire(sl, leftHookPos, 0, "LastName", welcomeBoardPos, 1, "A");
            wire(sl, platePos, 0, "LastName", welcomeBoardPos, 1, "B");

            wire(sl, welcomeBoardPos, 0, "Out", welcomeBoardPos, 3, "Sel");
            wire(sl, welcomeBoardPos, 2, "Out1", welcomeBoardPos, 3, "A");
            wire(sl, welcomeBoardPos, 1, "Out", welcomeBoardPos, 3, "B");

            wire(sl, welcomeBoardPos, 3, "Out", welcomeBoardPos, 4, "A");
            wire(sl, welcomeBoardPos, 4, "Out", marqueeMaster, 0, "In_1");
        }

        // 5. Stocked Starter Tool Chest on left pedestal (Toolgun + Blank Chips T1-T3 + Punchcards + Field Gear)
        BlockPos chestPos = new BlockPos(cx - 5, y + 1, z + 7);
        sl.setBlock(chestPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(chestPos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        if (sl.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
            chest.setItem(0, new ItemStack(ModItems.WIRING_TOOL.get()));
            chest.setItem(1, new ItemStack(ModItems.BLANK_BRASS_CHIP.get(), 64));
            chest.setItem(2, new ItemStack(ModItems.BLANK_ELECTRON_CHIP.get(), 64));
            chest.setItem(3, new ItemStack(ModItems.BLANK_PRECISION_CHIP.get(), 64));
            chest.setItem(4, new ItemStack(ModItems.BRASS_PUNCHCARD.get(), 16));
            chest.setItem(5, new ItemStack(ModItems.HIGH_DENSITY_PUNCHCARD.get(), 16));
            chest.setItem(6, new ItemStack(ModItems.HANDHELD_SIGNAL_RADIO.get()));
            chest.setItem(7, new ItemStack(ModItems.BRASS_LASER_DESIGNATOR.get()));
            chest.setItem(8, new ItemStack(ModItems.BRASS_SPECTRUM_ANALYZER.get()));
            chest.setItem(9, new ItemStack(ModItems.AVIATOR_MONOCLE.get()));
            chest.setItem(10, new ItemStack(ModItems.CLOCKWORK_DRONE.get()));
        }

        // 6. Tour Guide Clockwork Drone Dock on right pedestal + live Wireless Receiver linked to Aisle 7 Brain Room!
        cleanExistingEntitiesInBox(sl, new AABB(cx + 2, y, z + 1, cx + 8, y + 6, z + 9),
                e -> e.getType() == com.exotria.createbrasswire.registry.ModEntities.CLOCKWORK_DRONE.get());
        BlockPos dockPos = new BlockPos(cx + 5, y + 1, z + 4);
        sl.setBlock(dockPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(dockPos, ModBlocks.BRASS_DRONE_DOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        if (sl.getBlockEntity(dockPos) instanceof BrassDroneDockBlockEntity dock) {
            dock.seedShowcaseTourDrone(sl, ShowcaseCatalog.TOUR_DRONE_KEY, ShowcaseCatalog.TOUR_DRONE_MARQUEE);
        }

        BlockPos dockLoaderPos = new BlockPos(cx + 6, y + 1, z + 6);
        placeOnPedestal(sl, dockLoaderPos.below(), ModBlocks.WIRE_CHUNKLOADER.get());

        BlockPos rxBoardPos = new BlockPos(cx + 5, y + 1, z + 6);
        sl.setBlock(rxBoardPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity rxBoard = placeChipBoard(sl, rxBoardPos, AttachFace.FLOOR, Direction.WEST);
        if (rxBoard != null) {
            addModule(rxBoard, 0, ChipSlotKind.CONSTANT, "TourRadioCfg");
            rxBoard.configureConstantSlot(0, List.of(
                    WireValue.ofString(ShowcaseCatalog.TOUR_BRAIN_WIRELESS_KEY),
                    WireValue.ofNumber(128.0),
                    WireValue.ofNumber(1.0),
                    WireValue.ofNumber(2.0)
            ), "TourRadioCfg");
            addModule(rxBoard, 1, ChipSlotKind.WIRELESS_TRANSCEIVER, "RxTarget");
            addModule(rxBoard, 2, ChipSlotKind.WIRELESS_TRANSCEIVER, "RxText");
            addModule(rxBoard, 3, ChipSlotKind.WIRELESS_TRANSCEIVER, "RxFace");

            // Keep Entrance Dock chunk loaded so Aisle 7 <-> Entrance radio link stays live at any renderDistance
            wire(sl, rxBoardPos, 0, "Out3", dockLoaderPos, 0, "Enable");
            wire(sl, rxBoardPos, 0, "Out3", dockLoaderPos, 0, "Radius");

            // Channel 0: TargetPos, Channel 1: DisplayText, Channel 2: FacePos
            wire(sl, rxBoardPos, 0, "Out1", rxBoardPos, 1, "Key");
            wire(sl, rxBoardPos, 0, "Out2", rxBoardPos, 1, "Range");
            wire(sl, rxBoardPos, 1, "Rx", dockPos, 0, "TargetPos");

            wire(sl, rxBoardPos, 0, "Out1", rxBoardPos, 2, "Key");
            wire(sl, rxBoardPos, 0, "Out2", rxBoardPos, 2, "Range");
            wire(sl, rxBoardPos, 0, "Out3", rxBoardPos, 2, "Channel");
            wire(sl, rxBoardPos, 2, "Rx", dockPos, 0, "DisplayText");

            wire(sl, rxBoardPos, 0, "Out1", rxBoardPos, 3, "Key");
            wire(sl, rxBoardPos, 0, "Out2", rxBoardPos, 3, "Range");
            wire(sl, rxBoardPos, 0, "Out4", rxBoardPos, 3, "Channel");
            wire(sl, rxBoardPos, 3, "Rx", dockPos, 0, "FacePos");
        }

        // 7. Glowing Waxed Archway Placards & Museum Visitor Guide Lectern
        placeWallPlacard(sl, new BlockPos(cx - 4, y + 2, z + 2), Direction.NORTH,
                "CREATE: BRASSWIRE", "WIRE CONVENTION", "Walk Thru Arch /", "Step on Plate!");
        placeWallPlacard(sl, new BlockPos(cx + 4, y + 2, z + 2), Direction.NORTH,
                "TOUR GUIDE DRONE", "100% Wired!", "See Brain Room", "in Aisle 7 ->");
        placeGuideLectern(sl, new BlockPos(cx - 4, y, z + 5), Direction.EAST,
                "Wire Convention Guide",
                List.of(
                        "Welcome to the\nWire Convention!\n\nEvery booth here is\nbuilt with real,\nsurvival-craftable\nCreate: Brasswire\nblocks & live wires.",
                        "Aisle 1: 3x3 Chips\nAisle 2: Media & Bus\nAisle 3: Screens\nAisle 4: Kinetics &\n  Hull Auto-Repair\nAisle 5: Frank!\nAisle 6: Cockpit &\n  Resonance Lore\nAisle 7: Drone Brain",
                        "Starter Chest nearby\nholds a Brass Toolgun,\nT1-T3 Blank Chips,\nPunchcards, Radio &\nAviator Monocle.\n\nNoisy booths start\nparked behind clear\nDEMO buttons!",
                        "Don't miss Aisle 7!\nThe Tour Guide Drone\nhas NO fake AI:\nswap its 4 Punchcards\nin the Carousel to\ntransform it live on\ncamera!"
                ));
    }

    private static void placeOnPedestal(ServerLevel sl, BlockPos pos, Block exhibit) {
        sl.setBlock(pos, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(pos.above(), exhibit.defaultBlockState(), Block.UPDATE_ALL);
    }

    // ---- Aisle 1: 3x3 Chip Gallery & Live Logic Lab ----

    private static void buildAisle1Chips(ServerLevel sl, int cx, int y, int z) {
        // Left Interactive Booth: Micro-Slider + Toggle Button + Multiply -> Digits, Dial, Bargraph, Lamp + RGB Lamp
        BlockPos consolePos = new BlockPos(cx - 5, y + 1, z + 4);
        sl.setBlock(consolePos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity board = placeChipBoard(sl, consolePos, AttachFace.FLOOR, Direction.EAST);
        BlockPos rgbLampPos = new BlockPos(cx - 5, y + 1, z + 2);
        placeOnPedestal(sl, rgbLampPos.below(), ModBlocks.WIRE_RGB_LAMP.get());

        List<BlockPos> screenTiles = List.of(
                new BlockPos(cx - 6, y + 2, z + 5),
                new BlockPos(cx - 6, y + 2, z + 6),
                new BlockPos(cx - 6, y + 3, z + 5),
                new BlockPos(cx - 6, y + 3, z + 6)
        );
        BlockPos screenMaster = placeSpannedWallScreen(
                sl, screenTiles, Direction.EAST,
                ScreenMode.QUAD_TELEMETRY, PhosphorTheme.GREEN,
                "AISLE 1: CHIPS & GATES",
                List.of("Slider", "Toggle", "Scaled", "Lamp")
        );

        if (board != null) {
            addModule(board, 0, ChipSlotKind.MICRO_SLIDER, "Dimmer");
            addModule(board, 1, ChipSlotKind.BUTTON, "LampBtn");
            board.configureButtonSlot(1, true, 10, 1.0, 0.0, 0x34D399, "LampBtn");
            addGate(board, 2, "multiply", Map.of("B", WireValue.ofNumber(15.0)), "Scale15");
            addModule(board, 3, ChipSlotKind.MINI_DIGITS, "Digits");
            addModule(board, 4, ChipSlotKind.MICRO_DIAL, "Dial");
            addModule(board, 5, ChipSlotKind.MICRO_BARGRAPH, "Bars");
            addModule(board, 6, ChipSlotKind.ANNUNCIATOR_LAMP, "Status");

            wire(sl, consolePos, 0, "Out", consolePos, 2, "A");
            wire(sl, consolePos, 0, "Out", consolePos, 3, "Value");
            wire(sl, consolePos, 2, "Out", consolePos, 4, "Value");
            wire(sl, consolePos, 2, "Out", consolePos, 5, "Value");
            wire(sl, consolePos, 1, "Out", consolePos, 1, "Lamp");
            wire(sl, consolePos, 1, "Out", consolePos, 6, "Active");

            wire(sl, consolePos, 1, "Out", rgbLampPos, 0, "Active");
            wire(sl, consolePos, 2, "Out", rgbLampPos, 0, "Light");

            wire(sl, consolePos, 0, "Out", screenMaster, 0, "In_1");
            wire(sl, consolePos, 1, "Out", screenMaster, 0, "In_2");
            wire(sl, consolePos, 2, "Out", screenMaster, 0, "In_3");
            wire(sl, consolePos, 6, "Lit", screenMaster, 0, "In_4");
        }

        // Complete Aisle 1 3x3 ChipCatalog Specimen Gallery Wall (16 boards = 144 chip slots!)
        List<BlockPos> specimenWall = new ArrayList<>(16);
        for (int dz = 2; dz <= 9; dz++) {
            specimenWall.add(new BlockPos(cx + 6, y + 1, z + dz));
            specimenWall.add(new BlockPos(cx + 6, y + 2, z + dz));
        }
        placeChipSpecimenWall(sl, AisleId.AISLE_1_CHIPS, specimenWall, Direction.WEST);

        placeWallPlacard(sl, new BlockPos(cx - 5, y + 1, z + 1), Direction.NORTH,
                "AISLE 1", "3x3 Chip Lab", "Drag Slider /", "Click Button!");
        placeWallPlacard(sl, new BlockPos(cx + 5, y + 1, z + 1), Direction.NORTH,
                "CHIP GALLERY", "All T1-T3 Gates", "& Micro-Modules", "0 Idle TPS");
    }

    // ---- Aisle 2: Sequencing, Physical Media & Optical Bus ----

    private static void buildAisle2Media(ServerLevel sl, int cx, int y, int z) {
        // Left Booth: Phonograph (parked), Card Deck (pre-loaded), Carousel (3 cards), Precision Etcher (parked)
        BlockPos phonoPos = new BlockPos(cx - 5, y + 1, z + 3);
        placeExhibitOnPedestalFacing(sl, phonoPos.below(), ModBlocks.BRASS_PHONOGRAPH.get(), Direction.EAST);

        BlockPos deckPos = new BlockPos(cx - 5, y + 1, z + 5);
        placeExhibitOnPedestalFacing(sl, deckPos.below(), ModBlocks.BRASS_CARD_DECK.get(), Direction.EAST);
        if (sl.getBlockEntity(deckPos) instanceof BrassCardDeckBlockEntity deck) {
            ItemStack demoCard = new ItemStack(ModItems.BRASS_PUNCHCARD.get());
            BrassPunchcardItem.setCardData(demoCard, PunchcardData.punched(
                    "Aisle 2 Demo Card", 0xD9A441,
                    List.of(
                            WireValue.ofNumber(42.0),
                            WireValue.ofString("BRASS MEDIA"),
                            WireValue.ofVector(1.0, 2.0, 3.0),
                            WireValue.ofNumber(1.0)
                    )
            ));
            deck.getItemHandler().insertItem(0, demoCard, false);
        }

        BlockPos carouselPos = new BlockPos(cx - 5, y + 1, z + 8);
        placeExhibitOnPedestalFacing(sl, carouselPos.below(), ModBlocks.BRASS_PUNCHCARD_CAROUSEL.get(), Direction.EAST);
        if (sl.getBlockEntity(carouselPos) instanceof BrassPunchcardCarouselBlockEntity carousel) {
            String[] names = {"Preset Alpha", "Preset Beta", "Preset Gamma"};
            int[] colors = {0xF59E0B, 0x10B981, 0x38BDF8};
            for (int i = 0; i < 3; i++) {
                ItemStack card = new ItemStack(ModItems.BRASS_PUNCHCARD.get());
                BrassPunchcardItem.setCardData(card, PunchcardData.punched(
                        names[i], colors[i],
                        List.of(WireValue.ofNumber((i + 1) * 10.0), WireValue.ofString(names[i]))
                ));
                carousel.getItemHandler().insertItem(i, card, false);
            }
        }

        BlockPos etcherPos = new BlockPos(cx - 5, y + 1, z + 11);
        placeExhibitOnPedestalFacing(sl, etcherPos.below(), ModBlocks.PRECISION_ETCHER.get(), Direction.EAST);

        // Demo Control Board (keeps Phonograph & Etcher parked silently until toggled!)
        BlockPos ctrlPos = new BlockPos(cx - 4, y + 1, z + 6);
        sl.setBlock(ctrlPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity ctrl = placeChipBoard(sl, ctrlPos, AttachFace.FLOOR, Direction.EAST);
        if (ctrl != null) {
            addModule(ctrl, 0, ChipSlotKind.BUTTON, "DEMO: PHONO");
            ctrl.configureButtonSlot(0, true, 10, 1.0, 0.0, 0xF59E0B, "DEMO: PHONO");
            addModule(ctrl, 1, ChipSlotKind.BUTTON, "NEXT CARD");
            ctrl.configureButtonSlot(1, false, 6, 1.0, 0.0, 0x38BDF8, "NEXT CARD");
            addModule(ctrl, 2, ChipSlotKind.BUTTON, "DEMO: ETCH");
            ctrl.configureButtonSlot(2, true, 10, 1.0, 0.0, 0x34D399, "DEMO: ETCH");
            addModule(ctrl, 3, ChipSlotKind.CONSTANT, "BusCfgL");
            ctrl.configureConstantSlot(3, List.of(
                    WireValue.ofString("AISLE2-BUS"),
                    WireValue.ZERO, WireValue.ZERO, WireValue.ZERO
            ), "BusCfgL");

            wire(sl, ctrlPos, 0, "Out", phonoPos, 0, "Play");
            wire(sl, ctrlPos, 0, "Out", ctrlPos, 0, "Lamp");
            wire(sl, ctrlPos, 1, "Out", carouselPos, 0, "Next");
            wire(sl, ctrlPos, 2, "Out", etcherPos, 0, "Enable");
            wire(sl, ctrlPos, 2, "Out", ctrlPos, 2, "Lamp");
        }

        // Right Booth: Live Paired Optical Brass Conduit Bus + Spanned 2x2 Media Board
        BlockPos busLeftPos = new BlockPos(cx - 4, y + 1, z + 4);
        BlockPos busRightPos = new BlockPos(cx + 4, y + 1, z + 4);
        placeExhibitOnPedestalFacing(sl, busLeftPos.below(), ModBlocks.OPTICAL_BRASS_CONDUIT.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, busRightPos.below(), ModBlocks.OPTICAL_BRASS_CONDUIT.get(), Direction.WEST);

        BlockPos rxCfgPos = new BlockPos(cx + 4, y + 1, z + 6);
        sl.setBlock(rxCfgPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity rxCfg = placeChipBoard(sl, rxCfgPos, AttachFace.FLOOR, Direction.WEST);
        if (rxCfg != null) {
            addModule(rxCfg, 4, ChipSlotKind.CONSTANT, "BusCfgR");
            rxCfg.configureConstantSlot(4, List.of(
                    WireValue.ofString("AISLE2-BUS"),
                    WireValue.ZERO, WireValue.ZERO, WireValue.ZERO
            ), "BusCfgR");
            wire(sl, rxCfgPos, 4, "Out1", busRightPos, 0, "BusId");
        }
        if (ctrl != null) {
            wire(sl, ctrlPos, 3, "Out1", busLeftPos, 0, "BusId");
        }
        wire(sl, deckPos, 0, "Out_1", busLeftPos, 0, "Tx_1");

        List<BlockPos> mediaScreenTiles = List.of(
                new BlockPos(cx + 6, y + 2, z + 5),
                new BlockPos(cx + 6, y + 2, z + 6),
                new BlockPos(cx + 6, y + 3, z + 5),
                new BlockPos(cx + 6, y + 3, z + 6)
        );
        BlockPos mediaScreenMaster = placeSpannedWallScreen(
                sl, mediaScreenTiles, Direction.WEST,
                ScreenMode.QUAD_TELEMETRY, PhosphorTheme.AMBER,
                "AISLE 2: MEDIA & BUS",
                List.of("Deck Card", "Carousel #", "Bus Peers", "Bus Rx_1")
        );
        wire(sl, deckPos, 0, "CardName", mediaScreenMaster, 0, "In_1");
        wire(sl, carouselPos, 0, "ActiveIndex", mediaScreenMaster, 0, "In_2");
        wire(sl, busRightPos, 0, "LinkedPeers", mediaScreenMaster, 0, "In_3");
        wire(sl, busRightPos, 0, "Rx_1", mediaScreenMaster, 0, "In_4");

        // Aisle 2 ChipCatalog specimen board (cam_sequencer, brass_ic, memory_bank)
        placeChipSpecimenWall(sl, AisleId.AISLE_2_MEDIA, List.of(
                new BlockPos(cx + 6, y + 1, z + 9),
                new BlockPos(cx + 6, y + 1, z + 10)
        ), Direction.WEST);

        placeWallPlacard(sl, new BlockPos(cx - 5, y + 1, z + 1), Direction.NORTH,
                "AISLE 2", "Punchcards,", "Phonograph &", "Etcher (DEMO)");
        placeWallPlacard(sl, new BlockPos(cx + 5, y + 1, z + 1), Direction.NORTH,
                "OPTICAL BUS", "Shared BusId:", "AISLE2-BUS", "0-Wire Span!");
    }

    // ---- Aisle 3: Screens, Touchscreens, Oscilloscope, Holo & Cameras ----

    private static void buildAisle3Screens(ServerLevel sl, int cx, int y, int z) {
        // Left Booth: Spanned 3x2 Wire Touchscreen -> RGB Lamp + 2x2 Live Oscilloscope WireScreen
        List<BlockPos> tsTiles = new ArrayList<>(6);
        for (int dy = 1; dy <= 2; dy++) {
            for (int dz = 2; dz <= 4; dz++) {
                tsTiles.add(new BlockPos(cx - 5, y + dy, z + dz));
            }
        }
        BlockPos tsMaster = placeSpannedWallTouchscreen(sl, tsTiles, Direction.EAST);
        BlockPos tsLampPos = new BlockPos(cx - 4, y + 1, z + 5);
        placeOnPedestal(sl, tsLampPos.below(), ModBlocks.WIRE_RGB_LAMP.get());
        wire(sl, tsMaster, 0, "Touched", tsLampPos, 0, "Active");

        List<BlockPos> scopeTiles = List.of(
                new BlockPos(cx - 5, y + 1, z + 8),
                new BlockPos(cx - 5, y + 1, z + 9),
                new BlockPos(cx - 5, y + 2, z + 8),
                new BlockPos(cx - 5, y + 2, z + 9)
        );
        BlockPos scopeMaster = placeSpannedWallScreen(
                sl, scopeTiles, Direction.EAST,
                ScreenMode.OSCILLOSCOPE, PhosphorTheme.GREEN,
                "AISLE 3: LIVE SCOPE",
                List.of("Sine Wave", "", "", "")
        );
        BlockPos wavePos = new BlockPos(cx - 4, y + 1, z + 7);
        sl.setBlock(wavePos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity waveBoard = placeChipBoard(sl, wavePos, AttachFace.FLOOR, Direction.EAST);
        if (waveBoard != null) {
            addGate(waveBoard, 4, "wave_generator", Map.of(
                    "Mode", WireValue.ofNumber(0.0),
                    "Frequency", WireValue.ofNumber(0.4),
                    "Amplitude", WireValue.ofNumber(10.0),
                    "Run", WireValue.ofNumber(1.0)
            ), "ScopeWave");
            wire(sl, wavePos, 4, "Out", scopeMaster, 0, "In_1");
        }

        // Right Booth: Live Holo-Projector, Wire Camera, HUD Transmitter + Aisle 3 Specimen Boards
        BlockPos holoPos = new BlockPos(cx + 5, y + 1, z + 3);
        placeExhibitOnPedestalFacing(sl, holoPos.below(), ModBlocks.HOLO_PROJECTOR.get(), Direction.WEST);
        BlockPos camPos = new BlockPos(cx + 5, y + 1, z + 6);
        placeExhibitOnPedestalFacing(sl, camPos.below(), ModBlocks.WIRE_CAMERA.get(), Direction.WEST);
        BlockPos hudPos = new BlockPos(cx + 5, y + 1, z + 8);
        placeExhibitOnPedestalFacing(sl, hudPos.below(), ModBlocks.HUD_TRANSMITTER.get(), Direction.WEST);

        BlockPos mediaCfgPos = new BlockPos(cx + 4, y + 1, z + 5);
        sl.setBlock(mediaCfgPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity mediaCfg = placeChipBoard(sl, mediaCfgPos, AttachFace.FLOOR, Direction.WEST);
        if (mediaCfg != null) {
            addModule(mediaCfg, 0, ChipSlotKind.CONSTANT, "HoloCfg");
            mediaCfg.configureConstantSlot(0, List.of(
                    WireValue.ofString("BRASSWIRE 3D HOLO"),
                    WireValue.ofNumber(0x22D3EE),
                    WireValue.ofNumber(1.2),
                    WireValue.ofNumber(1.0)
            ), "HoloCfg");
            addModule(mediaCfg, 1, ChipSlotKind.CONSTANT, "HudCfg");
            mediaCfg.configureConstantSlot(1, List.of(
                    WireValue.ofString("WIRE CONVENTION"),
                    WireValue.ofString("Aisle 3: Monocle HUD"),
                    WireValue.ofString("Wear Aviator Monocle"),
                    WireValue.ofString("SHOWCASE")
            ), "HudCfg");

            wire(sl, mediaCfgPos, 0, "Out1", holoPos, 0, "Text");
            wire(sl, mediaCfgPos, 0, "Out2", holoPos, 0, "Color");
            wire(sl, mediaCfgPos, 0, "Out3", holoPos, 0, "Scale");
            wire(sl, mediaCfgPos, 0, "Out4", holoPos, 0, "Active");

            wire(sl, mediaCfgPos, 1, "Out1", hudPos, 0, "Title");
            wire(sl, mediaCfgPos, 1, "Out2", hudPos, 0, "Line1");
            wire(sl, mediaCfgPos, 1, "Out3", hudPos, 0, "Line2");
            wire(sl, mediaCfgPos, 1, "Out4", hudPos, 0, "Key");
            wire(sl, mediaCfgPos, 0, "Out4", hudPos, 0, "Enable");
        }

        placeChipSpecimenWall(sl, AisleId.AISLE_3_SCREENS, List.of(
                new BlockPos(cx + 6, y + 1, z + 10),
                new BlockPos(cx + 6, y + 1, z + 11)
        ), Direction.WEST);

        placeWallPlacard(sl, new BlockPos(cx - 5, y + 1, z + 1), Direction.NORTH,
                "AISLE 3", "3x2 Touchscreen", "& Live Scope", "Tap the Glass!");
        placeWallPlacard(sl, new BlockPos(cx + 5, y + 1, z + 1), Direction.NORTH,
                "HOLO & HUD", "3D Projector,", "Wire Camera &", "Monocle HUD");
    }

    // ---- Aisle 4: Create Kinetics, Bridges, Logistics, Dynamo & Survival Hull Auto-Repair ----

    private static void buildAisle4Kinetics(ServerLevel sl, int cx, int y, int z) {
        // Left Booth: Create Kinetic & Logistics Bridges + Stocked Supply Chest
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 5, y, z + 2), ModBlocks.WIRED_SPEED_REGULATOR.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 5, y, z + 4), ModBlocks.WIRED_STEPPER.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 5, y, z + 6), ModBlocks.PRECISION_SERVO.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 5, y, z + 8), ModBlocks.WIRED_LINEAR_CONTROLLER.get(), Direction.EAST);

        placeWallWireBlock(sl, new BlockPos(cx - 6, y + 1, z + 3), ModBlocks.WIRE_DISPLAY_TARGET.get(), Direction.EAST);
        placeWallWireBlock(sl, new BlockPos(cx - 6, y + 1, z + 5), ModBlocks.WIRE_DISPLAY_SOURCE.get(), Direction.EAST);
        placeWallWireBlock(sl, new BlockPos(cx - 6, y + 1, z + 7), ModBlocks.WIRE_REDSTONE_LINK.get(), Direction.EAST);
        placeWallWireBlock(sl, new BlockPos(cx - 6, y + 1, z + 9), ModBlocks.WIRE_LOGISTICS_BRIDGE.get(), Direction.EAST);

        BlockPos stockChestPos = new BlockPos(cx - 5, y + 1, z + 10);
        sl.setBlock(stockChestPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(stockChestPos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        if (sl.getBlockEntity(stockChestPos) instanceof ChestBlockEntity chest) {
            chest.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
            chest.setItem(1, new ItemStack(Items.IRON_INGOT, 32));
        }
        BlockPos stockLinkPos = new BlockPos(cx - 5, y + 1, z + 11);
        placeExhibitOnPedestalFacing(sl, stockLinkPos.below(), ModBlocks.NETWORK_STOCK_LINK.get(), Direction.EAST);

        // Right Booth: Harmonic Dynamo, Resonant Blocks, Lightning Harvester, Mortar/Recall & Hull Auto-Repair Arm!
        BlockPos dynamoPos = new BlockPos(cx + 5, y + 1, z + 2);
        placeExhibitOnPedestalFacing(sl, dynamoPos.below(), ModBlocks.HARMONIC_DYNAMO.get(), Direction.WEST);
        placeOnPedestal(sl, new BlockPos(cx + 7, y, z + 2), ModBlocks.RESONANT_CRYSTAL_CLUSTER.get());
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 4), ModBlocks.RESONANT_MILL.get(), Direction.WEST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 6), ModBlocks.RESONANT_CALIBRATOR.get(), Direction.WEST);
        BlockPos harvesterPos = new BlockPos(cx + 5, y + 1, z + 4);
        placeExhibitOnPedestalFacing(sl, harvesterPos.below(), ModBlocks.LIGHTNING_HARVESTER.get(), Direction.WEST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 8), ModBlocks.BRASS_LAUNCH_MORTAR.get(), Direction.WEST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 10), ModBlocks.BRASS_RECALL_POD.get(), Direction.WEST);

        // Survival Hull Auto-Repair Demo Rig: Supply Chest + Wired Articulated Arm (Mode=1) + Breach Detector
        BlockPos armPos = new BlockPos(cx + 5, y + 1, z + 7);
        placeOnPedestal(sl, armPos.below(), ModBlocks.WIRED_ARTICULATED_ARM.get());
        BlockPos armSupplyPos = new BlockPos(cx + 5, y + 1, z + 8);
        sl.setBlock(armSupplyPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(armSupplyPos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST), Block.UPDATE_ALL);
        if (sl.getBlockEntity(armSupplyPos) instanceof ChestBlockEntity armChest) {
            armChest.setItem(0, new ItemStack(Items.POLISHED_ANDESITE, 64));
        }

        BlockPos armCtrlPos = new BlockPos(cx + 4, y + 1, z + 7);
        sl.setBlock(armCtrlPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity armCtrl = placeChipBoard(sl, armCtrlPos, AttachFace.FLOOR, Direction.WEST);
        if (armCtrl != null) {
            addModule(armCtrl, 0, ChipSlotKind.BUTTON, "DEMO: ARM");
            armCtrl.configureButtonSlot(0, true, 10, 1.0, 0.0, 0xF59E0B, "DEMO: ARM");
            addModule(armCtrl, 1, ChipSlotKind.BREACH_DETECTOR, "HullBreach");
            addModule(armCtrl, 2, ChipSlotKind.CONSTANT, "ArmCfg");
            armCtrl.configureConstantSlot(2, List.of(
                    WireValue.ofNumber(1.0),                 // Mode = 1 (BLOCK container-to-block repair!)
                    WireValue.ofVector(0.0, 0.0, 1.0),       // Supply chest offset
                    WireValue.ofVector(0.0, 1.5, 0.0),       // Home parked offset
                    WireValue.ZERO
            ), "ArmCfg");
            addGate(armCtrl, 3, "mux2", Map.of(), "ArmTarget");

            wire(sl, armCtrlPos, 0, "Out", armCtrlPos, 0, "Lamp");
            wire(sl, armCtrlPos, 0, "Out", armCtrlPos, 3, "Sel");
            wire(sl, armCtrlPos, 2, "Out3", armCtrlPos, 3, "A");
            wire(sl, armCtrlPos, 2, "Out2", armCtrlPos, 3, "B");
            wire(sl, armCtrlPos, 2, "Out1", armPos, 0, "Mode");
            wire(sl, armCtrlPos, 3, "Out", armPos, 0, "TargetPos");
            wire(sl, armCtrlPos, 0, "Out", armPos, 0, "Grip");
        }

        List<BlockPos> kinScreenTiles = List.of(
                new BlockPos(cx + 6, y + 2, z + 5),
                new BlockPos(cx + 6, y + 2, z + 6),
                new BlockPos(cx + 6, y + 3, z + 5),
                new BlockPos(cx + 6, y + 3, z + 6)
        );
        BlockPos kinScreenMaster = placeSpannedWallScreen(
                sl, kinScreenTiles, Direction.WEST,
                ScreenMode.QUAD_TELEMETRY, PhosphorTheme.AMBER,
                "AISLE 4: KINETICS & ARM",
                List.of("Dynamo", "Stock Items", "Storm Chg", "Arm Held")
        );
        wire(sl, dynamoPos, 0, "FieldStrength", kinScreenMaster, 0, "In_1");
        wire(sl, stockLinkPos, 0, "TotalItems", kinScreenMaster, 0, "In_2");
        wire(sl, harvesterPos, 0, "Charge", kinScreenMaster, 0, "In_3");
        wire(sl, armPos, 0, "HeldItem", kinScreenMaster, 0, "In_4");

        placeChipSpecimenWall(sl, AisleId.AISLE_4_KINETICS, List.of(
                new BlockPos(cx + 6, y + 1, z + 11),
                new BlockPos(cx + 6, y + 1, z + 12)
        ), Direction.WEST);

        placeWallPlacard(sl, new BlockPos(cx - 5, y + 1, z + 1), Direction.NORTH,
                "AISLE 4", "Create Bridges", "& Stock Link", "Speed/Servo/Lin");
        placeWallPlacard(sl, new BlockPos(cx + 5, y + 1, z + 1), Direction.NORTH,
                "AUTO-REPAIR RIG", "Breach FIFO +", "Arm Mode=1 +", "Supply Chest");
    }

    // ---- Centerpiece 2: Aisle 5 "Frank the Volunteer" Glass Shuttle, Demo Switch & Quaternion Gimbal ----

    private static void buildFrankBooth(ServerLevel sl, int cx, int y, int z) {
        int railX = cx + 5;
        cleanExistingEntitiesInBox(sl, new AABB(railX - 2, y - 1, z, railX + 3, y + 5, z + 14),
                e -> e instanceof AbstractMinecart || (e instanceof Zombie zmb && zmb.hasCustomName()));

        // End bumpers at dz=1 and dz=11 keep Frank's shuttle cart safely bounded on the 9-tile track
        sl.setBlock(new BlockPos(railX, y, z + 1), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(new BlockPos(railX, y, z + 11), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);

        List<BlockPos> railPositions = new ArrayList<>(9);
        for (int dz = 2; dz <= 10; dz++) {
            BlockPos rp = new BlockPos(railX, y, z + dz);
            sl.setBlock(rp.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
            sl.setBlock(rp, ModBlocks.WIRED_BRASS_RAIL.get().defaultBlockState(), Block.UPDATE_ALL);
            // 1-block waist-height Tinted Glass barrier lets players & the y+1.5 Gimbal Ranger laser see Frank clearly!
            sl.setBlock(new BlockPos(railX - 1, y, z + dz), Blocks.TINTED_GLASS.defaultBlockState(), Block.UPDATE_ALL);
            railPositions.add(rp);
        }
        BlockPos centerRailPos = new BlockPos(railX, y, z + 6);

        // Spawn "Frank the Volunteer" — helmeted, sun-safe, persistent, invulnerable Zombie in a Minecart!
        Minecart cart = new Minecart(sl, centerRailPos.getX() + 0.5, centerRailPos.getY() + 0.06, centerRailPos.getZ() + 0.5);
        sl.addFreshEntity(cart);
        Zombie frank = EntityType.ZOMBIE.create(sl);
        if (frank != null) {
            frank.moveTo(centerRailPos.getX() + 0.5, centerRailPos.getY() + 0.1, centerRailPos.getZ() + 0.5, -90.0f, 0.0f);
            frank.setCustomName(Component.literal(ShowcaseCatalog.FRANK_DISPLAY_NAME));
            frank.setCustomNameVisible(true);
            frank.setPersistenceRequired();
            frank.setInvulnerable(true);
            frank.setSilent(true); // Recording-ready 60+ FPS audio hygiene!
            frank.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            frank.setDropChance(EquipmentSlot.HEAD, 0.0f);
            sl.addFreshEntity(frank);
            frank.startRiding(cart, true);
        }

        // "PRESS TO DEMO" Shuttle Switch Pedestal (starts OFF: Hold=1, WaveGenerator Run=0 -> 0 idle TPS!)
        BlockPos shuttleCtrlPos = new BlockPos(cx + 3, y + 1, z + 3);
        sl.setBlock(shuttleCtrlPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity shuttleCtrl = placeChipBoard(sl, shuttleCtrlPos, AttachFace.FLOOR, Direction.WEST);
        if (shuttleCtrl != null) {
            addModule(shuttleCtrl, 0, ChipSlotKind.BUTTON, "DEMO: FRANK");
            shuttleCtrl.configureButtonSlot(0, true, 10, 1.0, 0.0, 0x10B981, "DEMO: FRANK");
            addGate(shuttleCtrl, 1, "not", Map.of(), "ParkHold");
            addGate(shuttleCtrl, 2, "wave_generator", Map.of(
                    "Mode", WireValue.ofNumber(0.0),
                    "Frequency", WireValue.ofNumber(0.18),
                    "Amplitude", WireValue.ofNumber(0.45)
            ), "ShuttleOsc");
            addGate(shuttleCtrl, 3, "multiply", Map.of(), "GatedThrottle");

            wire(sl, shuttleCtrlPos, 0, "Out", shuttleCtrlPos, 0, "Lamp");
            wire(sl, shuttleCtrlPos, 0, "Out", shuttleCtrlPos, 1, "A");
            wire(sl, shuttleCtrlPos, 0, "Out", shuttleCtrlPos, 2, "Run");
            wire(sl, shuttleCtrlPos, 0, "Out", shuttleCtrlPos, 3, "A");
            wire(sl, shuttleCtrlPos, 2, "Out", shuttleCtrlPos, 3, "B");

            wire(sl, shuttleCtrlPos, 1, "Out", centerRailPos, 0, "Hold");
            for (BlockPos rp : railPositions) {
                wire(sl, shuttleCtrlPos, 3, "Out", rp, 0, "Throttle");
            }
        }

        // Quaternion-Driven Brass Gimbal Aimer + Socketed Ranger + Laser 2.0 tracking Frank across the boulevard!
        BlockPos gimbalPos = new BlockPos(cx - 4, y + 1, z + 6);
        sl.setBlock(gimbalPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(gimbalPos, ModBlocks.BRASS_GIMBAL_AIMER.get().defaultBlockState()
                .setValue(BrassGimbalAimerBlock.FACING, Direction.UP), Block.UPDATE_ALL);
        if (sl.getBlockEntity(gimbalPos) instanceof BrassGimbalAimerBlockEntity gimbal) {
            gimbal.socketPayload(new ItemStack(ModItems.BRASS_RANGER.get()));
        }

        // Shipyard Nozzle companion exhibit on adjacent pedestal (parked)
        placeOnPedestal(sl, new BlockPos(cx - 4, y, z + 10), ModBlocks.WIRED_SHIPYARD_NOZZLE.get());

        // Quaternion & Frame-Transform Tracking Board beside Gimbal
        BlockPos aimBoardPos = new BlockPos(cx - 4, y + 1, z + 4);
        sl.setBlock(aimBoardPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity aimBoard = placeChipBoard(sl, aimBoardPos, AttachFace.FLOOR, Direction.EAST);
        if (aimBoard != null) {
            addModule(aimBoard, 0, ChipSlotKind.CONSTANT, "RadarCfg");
            aimBoard.configureConstantSlot(0, List.of(
                    WireValue.ofNumber(0.0),    // Category 0 = HOSTILES (tracks Frank!)
                    WireValue.ofNumber(12.0),   // 12m radius covers entire 9-block shuttle track
                    WireValue.ofVector(0.0, 0.85, 0.0), // Aim up at Frank's chest/golden helmet above cart
                    WireValue.ofNumber(1.0)     // Quat Slerp T = 1.0
            ), "RadarCfg");
            addModule(aimBoard, 1, ChipSlotKind.ZONE_CENSUS, "FrankScanner");
            addModule(aimBoard, 2, ChipSlotKind.TARGET_INSPECT, "FrankInspect");
            addGate(aimBoard, 3, "vec_add", Map.of(), "ChestAimPt");
            addGate(aimBoard, 4, "world_to_local", Map.of(), "ToMountFrame");
            addGate(aimBoard, 5, "vec_scale", Map.of("Scalar", WireValue.ofNumber(-1.0)), "BasisFlip");
            addGate(aimBoard, 6, "vec_to_angles", Map.of(), "MountEuler");
            addGate(aimBoard, 7, "quat_slerp", Map.of("T", WireValue.ofNumber(1.0)), "QuatAim");

            wire(sl, aimBoardPos, 0, "Out1", aimBoardPos, 1, "Category");
            wire(sl, aimBoardPos, 0, "Out2", aimBoardPos, 1, "Radius");
            wire(sl, aimBoardPos, 1, "ClosestTarget", aimBoardPos, 2, "In");

            wire(sl, aimBoardPos, 2, "Position", aimBoardPos, 3, "A");
            wire(sl, aimBoardPos, 0, "Out3", aimBoardPos, 3, "B");

            wire(sl, aimBoardPos, 3, "Out", aimBoardPos, 4, "TargetPos");
            wire(sl, gimbalPos, 0, "WorldOrigin", aimBoardPos, 4, "OriginPos");
            wire(sl, gimbalPos, 0, "MountAngles", aimBoardPos, 4, "Angles");

            wire(sl, aimBoardPos, 4, "Local", aimBoardPos, 5, "Vec");
            wire(sl, aimBoardPos, 5, "Out", aimBoardPos, 6, "In");

            wire(sl, aimBoardPos, 6, "Pitch", aimBoardPos, 7, "PitchB");
            wire(sl, aimBoardPos, 6, "Yaw", aimBoardPos, 7, "YawB");

            wire(sl, aimBoardPos, 7, "Yaw", gimbalPos, 0, "Yaw");
            wire(sl, aimBoardPos, 7, "Pitch", gimbalPos, 0, "Pitch");
        }

        // Live 2x2 Spanned Variable Board displaying Rail CartType/PassengerName + Gimbal Laser Range!
        List<BlockPos> frankScreenTiles = List.of(
                new BlockPos(cx - 6, y + 2, z + 7),
                new BlockPos(cx - 6, y + 2, z + 8),
                new BlockPos(cx - 6, y + 3, z + 7),
                new BlockPos(cx - 6, y + 3, z + 8)
        );
        BlockPos frankScreenMaster = placeSpannedWallScreen(
                sl, frankScreenTiles, Direction.EAST,
                ScreenMode.QUAD_TELEMETRY, PhosphorTheme.CYAN,
                "AISLE 5: FRANK & RANGER",
                List.of("Passenger", "CartType", "Hostile", "Laser (m)")
        );
        wire(sl, centerRailPos, 0, "PassengerName", frankScreenMaster, 0, "In_1");
        wire(sl, centerRailPos, 0, "CartType", frankScreenMaster, 0, "In_2");
        wire(sl, centerRailPos, 0, "IsHostile", frankScreenMaster, 0, "In_3");
        wire(sl, gimbalPos, 0, "Distance", frankScreenMaster, 0, "In_4");

        // Remaining Aisle 5 Sensor, Shipyard, Phase & Propulsion Exhibits
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 7, y, z + 2), ModBlocks.BRASS_RANGER.get(), Direction.EAST);
        placeOnPedestal(sl, new BlockPos(cx - 7, y, z + 4), ModBlocks.WIRE_SCULK_SENSOR.get());
        placeOnPedestal(sl, new BlockPos(cx - 7, y, z + 6), ModBlocks.PHASE_BLOCK.get());
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 7, y, z + 8), ModBlocks.ELECTROMAGNETIC_DOCKING_COUPLER.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 7, y, z + 10), ModBlocks.WIRED_BRASS_WINCH.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 3), ModBlocks.BRASS_LINEAR_THRUSTER.get(), Direction.WEST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 6), ModBlocks.BRASS_VECTOR_THRUSTER.get(), Direction.WEST);
        placeOnPedestal(sl, new BlockPos(cx + 7, y, z + 9), ModBlocks.BRASS_FLYWHEEL_GYRO.get());

        placeWallPlacard(sl, new BlockPos(cx - 5, y + 1, z + 1), Direction.NORTH,
                "AISLE 5", "Quaternion Aim", "Gimbal + Ranger", "Tracks Frank!");
        placeWallPlacard(sl, new BlockPos(cx + 5, y + 1, z + 1), Direction.NORTH,
                "FRANK SHUTTLE", "Wired Brass Rail", "Click DEMO:", "FRANK Button");
        placeGuideLectern(sl, new BlockPos(cx - 4, y, z + 2), Direction.EAST,
                "Aisle 5: Frank & Quats",
                List.of(
                        "Frank the Volunteer\n(helmeted, sun-safe,\nsilent Zombie) rides\na Minecart along a\n9-block Wired Brass\nRail shuttle.\n\nToggle DEMO: FRANK\nto watch him glide!",
                        "Across the boulevard,\na Brass Gimbal Aimer\nwith a socketed\nRanger + Laser 2.0\ntracks Frank live:\n\nZoneCensus ->\nTargetInspect ->\nworld_to_local ->\nquat_slerp -> Gimbal!"
                ));
    }

    // ---- Aisle 6: Cockpit, Stylish Seats, Acoustics, Wireless, Computer & Narrative Resonance ----

    private static void buildAisle6Acoustics(ServerLevel sl, int cx, int y, int z) {
        // Left Booth: All 4 Custom Stylish Seats + Live-Wired Cockpit Controls + Spanned 2x2 Monitor
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 6, y, z + 2), ModBlocks.AVIATOR_CAPTAIN_CHAIR.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 6, y, z + 4), ModBlocks.BUCKET_SEAT.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 6, y, z + 6), ModBlocks.BRASS_CONTAINMENT_POD.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx - 6, y, z + 8), ModBlocks.CLAWFOOT_BATHTUB.get(), Direction.EAST);

        BlockPos throttlePos = new BlockPos(cx - 4, y + 1, z + 3);
        BlockPos sliderPos = new BlockPos(cx - 4, y + 1, z + 5);
        BlockPos cockBtnPos = new BlockPos(cx - 4, y + 1, z + 7);
        placeExhibitOnPedestalFacing(sl, throttlePos.below(), ModBlocks.BRASS_THROTTLE_LEVER.get(), Direction.EAST);
        placeExhibitOnPedestalFacing(sl, sliderPos.below(), ModBlocks.BRASS_PANEL_SLIDER.get(), Direction.EAST);
        placeWallWireBlock(sl, cockBtnPos, ModBlocks.COCKPIT_BUTTON.get(), Direction.EAST);

        List<BlockPos> a6ScreenTiles = List.of(
                new BlockPos(cx - 6, y + 2, z + 10),
                new BlockPos(cx - 6, y + 2, z + 11),
                new BlockPos(cx - 6, y + 3, z + 10),
                new BlockPos(cx - 6, y + 3, z + 11)
        );
        BlockPos a6ScreenMaster = placeSpannedWallScreen(
                sl, a6ScreenTiles, Direction.EAST,
                ScreenMode.QUAD_TELEMETRY, PhosphorTheme.AMBER,
                "AISLE 6: COCKPIT & LORE",
                List.of("Throttle", "Slider", "Button", "Cache Lock")
        );

        // Right Booth: Acoustics (parked behind TEST CHIME), Wireless/Radio, Computer Interface & Resonance Lore
        BlockPos speakerPos = new BlockPos(cx + 5, y + 1, z + 2);
        placeExhibitOnPedestalFacing(sl, speakerPos.below(), ModBlocks.WIRE_SPEAKER.get(), Direction.WEST);
        BlockPos spkBtnPos = new BlockPos(cx + 4, y + 1, z + 2);
        sl.setBlock(spkBtnPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity spkBtn = placeChipBoard(sl, spkBtnPos, AttachFace.FLOOR, Direction.WEST);
        if (spkBtn != null) {
            addModule(spkBtn, 4, ChipSlotKind.BUTTON, "TEST CHIME");
            spkBtn.configureButtonSlot(4, false, 10, 1.0, 0.0, 0x38BDF8, "TEST CHIME");
            wire(sl, spkBtnPos, 4, "Out", speakerPos, 0, "Play");
        }

        placeOnPedestal(sl, new BlockPos(cx + 5, y, z + 4), ModBlocks.INTERDIMENSIONAL_RADIO_RELAY.get());
        placeOnPedestal(sl, new BlockPos(cx + 5, y, z + 6), ModBlocks.MULTIPLEXED_RADIO_MAST.get());
        placeOnPedestal(sl, new BlockPos(cx + 5, y, z + 8), ModBlocks.PERSONAL_TRANSCEIVER.get());
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 5, y, z + 10), ModBlocks.COMPUTER_INTERFACE.get(), Direction.WEST);

        BlockPos cachePos = new BlockPos(cx + 7, y + 1, z + 2);
        placeExhibitOnPedestalFacing(sl, cachePos.below(), ModBlocks.MAKERS_CACHE.get(), Direction.WEST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 4), ModBlocks.HARMONIC_VAULT.get(), Direction.WEST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 6), ModBlocks.RESONANT_DISH.get(), Direction.WEST);
        placeOnPedestal(sl, new BlockPos(cx + 7, y, z + 8), ModBlocks.SEISMIC_THUMPER.get());
        placeOnPedestal(sl, new BlockPos(cx + 7, y, z + 10), ModBlocks.PHASE_STABILIZER.get());

        placeOnPedestal(sl, new BlockPos(cx + 8, y, z + 3), ModBlocks.SCULK_STASIS_JAR.get());
        placeOnPedestal(sl, new BlockPos(cx + 8, y, z + 5), ModBlocks.WARDEN_HEART_JAR.get());
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 8, y, z + 7), ModBlocks.AUTOMATON_HEAD.get(), Direction.WEST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 8, y, z + 9), ModBlocks.REPLICA_AUTOMATON_HEAD.get(), Direction.WEST);

        wire(sl, throttlePos, 0, "Value", a6ScreenMaster, 0, "In_1");
        wire(sl, sliderPos, 0, "Value", a6ScreenMaster, 0, "In_2");
        wire(sl, cockBtnPos, 0, "Out", a6ScreenMaster, 0, "In_3");
        wire(sl, cachePos, 0, "Formula", a6ScreenMaster, 0, "In_4");

        placeChipSpecimenWall(sl, AisleId.AISLE_6_ACOUSTICS, List.of(
                new BlockPos(cx + 6, y + 1, z + 12),
                new BlockPos(cx + 6, y + 2, z + 12)
        ), Direction.WEST);

        placeWallPlacard(sl, new BlockPos(cx - 5, y + 1, z + 1), Direction.NORTH,
                "AISLE 6", "Cockpit & Seats", "Chair / Pod /", "Clawfoot Tub!");
        placeWallPlacard(sl, new BlockPos(cx + 5, y + 1, z + 1), Direction.NORTH,
                "ACOUSTICS/LORE", "Speaker, Radio,", "Computer IF &", "Makers Cache");
    }

    // ---- Centerpiece 3: Aisle 7 Grand Finale — Tour Drone's Live Brain & 4-Card Punchcard Caddy ----

    private static void buildBrainRoom(ServerLevel sl, BlockPos origin, int cx, int y, int z) {
        // 1. Showcase-scoped Wired Chunkloader on left pedestal
        BlockPos loaderPos = new BlockPos(cx - 5, y + 1, z + 4);
        placeOnPedestal(sl, loaderPos.below(), ModBlocks.WIRE_CHUNKLOADER.get());

        // 2. Center Brass Punchcard Carousel PRE-LOADED with all 4 Hot-Swappable Tour Drone Personality Cards!
        BlockPos carouselPos = new BlockPos(cx, y + 1, z + 6);
        placeOnPedestal(sl, carouselPos.below(), ModBlocks.BRASS_PUNCHCARD_CAROUSEL.get());
        List<DronePersonalityCard> personalityCards = ShowcaseCatalog.tourDronePersonalityCards();
        if (sl.getBlockEntity(carouselPos) instanceof BrassPunchcardCarouselBlockEntity carousel) {
            for (int i = 0; i < personalityCards.size(); i++) {
                ItemStack cardStack = new ItemStack(ModItems.BRASS_PUNCHCARD.get());
                BrassPunchcardItem.setCardData(cardStack, personalityCards.get(i).toPunchcardData());
                carousel.getItemHandler().insertItem(i, cardStack, false);
            }
        }

        // Tactile "NEXT PERSONALITY CARD" button pedestal right beside the Carousel
        BlockPos stepBtnBoardPos = new BlockPos(cx - 2, y + 1, z + 6);
        sl.setBlock(stepBtnBoardPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity stepBtnBoard = placeChipBoard(sl, stepBtnBoardPos, AttachFace.FLOOR, Direction.NORTH);
        if (stepBtnBoard != null) {
            addModule(stepBtnBoard, 4, ChipSlotKind.BUTTON, "NEXT CARD");
            stepBtnBoard.configureButtonSlot(4, false, 6, 1.0, 0.0, 0xF59E0B, "NEXT CARD");
            wire(sl, stepBtnBoardPos, 4, "Out", carouselPos, 0, "Next");
        }

        // 3. Brass Card Deck (pre-loaded with Card 1) + Spare Personality Card Caddy Chest on right pedestals
        BlockPos deckPos = new BlockPos(cx + 5, y + 1, z + 4);
        placeOnPedestal(sl, deckPos.below(), ModBlocks.BRASS_CARD_DECK.get());
        if (sl.getBlockEntity(deckPos) instanceof BrassCardDeckBlockEntity deck && !personalityCards.isEmpty()) {
            ItemStack sample = new ItemStack(ModItems.BRASS_PUNCHCARD.get());
            BrassPunchcardItem.setCardData(sample, personalityCards.get(0).toPunchcardData());
            deck.getItemHandler().insertItem(0, sample, false);
        }

        BlockPos caddyChestPos = new BlockPos(cx + 3, y + 1, z + 4);
        sl.setBlock(caddyChestPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(caddyChestPos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH), Block.UPDATE_ALL);
        if (sl.getBlockEntity(caddyChestPos) instanceof ChestBlockEntity chest) {
            int slot = 0;
            for (DronePersonalityCard card : personalityCards) {
                ItemStack st = new ItemStack(ModItems.BRASS_PUNCHCARD.get());
                BrassPunchcardItem.setCardData(st, card.toPunchcardData());
                chest.setItem(slot++, st);
            }
            chest.setItem(slot, new ItemStack(ModItems.BRASS_PUNCHCARD.get(), 16));
        }

        // 4. Giant 3x2 Spanned Telemetry Wall behind the Brain Room (facing NORTH toward the visitor)
        List<BlockPos> brainScreenTiles = new ArrayList<>(6);
        for (int dy = 2; dy <= 3; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                brainScreenTiles.add(new BlockPos(cx + dx, y + dy, z + 11));
            }
        }
        BlockPos brainScreenMaster = placeSpannedWallScreen(
                sl, brainScreenTiles, Direction.NORTH,
                ScreenMode.QUAD_TELEMETRY, PhosphorTheme.AMBER,
                "TOUR DRONE LIVE MAINFRAME",
                List.of("Active Card", "Behavior", "Target Vec3", "Nose Marquee")
        );

        // 5. Room-Scale Live Mainframe 3x3 Boards computing & beaming flight commands over Wireless Transceivers!
        BlockPos boardAPos = new BlockPos(cx - 2, y + 1, z + 9);
        BlockPos boardBPos = new BlockPos(cx + 2, y + 1, z + 9);
        sl.setBlock(boardAPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(boardBPos.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        WireGateBlockEntity boardA = placeChipBoard(sl, boardAPos, AttachFace.FLOOR, Direction.NORTH);
        WireGateBlockEntity boardB = placeChipBoard(sl, boardBPos, AttachFace.FLOOR, Direction.NORTH);

        double entranceHoverZ = origin.getZ() + 3.5;
        double frankPatrolZ = origin.getZ() + AisleId.AISLE_5_FRANK.zOffset() + 6.5;

        if (boardA != null && boardB != null) {
            // Board A: Visitor Radar + 4-Personality Flight Vector Computer
            addModule(boardA, 0, ChipSlotKind.CONSTANT, "AnchorCfg");
            boardA.configureConstantSlot(0, List.of(
                    WireValue.ofNumber(2.0),   // ZoneCensus Category 2 = PLAYERS
                    WireValue.ofNumber(16.0),  // 16m hall scan radius
                    WireValue.ofVector(cx + 2.5, y + 1.0, entranceHoverZ), // Default Entrance welcome hover anchor
                    WireValue.ofVector(cx + 5.5, y + 1.2, frankPatrolZ)    // Frank's Aisle 5 shuttle patrol anchor
            ), "AnchorCfg");
            addModule(boardA, 1, ChipSlotKind.ZONE_CENSUS, "VisitorSensor");
            addGate(boardA, 2, "mux2", Map.of(), "VisitorOrPad");
            addGate(boardA, 3, "wave_generator", Map.of(
                    "Mode", WireValue.ofNumber(2.0),       // Sawtooth 0..360 deg continuous orbit
                    "Frequency", WireValue.ofNumber(0.25),
                    "Amplitude", WireValue.ofNumber(180.0),
                    "Offset", WireValue.ofNumber(180.0)
            ), "OrbitSweep");
            addGate(boardA, 4, "vec_rotate_angles", Map.of(), "OrbitSpin");
            addGate(boardA, 5, "vec_add", Map.of(), "GuideTarget");
            addGate(boardA, 6, "vec_add", Map.of(), "OrbitTarget");
            addGate(boardA, 7, "vec_add", Map.of(), "FrankTarget");
            addGate(boardA, 8, "mux4", Map.of(), "CardModeMux");

            wire(sl, boardAPos, 0, "Out1", boardAPos, 1, "Category");
            wire(sl, boardAPos, 0, "Out2", boardAPos, 1, "Radius");

            wire(sl, boardAPos, 1, "Triggered", boardAPos, 2, "Sel");
            wire(sl, boardAPos, 0, "Out3", boardAPos, 2, "A");
            wire(sl, boardAPos, 1, "ClosestPos", boardAPos, 2, "B");

            wire(sl, carouselPos, 0, "Out_1", boardAPos, 4, "Vec");
            wire(sl, boardAPos, 3, "Out", boardAPos, 4, "Yaw");

            // Card 1 (Guide) & Card 4 (F5 Outro Teleprompter): PlayerAnchor + Card Offset
            wire(sl, boardAPos, 2, "Out", boardAPos, 5, "A");
            wire(sl, carouselPos, 0, "Out_1", boardAPos, 5, "B");

            // Card 2 (Golden-Retriever Orbit): PlayerAnchor + Spinning Orbit Offset
            wire(sl, boardAPos, 2, "Out", boardAPos, 6, "A");
            wire(sl, boardAPos, 4, "Out", boardAPos, 6, "B");

            // Card 3 (Frank Security Patrol): Frank Aisle 5 Shuttle + Card Offset
            wire(sl, boardAPos, 0, "Out4", boardAPos, 7, "A");
            wire(sl, carouselPos, 0, "Out_1", boardAPos, 7, "B");

            // ActiveIndex (0..3) selects live flight vector across all 4 cards!
            wire(sl, carouselPos, 0, "ActiveIndex", boardAPos, 8, "Sel");
            wire(sl, boardAPos, 5, "Out", boardAPos, 8, "In0");
            wire(sl, boardAPos, 6, "Out", boardAPos, 8, "In1");
            wire(sl, boardAPos, 7, "Out", boardAPos, 8, "In2");
            wire(sl, boardAPos, 5, "Out", boardAPos, 8, "In3");

            // Board B: Chunkloader Driver + 3-Channel "TOUR-BRAIN" Wireless Uplinks to Entrance Drone Dock
            addModule(boardB, 0, ChipSlotKind.CONSTANT, "UplinkCfg");
            boardB.configureConstantSlot(0, List.of(
                    WireValue.ofString(ShowcaseCatalog.TOUR_BRAIN_WIRELESS_KEY),
                    WireValue.ofNumber(128.0),
                    WireValue.ofNumber(1.0),
                    WireValue.ofNumber(2.0)
            ), "UplinkCfg");
            addModule(boardB, 1, ChipSlotKind.WIRELESS_TRANSCEIVER, "TxTarget");
            addModule(boardB, 2, ChipSlotKind.WIRELESS_TRANSCEIVER, "TxText");
            addModule(boardB, 3, ChipSlotKind.WIRELESS_TRANSCEIVER, "TxFace");

            wire(sl, boardBPos, 0, "Out3", loaderPos, 0, "Enable");
            wire(sl, boardBPos, 0, "Out3", loaderPos, 0, "Radius");

            wire(sl, boardBPos, 0, "Out1", boardBPos, 1, "Key");
            wire(sl, boardBPos, 0, "Out2", boardBPos, 1, "Range");
            wire(sl, boardAPos, 8, "Out", boardBPos, 1, "Tx");

            wire(sl, boardBPos, 0, "Out1", boardBPos, 2, "Key");
            wire(sl, boardBPos, 0, "Out2", boardBPos, 2, "Range");
            wire(sl, boardBPos, 0, "Out3", boardBPos, 2, "Channel");
            wire(sl, carouselPos, 0, "Out_2", boardBPos, 2, "Tx");

            wire(sl, boardBPos, 0, "Out1", boardBPos, 3, "Key");
            wire(sl, boardBPos, 0, "Out2", boardBPos, 3, "Range");
            wire(sl, boardBPos, 0, "Out4", boardBPos, 3, "Channel");
            wire(sl, boardAPos, 2, "Out", boardBPos, 3, "Tx");

            // Wire Giant 3x2 Mainframe Telemetry Wall
            wire(sl, carouselPos, 0, "CardName", brainScreenMaster, 0, "In_1");
            wire(sl, carouselPos, 0, "Out_3", brainScreenMaster, 0, "In_2");
            wire(sl, boardAPos, 8, "Out", brainScreenMaster, 0, "In_3");
            wire(sl, carouselPos, 0, "Out_2", brainScreenMaster, 0, "In_4");
        }

        // 6. Glowing Brain Room Placards & Personality Card Guide Lectern
        placeWallPlacard(sl, new BlockPos(cx - 5, y + 1, z + 1), Direction.NORTH,
                "AISLE 7 FINALE", "Tour Drone Brain", "Press NEXT CARD", "by Carousel!");
        placeWallPlacard(sl, new BlockPos(cx + 5, y + 1, z + 1), Direction.NORTH,
                "CREATIVE/ADMIN", "OP-Only Sandbox", "Thrusters, Hover", "& Wire Portal");
        placeGuideLectern(sl, new BlockPos(cx - 4, y, z + 6), Direction.EAST,
                "Tour Drone Brain Guide",
                List.of(
                        "Grand Finale:\nThe Tour Drone's\nACTUAL live brain!\n\nStreamed over the\n'TOUR-BRAIN' wireless\nlink from the 4-Card\nPunchcard Carousel.",
                        "Card 1: Polite Guide\nCalm shoulder hover\n\nCard 2: Golden Retr.\nBouncy orbit wave!\n\nCard 3: Frank Patrol\nShadows Aisle 5!\n\nCard 4: F5 Outro\nTeleprompter mode!"
                ));

        // 7. Labeled Creative / Admin Showcase Alcove (OP-only blocks)
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 3), ModBlocks.CREATIVE_LINEAR_THRUSTER.get(), Direction.WEST);
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 5), ModBlocks.CREATIVE_VECTOR_THRUSTER.get(), Direction.WEST);
        placeOnPedestal(sl, new BlockPos(cx + 7, y, z + 7), ModBlocks.CREATIVE_HOVERBALL.get());
        placeExhibitOnPedestalFacing(sl, new BlockPos(cx + 7, y, z + 9), ModBlocks.WIRE_PORTAL.get(), Direction.WEST);
    }

    private static void cleanExistingEntitiesInBox(ServerLevel sl, AABB box, java.util.function.Predicate<Entity> pred) {
        for (Entity e : sl.getEntities((Entity) null, box, pred)) {
            e.discard();
        }
    }
}
