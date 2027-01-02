package com.exotria.createbrasswire.world;

import com.exotria.createbrasswire.content.drone.BrassDroneDockBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog.AisleId;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog.DronePersonalityCard;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * In-world stamper for Priority 5C's {@code Brasswire: Flatgrass Showcase} Interactive
 * "Wire Convention" Museum ({@code /brasswire showcase [all|entrance|aisle1..aisle7]}).
 *
 * <p>Builds a wide, drone-accessible 7-block polished stone/brass boulevard with locked daylight
 * recording hygiene, welcome marquee &amp; stocked starter pedestal, Tour Guide Clockwork Drone on
 * its 1-click Recall/Respawn Dock, 6 color-coded exhibition aisles showcasing Brasswire hardware,
 * {@code "Frank the Volunteer"} riding a glass-walled {@code Wired Brass Rail} shuttle under a
 * tracking {@code Brass Gimbal Aimer}, and the Grand Finale chunk-loaded Tour Drone Brain Room
 * stocked with all 4 hot-swappable personality Punchcards.
 */
public final class ShowcaseMuseumBuilder {

    private ShowcaseMuseumBuilder() {}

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
        return stamped;
    }

    private static int stampAisle(ServerLevel sl, BlockPos origin, AisleId aisle) {
        int zStart = origin.getZ() + aisle.zOffset();
        int y = origin.getY();
        int cx = origin.getX();

        // Lay wide 7-block-wide boardwalk deck with 6 blocks of clear vertical flight air
        for (int dz = 0; dz < 14; dz++) {
            for (int dx = -6; dx <= 6; dx++) {
                BlockPos floorPos = new BlockPos(cx + dx, y - 1, zStart + dz);
                boolean border = Math.abs(dx) == 4;
                boolean centerDeck = Math.abs(dx) <= 3;
                Block floorBlock = border ? Blocks.POLISHED_ANDESITE : (centerDeck ? Blocks.SMOOTH_STONE : Blocks.GRASS_BLOCK);
                sl.setBlock(floorPos, floorBlock.defaultBlockState(), Block.UPDATE_ALL);
                for (int dy = 0; dy < ShowcaseCatalog.BOARDWALK_VERTICAL_CLEARANCE; dy++) {
                    sl.setBlock(floorPos.above(dy + 1), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }

        switch (aisle) {
            case ENTRANCE -> buildEntrance(sl, cx, y, zStart);
            case AISLE_1_CHIPS -> buildPedestalRow(sl, cx, y, zStart,
                    ModBlocks.WIRE_GATE.get(), ModBlocks.WIRE_GATE.get(),
                    ModBlocks.WIRE_SCREEN.get(), ModBlocks.WIRE_TOUCHSCREEN.get());
            case AISLE_2_MEDIA -> buildPedestalRow(sl, cx, y, zStart,
                    ModBlocks.BRASS_PHONOGRAPH.get(), ModBlocks.BRASS_CARD_DECK.get(),
                    ModBlocks.BRASS_PUNCHCARD_CAROUSEL.get(), ModBlocks.OPTICAL_BRASS_CONDUIT.get());
            case AISLE_3_SCREENS -> buildPedestalRow(sl, cx, y, zStart,
                    ModBlocks.WIRE_TOUCHSCREEN.get(), ModBlocks.HOLO_PROJECTOR.get(),
                    ModBlocks.WIRE_CAMERA.get(), ModBlocks.HUD_TRANSMITTER.get());
            case AISLE_4_KINETICS -> buildPedestalRow(sl, cx, y, zStart,
                    ModBlocks.HARMONIC_DYNAMO.get(), ModBlocks.PRECISION_ETCHER.get(),
                    ModBlocks.WIRED_ARTICULATED_ARM.get(), ModBlocks.LIGHTNING_HARVESTER.get());
            case AISLE_5_FRANK -> buildFrankBooth(sl, cx, y, zStart);
            case AISLE_6_ACOUSTICS -> buildPedestalRow(sl, cx, y, zStart,
                    ModBlocks.WIRE_SPEAKER.get(), ModBlocks.AUTOMATON_HEAD.get(),
                    ModBlocks.MAKERS_CACHE.get(), ModBlocks.WARDEN_HEART_JAR.get());
            case AISLE_7_BRAIN -> buildBrainRoom(sl, cx, y, zStart);
        }
        return 1;
    }

    private static void buildEntrance(ServerLevel sl, int cx, int y, int z) {
        // Overhead welcome marquee (2x2 WireScreen) with 5-block vertical clearance for the Tour Drone
        for (int dx = -1; dx <= 1; dx++) {
            sl.setBlock(new BlockPos(cx + dx, y + 4, z + 2), ModBlocks.WIRE_SCREEN.get().defaultBlockState(), Block.UPDATE_ALL);
            sl.setBlock(new BlockPos(cx + dx, y + 5, z + 2), ModBlocks.WIRE_SCREEN.get().defaultBlockState(), Block.UPDATE_ALL);
        }
        // Brass Pressure Plate welcome sensor at entrance center
        sl.setBlock(new BlockPos(cx, y, z + 2), ModBlocks.BRASS_PRESSURE_PLATE.get().defaultBlockState(), Block.UPDATE_ALL);

        // Welcome starter tool chest on left pedestal
        BlockPos chestPos = new BlockPos(cx - 4, y, z + 3);
        sl.setBlock(chestPos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        if (sl.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
            chest.setItem(0, new ItemStack(ModItems.WIRING_TOOL.get()));
            chest.setItem(1, new ItemStack(ModItems.BRASS_PUNCHCARD.get(), 16));
            chest.setItem(2, new ItemStack(ModItems.HANDHELD_SIGNAL_RADIO.get()));
            chest.setItem(3, new ItemStack(ModItems.BRASS_LASER_DESIGNATOR.get()));
            chest.setItem(4, new ItemStack(ModItems.BRASS_SPECTRUM_ANALYZER.get()));
            chest.setItem(5, new ItemStack(ModItems.AVIATOR_MONOCLE.get()));
            chest.setItem(6, new ItemStack(ModItems.CLOCKWORK_DRONE.get()));
        }

        // Tour Guide Clockwork Drone Dock on right pedestal + live hovering Tour Drone!
        BlockPos dockPos = new BlockPos(cx + 4, y, z + 3);
        sl.setBlock(dockPos, ModBlocks.BRASS_DRONE_DOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        if (sl.getBlockEntity(dockPos) instanceof BrassDroneDockBlockEntity dock) {
            dock.seedShowcaseTourDrone(sl, ShowcaseCatalog.TOUR_DRONE_KEY, ShowcaseCatalog.TOUR_DRONE_MARQUEE);
        }
    }

    private static void buildPedestalRow(ServerLevel sl, int cx, int y, int z,
                                         Block left1, Block left2, Block right1, Block right2) {
        placeOnPedestal(sl, new BlockPos(cx - 5, y, z + 3), left1);
        placeOnPedestal(sl, new BlockPos(cx - 5, y, z + 9), left2);
        placeOnPedestal(sl, new BlockPos(cx + 5, y, z + 3), right1);
        placeOnPedestal(sl, new BlockPos(cx + 5, y, z + 9), right2);
    }

    private static void placeOnPedestal(ServerLevel sl, BlockPos pos, Block exhibit) {
        sl.setBlock(pos, Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
        sl.setBlock(pos.above(), exhibit.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static void buildFrankBooth(ServerLevel sl, int cx, int y, int z) {
        // 7-block Wired Brass Rail shuttle track along the right side of Aisle 5
        int railX = cx + 5;
        for (int dz = 2; dz <= 10; dz++) {
            BlockPos rp = new BlockPos(railX, y, z + dz);
            sl.setBlock(rp.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
            sl.setBlock(rp, ModBlocks.WIRED_BRASS_RAIL.get().defaultBlockState(), Block.UPDATE_ALL);
            // Glass viewing screen between boardwalk and Frank
            sl.setBlock(new BlockPos(railX - 1, y, z + dz), Blocks.TINTED_GLASS.defaultBlockState(), Block.UPDATE_ALL);
        }
        // Gimbal Aimer & Variable Board watching Frank
        placeOnPedestal(sl, new BlockPos(cx - 5, y, z + 5), ModBlocks.BRASS_GIMBAL_AIMER.get());
        placeOnPedestal(sl, new BlockPos(cx - 5, y, z + 8), ModBlocks.WIRED_SHIPYARD_NOZZLE.get());

        // Spawn "Frank the Volunteer" — helmeted, sun-safe, persistent, invulnerable Zombie in a Minecart!
        BlockPos frankPos = new BlockPos(railX, y, z + 6);
        Minecart cart = new Minecart(sl, frankPos.getX() + 0.5, frankPos.getY() + 0.06, frankPos.getZ() + 0.5);
        sl.addFreshEntity(cart);
        Zombie frank = EntityType.ZOMBIE.create(sl);
        if (frank != null) {
            frank.moveTo(frankPos.getX() + 0.5, frankPos.getY() + 0.1, frankPos.getZ() + 0.5, 90.0f, 0.0f);
            frank.setCustomName(Component.literal(ShowcaseCatalog.FRANK_DISPLAY_NAME));
            frank.setCustomNameVisible(true);
            frank.setPersistenceRequired();
            frank.setInvulnerable(true);
            frank.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            frank.setDropChance(EquipmentSlot.HEAD, 0.0f);
            sl.addFreshEntity(frank);
            frank.startRiding(cart, true);
        }
    }

    private static void buildBrainRoom(ServerLevel sl, int cx, int y, int z) {
        // Glass-walled Grand Finale Pavilion revealing the Tour Drone's Live Brain & 4 Personality Cards
        placeOnPedestal(sl, new BlockPos(cx - 4, y, z + 4), ModBlocks.WIRE_CHUNKLOADER.get());
        placeOnPedestal(sl, new BlockPos(cx, y, z + 6), ModBlocks.BRASS_PUNCHCARD_CAROUSEL.get());
        placeOnPedestal(sl, new BlockPos(cx + 4, y, z + 4), ModBlocks.BRASS_CARD_DECK.get());

        // Giant 3x2 telemetry wall behind the Brain Room
        for (int dx = -1; dx <= 1; dx++) {
            sl.setBlock(new BlockPos(cx + dx, y + 1, z + 11), ModBlocks.WIRE_SCREEN.get().defaultBlockState(), Block.UPDATE_ALL);
            sl.setBlock(new BlockPos(cx + dx, y + 2, z + 11), ModBlocks.WIRE_SCREEN.get().defaultBlockState(), Block.UPDATE_ALL);
        }

        // Chest stocked with all 4 Hot-Swappable Tour Drone Personality Punchcards!
        BlockPos caddyChestPos = new BlockPos(cx, y, z + 4);
        sl.setBlock(caddyChestPos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH), Block.UPDATE_ALL);
        if (sl.getBlockEntity(caddyChestPos) instanceof ChestBlockEntity chest) {
            int slot = 0;
            for (DronePersonalityCard card : ShowcaseCatalog.tourDronePersonalityCards()) {
                ItemStack st = new ItemStack(ModItems.BRASS_PUNCHCARD.get());
                BrassPunchcardItem.setCardData(st, card.toPunchcardData());
                chest.setItem(slot++, st);
            }
        }
    }
}
