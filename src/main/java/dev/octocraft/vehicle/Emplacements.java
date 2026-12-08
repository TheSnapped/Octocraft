package dev.octocraft.vehicle;

import dev.octocraft.Octocraft;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.LinkedHashMap;
import java.util.UUID;

/**
 * Crew-served weapons on the ground. Machine guns and mortars are carried: packed up into the crew's
 * inventory (gun and the ammunition it held) and set up again where they are wanted. The heavy pieces
 * (anti-tank, field and anti-aircraft guns) cannot be carried or pushed far: they are hitched to a lorry
 * or a team of horses and towed, trail to the hitch and muzzle trailing.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID)
public final class Emplacements {

    /** the last thing told to a player (for the automated test) */
    public static String lastMessage = "";

    private static void tell(ServerPlayer p, String msg) {
        lastMessage = msg;
        p.displayClientMessage(Component.literal(msg), true);
    }

    /** the man-portable ones: machine guns and mortars */
    public static boolean portable(String model) { return model.startsWith("mg_") || model.startsWith("mortar_"); }

    /** the towed ones: anti-tank, field and anti-aircraft guns */
    public static boolean towed(String model) { return VehicleSizes.emplaced(model) && !portable(model); }

    /** what may pull a gun: lorries, horse wagons (a team of horses) and horses */
    static boolean canTow(Entity e) {
        if (e instanceof AbstractHorse h) return h.isAlive();
        if (e instanceof VehicleEntity v && v.driven() && !v.wrecked()) {
            String m = v.model();
            return VehicleSizes.type(m).equals("truck") || m.startsWith("horse_wagon");
        }
        return false;
    }

    /** sneak + right click with an empty hand on one of your own guns: pack it up, or hitch / unhitch it */
    public static InteractionResult sneakUse(ServerLevel level, VehicleEntity v, Freight f, ServerPlayer p) {
        if (v.wrecked()) { tell(p, "It's wrecked."); return InteractionResult.CONSUME; }
        if (portable(v.model())) return pack(level, v, f, p);
        if (v.towedBy != null) {
            v.towedBy = null;
            tell(p, "Unhitched: the crew can lay it from here.");
            return InteractionResult.CONSUME;
        }
        if (!v.getPassengers().isEmpty()) { tell(p, "The crew must get off it first."); return InteractionResult.CONSUME; }
        Entity best = null;
        double bd = 64;
        for (Entity e : level.getEntities(v, v.getBoundingBox().inflate(9), Emplacements::canTow)) {
            double d = e.distanceToSqr(v);
            if (d < bd) { bd = d; best = e; }
        }
        if (best == null) {
            tell(p, "Nothing to tow it: back a lorry or bring horses up to its trail.");
            return InteractionResult.CONSUME;
        }
        v.towedBy = best.getUUID();
        tell(p, "Hitched to the " + (best instanceof VehicleEntity tv ? (tv.model().startsWith("horse_wagon") ? "horse team" : "lorry")
                : best.getName().getString().toLowerCase()) + ".");
        return InteractionResult.CONSUME;
    }

    /** a machine gun or mortar into the player's inventory, with the rounds it held */
    private static InteractionResult pack(ServerLevel level, VehicleEntity v, Freight f, ServerPlayer p) {
        if (!v.getPassengers().isEmpty()) { tell(p, "The crew must get off it first."); return InteractionResult.CONSUME; }
        String item = item(v.model());
        var it = BuiltInRegistries.ITEM.get(Octocraft.id(item));
        give(p, new ItemStack(it));
        f.cargo.forEach((k, n) -> {
            var ammo = BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(k));
            for (int left = n; left > 0; left -= ammo.getDefaultMaxStackSize())
                give(p, new ItemStack(ammo, Math.min(left, ammo.getDefaultMaxStackSize())));
        });
        OctoWorldData.get(level.getServer()).state.freight.remove(f);
        v.discard();
        dev.octocraft.logistics.LogisticsService.changed();
        tell(p, "Packed up.");
        return InteractionResult.CONSUME;
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    /** the equipment item a crew-served weapon is kept as */
    static String item(String model) {
        String type = VehicleSizes.type(model);
        for (var e : Supply.VEHICLE_ITEMS.entrySet()) if (e.getValue().equals(type)) return e.getKey();
        return type;
    }

    /** right click the ground with a machine gun or mortar: set it up there, facing the way you face, empty */
    @SubscribeEvent
    static void setUp(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return;
        ItemStack held = e.getItemStack();
        String key = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
        String kind = key.equals("octocraft:machine_gun") ? "mg" : key.equals("octocraft:mortar") ? "mortar" : null;
        if (kind == null || p.isShiftKeyDown()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.CONSUME);
        var at = e.getPos().relative(e.getFace());
        if (setUp(level, p, kind, at.getX() + 0.5, at.getZ() + 0.5) == null) return;
        if (!p.getAbilities().instabuild) held.shrink(1);
        p.displayClientMessage(Component.literal("Set up. Load it with " + (kind.equals("mg") ? "small arms ammunition" : "artillery shells")
                + " (right click it holding them)."), true);
    }

    /** a machine gun ("mg") or mortar of the player's nation set up at (x, z), facing the way they face, unloaded */
    public static VehicleEntity setUp(ServerLevel level, ServerPlayer p, String kind, double x, double z) {
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        Nation mine = w.nationOf(p.getUUID());
        String model = Supply.modelFor(kind, mine == null ? "central_european" : mine.culture);
        if (model == null) return null;
        return Convoys.spawnUnit(level, mine == null ? p.getUUID() : mine.id, UUID.randomUUID(), model, x, z, p.getYRot(),
                new LinkedHashMap<>(), -1);
    }

    /** server, each tick of a hitched gun: it follows its tower like a trailer, trail to the hitch */
    static void tow(ServerLevel level, VehicleEntity gun) {
        Entity t = level.getEntity(gun.towedBy);
        if (t == null || t.isRemoved() || !canTow(t) || gun.wrecked() || t.distanceToSqr(gun) > 30 * 30) {
            gun.towedBy = null;
            return;
        }
        if (!gun.getPassengers().isEmpty()) gun.ejectPassengers();
        double[] tf = t instanceof VehicleEntity tv ? tv.forward()
                : new double[] {-Math.sin(Math.toRadians(t.getYRot())), Math.cos(Math.toRadians(t.getYRot()))};
        double back = t instanceof VehicleEntity tv ? tv.size().length() / 2 + 0.3 : 1.3;
        double hx = t.getX() - tf[0] * back, hz = t.getZ() - tf[1] * back;
        double dx = gun.getX() - hx, dz = gun.getZ() - hz, len = Math.hypot(dx, dz);
        if (len < 1e-3) { dx = -tf[0]; dz = -tf[1]; len = 1; }
        dx /= len;
        dz /= len;
        double half = gun.size().length() / 2;
        double x = hx + dx * half, z = hz + dz * half;
        double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        gun.absMoveTo(x, y, z, yaw, 0);
        gun.setDeltaMovement(0, 0, 0);
    }

    private Emplacements() {}
}
