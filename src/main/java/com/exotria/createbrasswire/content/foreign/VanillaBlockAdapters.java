package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.BookshelfMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.BrewingMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.CrafterMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.FurnaceMetrics;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.item.JukeboxSongPlayer;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.DetectorRailBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.TrialSpawnerBlock;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.WeightedPressurePlateBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SculkSensorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;

/**
 * Dedicated Vanilla 1.21.1 read-only {@link com.exotria.createbrasswire.api.IWireNode} adapters
 * registered at {@code EventPriority.LOW} (zero Mixins, zero reflection).
 */
public final class VanillaBlockAdapters {

    private static final List<PortSpec> REDSTONE_CONTROL_PORTS = List.of(
            PortSpec.numberOutput("Powered"),
            PortSpec.numberOutput("Power"),
            PortSpec.numberOutput("Normalized")
    );

    private static final List<PortSpec> CRAFTER_PORTS = List.of(
            PortSpec.numberOutput("FilledSlots"),
            PortSpec.numberOutput("DisabledSlots"),
            PortSpec.numberOutput("OccupiedMask"),
            PortSpec.numberOutput("Triggered")
    );

    private static final List<PortSpec> SCULK_PORTS = List.of(
            PortSpec.numberOutput("LastVibrationFreq"),
            PortSpec.numberOutput("Active")
    );

    private static final List<PortSpec> BOOKSHELF_PORTS = List.of(
            PortSpec.numberOutput("LastInteractedSlot"),
            PortSpec.numberOutput("BookCount"),
            PortSpec.numberOutput("OccupiedMask")
    );

    private static final List<PortSpec> JUKEBOX_PORTS = List.of(
            PortSpec.numberOutput("Playing"),
            PortSpec.stringOutput("TrackId"),
            PortSpec.numberOutput("TicksPlaying")
    );

    private static final List<PortSpec> LECTERN_PORTS = List.of(
            PortSpec.numberOutput("Page"),
            PortSpec.numberOutput("TotalPages"),
            PortSpec.stringOutput("BookTitle"),
            PortSpec.numberOutput("HasBook")
    );

    private static final List<PortSpec> FURNACE_PORTS = List.of(
            PortSpec.numberOutput("BurnTime"),
            PortSpec.numberOutput("CookProgress"),
            PortSpec.numberOutput("Lit")
    );

    private static final List<PortSpec> BREWING_PORTS = List.of(
            PortSpec.numberOutput("BrewProgress"),
            PortSpec.numberOutput("Fuel"),
            PortSpec.numberOutput("Active")
    );

    private static final List<PortSpec> BEACON_PORTS = List.of(
            PortSpec.numberOutput("Tier"),
            PortSpec.stringOutput("PrimaryEffect"),
            PortSpec.stringOutput("SecondaryEffect"),
            PortSpec.numberOutput("Active")
    );

    private static final List<PortSpec> BEEHIVE_PORTS = List.of(
            PortSpec.numberOutput("HoneyLevel"),
            PortSpec.numberOutput("BeeCount"),
            PortSpec.numberOutput("IsSedated")
    );

    private static final List<PortSpec> TRIAL_STATE_PORTS = List.of(
            PortSpec.stringOutput("State"),
            PortSpec.numberOutput("Ominous")
    );

    private static final List<PortSpec> RESPAWN_ANCHOR_PORTS = List.of(
            PortSpec.numberOutput("Charges")
    );

    private static final List<PortSpec> OBSERVER_PORTS = List.of(
            PortSpec.numberOutput("Powered"),
            PortSpec.stringOutput("ObservedBlock"),
            PortSpec.numberOutput("StageRatio").asAdvanced(),
            PortSpec.numberOutput("AtMaxStage").asAdvanced()
    );

    private VanillaBlockAdapters() {}

