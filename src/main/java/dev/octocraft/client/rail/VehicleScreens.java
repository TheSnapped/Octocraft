package dev.octocraft.client.rail;

import dev.octocraft.client.ClientState;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownState;
import dev.octocraft.vehicle.Convoys;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.TownRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The player's vehicles on the client: the keys while driving, the vehicle screen and the take-a-vehicle screen. */
public final class VehicleScreens {
    private static final int GOLD = dev.octocraft.client.Theme.BRASS, TEXT = dev.octocraft.client.Theme.PAPER, DIM = dev.octocraft.client.Theme.DIM;
    private static int lastThrottle, fireIn;

    /** each client tick: hand the keys to the vehicle being driven (trains: throttle to the server) */
    public static void tick(Minecraft mc) {
        if (mc.player == null || !(mc.player.getVehicle() instanceof VehicleEntity v)) {
            lastThrottle = 0;
            return;
        }
        var in = mc.player.input;
        if (v.driven()) {
            v.inUp = in.up;
            v.inDown = in.down;
            v.inLeft = in.left;
            v.inRight = in.right;
            // the attack key fires the vehicle's weapon (the server keeps each gun's own rate of fire)
            if (v.getControllingPassenger() == mc.player && mc.screen == null && mc.options.keyAttack.isDown()
                    && dev.octocraft.vehicle.Gunnery.armed(v.model()) && --fireIn <= 0) {
                fireIn = 3;
                send(Convoys.Op.FIRE, v.getId(), "", "", 0);
            }
        } else if (v.rail()) {
            int th = in.up ? 1 : in.down ? -1 : 0;
            if (th != lastThrottle) {
                lastThrottle = th;
                send(Convoys.Op.THROTTLE, v.getId(), "", "", th);
            }
        }
    }

    static void send(Convoys.Op op, int entity, String a, String b, int n) {
        PacketDistributor.sendToServer(new OctoNetwork.VehicleAction(op.ordinal(), entity, a, b, n));
    }

    private static Freight freight(UUID id) {
        if (id == null) return null;
        for (Freight f : ClientState.snapshot.freight) if (f.id.equals(id)) return f;
        return null;
    }

    private static <T> T next(List<T> list, T cur) {
        if (list.isEmpty()) return null;
        return list.get((list.indexOf(cur) + 1) % list.size());
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h) {
        dev.octocraft.client.Theme.panel(g, x, y, x + w, y + h);
        g.renderOutline(x, y, w, h, 0xFF6B5A3A);
    }

    // ======== the vehicle screen (sneak + right-click your vehicle) ========

    public static class VehicleScreen extends Screen {
        private final int entity;
        private final UUID town;
        private String item;
        private String amountText = "64";
        private EditBox amount;
        private int seen;

        public VehicleScreen(int entity, String town) {
            super(Component.literal("Vehicle"));
            this.entity = entity;
            this.town = town.isEmpty() ? null : UUID.fromString(town);
        }

        @Override
        public boolean isPauseScreen() { return false; }

        private Freight f() {
            return minecraft.level != null && minecraft.level.getEntity(entity) instanceof VehicleEntity v ? freight(v.freightId()) : null;
        }

        private List<String> stock() {
            TownState st = town == null ? null : ClientTowns.state(town);
            List<String> out = new ArrayList<>();
            if (st != null) st.stockpile.entrySet().stream().filter(e -> e.getValue() > 0)
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> out.add(e.getKey()));
            return out;
        }

