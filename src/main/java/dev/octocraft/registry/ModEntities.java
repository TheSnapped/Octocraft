package dev.octocraft.registry;

import dev.octocraft.Octocraft;
import dev.octocraft.citizen.CitizenEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Octocraft.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<CitizenEntity>> CITIZEN = ENTITIES.register("citizen",
            () -> EntityType.Builder.<CitizenEntity>of(CitizenEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10).build("citizen"));

    public static final DeferredHolder<EntityType<?>, EntityType<dev.octocraft.vehicle.VehicleEntity>> VEHICLE = ENTITIES.register("vehicle",
            () -> EntityType.Builder.<dev.octocraft.vehicle.VehicleEntity>of(dev.octocraft.vehicle.VehicleEntity::new, MobCategory.MISC)
                    .sized(2.4f, 2.5f).clientTrackingRange(20).updateInterval(1).build("vehicle"));   // ships are seen from far off

    /** a man of a division unpacked near a player (war.Soldiers) */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.octocraft.war.SoldierEntity>> SOLDIER = ENTITIES.register("soldier",
            () -> EntityType.Builder.<dev.octocraft.war.SoldierEntity>of(dev.octocraft.war.SoldierEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(12).build("soldier"));


    /** a thrown hand grenade (war.GrenadeEntity) */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.octocraft.war.GrenadeEntity>> GRENADE = ENTITIES.register("grenade",
            () -> EntityType.Builder.<dev.octocraft.war.GrenadeEntity>of(dev.octocraft.war.GrenadeEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).clientTrackingRange(8).updateInterval(5).build("grenade"));

    public static void attributes(EntityAttributeCreationEvent e) {
        e.put(CITIZEN.get(), CitizenEntity.attributes().build());
        e.put(SOLDIER.get(), dev.octocraft.war.SoldierEntity.attributes().build());
    }

    private ModEntities() {}
}
