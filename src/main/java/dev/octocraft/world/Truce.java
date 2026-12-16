package dev.octocraft.world;

import dev.octocraft.OctoConfig;
import dev.octocraft.citizen.CitizenEntity;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.vehicle.Convoys;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.war.SoldierEntity;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A nation none of whose players is online is under truce: it can't be attacked, occupied or plundered, nor can it attack,
 * and nobody else may break, build, open or use anything on its land, or harm its people, soldiers, animals and vehicles.
 * The truce begins {@code offlineGraceMinutes} after its last player left (nobody escapes a battle by logging off) and
 * lasts {@code returnTruceMinutes} after the first one is back. An AI-led state shares its overlord's truce. Wars go on on
 * paper and only rest: {@link WorldSnapshot#fights} is what every battle asks.
 */
public final class Truce {
    private Truce() {}

    /** off in the devtests, whose made-up nations have no players (client.DevDriver) */
    public static boolean on = true;

    private static boolean enabled() { return on && OctoConfig.OFFLINE_TRUCE.get(); }

    public static void init() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ServerTickEvent.Post e) -> { if (e.getServer().getTickCount() % 20 == 3) tick(e.getServer()); });
        bus.addListener(EventPriority.HIGH, (BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof ServerLevel l && barred(l, e.getPos(), e.getPlayer())) { e.setCanceled(true); say(e.getPlayer(), l, e.getPos()); }
        });
        bus.addListener(EventPriority.HIGH, (BlockEvent.EntityPlaceEvent e) -> {
            if (e.getEntity() != null && e.getLevel() instanceof ServerLevel l && barred(l, e.getPos(), e.getEntity())) { e.setCanceled(true); say(e.getEntity(), l, e.getPos()); }
        });
        bus.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getLevel() instanceof ServerLevel l)) return;
            BlockPos beside = e.getFace() == null ? e.getPos() : e.getPos().relative(e.getFace());
            if (barred(l, e.getPos(), e.getEntity()) || barred(l, beside, e.getEntity())) { e.setCanceled(true); say(e.getEntity(), l, e.getPos()); }
        });
        bus.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickItem e) -> {       // a bucket pours without a click on a block
            if (!(e.getLevel() instanceof ServerLevel l) || !(e.getItemStack().getItem() instanceof BucketItem)) return;
            var hit = e.getEntity().pick(6, 1, true);
            BlockPos at = BlockPos.containing(hit.getLocation());
            if (barred(l, at, e.getEntity())) { e.setCanceled(true); say(e.getEntity(), l, at); }
        });
        bus.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteract e) -> {
            if (e.getLevel() instanceof ServerLevel l && shielded(l, e.getTarget(), e.getEntity())) { e.setCanceled(true); say(e.getEntity(), l, e.getPos()); }
        });
        bus.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteractSpecific e) -> {
            if (e.getLevel() instanceof ServerLevel l && shielded(l, e.getTarget(), e.getEntity())) e.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGH, (AttackEntityEvent e) -> {
            if (e.getEntity().level() instanceof ServerLevel l && shielded(l, e.getTarget(), e.getEntity())) { e.setCanceled(true); say(e.getEntity(), l, e.getTarget().blockPosition()); }
        });
        bus.addListener(EventPriority.HIGH, (LivingIncomingDamageEvent e) -> {
            Entity by = e.getSource().getEntity();
            if (by != null && e.getEntity().level() instanceof ServerLevel l && shielded(l, e.getEntity(), by)) e.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGH, (ExplosionEvent.Detonate e) -> {
            if (!(e.getLevel() instanceof ServerLevel l) || !enabled()) return;
            e.getAffectedBlocks().removeIf(p -> guarded(l, p));
            e.getAffectedEntities().removeIf(x -> shielded(l, x, null));
        });
    }

    // ------------------------------------------------------------------------------------------- who is under truce

    /** who is here, and who is under truce now (once a second) */
    public static void tick(MinecraftServer server) {
        Set<UUID> here = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) here.add(p.getUUID());
        review(server, here);
    }

    /** the same with the players said to be online (devtests) */
    public static void review(MinecraftServer server, Set<UUID> here) {
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot s = data.state;
        long now = server.overworld().getGameTime();
        Set<UUID> safe = new HashSet<>();
        if (enabled()) {
            long grace = OctoConfig.OFFLINE_GRACE.get() * 1200L, back = OctoConfig.RETURN_TRUCE.get() * 1200L;
            for (Nation n : s.nations.values()) {
                if (n.members.isEmpty() || StateAi.led(n) || Tribes.isTribe(n)) continue;
                if (n.members.stream().noneMatch(here::contains)) {
                    n.safeUntil = 0;
                    if (n.lastSeen < 0 || now - n.lastSeen >= grace || s.safe.contains(n.id)) safe.add(n.id);
                    continue;
                }
                n.lastSeen = now;
                if (s.safe.contains(n.id)) {                                     // back after its absence: a while to look round first
                    if (n.safeUntil <= 0) {
                        n.safeUntil = now + back;
                        if (s.atWar(n.id)) tell(server, n, "§aYour nation was under truce while you were away. It is at war: the fighting goes on in " + OctoConfig.RETURN_TRUCE.get() + " minutes.");
                    }
                    if (now < n.safeUntil) { safe.add(n.id); continue; }
                    if (s.atWar(n.id)) tell(server, n, "§6The truce is over: your nation can attack and be attacked again.");
                }
                n.safeUntil = 0;
            }
            for (Nation n : s.nations.values()) if (StateAi.led(n)) { UUID lord = s.overlordOf(n.id); if (lord != null && safe.contains(lord)) safe.add(n.id); }
        }
        if (safe.equals(s.safe)) return;
        for (UUID id : safe) if (!s.safe.contains(id)) {
            Nation n = s.nations.get(id);
            for (Nation e : s.nations.values()) if (!Tribes.isTribe(e) && s.relation(id, e.id) == Relation.WAR)
                tell(server, e, "§6Nobody of " + n.name + " is online: it is under truce, and the war with it rests until they are back.");
        }
        s.safe.clear();
        s.safe.addAll(safe);
        data.setDirty();
        OctoNetwork.syncAll(server);
    }

    // ------------------------------------------------------------------------------------------- what it protects

    /** the nation under truce whose land this is, or null */
    @Nullable
    private static Nation landOf(ServerLevel level, BlockPos pos) {
        if (!enabled() || level.dimension() != Level.OVERWORLD) return null;
        WorldSnapshot s = OctoWorldData.get(level.getServer()).state;
        if (s.safe.isEmpty()) return null;
        UUID o = s.claims.get(ChunkPos.asLong(pos));
        return o == null || !s.safe.contains(o) ? null : s.nations.get(o);
    }

    /** land of a nation under truce: shells, fire and wheels leave it as it is */
    public static boolean guarded(ServerLevel level, BlockPos pos) { return landOf(level, pos) != null; }

    /** {@code who} may not touch this spot: it is the land of a nation under truce, and not his own */
    public static boolean barred(ServerLevel level, BlockPos pos, @Nullable Entity who) {
        Nation n = landOf(level, pos);
        return n != null && !itsOwn(level, n, who);
    }

    /** this creature or vehicle belongs to a nation under truce (or is on its land), and {@code by} isn't of it */
    public static boolean shielded(ServerLevel level, Entity e, @Nullable Entity by) {
        if (!enabled() || e instanceof Player) return false;
        WorldSnapshot s = OctoWorldData.get(level.getServer()).state;
        if (s.safe.isEmpty()) return false;
        UUID nation = null;
        if (e instanceof SoldierEntity so) nation = so.nation();
        else if (e instanceof CitizenEntity c) nation = townNation(level, c);
        else if (e instanceof VehicleEntity v) nation = Convoys.nationOf(level, v);
        if (nation != null) {
            Nation n = s.nations.get(nation);
            return n != null && s.safe.contains(nation) && !itsOwn(level, n, by);
        }
        boolean kept = e instanceof Animal || e instanceof HangingEntity || e instanceof ArmorStand || e instanceof AbstractVillager
                || e instanceof net.minecraft.world.entity.vehicle.VehicleEntity;
        return kept && barred(level, e.blockPosition(), by);
    }

    @Nullable
    private static UUID townNation(ServerLevel level, CitizenEntity c) {
        return c.town() == null ? null : OctoWorld.get(level.getServer()).town(c.town()).map(TownRecord::nation).orElse(null);
    }

    /** its own people, and operators at work in creative mode */
    private static boolean itsOwn(ServerLevel level, Nation n, @Nullable Entity who) {
        if (who instanceof Player p) return n.members.contains(p.getUUID()) || p.isCreative() && p.hasPermissions(2);
        return who instanceof SoldierEntity so && n.id.equals(so.nation()) || who instanceof CitizenEntity c && n.id.equals(townNation(level, c));
    }

    private static void say(Entity who, ServerLevel level, BlockPos pos) {
        if (!(who instanceof ServerPlayer p)) return;
        Nation n = landOf(level, pos);
        p.displayClientMessage(Component.literal((n == null ? "Its nation" : n.name) + " is under truce: nobody of it is online, so nothing of it can be touched."), true);
    }

    private static void tell(MinecraftServer server, Nation n, String msg) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(Component.literal(msg));
    }
}
