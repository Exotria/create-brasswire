package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.seat.BrasswireSeatEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Entity type registrations for Create: Brasswire.
 */
public final class ModEntities {
    private ModEntities() {}

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, CreateBrasswire.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<BrasswireSeatEntity>> BRASSWIRE_SEAT =
            ENTITY_TYPES.register("brasswire_seat", () ->
                    EntityType.Builder.<BrasswireSeatEntity>of(BrasswireSeatEntity::new, MobCategory.MISC)
                            .sized(0.25f, 0.35f)
                            .clientTrackingRange(5)
                            .updateInterval(Integer.MAX_VALUE)
                            .fireImmune()
                            .build("brasswire_seat"));

    public static final DeferredHolder<EntityType<?>, EntityType<com.exotria.createbrasswire.content.drone.ClockworkDroneEntity>> CLOCKWORK_DRONE =
            ENTITY_TYPES.register("clockwork_drone", () ->
                    EntityType.Builder.<com.exotria.createbrasswire.content.drone.ClockworkDroneEntity>of(
                                    com.exotria.createbrasswire.content.drone.ClockworkDroneEntity::new, MobCategory.MISC)
                            .sized(0.72f, 0.56f)
                            .clientTrackingRange(8)
                            .updateInterval(2)
                            .fireImmune()
                            .build("clockwork_drone"));

    public static void register(IEventBus modBus) {
        ENTITY_TYPES.register(modBus);
    }
}