        @Override
        protected void init() {
            seen = ClientState.version;
            int x = width / 2 - 150, y = height / 2 - 70;
            List<String> stock = stock();
            if (item == null || !stock.contains(item)) item = stock.isEmpty() ? null : stock.get(0);
            boolean here = town != null;
            Button it = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(item == null ? "Nothing in stock" : TownState.item(item).getDescription().getString()),
                    b -> { item = next(stock(), item); rebuildWidgets(); }).bounds(x + 8, y + 76, 150, 18).build());
            it.active = here;
            amount = new EditBox(font, x + 162, y + 76, 50, 18, Component.literal("amount"));
            amount.setValue(amountText);
            amount.setFilter(s -> s.matches("\\d{0,6}"));
            amount.setResponder(s -> amountText = s);
            amount.active = here;
            addRenderableWidget(amount);
            Button load = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Load"), b -> {
                int n;
                try { n = Integer.parseInt(amountText); } catch (NumberFormatException e) { return; }
                if (item != null) send(Convoys.Op.LOAD, entity, item, "", n);
            }).bounds(x + 216, y + 76, 76, 18).build());
            load.active = here && item != null;
            Button unload = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Unload all"), b -> send(Convoys.Op.UNLOAD, entity, "", "", 0))
                    .bounds(x + 8, y + 98, 92, 18).build());
            unload.active = here;
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Open load"), b -> send(Convoys.Op.CHEST, entity, "", "", 0))
                    .bounds(x + 104, y + 98, 92, 18).build());
            Button park = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Park"), b -> { send(Convoys.Op.PARK, entity, "", "", 0); onClose(); })
                    .bounds(x + 200, y + 98, 92, 18).build());
            park.active = here;
            VehicleEntity v = minecraft.level != null && minecraft.level.getEntity(entity) instanceof VehicleEntity e ? e : null;
            Freight f = f();
            boolean wagon = v != null && (v.model().startsWith("horse_wagon") || v.model().startsWith("lorry_"));
            Button hub = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(v != null && v.hub() ? "Pack up supply hub" : "Set up supply hub"),
                    b -> { send(Convoys.Op.HUB, entity, "", "", 0); onClose(); }).bounds(x + 8, y + 120, 140, 18).build());
            hub.active = wagon;
            Button store = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Put in the vehicle park"),
                    b -> { send(Convoys.Op.STORE, entity, "", "", 0); onClose(); }).bounds(x + 152, y + 120, 140, 18).build());
            store.active = f != null && f.carrier.startsWith(Convoys.UNIT);
            boolean aboard = v != null && v.shipUnder() != null;
            Button ship = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(aboard ? "Hoist ashore" : "Hoist onto the ship alongside"),
                    b -> { send(Convoys.Op.SHIP, entity, "", "", 0); onClose(); }).bounds(x + 8, y + 142, 284, 18).build());
            ship.active = v != null && !v.ship() && !v.rail() && !v.model().startsWith("horse_wagon");
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.done"), b -> onClose()).bounds(x + 110, y + 166, 80, 18).build());
        }

        @Override
        public void tick() {
            if (seen != ClientState.version) {
                amountText = amount.getValue();
                rebuildWidgets();
            }
            if (f() == null) onClose();
        }

        @Override
        public void render(GuiGraphics g, int mx, int my, float pt) {
            renderBackground(g, mx, my, pt);
            int x = width / 2 - 150, y = height / 2 - 70;
            panel(g, x, y, 300, 190);
            Freight f = f();
            Defs.Carrier c = f == null ? null : Defs.CARRIERS.client().get(f.carrier);
            g.drawString(font, c == null ? "Vehicle" : "Your " + c.name().toLowerCase(), x + 8, y + 7, GOLD);
            int load = f == null ? 0 : f.cargo.values().stream().mapToInt(Integer::intValue).sum();
            VehicleEntity ve = minecraft.level != null && minecraft.level.getEntity(entity) instanceof VehicleEntity e ? e : null;
            String fuel = ve == null || ve.fuel() < 0 ? "" : "    Fuel: " + Math.round(ve.fuel() * 100) + "%";
            g.drawString(font, "Load: " + load + (c == null ? "" : " / " + c.capacity()) + fuel, x + 8, y + 20, TEXT);
            String what = f == null || f.cargo.isEmpty() ? "empty" : f.cargo.entrySet().stream()
                    .map(e -> e.getValue() + " " + TownState.item(e.getKey()).getDescription().getString()).reduce((a, b) -> a + ", " + b).orElse("");
            dev.octocraft.client.Theme.line(g, font, what, 284, x + 8, y + 32, DIM, true);
            String at = town == null ? "Not at one of your terminals: drive to one to load, unload or park."
                    : "At " + ClientTowns.town(town).map(TownRecord::name).orElse("?") + ": load from or unload into its stockpile.";
            dev.octocraft.client.Theme.line(g, font, at, 284, x + 8, y + 50, town == null ? DIM : TEXT, true);
            g.drawString(font, "Stop to load. Sneak to get out.", x + 8, y + 62, DIM);
            for (var r : renderables) r.render(g, mx, my, pt);             // not super.render: it would blur the text above
        }
    }

    // ======== taking a vehicle from a town's fleet (Logistics screen, Drive) ========

    public static class DriveScreen extends Screen {
        private final Screen parent;
        private final UUID town;
        private String carrier;
        private UUID dest;

        public DriveScreen(Screen parent, UUID town) {
            super(Component.literal("Drive"));
            this.parent = parent;
            this.town = town;
        }

        @Override
        public boolean isPauseScreen() { return false; }

        private static boolean has(UUID town, Defs.Carrier c) {
            TownState st = ClientTowns.state(town);
            if (st == null) return false;
            if (!c.vehicle().isEmpty() && st.stockpile.getOrDefault(c.vehicle(), 0) == 0) return false;
            for (PlacedBuilding b : st.buildings) if (b.complete && b.type.equals(c.terminal())) return true;
            return false;
        }

        private static boolean hasBuilding(UUID town, String path) {
            TownState st = ClientTowns.state(town);
            if (st == null) return false;
            for (PlacedBuilding b : st.buildings) if (b.complete && b.type.getPath().equals(path)) return true;
            return false;
        }

        /** the town's own fleet (trucks, trains, ships), then military vehicles in its stock ("eq:" + item) */
        private List<String> carriers() {
            List<String> out = new ArrayList<>();
            Defs.CARRIERS.client().entrySet().stream().sorted(Comparator.comparingInt(e -> e.getValue().order()))
                    .filter(e -> has(town, e.getValue())).forEach(e -> out.add(e.getKey()));
            TownState st = ClientTowns.state(town);
            if (st != null)
                for (String item : dev.octocraft.vehicle.Supply.VEHICLE_ITEMS.keySet())
                    if (st.stockpile.getOrDefault("octocraft:" + item, 0) > 0 && hasBuilding(town, dev.octocraft.vehicle.Supply.keptAt(item)))
                        out.add("eq:" + item);
            return out;
        }

        private String label(String key) {
            if (key == null) return "No depot, port or station";
            if (key.startsWith("eq:")) {
                String item = key.substring(3);
                TownState st = ClientTowns.state(town);
                int n = st == null ? 0 : st.stockpile.getOrDefault("octocraft:" + item, 0);
                return TownState.item("octocraft:" + item).getDescription().getString() + " (" + n + " in "
                        + (dev.octocraft.vehicle.Supply.keptAt(item).equals("port") ? "the port" : "the vehicle park") + ")";
            }
            Defs.Carrier c = Defs.CARRIERS.client().get(key);
            return c == null ? key : c.name();
        }

        private List<UUID> destinations() {
            Nation n = ClientState.myNation();
            Defs.Carrier c = Defs.CARRIERS.client().get(carrier);
            List<UUID> out = new ArrayList<>();
            if (n == null || c == null) return out;
            for (TownRecord t : ClientTowns.towns())
                if (n.id.equals(t.nation()) && !t.id().equals(town) && has(t.id(), c)) out.add(t.id());
            return out;
        }

        @Override
        protected void init() {
            int x = width / 2 - 130, y = height / 2 - 50;
            List<String> cs = carriers();
            if (carrier == null || !cs.contains(carrier)) carrier = cs.isEmpty() ? null : cs.get(0);
            Defs.Carrier c = carrier == null ? null : Defs.CARRIERS.client().get(carrier);
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(label(carrier)),
                    b -> { carrier = next(carriers(), carrier); dest = null; rebuildWidgets(); }).bounds(x + 8, y + 30, 244, 18).build());
            boolean rail = c != null && c.mode().equals("rail");
            if (rail) {
                List<UUID> ds = destinations();
                if (dest == null || !ds.contains(dest)) dest = ds.isEmpty() ? null : ds.get(0);
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("To: " + (dest == null ? "no other station"
                        : ClientTowns.town(dest).map(TownRecord::name).orElse("?"))), b -> { dest = next(destinations(), dest); rebuildWidgets(); })
                        .bounds(x + 8, y + 52, 244, 18).build());
            }
            Button take = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Take it"), b -> {
                send(Convoys.Op.TAKE, -1, town.toString(), rail ? carrier + "|" + dest : carrier, 0);
                minecraft.setScreen(null);
            }).bounds(x + 8, y + 76, 120, 18).build());
            take.active = carrier != null && (!rail || dest != null);
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> minecraft.setScreen(parent)).bounds(x + 132, y + 76, 120, 18).build());
        }

        @Override
        public void render(GuiGraphics g, int mx, int my, float pt) {
            renderBackground(g, mx, my, pt);
            int x = width / 2 - 130, y = height / 2 - 50;
            panel(g, x, y, 260, 102);
            g.drawString(font, "Drive from " + ClientTowns.town(town).map(TownRecord::name).orElse("?"), x + 8, y + 7, GOLD);
            dev.octocraft.client.Theme.line(g, font, carrier != null && carrier.startsWith("eq:") ? "Be at the " + (dev.octocraft.vehicle.Supply.keptAt(carrier.substring(3))
                    .equals("port") ? "port" : "supply depot") + ". Coal and ammunition come from the stock."
                    : "Be at the terminal. It uses one of the town's vehicles.", 244, x + 8, y + 18, DIM, true);
            for (var r : renderables) r.render(g, mx, my, pt);             // not super.render: it would blur the text above
        }
    }

    private VehicleScreens() {}
}
