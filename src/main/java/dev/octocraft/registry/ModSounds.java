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
            BRAKE = make("vehicle.brake"), CLACK = make("vehicle.clack"), LORRY = make("vehicle.lorry"),
            SHIP_ENGINE = make("vehicle.ship_engine"), SHIP_HORN = make("vehicle.ship_horn"), CREAK = make("vehicle.creak");

    /** guns (tools/gen_combat_sounds.py) */
    public static final DeferredHolder<SoundEvent, SoundEvent> TANK_GUN = make("combat.tank_gun"), CANNON = make("combat.cannon"),
            SHELL_WHISTLE = make("combat.shell_whistle"), EXPLOSION = make("combat.explosion"),
            RELOAD = make("combat.reload"), RICOCHET = make("combat.ricochet"), MG_BURST = make("combat.mg_burst");

    /** hand-held weapons */
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFLE = make("combat.rifle"), MUSKET = make("combat.musket"),
            BOLT = make("combat.bolt"), MAG_OUT = make("combat.mag_out"), MAG_IN = make("combat.mag_in"), DRY_FIRE = make("combat.dry_fire"),
            FLAME = make("combat.flame"), RAMROD = make("combat.ramrod"), CARTRIDGE = make("combat.cartridge");

    /** field music: the drums on the march, the bugle for the charge */
    public static final DeferredHolder<SoundEvent, SoundEvent> DRUM = make("combat.drum"), BUGLE = make("combat.bugle");

    /** the music of the period (client.PeriodMusic; tools/music.py) */
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_MENU = make("music.menu"), MUSIC_PEACE = make("music.peace"), MUSIC_WAR = make("music.war");

    private static DeferredHolder<SoundEvent, SoundEvent> make(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(Octocraft.id(id)));
    }

    private ModSounds() {}
}
