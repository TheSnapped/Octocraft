package dev.octocraft.registry;

import dev.octocraft.Octocraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** the vehicles' sounds (assets/octocraft/sounds.json; made by tools/gen_sounds.py) */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, Octocraft.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> CHUFF = make("vehicle.chuff"), WHISTLE = make("vehicle.whistle"),
            BRAKE = make("vehicle.brake"), CLACK = make("vehicle.clack"), TRUCK_ENGINE = make("vehicle.truck_engine"),
            SHIP_ENGINE = make("vehicle.ship_engine"), SHIP_HORN = make("vehicle.ship_horn"), CREAK = make("vehicle.creak");

    /** combat vehicles (tools/gen_combat_sounds.py) */
    public static final DeferredHolder<SoundEvent, SoundEvent> TANK_ENGINE = make("combat.tank_engine"), TANK_TRACKS = make("combat.tank_tracks"),
            TURRET = make("combat.turret"), TANK_GUN = make("combat.tank_gun"), SMALL_GUN = make("combat.small_gun"), MG = make("combat.mg"),
            CANNON = make("combat.cannon"), JEEP_ENGINE = make("combat.jeep_engine"), APC_ENGINE = make("combat.apc_engine"),
            RADIAL_ENGINE = make("combat.radial_engine"), INLINE_ENGINE = make("combat.inline_engine"), BOMBER_DRONE = make("combat.bomber_drone"),
            DIVE_SIREN = make("combat.dive_siren"), BOMB_WHISTLE = make("combat.bomb_whistle"), SHELL_WHISTLE = make("combat.shell_whistle"), EXPLOSION = make("combat.explosion"),
            RELOAD = make("combat.reload"), RICOCHET = make("combat.ricochet"), ENGINE_START = make("combat.engine_start");

    /** hand-held weapons */
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFLE = make("combat.rifle"), SMG = make("combat.smg"), LMG = make("combat.lmg"),
            BOLT = make("combat.bolt"), MAG_OUT = make("combat.mag_out"), MAG_IN = make("combat.mag_in"), DRY_FIRE = make("combat.dry_fire"),
            FLAME = make("combat.flame"), RAMROD = make("combat.ramrod"), CARTRIDGE = make("combat.cartridge");

    /** field music: the drums on the march, the bugle for the charge */
    public static final DeferredHolder<SoundEvent, SoundEvent> DRUM = make("combat.drum"), BUGLE = make("combat.bugle");

    private static DeferredHolder<SoundEvent, SoundEvent> make(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(Octocraft.id(id)));
    }

    private ModSounds() {}
}
