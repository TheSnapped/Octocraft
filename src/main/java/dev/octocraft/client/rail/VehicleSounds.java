package dev.octocraft.client.rail;

import dev.octocraft.registry.ModSounds;
import dev.octocraft.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The vehicles' sounds, driven by how far each has moved: a locomotive chuffs four times per turn of its
 * driving wheels, whistles as it starts and squeals as it brakes to a stand; every car clicks over the rail
 * joints; horses' hooves beat with their trot and the wagon creaks; ships run an engine loop whose pitch follows
 * their speed and sound their horn leaving and arriving.
 */
public final class VehicleSounds {
    private static final double CHUFF = 1.1, RAIL = 14.0, HOOF = 0.65;

    private static final class State {
        double chuffAt = Double.NaN, clackAt = Double.NaN, hoofAt = Double.NaN;
        boolean stopped, braking, seen;
        double speed;
        int creakIn = 60;
        Loop loop;
    }

    private static final Map<Integer, State> states = new HashMap<>();

    /** an engine loop that follows its vehicle */
    private static final class Loop extends AbstractTickableSoundInstance {
        private final VehicleEntity v;
        float wantVolume, wantPitch;

        Loop(VehicleEntity v, SoundEvent e) {
            super(e, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.v = v;
            looping = true;
            delay = 0;
            volume = 0.01f;
            pitch = 0.8f;
            x = v.getX();
            y = v.getY();
            z = v.getZ();
        }

        @Override
        public void tick() {
            if (v.isRemoved() || v.wrecked()) {
                stop();
                return;
            }
            x = v.getX();
            y = v.getY() + 1;
            z = v.getZ();
            volume += (wantVolume - volume) * 0.08f;
            pitch += (wantPitch - pitch) * 0.08f;
        }

        boolean done() { return isStopped(); }
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        Set<Integer> here = new HashSet<>();
        for (VehicleEntity v : mc.level.getEntitiesOfClass(VehicleEntity.class, mc.player.getBoundingBox().inflate(200))) {
            here.add(v.getId());
            State s = states.computeIfAbsent(v.getId(), k -> new State());
            sound(mc, v, s);
        }
        states.entrySet().removeIf(e -> {
            if (here.contains(e.getKey())) return false;
            if (e.getValue().loop != null) mc.getSoundManager().stop(e.getValue().loop);
            return true;
        });
    }

    private static void play(Minecraft mc, VehicleEntity v, SoundEvent e, float volume, float pitch) {
        mc.level.playLocalSound(v.getX(), v.getY() + 1, v.getZ(), e, SoundSource.NEUTRAL, volume, pitch, false);
    }

    private static void sound(Minecraft mc, VehicleEntity v, State s) {
        String m = v.model();
        double travel = v.travel, speed = Math.abs(v.travel - v.travelO);
        boolean stopped = v.stoppedHere();
        if (!s.seen) {                                       // first sight: no whistle for a train already under way
            s.seen = true;
            s.stopped = stopped;
            s.chuffAt = s.clackAt = s.hoofAt = travel;
        }
        if (v.wrecked()) return;
        boolean loco = m.startsWith("loco_") && !m.endsWith("_tender");
        boolean rail = m.startsWith("loco_") || m.startsWith("wagon_") || m.startsWith("brake_van") || m.startsWith("coach");
        if (loco) {
            if (Math.abs(travel - s.chuffAt) >= CHUFF) {
                s.chuffAt = travel;
                play(mc, v, ModSounds.CHUFF.get(), (float) Math.min(1.6, 0.5 + speed * 3), 0.92f + v.getRandom().nextFloat() * 0.12f);
            }
            if (s.stopped && !stopped) play(mc, v, ModSounds.WHISTLE.get(), 4f, 1f);
            // braking to a stand: a squeal as the speed falls through walking pace
            if (speed < s.speed - 1e-4 && speed < 0.12 && speed > 0.015 && !s.braking) {
                s.braking = true;
                play(mc, v, ModSounds.BRAKE.get(), 1.6f, 1f);
            }
            if (speed > 0.2 || speed < 0.002) s.braking = false;
        }
        if (rail && speed > 0.01 && Math.abs(travel - s.clackAt) >= RAIL) {
            s.clackAt = travel;
            play(mc, v, ModSounds.CLACK.get(), (float) Math.min(1.2, 0.3 + speed * 2), (float) Math.min(1.3, 0.8 + speed));
        }
        if (m.startsWith("horse_wagon") && speed > 0.005) {
            if (Math.abs(travel - s.hoofAt) >= HOOF) {
                s.hoofAt = travel;
                play(mc, v, SoundEvents.HORSE_STEP, 0.35f, 0.9f + v.getRandom().nextFloat() * 0.2f);
            }
            if (--s.creakIn <= 0) {
                s.creakIn = 60 + v.getRandom().nextInt(80);
                play(mc, v, ModSounds.CREAK.get(), 0.5f, 0.85f + v.getRandom().nextFloat() * 0.3f);
            }
        }
        if (m.startsWith("lorry_") || dev.octocraft.vehicle.VehicleSizes.armoured(m)) {                          // one big slow engine, louder as it pulls away
            if (s.loop == null || s.loop.done()) {
                s.loop = new Loop(v, ModSounds.LORRY.get());
                mc.getSoundManager().play(s.loop);
            }
            s.loop.wantVolume = stopped ? 0.35f : 0.8f;
            s.loop.wantPitch = (float) (0.7 + Math.min(0.5, speed * 1.8));
        }
        if (dev.octocraft.vehicle.VehicleSizes.plane(m)) {                 // the drone of a rotary: the lorry's engine run fast
            if (s.loop == null || s.loop.done()) {
                s.loop = new Loop(v, ModSounds.LORRY.get());
                mc.getSoundManager().play(s.loop);
            }
            s.loop.wantVolume = stopped || speed < 0.05 ? 0.2f : 5f;
            s.loop.wantPitch = m.startsWith("bomber_") ? 1.25f : 1.75f;
        }
        if (v.ship()) {
            if (s.loop == null || s.loop.done()) {
                s.loop = new Loop(v, ModSounds.SHIP_ENGINE.get());
                mc.getSoundManager().play(s.loop);
            }
            s.loop.wantVolume = 2.5f;
            s.loop.wantPitch = (float) (0.75 + Math.min(0.5, speed * 1.4));
            if (s.stopped != stopped) play(mc, v, ModSounds.SHIP_HORN.get(), 8f, 1f);
        }
        s.stopped = stopped;
        s.speed = speed;
    }

    private VehicleSounds() {}
}
