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

    private static DeferredHolder<SoundEvent, SoundEvent> make(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(Octocraft.id(id)));
    }

    private ModSounds() {}
}
