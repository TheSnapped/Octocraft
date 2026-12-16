package dev.octocraft.network;

import dev.octocraft.Octocraft;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.FactionService;
import dev.octocraft.world.TerritoryService;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.law.LawService;
import dev.octocraft.world.diplo.DiplomacyService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Octocraft's packets. Client-bound handlers are installed by the client (see OctocraftClient) so this class
 *  never references client code and stays safe on a dedicated server. */
public final class OctoNetwork {
    private OctoNetwork() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Octocraft.MOD_ID, path);
    }

    // ---- server -> client -----------------------------------------------------------------------------
    /** the world's state, packed (gzip): whole it passes Minecraft's 1 MiB limit for a packet in a crowded world. Packed once for all players */
    public record SyncState(byte[] packed) implements CustomPacketPayload {
        public static final Type<SyncState> TYPE = new Type<>(id("sync_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncState> CODEC =
                StreamCodec.composite(ByteBufCodecs.BYTE_ARRAY, SyncState::packed, SyncState::new);

        public SyncState(CompoundTag state) { this(pack(state)); }

        private static byte[] pack(CompoundTag state) {
            var out = new java.io.ByteArrayOutputStream(1 << 17);
            try (var gz = new java.util.zip.GZIPOutputStream(out, 1 << 14) {{ def.setLevel(java.util.zip.Deflater.BEST_SPEED); }};
                 var data = new java.io.DataOutputStream(new java.io.BufferedOutputStream(gz, 1 << 14))) {
                net.minecraft.nbt.NbtIo.write(state, data);
            } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            return out.toByteArray();
        }

        public CompoundTag state() {
            try { return net.minecraft.nbt.NbtIo.readCompressed(new java.io.ByteArrayInputStream(packed), net.minecraft.nbt.NbtAccounter.unlimitedHeap()); }
            catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        }

        @Override public Type<SyncState> type() { return TYPE; }
    }

    public record Feedback(Component message) implements CustomPacketPayload {
        public static final Type<Feedback> TYPE = new Type<>(id("feedback"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Feedback> CODEC =
                StreamCodec.composite(ComponentSerialization.STREAM_CODEC, Feedback::message, Feedback::new);
        @Override public Type<Feedback> type() { return TYPE; }
    }

    // ---- client -> server -----------------------------------------------------------------------------
    public record CreateNation(String name, int colour, String culture, String flag) implements CustomPacketPayload {
        public static final Type<CreateNation> TYPE = new Type<>(id("create_nation"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CreateNation> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), CreateNation::name, ByteBufCodecs.INT, CreateNation::colour,
                ByteBufCodecs.stringUtf8(32), CreateNation::culture,
                ByteBufCodecs.stringUtf8(dev.octocraft.world.Flag.TEXT_MAX), CreateNation::flag, CreateNation::new);
        @Override public Type<CreateNation> type() { return TYPE; }
    }

    /** AI-led states (world.StateAi): {@code op} a StateAi.Op, {@code target} the state, {@code data} the designer's terms */
    public record StateOp(int op, String target, net.minecraft.nbt.CompoundTag data) implements CustomPacketPayload {
        public static final Type<StateOp> TYPE = new Type<>(id("state_op"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StateOp> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, StateOp::op, ByteBufCodecs.stringUtf8(64), StateOp::target, ByteBufCodecs.COMPOUND_TAG, StateOp::data, StateOp::new);
        @Override public Type<StateOp> type() { return TYPE; }
    }

    /** occupied towns (world.Occupation): {@code op} an Occupation.Op, {@code target} the town or nation */
    public record OccupationOp(int op, String target, String arg) implements CustomPacketPayload {
        public static final Type<OccupationOp> TYPE = new Type<>(id("occupation_op"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OccupationOp> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, OccupationOp::op, ByteBufCodecs.stringUtf8(64), OccupationOp::target, ByteBufCodecs.stringUtf8(32), OccupationOp::arg, OccupationOp::new);
        @Override public Type<OccupationOp> type() { return TYPE; }
    }

    /** playing a nation together (world.Council): {@code op} a Council.Op, {@code target} a player or nation */
    public record CouncilOp(int op, String target, String arg) implements CustomPacketPayload {
        public static final Type<CouncilOp> TYPE = new Type<>(id("council_op"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CouncilOp> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CouncilOp::op, ByteBufCodecs.stringUtf8(64), CouncilOp::target, ByteBufCodecs.stringUtf8(64), CouncilOp::arg, CouncilOp::new);
        @Override public Type<CouncilOp> type() { return TYPE; }
    }

    /** money and trade (world.Market): {@code op} a Market.Op, {@code target} a town, order or nation */
    public record MarketOp(int op, String target, String item, int amount, double price) implements CustomPacketPayload {
        public static final Type<MarketOp> TYPE = new Type<>(id("market_op"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketOp> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MarketOp::op, ByteBufCodecs.stringUtf8(64), MarketOp::target, ByteBufCodecs.stringUtf8(128), MarketOp::item,
                ByteBufCodecs.VAR_INT, MarketOp::amount, ByteBufCodecs.DOUBLE, MarketOp::price, MarketOp::new);
        @Override public Type<MarketOp> type() { return TYPE; }
    }

    /** the leader changes the nation's flag (world.Flag) */
    /** start, line up or take off a technology (world.tech.TechService) */
    public record ChooseTech(String tech) implements CustomPacketPayload {
        public static final Type<ChooseTech> TYPE = new Type<>(id("choose_tech"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ChooseTech> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), ChooseTech::tech, ChooseTech::new);
        @Override public Type<ChooseTech> type() { return TYPE; }
    }

    public record SetFlag(String flag) implements CustomPacketPayload {
        public static final Type<SetFlag> TYPE = new Type<>(id("set_flag"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetFlag> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(dev.octocraft.world.Flag.TEXT_MAX), SetFlag::flag, SetFlag::new);
        @Override public Type<SetFlag> type() { return TYPE; }
    }

    public record RenameNation(String name) implements CustomPacketPayload {
        public static final Type<RenameNation> TYPE = new Type<>(id("rename_nation"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RenameNation> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(64), RenameNation::name, RenameNation::new);
        @Override public Type<RenameNation> type() { return TYPE; }
    }

    public record Claim(boolean claim, List<Long> chunks) implements CustomPacketPayload {
        public static final Type<Claim> TYPE = new Type<>(id("claim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Claim> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Claim::claim,
                ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(TerritoryService.MAX_BATCH)), Claim::chunks, Claim::new);
        @Override public Type<Claim> type() { return TYPE; }
    }

    public record Diplomacy(String target, int action) implements CustomPacketPayload {
        public static final Type<Diplomacy> TYPE = new Type<>(id("diplomacy"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Diplomacy> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(40), Diplomacy::target, ByteBufCodecs.VAR_INT, Diplomacy::action, Diplomacy::new);
        @Override public Type<Diplomacy> type() { return TYPE; }
    }

    /** world-map roads and railways: {@code op} is a {@link dev.octocraft.world.RouteService.Op}; points packed x/z */
    public record RouteRequest(int op, String roadType, int width, List<Long> points, int route) implements CustomPacketPayload {
        public static final Type<RouteRequest> TYPE = new Type<>(id("route"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RouteRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RouteRequest::op, ByteBufCodecs.stringUtf8(64), RouteRequest::roadType,
                ByteBufCodecs.VAR_INT, RouteRequest::width,
                ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(dev.octocraft.world.RouteService.MAX_POINTS)), RouteRequest::points,
                ByteBufCodecs.VAR_INT, RouteRequest::route, RouteRequest::new);
        @Override public Type<RouteRequest> type() { return TYPE; }
    }

    /** logistics: {@code op} is a {@link dev.octocraft.logistics.LogisticsService.Op} */
    public record LogisticsRequest(int op, String a, String b, String c, int amount, int flag) implements CustomPacketPayload {
        public static final Type<LogisticsRequest> TYPE = new Type<>(id("logistics"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LogisticsRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, LogisticsRequest::op, ByteBufCodecs.stringUtf8(64), LogisticsRequest::a,
                ByteBufCodecs.stringUtf8(64), LogisticsRequest::b, ByteBufCodecs.stringUtf8(640), LogisticsRequest::c,
                ByteBufCodecs.VAR_INT, LogisticsRequest::amount, ByteBufCodecs.VAR_INT, LogisticsRequest::flag, LogisticsRequest::new);
        @Override public Type<LogisticsRequest> type() { return TYPE; }
    }

    /** a player's vehicle: {@code op} is a {@link dev.octocraft.vehicle.Convoys.Op}; entity = the vehicle's id (or -1) */
    public record VehicleAction(int op, int entity, String a, String b, int amount) implements CustomPacketPayload {
        public static final Type<VehicleAction> TYPE = new Type<>(id("vehicle_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, VehicleAction> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, VehicleAction::op, ByteBufCodecs.VAR_INT, VehicleAction::entity,
                ByteBufCodecs.stringUtf8(96), VehicleAction::a, ByteBufCodecs.stringUtf8(96), VehicleAction::b,
                ByteBufCodecs.VAR_INT, VehicleAction::amount, VehicleAction::new);
        @Override public Type<VehicleAction> type() { return TYPE; }
    }

    /** opens the vehicle screen (load, unload, park) for a vehicle entity */
    public record OpenVehicle(int entity, String town) implements CustomPacketPayload {
        public static final Type<OpenVehicle> TYPE = new Type<>(id("open_vehicle"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenVehicle> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, OpenVehicle::entity, ByteBufCodecs.stringUtf8(64), OpenVehicle::town, OpenVehicle::new);
        @Override public Type<OpenVehicle> type() { return TYPE; }
    }

    public record SetLaw(String category, String level) implements CustomPacketPayload {
        public static final Type<SetLaw> TYPE = new Type<>(id("set_law"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetLaw> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(48), SetLaw::category, ByteBufCodecs.stringUtf8(48), SetLaw::level, SetLaw::new);
        @Override public Type<SetLaw> type() { return TYPE; }
    }

    public record FactionAction(int action, String arg) implements CustomPacketPayload {
        public static final Type<FactionAction> TYPE = new Type<>(id("faction_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FactionAction> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, FactionAction::action, ByteBufCodecs.stringUtf8(64), FactionAction::arg, FactionAction::new);
        @Override public Type<FactionAction> type() { return TYPE; }
    }

    /** capital moves; see SettlementService.Op. town = TownRecord id */
    public record TownOp(int op, String town) implements CustomPacketPayload {
        public static final Type<TownOp> TYPE = new Type<>(id("town_op"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TownOp> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TownOp::op, ByteBufCodecs.stringUtf8(160), TownOp::town, TownOp::new);
        @Override public Type<TownOp> type() { return TYPE; }
    }

    /** every diplomacy request; see DiplomacyService.Op. target = nation, offer or agreement id */
    /** the division designer and army screen: save/delete a design, train or disband a division */
    public record ArmyRequest(int op, String a, String b, List<String> slots) implements CustomPacketPayload {
        public static final Type<ArmyRequest> TYPE = new Type<>(id("army_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ArmyRequest> CODEC = StreamCodec.of((buf, r) -> {
            buf.writeVarInt(r.op);
            buf.writeUtf(r.a, 40);
            buf.writeUtf(r.b, 160);
            int n = Math.min(r.slots.size(), 24);                  // (an army design: 20 units and its quality)
            buf.writeVarInt(n);
            for (int i = 0; i < n; i++) buf.writeUtf(r.slots.get(i), 40);
        }, buf -> {
            int op = buf.readVarInt();
            String a = buf.readUtf(40), b = buf.readUtf(160);
            int n = Math.min(buf.readVarInt(), 24);
            List<String> s = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) s.add(buf.readUtf(40));
            return new ArmyRequest(op, a, b, s);
        });

        @Override public Type<ArmyRequest> type() { return TYPE; }
    }

    public record DiploRequest(int op, String target, String kind, String subject, List<Long> give, List<Long> take,
                               String message, int duration, int replyHours) implements CustomPacketPayload {
        public static final Type<DiploRequest> TYPE = new Type<>(id("diplo_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DiploRequest> CODEC = StreamCodec.of((buf, r) -> {
            buf.writeVarInt(r.op);
            buf.writeUtf(r.target, 40);
            buf.writeUtf(r.kind, 32);
            buf.writeUtf(r.subject, 40);
            writeLongs(buf, r.give);
            writeLongs(buf, r.take);
            buf.writeUtf(r.message, DiplomacyService.MESSAGE_MAX * 4);
            buf.writeVarInt(r.duration);
            buf.writeVarInt(r.replyHours);
        }, buf -> new DiploRequest(buf.readVarInt(), buf.readUtf(40), buf.readUtf(32), buf.readUtf(40), readLongs(buf),
                readLongs(buf), buf.readUtf(DiplomacyService.MESSAGE_MAX * 4), buf.readVarInt(), buf.readVarInt()));

        public DiploRequest(DiplomacyService.Op op, String target) {
            this(op.ordinal(), target, "", "", List.of(), List.of(), "", 0, 0);
        }

        private static void writeLongs(RegistryFriendlyByteBuf buf, List<Long> l) {
            int n = Math.min(l.size(), TerritoryService.MAX_BATCH);
            buf.writeVarInt(n);
            for (int i = 0; i < n; i++) buf.writeVarLong(l.get(i));
        }

        private static List<Long> readLongs(RegistryFriendlyByteBuf buf) {
            int n = buf.readVarInt();
            if (n < 0 || n > TerritoryService.MAX_BATCH) throw new IllegalArgumentException("too many chunks");
            List<Long> l = new ArrayList<>(n);
            for (int i = 0; i < n; i++) l.add(buf.readVarLong());
            return l;
        }

        @Override public Type<DiploRequest> type() { return TYPE; }
    }

    /** once a second: the divisions, air wings and fleets the player's map shows (see war.Live) */
    public record ArmyLive(CompoundTag data) implements CustomPacketPayload {
        public static final Type<ArmyLive> TYPE = new Type<>(id("army_live"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ArmyLive> CODEC =
                StreamCodec.composite(ByteBufCodecs.TRUSTED_COMPOUND_TAG, ArmyLive::data, ArmyLive::new);
        @Override public Type<ArmyLive> type() { return TYPE; }
    }

    /** an order from the map: op (war.Command.Op, or air/navy ops offset by 100/200), units, points, argument */
    public record ArmyCommand(int op, List<String> ids, List<Double> points, String arg, boolean queue) implements CustomPacketPayload {
        public static final Type<ArmyCommand> TYPE = new Type<>(id("army_command"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ArmyCommand> CODEC = StreamCodec.of((buf, r) -> {
            buf.writeVarInt(r.op);
            int n = Math.min(r.ids.size(), 64);
            buf.writeVarInt(n);
            for (int i = 0; i < n; i++) buf.writeUtf(r.ids.get(i), 64);
            int m = Math.min(r.points.size(), 256);
            buf.writeVarInt(m);
            for (int i = 0; i < m; i++) buf.writeDouble(r.points.get(i));
            buf.writeUtf(r.arg, 120);
            buf.writeBoolean(r.queue);
        }, buf -> {
            int op = buf.readVarInt();
            int n = Math.min(buf.readVarInt(), 64);
            List<String> ids = new ArrayList<>();
            for (int i = 0; i < n; i++) ids.add(buf.readUtf(64));
            int m = Math.min(buf.readVarInt(), 256);
            List<Double> pts = new ArrayList<>();
            for (int i = 0; i < m; i++) pts.add(buf.readDouble());
            return new ArmyCommand(op, ids, pts, buf.readUtf(120), buf.readBoolean());
        });
        @Override public Type<ArmyCommand> type() { return TYPE; }
    }

    /** a hand-held weapon: war.GunFire.FIRE (arg 1: aimed) or RELOAD */
    public record GunAction(int op, int arg) implements CustomPacketPayload {
        public static final Type<GunAction> TYPE = new Type<>(id("gun_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GunAction> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, GunAction::op, ByteBufCodecs.VAR_INT, GunAction::arg, GunAction::new);
        @Override public Type<GunAction> type() { return TYPE; }
    }

    public static Consumer<ArmyLive> clientArmyLive = p -> {};

    // set by the client at startup
    public static Consumer<SyncState> clientSync = p -> {};
    public static Consumer<Feedback> clientFeedback = p -> {};
    public static Consumer<OpenVehicle> clientOpenVehicle = p -> {};

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, OctoNetwork::register);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) sync(sp);
        });
    }

    private static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(SyncState.TYPE, SyncState.CODEC, (p, ctx) -> clientSync.accept(p));
        r.playToClient(Feedback.TYPE, Feedback.CODEC, (p, ctx) -> clientFeedback.accept(p));
        r.playToClient(OpenVehicle.TYPE, OpenVehicle.CODEC, (p, ctx) -> clientOpenVehicle.accept(p));
        r.playToClient(ArmyLive.TYPE, ArmyLive.CODEC, (p, ctx) -> clientArmyLive.accept(p));
        r.playToServer(GunAction.TYPE, GunAction.CODEC, (p, ctx) ->
                dev.octocraft.war.GunFire.handle((ServerPlayer) ctx.player(), p.op(), p.arg()));
        r.playToServer(ArmyCommand.TYPE, ArmyCommand.CODEC, (p, ctx) -> {
            ServerPlayer sp = (ServerPlayer) ctx.player();
            if (p.op() == 300) {                                            // AI gun crews: a fire mission on the marked point
                if (p.points().size() >= 2) {
                    int rounds;
                    try { rounds = Integer.parseInt(p.arg()); } catch (NumberFormatException ex) { rounds = 6; }
                    sp.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            dev.octocraft.vehicle.GunCrews.order(sp, p.points().get(0), p.points().get(1), rounds)), false);
                }
            } else if (p.op() >= dev.octocraft.war.Fronts.OP) dev.octocraft.war.Fronts.command(sp, p.op() - dev.octocraft.war.Fronts.OP, p.ids(), p.points(), p.arg());
            else if (p.op() >= 100 && p.op() < 200) dev.octocraft.war.air.AirWar.command(sp, p.op() - 100, p.ids(), p.points(), p.arg(), p.queue());
            else if (p.op() >= 200) dev.octocraft.war.navy.Fleets.command(sp, p.op() - 200, p.ids(), p.points(), p.arg(), p.queue());
            else {
                var ops = dev.octocraft.war.Command.Op.values();
                if (p.op() >= 0 && p.op() < ops.length) dev.octocraft.war.Command.handle(sp, ops[p.op()], p.ids(), p.points(), p.arg(), p.queue());
            }
        });
        r.playToServer(VehicleAction.TYPE, VehicleAction.CODEC, (p, ctx) -> {
            var ops = dev.octocraft.vehicle.Convoys.Op.values();
            if (p.op() >= 0 && p.op() < ops.length) dev.octocraft.vehicle.Convoys.handle(
                    (ServerPlayer) ctx.player(), ops[p.op()], p.entity(), p.a(), p.b(), p.amount());
        });
        r.playToServer(CreateNation.TYPE, CreateNation.CODEC, (p, ctx) ->
                TerritoryService.createNation((ServerPlayer) ctx.player(), p.name(), p.colour(), p.culture(), p.flag()));
        r.playToServer(StateOp.TYPE, StateOp.CODEC, (p, ctx) -> dev.octocraft.world.StateAi.handle((ServerPlayer) ctx.player(), p.op(), p.target(), p.data()));
        r.playToServer(OccupationOp.TYPE, OccupationOp.CODEC, (p, ctx) -> dev.octocraft.world.Occupation.handle((ServerPlayer) ctx.player(), p.op(), p.target(), p.arg()));
        r.playToServer(MarketOp.TYPE, MarketOp.CODEC, (p, ctx) -> dev.octocraft.world.Market.handle((ServerPlayer) ctx.player(), p.op(), p.target(), p.item(), p.amount(), p.price()));
        r.playToServer(CouncilOp.TYPE, CouncilOp.CODEC, (p, ctx) -> dev.octocraft.world.Council.handle((ServerPlayer) ctx.player(), p.op(), p.target(), p.arg()));
        if (dev.octocraft.world.tech.TechService.TREE) r.playToServer(ChooseTech.TYPE, ChooseTech.CODEC, (p, ctx) -> dev.octocraft.world.tech.TechService.choose((ServerPlayer) ctx.player(), p.tech()));
        r.playToServer(RenameNation.TYPE, RenameNation.CODEC, (p, ctx) -> TerritoryService.renameNation((ServerPlayer) ctx.player(), p.name()));
        r.playToServer(SetFlag.TYPE, SetFlag.CODEC, (p, ctx) -> TerritoryService.setFlag((ServerPlayer) ctx.player(), p.flag()));
        r.playToServer(ArmyRequest.TYPE, ArmyRequest.CODEC, (p, ctx) -> {
            var ops = dev.octocraft.war.ArmyService.Op.values();
            if (p.op() >= 0 && p.op() < ops.length)
                dev.octocraft.war.ArmyService.handle((ServerPlayer) ctx.player(), ops[p.op()], p.a(), p.b(), p.slots());
        });
        r.playToServer(DiploRequest.TYPE, DiploRequest.CODEC, (p, ctx) -> {
            DiplomacyService.Op[] ops = DiplomacyService.Op.values();
            if (p.op() >= 0 && p.op() < ops.length) DiplomacyService.handle((ServerPlayer) ctx.player(), ops[p.op()],
                    p.target(), p.kind(), p.subject(), p.give(), p.take(), p.message(), p.duration(), p.replyHours());
        });
        r.playToServer(TownOp.TYPE, TownOp.CODEC, (p, ctx) -> {
            var ops = dev.octocraft.world.SettlementService.Op.values();
            if (p.op() >= 0 && p.op() < ops.length)
                dev.octocraft.world.SettlementService.handle((ServerPlayer) ctx.player(), ops[p.op()], p.town());
        });
        r.playToServer(RouteRequest.TYPE, RouteRequest.CODEC, (p, ctx) -> {
            var ops = dev.octocraft.world.RouteService.Op.values();
            if (p.op() >= 0 && p.op() < ops.length && p.roadType().startsWith("trench"))
                dev.octocraft.war.Trenches.handle((ServerPlayer) ctx.player(), ops[p.op()], p.roadType(), p.points(), p.route());
            else if (p.op() >= 0 && p.op() < ops.length)
                dev.octocraft.world.RouteService.handle((ServerPlayer) ctx.player(), ops[p.op()], p.roadType(), p.width(), p.points(), p.route());
        });
        r.playToServer(LogisticsRequest.TYPE, LogisticsRequest.CODEC, (p, ctx) -> {
            var ops = dev.octocraft.logistics.LogisticsService.Op.values();
            if (p.op() >= 0 && p.op() < ops.length) dev.octocraft.logistics.LogisticsService.handle(
                    (ServerPlayer) ctx.player(), ops[p.op()], p.a(), p.b(), p.c(), p.amount(), p.flag());
        });
        r.playToServer(SetLaw.TYPE, SetLaw.CODEC, (p, ctx) ->
                LawService.enact((ServerPlayer) ctx.player(), p.category(), p.level()));
        r.playToServer(FactionAction.TYPE, FactionAction.CODEC, (p, ctx) -> {
            FactionService.Action[] acts = FactionService.Action.values();
            if (p.action() >= 0 && p.action() < acts.length) FactionService.handle((ServerPlayer) ctx.player(), acts[p.action()], p.arg());
        });
        r.playToServer(Claim.TYPE, Claim.CODEC, (p, ctx) ->
                TerritoryService.claim((ServerPlayer) ctx.player(), p.chunks(), p.claim()));
        r.playToServer(Diplomacy.TYPE, Diplomacy.CODEC, (p, ctx) -> {
            TerritoryService.DiploAction[] acts = TerritoryService.DiploAction.values();
            if (p.action() < 0 || p.action() >= acts.length) return;
            try {
                TerritoryService.diplomacy((ServerPlayer) ctx.player(), UUID.fromString(p.target()), acts[p.action()]);
            } catch (IllegalArgumentException ignored) {
            }
        });
    }

    public static void sync(ServerPlayer p) {
        PacketDistributor.sendToPlayer(p, new SyncState(snapshot(p.server)));
    }

    public static void syncAll(MinecraftServer server) {
        PacketDistributor.sendToAllPlayers(new SyncState(snapshot(server)));
    }

    private static CompoundTag snapshot(MinecraftServer server) {
        WorldSnapshot s = OctoWorldData.get(server).state;
        s.gameTime = server.overworld().getGameTime();
        return s.toTag();
    }

    public static void feedback(ServerPlayer p, Component msg) {
        PacketDistributor.sendToPlayer(p, new Feedback(msg));
    }
}