    public static void register(RegisterCapabilitiesEvent event) {
        int redstoneControlCount = registerRedstoneControls(event);
        int observerCount = registerObservers(event);
        registerCrafter(event);
        registerSculkSensors(event);
        registerChiseledBookshelf(event);
        registerJukebox(event);
        registerLectern(event);
        registerFurnaces(event);
        registerBrewingStand(event);
        registerBeacon(event);
        registerBeehive(event);
        registerTrialBlocks(event);
        registerRespawnAnchor(event);

        CreateBrasswire.LOGGER.info(
                "[Brasswire] Registered Vanilla 1.21.1 dedicated read-only IWireNode adapters ({} redstone control blocks + {} observers + 11 block/BE families)",
                redstoneControlCount,
                observerCount
        );
    }

    private static int registerRedstoneControls(RegisterCapabilitiesEvent event) {
        int count = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (event.isBlockRegistered(BrasswireCapabilities.WIRE_NODE, block)) {
                continue;
            }
            if (!(block instanceof LeverBlock
                    || block instanceof ButtonBlock
                    || block instanceof PressurePlateBlock
                    || block instanceof WeightedPressurePlateBlock
                    || block instanceof ComparatorBlock
                    || block instanceof DetectorRailBlock)) {
                continue;
            }
            event.registerBlock(
                    BrasswireCapabilities.WIRE_NODE,
                    (level, pos, state, be, side) -> AbstractReadOnlyForeignNode.of(
                            level,
                            pos,
                            state.getBlock().getName().getString(),
                            REDSTONE_CONTROL_PORTS,
                            AbstractReadOnlyForeignNode.POLL_FAST_TICKS,
                            portId -> {
                                int power = readRedstoneControlPower(level, pos);
                                return switch (portId) {
                                    case "Powered" -> WireValue.ofBoolean(power > 0);
                                    case "Power" -> WireValue.ofNumber(power);
                                    case "Normalized" -> WireValue.ofNumber(ForeignAdapterMath.normalizeAnalog(power));
                                    default -> null;
                                };
                            }
                    ),
                    block
            );
            count++;
        }
        return count;
    }

    private static int registerObservers(RegisterCapabilitiesEvent event) {
        int count = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (event.isBlockRegistered(BrasswireCapabilities.WIRE_NODE, block) || !(block instanceof ObserverBlock)) {
                continue;
            }
            event.registerBlock(
                    BrasswireCapabilities.WIRE_NODE,
                    (level, pos, state, be, side) -> new ObserverWireNode(level, pos),
                    block
            );
            count++;
        }
        return count;
    }

    private static int readRedstoneControlPower(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof LeverBlock) {
            return state.hasProperty(LeverBlock.POWERED) && state.getValue(LeverBlock.POWERED) ? 15 : 0;
        }
        if (block instanceof ButtonBlock) {
            return state.hasProperty(ButtonBlock.POWERED) && state.getValue(ButtonBlock.POWERED) ? 15 : 0;
        }
        if (block instanceof PressurePlateBlock) {
            return state.hasProperty(PressurePlateBlock.POWERED) && state.getValue(PressurePlateBlock.POWERED) ? 15 : 0;
        }
        if (block instanceof WeightedPressurePlateBlock) {
            return state.hasProperty(WeightedPressurePlateBlock.POWER)
                    ? ForeignAdapterMath.clampAnalog(state.getValue(WeightedPressurePlateBlock.POWER))
                    : 0;
        }
        if (block instanceof DetectorRailBlock) {
            return state.hasProperty(DetectorRailBlock.POWERED) && state.getValue(DetectorRailBlock.POWERED) ? 15 : 0;
        }
        if (block instanceof ComparatorBlock) {
            if (level.getBlockEntity(pos) instanceof ComparatorBlockEntity cbe) {
                return ForeignAdapterMath.clampAnalog(cbe.getOutputSignal());
            }
            return state.hasProperty(ComparatorBlock.POWERED) && state.getValue(ComparatorBlock.POWERED) ? 15 : 0;
        }
        return 0;
    }

    private static void registerCrafter(RegisterCapabilitiesEvent event) {
        if (event.isBlockRegistered(BrasswireCapabilities.WIRE_NODE, Blocks.CRAFTER)) {
            return;
        }
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.CRAFTER,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return new CrafterWireNode(level, be.getBlockPos(), be);
                }
        );
    }

    private static void registerSculkSensors(RegisterCapabilitiesEvent event) {
        registerSculkType(event, BlockEntityType.SCULK_SENSOR);
        registerSculkType(event, BlockEntityType.CALIBRATED_SCULK_SENSOR);
    }

    private static <T extends SculkSensorBlockEntity> void registerSculkType(
            RegisterCapabilitiesEvent event,
            BlockEntityType<T> type
    ) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                type,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            level.getBlockState(be.getBlockPos()).getBlock().getName().getString(),
                            SCULK_PORTS,
                            AbstractReadOnlyForeignNode.POLL_FAST_TICKS,
                            portId -> switch (portId) {
                                case "LastVibrationFreq" -> WireValue.ofNumber(
                                        ForeignAdapterMath.clampAnalog(be.getLastVibrationFrequency()));
                                case "Active" -> {
                                    BlockState state = level.getBlockState(be.getBlockPos());
                                    boolean active = state.hasProperty(SculkSensorBlock.PHASE)
                                            && SculkSensorBlock.getPhase(state) == SculkSensorPhase.ACTIVE;
                                    yield WireValue.ofBoolean(active);
                                }
                                default -> null;
                            }
                    );
                }
        );
    }

    private static void registerChiseledBookshelf(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.CHISELED_BOOKSHELF,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return new BookshelfWireNode(level, be.getBlockPos(), be);
                }
        );
    }

    private static void registerJukebox(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.JUKEBOX,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            level.getBlockState(be.getBlockPos()).getBlock().getName().getString(),
                            JUKEBOX_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> readJukeboxPort(be, portId)
                    );
                }
        );
    }

    @Nullable
    private static WireValue readJukeboxPort(JukeboxBlockEntity be, String portId) {
        JukeboxSongPlayer sp = be.getSongPlayer();
        return switch (portId) {
            case "Playing" -> WireValue.ofBoolean(sp.isPlaying());
            case "TicksPlaying" -> WireValue.ofNumber(sp.isPlaying() ? sp.getTicksSinceSongStarted() : 0L);
            case "TrackId" -> {
                ItemStack disc = be.getTheItem();
                if (disc.isEmpty()) {
                    yield WireValue.EMPTY_STRING;
                }
                JukeboxPlayable playable = disc.get(DataComponents.JUKEBOX_PLAYABLE);
                if (playable != null && playable.song().key() != null) {
                    yield WireValue.ofString(playable.song().key().location().toString());
                }
                yield WireValue.ofString(BuiltInRegistries.ITEM.getKey(disc.getItem()).toString());
            }
            default -> null;
        };
    }

    private static void registerLectern(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.LECTERN,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return new LecternWireNode(level, be.getBlockPos(), be);
                }
        );
    }

    private static void registerFurnaces(RegisterCapabilitiesEvent event) {
        registerFurnaceType(event, BlockEntityType.FURNACE);
        registerFurnaceType(event, BlockEntityType.BLAST_FURNACE);
        registerFurnaceType(event, BlockEntityType.SMOKER);
    }

    private static <T extends AbstractFurnaceBlockEntity> void registerFurnaceType(
            RegisterCapabilitiesEvent event,
            BlockEntityType<T> type
    ) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                type,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return new FurnaceWireNode(level, be.getBlockPos(), be);
                }
        );
    }

    private static void registerBrewingStand(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.BREWING_STAND,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return new BrewingStandWireNode(level, be.getBlockPos(), be);
                }
        );
    }

    private static void registerBeacon(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.BEACON,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return new BeaconWireNode(level, be.getBlockPos(), be);
                }
        );
    }

    private static void registerBeehive(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                BlockEntityType.BEEHIVE,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            level.getBlockState(be.getBlockPos()).getBlock().getName().getString(),
                            BEEHIVE_PORTS,
                            AbstractReadOnlyForeignNode.POLL_SLOW_TICKS,
                            portId -> switch (portId) {
                                case "HoneyLevel" -> WireValue.ofNumber(
                                        BeehiveBlockEntity.getHoneyLevel(level.getBlockState(be.getBlockPos())));
                                case "BeeCount" -> WireValue.ofNumber(be.getOccupantCount());
                                case "IsSedated" -> WireValue.ofBoolean(be.isSedated());
                                default -> null;
                            }
                    );
                }
        );
    }

    private static void registerTrialBlocks(RegisterCapabilitiesEvent event) {
        event.registerBlock(
                BrasswireCapabilities.WIRE_NODE,
                (level, pos, state, be, side) -> AbstractReadOnlyForeignNode.of(
                        level,
                        pos,
                        state.getBlock().getName().getString(),
                        TRIAL_STATE_PORTS,
                        AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                        portId -> {
                            BlockState live = level.getBlockState(pos);
                            return switch (portId) {
                                case "State" -> live.hasProperty(TrialSpawnerBlock.STATE)
                                        ? WireValue.ofString(live.getValue(TrialSpawnerBlock.STATE).getSerializedName())
                                        : WireValue.EMPTY_STRING;
                                case "Ominous" -> WireValue.ofBoolean(
                                        live.hasProperty(TrialSpawnerBlock.OMINOUS)
                                                && live.getValue(TrialSpawnerBlock.OMINOUS));
                                default -> null;
                            };
                        }
                ),
                Blocks.TRIAL_SPAWNER
        );

        event.registerBlock(
                BrasswireCapabilities.WIRE_NODE,
                (level, pos, state, be, side) -> AbstractReadOnlyForeignNode.of(
                        level,
                        pos,
                        state.getBlock().getName().getString(),
                        TRIAL_STATE_PORTS,
                        AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                        portId -> {
                            BlockState live = level.getBlockState(pos);
                            return switch (portId) {
                                case "State" -> live.hasProperty(VaultBlock.STATE)
                                        ? WireValue.ofString(live.getValue(VaultBlock.STATE).getSerializedName())
                                        : WireValue.EMPTY_STRING;
                                case "Ominous" -> WireValue.ofBoolean(
                                        live.hasProperty(VaultBlock.OMINOUS)
                                                && live.getValue(VaultBlock.OMINOUS));
                                default -> null;
                            };
                        }
                ),
                Blocks.VAULT
        );
    }

    private static void registerRespawnAnchor(RegisterCapabilitiesEvent event) {
        event.registerBlock(
                BrasswireCapabilities.WIRE_NODE,
                (level, pos, state, be, side) -> AbstractReadOnlyForeignNode.of(
                        level,
                        pos,
                        state.getBlock().getName().getString(),
                        RESPAWN_ANCHOR_PORTS,
                        AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                        portId -> {
                            if (!"Charges".equals(portId)) {
                                return null;
                            }
                            BlockState live = level.getBlockState(pos);
                            int charges = live.hasProperty(RespawnAnchorBlock.CHARGE)
                                    ? live.getValue(RespawnAnchorBlock.CHARGE)
                                    : 0;
                            return WireValue.ofNumber(charges);
                        }
                ),
                Blocks.RESPAWN_ANCHOR
        );
    }

    private static final class CrafterWireNode extends AbstractReadOnlyForeignNode {
        private final CrafterBlockEntity crafter;
        private long cachedTick = Long.MIN_VALUE;
        private CrafterMetrics cached = new CrafterMetrics(0, 0, 0, false);

        CrafterWireNode(Level level, BlockPos pos, CrafterBlockEntity crafter) {
            super(level, pos, level.getBlockState(pos).getBlock().getName().getString(), CRAFTER_PORTS, POLL_STANDARD_TICKS);
            this.crafter = crafter;
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            CrafterMetrics m = sample();
            return switch (portId) {
                case "FilledSlots" -> WireValue.ofNumber(m.filledSlots());
                case "DisabledSlots" -> WireValue.ofNumber(m.disabledSlots());
                case "OccupiedMask" -> WireValue.ofNumber(m.occupiedMask());
                case "Triggered" -> WireValue.ofBoolean(m.triggered());
                default -> null;
            };
        }

        private CrafterMetrics sample() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return cached;
            }
            boolean[] filled = new boolean[9];
            boolean[] disabled = new boolean[9];
            for (int i = 0; i < 9; i++) {
                filled[i] = !crafter.getItem(i).isEmpty();
                disabled[i] = crafter.isSlotDisabled(i);
            }
            BlockState state = level.getBlockState(pos);
            boolean triggered = crafter.isTriggered()
                    || (state.hasProperty(CrafterBlock.TRIGGERED) && state.getValue(CrafterBlock.TRIGGERED));
            cached = ForeignAdapterMath.computeCrafterMetrics(filled, disabled, triggered);
            cachedTick = tick;
            return cached;
        }
    }

    private static final class BookshelfWireNode extends AbstractReadOnlyForeignNode {
        private final ChiseledBookShelfBlockEntity shelf;
        private long cachedTick = Long.MIN_VALUE;
        private BookshelfMetrics cached = new BookshelfMetrics(0, 0);

        BookshelfWireNode(Level level, BlockPos pos, ChiseledBookShelfBlockEntity shelf) {
            super(level, pos, level.getBlockState(pos).getBlock().getName().getString(), BOOKSHELF_PORTS, POLL_STANDARD_TICKS);
            this.shelf = shelf;
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            return switch (portId) {
                case "LastInteractedSlot" -> WireValue.ofNumber(shelf.getLastInteractedSlot());
                case "BookCount" -> WireValue.ofNumber(sample().bookCount());
                case "OccupiedMask" -> WireValue.ofNumber(sample().occupiedMask());
                default -> null;
            };
        }

        private BookshelfMetrics sample() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return cached;
            }
            BlockState state = level.getBlockState(pos);
            List<BooleanProperty> props = ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES;
            boolean[] occupied = new boolean[props.size()];
            for (int i = 0; i < props.size(); i++) {
                BooleanProperty prop = props.get(i);
                occupied[i] = state.hasProperty(prop) && state.getValue(prop);
            }
            cached = ForeignAdapterMath.computeBookshelfMetrics(occupied);
            cachedTick = tick;
            return cached;
        }
    }

    private static final class LecternWireNode extends AbstractReadOnlyForeignNode {
        private final LecternBlockEntity lectern;
        private long cachedTick = Long.MIN_VALUE;
        private boolean cachedHasBook = false;
        private int cachedPage = 0;
        private int cachedTotalPages = 0;
        private String cachedTitle = "";

        LecternWireNode(Level level, BlockPos pos, LecternBlockEntity lectern) {
            super(level, pos, level.getBlockState(pos).getBlock().getName().getString(), LECTERN_PORTS, POLL_STANDARD_TICKS);
            this.lectern = lectern;
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            refreshIfNeeded();
            return switch (portId) {
                case "Page" -> WireValue.ofNumber(cachedPage);
                case "TotalPages" -> WireValue.ofNumber(cachedTotalPages);
                case "BookTitle" -> WireValue.ofString(cachedTitle);
                case "HasBook" -> WireValue.ofBoolean(cachedHasBook);
                default -> null;
            };
        }

        private void refreshIfNeeded() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return;
            }
            boolean hasBook = lectern.hasBook();
            ItemStack book = lectern.getBook();
            int totalPages = 0;
            String title = "";

            if (hasBook && !book.isEmpty()) {
                WrittenBookContent written = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
                if (written != null) {
                    totalPages = written.pages().size();
                    title = written.title().raw();
                } else {
                    WritableBookContent writable = book.get(DataComponents.WRITABLE_BOOK_CONTENT);
                    if (writable != null) {
                        totalPages = writable.pages().size();
                    }
                    title = book.getHoverName().getString();
                }
            }

            cachedHasBook = hasBook;
            cachedTotalPages = totalPages;
            cachedPage = ForeignAdapterMath.computeLecternPage(hasBook, lectern.getPage(), totalPages);
            cachedTitle = title;
            cachedTick = tick;
        }
    }

    private static final class FurnaceWireNode extends AbstractReadOnlyForeignNode {
        private final AbstractFurnaceBlockEntity furnace;
        private long cachedTick = Long.MIN_VALUE;
        private FurnaceMetrics cached = new FurnaceMetrics(0.0, 0.0, false);

        FurnaceWireNode(Level level, BlockPos pos, AbstractFurnaceBlockEntity furnace) {
            super(level, pos, level.getBlockState(pos).getBlock().getName().getString(), FURNACE_PORTS, POLL_STANDARD_TICKS);
            this.furnace = furnace;
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            FurnaceMetrics m = sample();
            return switch (portId) {
                case "BurnTime" -> WireValue.ofNumber(m.burnTimeSeconds());
                case "CookProgress" -> WireValue.ofNumber(m.cookProgress());
                case "Lit" -> WireValue.ofBoolean(m.lit());
                default -> null;
            };
        }

        private FurnaceMetrics sample() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return cached;
            }
            BlockState state = level.getBlockState(pos);
            boolean stateLit = state.hasProperty(AbstractFurnaceBlock.LIT) && state.getValue(AbstractFurnaceBlock.LIT);
            if (!level.isClientSide) {
                CompoundTag tag = furnace.saveWithoutMetadata(level.registryAccess());
                cached = ForeignAdapterMath.computeFurnaceMetrics(
                        tag.getInt("BurnTime"),
                        tag.getInt("CookTime"),
                        tag.getInt("CookTimeTotal"),
                        stateLit
                );
            } else {
                cached = ForeignAdapterMath.computeFurnaceMetrics(0, 0, 0, stateLit);
            }
            cachedTick = tick;
            return cached;
        }
    }

    private static final class BrewingStandWireNode extends AbstractReadOnlyForeignNode {
        private final BrewingStandBlockEntity stand;
        private long cachedTick = Long.MIN_VALUE;
        private BrewingMetrics cached = new BrewingMetrics(0.0, 0, false);

        BrewingStandWireNode(Level level, BlockPos pos, BrewingStandBlockEntity stand) {
            super(level, pos, level.getBlockState(pos).getBlock().getName().getString(), BREWING_PORTS, POLL_STANDARD_TICKS);
            this.stand = stand;
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            BrewingMetrics m = sample();
            return switch (portId) {
                case "BrewProgress" -> WireValue.ofNumber(m.brewProgress());
                case "Fuel" -> WireValue.ofNumber(m.fuel());
                case "Active" -> WireValue.ofBoolean(m.active());
                default -> null;
            };
        }

        private BrewingMetrics sample() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return cached;
            }
            if (!level.isClientSide) {
                CompoundTag tag = stand.saveWithoutMetadata(level.registryAccess());
                cached = ForeignAdapterMath.computeBrewingMetrics(tag.getShort("BrewTime"), tag.getByte("Fuel"));
            } else {
                cached = ForeignAdapterMath.computeBrewingMetrics(0, 0);
            }
            cachedTick = tick;
            return cached;
        }
    }

    private static final class BeaconWireNode extends AbstractReadOnlyForeignNode {
        private final BeaconBlockEntity beacon;
        private long cachedTick = Long.MIN_VALUE;
        private int cachedTier = 0;
        private String cachedPrimary = "";
        private String cachedSecondary = "";
        private boolean cachedActive = false;

        BeaconWireNode(Level level, BlockPos pos, BeaconBlockEntity beacon) {
            super(level, pos, level.getBlockState(pos).getBlock().getName().getString(), BEACON_PORTS, POLL_SLOW_TICKS);
            this.beacon = beacon;
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            refreshIfNeeded();
            return switch (portId) {
                case "Tier" -> WireValue.ofNumber(cachedTier);
                case "PrimaryEffect" -> WireValue.ofString(cachedPrimary);
                case "SecondaryEffect" -> WireValue.ofString(cachedSecondary);
                case "Active" -> WireValue.ofBoolean(cachedActive);
                default -> null;
            };
        }

        private void refreshIfNeeded() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return;
            }
            CompoundTag tag = beacon.getUpdateTag(level.registryAccess());
            int tier = Math.max(0, Math.min(4, tag.getInt("Levels")));
            cachedTier = tier;
            cachedPrimary = tag.getString("primary_effect");
            cachedSecondary = tag.getString("secondary_effect");
            cachedActive = tier > 0 && !beacon.getBeamSections().isEmpty();
            cachedTick = tick;
        }
    }

    private static final class ObserverWireNode extends AbstractReadOnlyForeignNode {
        private long cachedTick = Long.MIN_VALUE;
        private boolean cachedPowered = false;
        private String cachedObservedBlock = "";
        private ForeignAdapterMath.StageMetrics cachedStage = ForeignAdapterMath.StageMetrics.NONE;

        ObserverWireNode(Level level, BlockPos pos) {
            super(level, pos, level.getBlockState(pos).getBlock().getName().getString(), OBSERVER_PORTS, POLL_FAST_TICKS);
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            refreshIfNeeded();
            return switch (portId) {
                case "Powered" -> WireValue.ofBoolean(cachedPowered);
                case "ObservedBlock" -> WireValue.ofString(cachedObservedBlock);
                case "StageRatio" -> WireValue.ofNumber(cachedStage.stageRatio());
                case "AtMaxStage" -> WireValue.ofBoolean(cachedStage.atMaxStage());
                default -> null;
            };
        }

        private void refreshIfNeeded() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return;
            }
            BlockState state = level.getBlockState(pos);
            cachedPowered = state.hasProperty(ObserverBlock.POWERED) && state.getValue(ObserverBlock.POWERED);
            cachedObservedBlock = "";
            cachedStage = ForeignAdapterMath.StageMetrics.NONE;

            if (state.hasProperty(ObserverBlock.FACING)) {
                BlockPos targetPos = pos.relative(state.getValue(ObserverBlock.FACING));
                if (level.isLoaded(targetPos)) {
                    BlockState targetState = level.getBlockState(targetPos);
                    cachedObservedBlock = BuiltInRegistries.BLOCK.getKey(targetState.getBlock()).toString();
                    cachedStage = inspectStageProperty(targetState);
                }
            }
            cachedTick = tick;
        }

        private static ForeignAdapterMath.StageMetrics inspectStageProperty(BlockState state) {
            int bestPriority = Integer.MAX_VALUE;
            IntegerProperty bestProp = null;
            for (Property<?> prop : state.getProperties()) {
                if (prop instanceof IntegerProperty intProp) {
                    int prio = ForeignAdapterMath.stagePropertyPriority(intProp.getName());
                    if (prio >= 0 && prio < bestPriority) {
                        bestPriority = prio;
                        bestProp = intProp;
                    }
                }
            }
            if (bestProp == null) {
                return ForeignAdapterMath.StageMetrics.NONE;
            }
            Collection<Integer> possible = bestProp.getPossibleValues();
            int min = Integer.MAX_VALUE;
            int max = Integer.MIN_VALUE;
            for (int v : possible) {
                if (v < min) min = v;
                if (v > max) max = v;
            }
            if (min == Integer.MAX_VALUE) {
                return ForeignAdapterMath.StageMetrics.NONE;
            }
            int current = state.getValue(bestProp);
            return ForeignAdapterMath.computeStageMetrics(current, min, max);
        }
    }
}
