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
 * joints; horses' hooves beat with their trot and the wagon creaks; trucks and ships run an engine loop whose
 * pitch follows their speed; ships sound their horn leaving and arriving.
 */
public final class VehicleSounds {
    private static final double CHUFF = 1.1, RAIL = 14.0, HOOF = 0.65;

    private static final class State {
        double chuffAt = Double.NaN, clackAt = Double.NaN, hoofAt = Double.NaN;
        boolean stopped, braking, seen;
        double speed;
        int creakIn = 60, whineIn;
        float turret = Float.NaN;
        boolean crewed;
        Loop loop, tracks;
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
            if (e.getValue().tracks != null) mc.getSoundManager().stop(e.getValue().tracks);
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
        combat(mc, v, s, m, speed);
        boolean truck = m.startsWith("truck_"), ship = v.ship();
        if (truck || ship) {
            if (s.loop == null || s.loop.done()) {
                s.loop = new Loop(v, ship ? ModSounds.SHIP_ENGINE.get() : ModSounds.TRUCK_ENGINE.get());
                mc.getSoundManager().play(s.loop);
            }
            if (ship) {
                s.loop.wantVolume = 2.5f;
                s.loop.wantPitch = (float) (0.75 + Math.min(0.5, speed * 1.4));
            } else {
                s.loop.wantVolume = stopped ? 0.35f : (float) (0.6 + Math.min(0.5, speed * 2));
                s.loop.wantPitch = (float) (0.7 + Math.min(0.9, speed * 2.4));
            }
            if (ship && s.stopped != stopped) play(mc, v, ModSounds.SHIP_HORN.get(), 8f, 1f);
        }
        s.stopped = stopped;
        s.speed = speed;
    }

    /**
     * tanks: a deep engine loop and, on the move, the clank of the tracks; the turret motor whines while it
     * traverses. Half-tracks and carriers add the tracks to their engine; light cars run a small engine;
     * aircraft drone with radial or inline engines (a formation's drone for the multi-engined), louder and
     * higher as they gather speed
     */
    private static void combat(Minecraft mc, VehicleEntity v, State s, String m, double speed) {
        TrainModels.Model model = TrainModels.get(m);
        String engine = model.engine();
        if (engine == null || engine.equals("gun")) return;           // towed guns, machine guns, mortars: no engine
        boolean running = v.getFirstPassenger() != null || speed > 0.01;
        boolean crewed = v.getFirstPassenger() != null;
        if (crewed && !s.crewed) play(mc, v, ModSounds.ENGINE_START.get(), model.aircraft() ? 2.5f : 1.5f,
                m.startsWith("moto_") ? 1.45f : engine.equals("jeep") ? 1.15f : m.startsWith("htank_") ? 0.65f : engine.equals("tank") ? 0.8f : 1f);   // the starter, then the engine catches
        s.crewed = crewed;
        SoundEvent e = switch (engine) {
            case "tank" -> ModSounds.TANK_ENGINE.get();
            case "apc" -> ModSounds.APC_ENGINE.get();
            case "jeep" -> ModSounds.JEEP_ENGINE.get();
            case "radial" -> model.engines() > 1 ? ModSounds.BOMBER_DRONE.get() : ModSounds.RADIAL_ENGINE.get();
            default -> model.engines() > 1 ? ModSounds.BOMBER_DRONE.get() : ModSounds.INLINE_ENGINE.get();
        };
        if (s.loop == null || s.loop.done()) {
            s.loop = new Loop(v, e);
            mc.getSoundManager().play(s.loop);
        }
        boolean air = model.aircraft();
        s.loop.wantVolume = !running ? 0.0f : (float) ((air ? 2.0 : engine.equals("tank") ? 1.2 : 0.7) + Math.min(air ? 2.0 : 0.6, speed * 3));
        s.loop.wantPitch = (float) ((air ? 0.75 : m.startsWith("moto_") ? 1.15 : m.startsWith("htank_") ? 0.55 : 0.7)
                + Math.min(air ? 0.6 : 0.7, speed * (air ? 1.5 : 2.2)));
        if (model.tracks()) {
            if (s.tracks == null || s.tracks.done()) {
                s.tracks = new Loop(v, ModSounds.TANK_TRACKS.get());
                mc.getSoundManager().play(s.tracks);
            }
            s.tracks.wantVolume = (float) Math.min(1.4, speed * 4);
            s.tracks.wantPitch = (float) (0.6 + Math.min(0.8, speed * 2));
        }
        if (model.turret() != null) {                     // the traverse motor while the turret swings
            float t = v.turret();
            if (!Float.isNaN(s.turret) && Math.abs(net.minecraft.util.Mth.wrapDegrees(t - s.turret)) > 0.3f && --s.whineIn <= 0) {
                s.whineIn = 18;
                play(mc, v, ModSounds.TURRET.get(), 0.6f, dev.octocraft.vehicle.VehicleSizes.armoured(m) ? 1f : 1.3f);
            }
            s.turret = t;
        }
    }

    private VehicleSounds() {}
}
