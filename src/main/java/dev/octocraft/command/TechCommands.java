package dev.octocraft.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.octocraft.OctoConfig;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.tech.Tech;
import dev.octocraft.world.tech.TechTree;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** /octocraft tech on | off | age &lt;sail|iron|steel|war|all&gt; | status: for the server's owner only; nothing is ever deleted by it */
public final class TechCommands {
    private TechCommands() {}

    /**
     * The server console, or a player named as owner in the config (in a single-player world, whoever opened it). Asks who
     * typed the command: another operator's "execute as" the owner, a command block or a data pack doesn't count.
     */
    public static boolean owner(CommandSourceStack s) {
        if (s.source instanceof ServerPlayer p) {
            if (p.server.isSingleplayerOwner(p.getGameProfile())) return true;
            for (String o : OctoConfig.OWNERS.get())
                if (!o.isBlank() && (o.trim().equalsIgnoreCase(p.getGameProfile().getName()) || o.trim().equalsIgnoreCase(p.getStringUUID()))) return true;
            return false;
        }
        return s.source instanceof MinecraftServer && s.hasPermission(4);
    }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("octocraft").requires(s -> s.hasPermission(2)).then(Commands.literal("tech").requires(TechCommands::owner)
                .then(Commands.literal("on").executes(c -> set(c, true, null)))
                .then(Commands.literal("off").executes(c -> set(c, false, null)))
                .then(Commands.literal("age").then(Commands.argument("age", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Stream.concat(Stream.of("all"),
                                Arrays.stream(Tech.Age.values()).map(a -> a.name().toLowerCase(Locale.ROOT))), b))
                        .executes(c -> set(c, null, StringArgumentType.getString(c, "age")))))
                .then(Commands.literal("status").executes(TechCommands::status))));
    }

    private static int set(CommandContext<CommandSourceStack> c, Boolean on, String age) {
        OctoWorldData data = OctoWorldData.get(c.getSource().getServer());
        boolean was = data.state.techOn;
        if (on != null) data.state.techOn = on;
        if (age != null) {
            String a = age.equalsIgnoreCase("all") ? "" : age.toUpperCase(Locale.ROOT);
            if (!a.isEmpty() && Arrays.stream(Tech.Age.values()).noneMatch(x -> x.name().equals(a))) {
                c.getSource().sendFailure(Component.literal("The ages are sail, iron, steel, war and all"));
                return 0;
            }
            data.state.techAge = a;
        }
        data.setDirty();
        OctoNetwork.syncAll(c.getSource().getServer());
        if (was != data.state.techOn)
            c.getSource().getServer().getPlayerList().broadcastSystemMessage(Component.literal(data.state.techOn
                    ? "The tech tree is on: research goes on where it stopped." : "The tech tree is off for everybody. Nothing learned is lost."), false);
        return status(c);
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        WorldSnapshot s = OctoWorldData.get(c.getSource().getServer()).state;
        StringBuilder b = new StringBuilder("Tech tree: ").append(s.techOn ? "on" : "off").append(", ")
                .append(s.techAge.isEmpty() ? "every age" : "up to " + Tech.Age.valueOf(s.techAge).title);
        for (Nation n : s.nations.values()) {
            if (n.homeland.length > 0) continue;
            b.append("\n").append(n.name).append(": ").append(n.techs.size()).append(" learned, ")
                    .append(String.format(Locale.ROOT, "%.1f", n.researchPerDay)).append(" points a day");
            if (!n.researching.isEmpty() && TechTree.get(n.researching.getFirst()) != null) b.append(", on ").append(TechTree.get(n.researching.getFirst()).title);
        }
        c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
        return 1;
    }
}
