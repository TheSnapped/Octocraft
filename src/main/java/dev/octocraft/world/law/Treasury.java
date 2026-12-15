package dev.octocraft.world.law;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.octocraft.registry.ModItems;
import dev.octocraft.war.Division;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

/**
 * Money, kept simple: one treasury per nation. Every resident of the nation's towns pays tax each day (taxation laws
 * move the rate), budget laws (military spending, public services, ...) cost their share of that income, and every
 * soldier under arms draws pay. If the treasury runs dry the bills go unpaid: stability falls and the towns grow
 * unhappy until it is in credit again.
 * <p>The physical side is the coin: the leader can draw coins out at the capital and anyone in the nation can pay them
 * back in at any of its towns, so players hand money to each other (or another nation) in person.
 */
public final class Treasury {
    /** tax a resident pays a day, at medium taxes */
    public static double TAX_PER_HEAD = 1;
    /** a soldier's pay a day */
    public static double SOLDIER_PAY = 0.5;
    public static double UNPAID_STABILITY = 0.10;

    private Treasury() {}

    public static double incomePerDay(WorldSnapshot s, Nation n) {
        return dev.octocraft.world.Occupation.taxed(s, n) * TAX_PER_HEAD * Math.max(0, 1 + LawService.modifier(s, n, Mod.INCOME));
    }

    public static double spendingPerDay(WorldSnapshot s, Nation n) {
        double soldiers = 0;                 // men, weighted by their units' upkeep (horses, guns, veterans' pay: war.UnitProfile, ArmyQuality)
        for (Division d : s.divisions) if (d.nation.equals(n.id)) soldiers += d.men * d.stats().upkeepFactor * dev.octocraft.war.Barracks.upkeep(d);
        double pay = SOLDIER_PAY * Math.max(0, 1 - dev.octocraft.world.Landmarks.value(n, dev.octocraft.world.Landmarks.SOLDIER_PAY));   // a landmark: cheaper armies
        return incomePerDay(s, n) * Math.max(0, LawService.modifier(s, n, Mod.DAILY_COST)) + soldiers * pay;
    }

    /** {@code dayShare}: the share of a day since the last tick */
    public static void tick(MinecraftServer server, WorldSnapshot s, Nation n, double dayShare) {
        n.income = incomePerDay(s, n);
        n.spending = spendingPerDay(s, n);
        n.treasury += (n.income - n.spending) * dayShare;
        dev.octocraft.world.Market.repay(n, dayShare);
        if (n.treasury < 0) {
            n.treasury = 0;
            if (!n.unpaid) tell(server, n, "§cThe treasury is empty: the state's bills go unpaid. Stability and the towns' happiness suffer until it is in credit.");
            n.unpaid = true;
        } else if (n.unpaid && n.treasury > 0) {                       // in credit again (taxes or coins paid in)
            n.unpaid = false;
            tell(server, n, "§aThe treasury is paying its bills again.");
        }
    }

    private static void tell(MinecraftServer server, Nation n, String msg) {
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (n.members.contains(p.getUUID())) p.sendSystemMessage(Component.literal(msg));
    }

    // ---- coins: /treasury, /treasury withdraw <n>, /treasury deposit ------------------------------------------

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("treasury").executes(Treasury::show)
                .then(Commands.literal("withdraw").then(Commands.argument("coins", IntegerArgumentType.integer(1, 6400))
                        .executes(c -> withdraw(c, IntegerArgumentType.getInteger(c, "coins")))))
                .then(Commands.literal("deposit").executes(Treasury::deposit)));
    }

    private static int show(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        WorldSnapshot s = OctoWorldData.get(p.server).state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) { c.getSource().sendFailure(Component.literal("You belong to no nation.")); return 0; }
        c.getSource().sendSuccess(() -> Component.literal(String.format("%s treasury: %d coins. Taxes %+.0f a day, spending %.0f a day%s.",
                n.name, (int) n.treasury, incomePerDay(s, n), spendingPerDay(s, n), n.unpaid ? " (bills unpaid)" : "")), false);
        return 1;
    }

    /** the nation's town whose land the player stands on, or null */
    private static TownRecord townHere(ServerPlayer p, Nation n) {
        ChunkPos at = p.chunkPosition();
        for (TownRecord t : OctoWorld.get(p.server).towns())
            if (n.id.equals(t.nation()) && t.claims().contains(at)) return t;
        return null;
    }

    private static int withdraw(CommandContext<CommandSourceStack> c, int coins) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        OctoWorldData data = OctoWorldData.get(p.server);
        Nation n = data.state.nationOf(p.getUUID());
        String err = n == null ? "You belong to no nation." : !n.isLeader(p.getUUID()) ? "Only the leader may draw on the treasury."
                : n.capital == null ? "The nation has no capital." : !n.capital.equals(idOf(townHere(p, n))) ? "Draw coins at the capital (stand on its land)."
                : n.treasury < coins ? "The treasury holds only " + (int) n.treasury + " coins." : null;
        if (err != null) { c.getSource().sendFailure(Component.literal(err)); return 0; }
        n.treasury -= coins;
        int left = coins;
        while (left > 0) {
            int k = Math.min(64, left);
            ItemStack st = new ItemStack(ModItems.COIN.get(), k);
            if (!p.getInventory().add(st)) p.drop(st, false);
            left -= k;
        }
        data.setDirty();
        dev.octocraft.network.OctoNetwork.syncAll(p.server);
        c.getSource().sendSuccess(() -> Component.literal("Drew " + coins + " coins; " + (int) n.treasury + " left in the treasury."), false);
        return coins;
    }

    private static java.util.UUID idOf(TownRecord t) { return t == null ? null : t.id(); }

    private static int deposit(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        OctoWorldData data = OctoWorldData.get(p.server);
        Nation n = data.state.nationOf(p.getUUID());
        if (n == null || townHere(p, n) == null) { c.getSource().sendFailure(Component.literal("Pay coins in on one of your nation's towns.")); return 0; }
        int paid = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(ModItems.COIN.get())) { paid += st.getCount(); inv.setItem(i, ItemStack.EMPTY); }
        }
        if (paid == 0) { c.getSource().sendFailure(Component.literal("You carry no coins.")); return 0; }
        n.treasury += paid;
        data.setDirty();
        dev.octocraft.network.OctoNetwork.syncAll(p.server);
        int total = paid;
        c.getSource().sendSuccess(() -> Component.literal("Paid " + total + " coins in; the treasury holds " + (int) n.treasury + "."), false);
        return paid;
    }
}
