package dev.octocraft.vehicle;

import dev.octocraft.citizen.CitizenEntity;
import dev.octocraft.logistics.PathWalk;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.registry.ModEntities;
import dev.octocraft.town.Defs;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.SettlerConvoy;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The ship that carries settlers (or people being moved) over the sea ({@link SettlerConvoy#bySea}). The voyage is
 * simulated along its sea lane; while a player is near, the ship is there: a clipper in the nation's design, with
 * some of the settlers on her deck. Anyone may attack her, like a merchantman: people aboard can be killed, and a ship
 * sunk takes the supplies and half her people down with her; the rest get back home. She needs no player to sail.
 */
public final class SettlerShips {
    static final String MODEL = "ship_clipper";
    /** seen from this far off, and gone again beyond the second */
    private static final double NEAR = 256, FAR = 300;
    private static final int SINKING_TICKS = 600;

    private static final class Ship {
        VehicleEntity v;
        PathWalk walk;
        float damage;
        long warned = -10000, sunkAt = -1;
    }

    private static final Map<UUID, Ship> ships = new HashMap<>();

    private SettlerShips() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> ships.clear());
    }

    /** is this the id of a settlers' ship now at sea (or going down)? */
    static boolean owns(UUID id) { return id != null && ships.containsKey(id); }

    /** the ship carrying a convoy, if a player is near enough for her to be there (devtest) */
    public static VehicleEntity of(UUID convoy) {
        Ship s = ships.get(convoy);
        return s == null ? null : s.v;
    }

    private static SettlerConvoy convoy(MinecraftServer server, UUID id) {
        for (SettlerConvoy c : OctoWorldData.get(server).state.convoys) if (c.id().equals(id)) return c;
        return null;
    }

    private static void tick(MinecraftServer server) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        if (ships.isEmpty() && w.convoys.isEmpty()) return;
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        ships.entrySet().removeIf(e -> {                             // landed, lost, or gone to the bottom
            Ship s = e.getValue();
            boolean over = s.sunkAt >= 0 ? now - s.sunkAt > SINKING_TICKS : convoy(server, e.getKey()) == null;
            if (over && s.v != null) Convoys.remove(s.v);
            return over;
        });
        for (SettlerConvoy c : w.convoys) {
            if (!c.bySea()) continue;
            Ship s = ships.get(c.id());
            if (s != null && s.sunkAt >= 0) continue;
            if (s == null && now % 10 != 0) continue;
            double d = c.seaDistance(now);
            if (Double.isNaN(d)) {
                if (s != null && s.v != null) { Convoys.remove(s.v); s.v = null; }
                continue;
            }
            if (s == null) {
                s = new Ship();
                s.walk = new PathWalk(Arrays.copyOfRange(c.path(), c.seaFrom(), c.seaTo() + 1));
                ships.put(c.id(), s);
            }
            place(level, c, s, d, now);
        }
    }

    private static void place(ServerLevel level, SettlerConvoy c, Ship s, double d, long now) {
        double len = VehicleSizes.get(MODEL).length(), L = s.walk.length;
        double nose = L <= len + 1 ? Math.max(len, d) : len + Math.min(1, Math.max(0, d / L)) * (L - len);   // alongside at both ends
        double[] a = s.walk.at(nose), b = s.walk.at(nose - len);
        double x = (a[0] + b[0]) / 2, z = (a[1] + b[1]) / 2;
        if (s.v != null && s.v.isRemoved()) s.v = null;
        if (now % 10 == 0 || s.v == null) {
            double near = Double.MAX_VALUE;
            for (ServerPlayer p : level.players()) near = Math.min(near, Math.hypot(p.getX() - x, p.getZ() - z));
            if (!level.hasChunkAt(BlockPos.containing(x, 64, z)) || near > (s.v == null ? NEAR : FAR)) {
                if (s.v != null) { Convoys.remove(s.v); s.v = null; }
                return;
            }
        }
        double y = Convoys.afloat(level, a, b);
        double dx = a[0] - b[0], dz = a[1] - b[1];
        float yaw = Math.hypot(dx, dz) < 1e-4 ? 0 : (float) Math.toDegrees(Math.atan2(-dx, dz));
        if (s.v == null) {
            s.v = spawn(level, c, x, y, z, yaw);
            if (s.v == null) return;
        }
        s.v.setPos(x, y, z);
        s.v.setYRot(yaw);
        s.v.setXRot(0);
        s.v.setStopped(d <= 0 || d >= L);
    }

    private static VehicleEntity spawn(ServerLevel level, SettlerConvoy c, double x, double y, double z, float yaw) {
        VehicleEntity v = ModEntities.VEHICLE.get().create(level);
        if (v == null) return null;
        v.setModel(MODEL);
        Nation n = OctoWorldData.get(level.getServer()).state.nations.get(c.nation());
        if (n != null && n.culture != null && !n.culture.isEmpty()) v.setSkin(n.culture);
        v.link(c.id(), 0);
        v.moveTo(x, y, z, yaw, 0);
        if (!level.addFreshEntity(v)) return null;
        // the settlers on deck: as many as there are places (the rest are below)
        TownState st = TownData.get(level.getServer()).state(c.sourceTown());
        String styleId = st != null && st.style != null ? st.style : "german";
        Defs.Style style = Defs.STYLES.server().get(styleId);
        int skins = style == null ? 1 : Math.max(1, style.citizenSkins());
        int seats = Math.min(VehicleSizes.get(MODEL).seats().length, c.settlers());
        for (int i = 0; i < seats; i++) {
            CitizenEntity ce = ModEntities.CITIZEN.get().create(level);
            if (ce == null) break;
            ce.setup(c.sourceTown(), styleId, level.random.nextInt(skins));
            ce.setCrew(c.id(), i);
            ce.moveTo(x, y + 1, z, yaw, 0);
            level.addFreshEntity(ce);
            ce.startRiding(v, true);
        }
        return v;
    }

    // ---- attacks -------------------------------------------------------------------------------------

    /** the ship hit (Convoys.hurt hands her over) */
    static boolean hurt(ServerLevel level, VehicleEntity v, DamageSource source, float amount) {
        Ship s = ships.get(v.freight);
        SettlerConvoy c = convoy(level.getServer(), v.freight);
        if (s == null || c == null || s.sunkAt >= 0) return false;
        warn(level, s, c, source);
        s.damage += amount;
        if (s.damage >= VehicleSizes.health(MODEL)) sink(level, s, c);
        return true;
    }

    /** one of the people aboard hurt */
    static void settlerHurt(ServerLevel level, UUID convoy, DamageSource source) {
        Ship s = ships.get(convoy);
        SettlerConvoy c = convoy(level.getServer(), convoy);
        if (s != null && c != null && s.sunkAt < 0) warn(level, s, c, source);
    }

    /** one of the people aboard killed: one fewer arrives; with nobody left the voyage is over */
    static void settlerDied(ServerLevel level, UUID convoy, DamageSource source) {
        MinecraftServer server = level.getServer();
        SettlerConvoy c = convoy(server, convoy);
        Ship s = ships.get(convoy);
        if (c == null || s == null || s.sunkAt >= 0) return;         // those lost with the ship are counted there
        warn(level, s, c, source);
        WorldSnapshot w = OctoWorldData.get(server).state;
        int i = w.convoys.indexOf(c);
        if (c.settlers() > 1) w.convoys.set(i, c.withSettlers(c.settlers() - 1));
        else {
            w.convoys.remove(i);
            tell(server, c, Component.literal("Everyone aboard the ship of " + c.name() + " was killed.").withStyle(ChatFormatting.RED));
        }
        OctoWorldData.get(server).setDirty();
        OctoNetwork.syncAll(server);
    }

    private static void sink(ServerLevel level, Ship s, SettlerConvoy c) {
        MinecraftServer server = level.getServer();
        long now = level.getGameTime();
        s.sunkAt = now;
        for (Entity p : new ArrayList<>(s.v.getPassengers())) {
            p.stopRiding();
            if (p instanceof CitizenEntity) p.discard();
        }
        s.v.markDestroyed(now);
        s.v.setWrecked(true);
        s.v.setPos(s.v.getX(), s.v.getY() - 4, s.v.getZ());              // settles low in the water, then she's gone
        Wrecks.destroyed(level, s.v);
        OctoWorldData data = OctoWorldData.get(server);
        data.state.convoys.remove(c);
        int saved = c.settlers() / 2, lost = c.settlers() - saved;
        var home = OctoWorld.get(server).town(c.sourceTown()).orElse(null);
        boolean back = saved > 0 && !c.bonded() && home != null && c.nation().equals(home.nation());
        if (back) {
            TownState st = TownData.get(server).state(home.id());
            st.population += saved;
            TownService.recompute(st);
            TownService.sync(server, home, st);
            TownData.get(server).setDirty();
        }
        String rest = saved == 0 ? "" : back ? "; " + saved + " were picked up and are back in " + home.name()
                : c.bonded() ? "; " + saved + " reached the shore and are free" : "; " + saved + " reached the shore and went their own way";
        tell(server, c, Component.literal("The ship of " + c.name() + " was sunk near " + (int) s.v.getX() + ", " + (int) s.v.getZ()
                + ": " + lost + " people and her supplies were lost" + rest + ".").withStyle(ChatFormatting.RED));
        data.setDirty();
        OctoNetwork.syncAll(server);
    }

    private static void warn(ServerLevel level, Ship s, SettlerConvoy c, DamageSource source) {
        long now = level.getGameTime();
        if (!Convoys.attack(source) || now - s.warned < 600 || s.v == null) return;
        s.warned = now;
        Entity by = source.getEntity();
        tell(level.getServer(), c, Component.literal("The ship of " + c.name() + " is under attack" + (by == null ? "" : " by " + by.getName().getString())
                + " near " + (int) s.v.getX() + ", " + (int) s.v.getZ() + "!").withStyle(ChatFormatting.RED));
    }

    private static void tell(MinecraftServer server, SettlerConvoy c, Component msg) {
        Nation n = OctoWorldData.get(server).state.nations.get(c.nation());
        if (n == null) return;
        for (UUID m : n.members) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) p.sendSystemMessage(msg);
        }
    }

    /** right-click: who she is and where she's bound */
    static void describe(ServerLevel level, UUID id, Player player) {
        SettlerConvoy c = convoy(level.getServer(), id);
        Ship sh = ships.get(id);
        var mine = OctoWorldData.get(level.getServer()).state.nationOf(player.getUUID());
        if (c != null && sh != null && sh.v != null && sh.sunkAt < 0 && !player.isShiftKeyDown() && player.getVehicle() != sh.v
                && mine != null && mine.id.equals(c.nation()) && sh.v.board(player)) {       // her own people may sail with them
            player.displayClientMessage(Component.literal("Aboard with the settlers: sneak to get off."), true);
            return;
        }
        player.displayClientMessage(c == null ? Component.literal("She's going down.")
                : Component.literal(c.bonded() ? c.name() + ": " + c.settlers() + " people aboard."
                : "Settlers for " + c.name() + ": " + c.settlers() + " aboard, there in "
                + dev.octocraft.world.SettlementService.duration(Math.max(0, c.arrives() - level.getGameTime())) + "."), true);
    }
}
