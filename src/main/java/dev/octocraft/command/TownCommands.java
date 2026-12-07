package dev.octocraft.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.SettlementTier;
import dev.octocraft.world.TownRecord;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;

/**
 * Debug commands for testing towns (operators only):
 * <pre>
 * /octocraft town supplies &lt;amount&gt; [supply]   add building supplies (all categories, or one)
 * /octocraft town finish                     complete every construction site and road instantly, free
 * /octocraft town population &lt;count&gt;         set the population
 * /octocraft town tier &lt;tier&gt;                 set the level (settlement, town, city, metropolis)
 * /octocraft town info                       print the town's numbers
 * </pre>
 * They act on the town you stand in, or the nearest one.
 */
public final class TownCommands {
    private static final SimpleCommandExceptionType NO_TOWN = new SimpleCommandExceptionType(Component.literal("No town here or nearby"));

    public static void register(CommandDispatcher<CommandSourceStack> d, net.minecraft.commands.CommandBuildContext ctx) {
        d.register(Commands.literal("octocraft").requires(s -> s.hasPermission(2))
                .then(Commands.literal("town")
                        .then(Commands.literal("give")
                                .then(Commands.argument("item", net.minecraft.commands.arguments.item.ItemArgument.item(ctx))
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 10_000_000))
                                                .executes(TownCommands::give))))
                        .then(Commands.literal("supplies")
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 1_000_000))
                                        .executes(c -> supplies(c, null))
                                        .then(Commands.argument("supply", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Defs.SUPPLIES.server().keySet(), b))
                                                .executes(c -> supplies(c, StringArgumentType.getString(c, "supply"))))))
                        .then(Commands.literal("finish").executes(TownCommands::finish))
                        .then(Commands.literal("population")
                                .then(Commands.argument("count", IntegerArgumentType.integer(0, 1_000_000)).executes(TownCommands::population)))
                        .then(Commands.literal("tier")
                                .then(Commands.argument("tier", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(SettlementTier.values()).map(SettlementTier::getSerializedName), b))
                                        .executes(TownCommands::tier)))
                        .then(Commands.literal("info").executes(TownCommands::info))));
    }

    /** The town the source stands in, else the nearest one in the same dimension. */
    private static TownRecord town(CommandSourceStack src) throws CommandSyntaxException {
        OctoWorld world = OctoWorld.get(src.getServer());
        var here = world.townAt(src.getLevel().dimension(), net.minecraft.core.BlockPos.containing(src.getPosition()));
        if (here.isPresent()) return here.get();
        Vec3 p = src.getPosition();
        return world.towns().stream().filter(t -> t.dimension().equals(src.getLevel().dimension()))
                .min(Comparator.comparingDouble(t -> t.centre().distToCenterSqr(p)))
                .orElseThrow(NO_TOWN::create);
    }

    /** /octocraft town give <item> <amount>: puts any item straight into the town's stockpile */
    private static int give(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        TownRecord town = town(c.getSource());
        TownState st = TownData.get(c.getSource().getServer()).state(town.id());
        Item item = net.minecraft.commands.arguments.item.ItemArgument.getItem(c, "item").getItem();
        int amount = IntegerArgumentType.getInteger(c, "amount");
        st.stockpile.merge(TownState.key(item), amount, Integer::sum);
        TownService.recompute(st);
        TownService.sync(c.getSource().getServer(), town, st);
        c.getSource().sendSuccess(() -> Component.literal("Added " + amount + " " + item.getDescription().getString() + " to " + town.name()), true);
        return 1;
    }

    private static int supplies(CommandContext<CommandSourceStack> c, String only) throws CommandSyntaxException {
        TownRecord town = town(c.getSource());
        TownState st = TownData.get(c.getSource().getServer()).state(town.id());
        int amount = IntegerArgumentType.getInteger(c, "amount");
        int added = 0;
        for (Map.Entry<String, Defs.Supply> e : Defs.SUPPLIES.server().entrySet()) {
            if (only != null && !e.getKey().equals(only)) continue;
            Item icon = e.getValue().icon();
            int per = Math.max(1, e.getValue().value(icon));
            st.stockpile.merge(TownState.key(icon), (amount + per - 1) / per, Integer::sum);
            added++;
        }
        if (added == 0) {
            c.getSource().sendFailure(Component.literal("Unknown supply " + only));
            return 0;
        }
        TownService.recompute(st);
        TownService.sync(c.getSource().getServer(), town, st);
        c.getSource().sendSuccess(() -> Component.literal("Added " + amount + " " + (only == null ? "of every supply" : only) + " to " + town.name()), true);
        return added;
    }

    private static int finish(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        TownRecord town = town(c.getSource());
        TownState st = TownData.get(c.getSource().getServer()).state(town.id());
        ServerLevel level = c.getSource().getServer().getLevel(town.dimension());
        if (level == null) return 0;
        int n = 0;
        for (PlacedBuilding b : st.buildings) {
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || b.complete) continue;
            TownService.finishSite(level, b, e.get());
            n++;
        }
        for (PlacedRoad r : st.roads) {
            if (r.complete) continue;
            TownService.finishRoad(level, r);
            n++;
        }
        TownService.recompute(st);
        TownService.sync(c.getSource().getServer(), town, st);
        int done = n;
        c.getSource().sendSuccess(() -> Component.literal("Finished " + done + " sites in " + town.name()), true);
        return n;
    }

    private static int population(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        TownRecord town = town(c.getSource());
        TownState st = TownData.get(c.getSource().getServer()).state(town.id());
        st.population = IntegerArgumentType.getInteger(c, "count");
        TownService.recompute(st);
        TownService.sync(c.getSource().getServer(), town, st);
        c.getSource().sendSuccess(() -> Component.literal(town.name() + " population set to " + st.population), true);
        return st.population;
    }

    private static int tier(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        TownRecord town = town(c.getSource());
        String name = StringArgumentType.getString(c, "tier");
        SettlementTier tier = SettlementTier.byName(name);
        if (!tier.getSerializedName().equals(name)) {
            c.getSource().sendFailure(Component.literal("Unknown tier " + name));
            return 0;
        }
        OctoWorld.get(c.getSource().getServer()).setTier(c.getSource().getServer(), town, tier);
        c.getSource().sendSuccess(() -> Component.literal(town.name() + " is now a " + tier.displayName().toLowerCase()), true);
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        TownRecord town = town(c.getSource());
        TownState st = TownData.get(c.getSource().getServer()).state(town.id());
        var s = st.stats;
        c.getSource().sendSuccess(() -> Component.literal(town.name() + " (" + town.tier().displayName() + ", " + st.style + "): pop "
                + s.population + "/" + s.housing + ", jobs " + s.employed + "/" + s.jobs + ", happiness " + s.happiness
                + ", QoL " + s.qualityOfLife + ", " + st.buildings.size() + " buildings, " + st.roads.size() + " roads"), false);
        return 1;
    }

    private TownCommands() {}
}
