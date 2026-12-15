package dev.octocraft.client;

import dev.octocraft.client.ui.Choice;
import dev.octocraft.client.ui.Dropdown;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Council;
import dev.octocraft.world.Market;
import dev.octocraft.world.Nation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Money and what it buys ({@link Market}): the exchange between nations, the counter of the town the player stands in,
 * and the public purse (bonds, overtime, festivals, money sent to others).
 */
public class MarketScreen extends Screen implements StrategicUi {
    private static final int W = 420;
    public enum Tab { EXCHANGE("Exchange"), COUNTER("Town counter"), PURSE("Public purse"); final String title; Tab(String t) { title = t; } }

    private final Screen parent;
    private Tab tab;
    private int seen, scroll;
    @Nullable private UUID town;
    private String item = "minecraft:iron_ingot", amount = "100", price = "";
    @Nullable private UUID sendTo;
    private int bond = 100, gift = 50;

    public MarketScreen(Screen parent) { this(parent, Tab.EXCHANGE); }

    public MarketScreen(Screen parent, Tab tab) {
        super(Component.literal("Market and money"));
        this.parent = parent;
        this.tab = tab;
    }

    @Override public boolean isPauseScreen() { return false; }

    private int h() { return Math.min(height - 6, 256); }
    private int x0() { return (width - W) / 2; }
    private int y0() { return (height - h()) / 2; }
    private static WorldSnapshot s() { return ClientState.snapshot; }

    private static void send(Market.Op op, String target, String item, int amount, double price) {
        PacketDistributor.sendToServer(new OctoNetwork.MarketOp(op.ordinal(), target == null ? "" : target, item, amount, price));
    }

    private static List<TownRecord> myTowns() {
        Nation n = ClientState.myNation();
        return n == null ? List.of() : ClientTowns.towns().stream().filter(t -> n.id.equals(t.nation())).toList();
    }

    @Nullable
    private TownRecord here() {
        var c = minecraft.player.chunkPosition();
        return ClientTowns.towns().stream().filter(t -> t.nation() != null && t.claims(c)).findFirst().orElse(null);
    }

    private static int num(String s) { try { return Integer.parseInt(s.strip()); } catch (NumberFormatException e) { return 0; } }
    private static double dec(String s) { try { return Double.parseDouble(s.strip().replace(',', '.')); } catch (NumberFormatException e) { return 0; } }

    private static String townName(UUID id) { return ClientTowns.town(id).map(TownRecord::name).orElse("?"); }

    private Button button(String label, int x, int y, int w, boolean on, String tip, Runnable r) {
        Button b = addRenderableWidget(Theme.button(Component.literal(label), q -> r.run()).bounds(x, y, w, 15).tooltip(Tooltip.create(Component.literal(tip))).build());
        b.active = on;
        return b;
    }

    private EditBox box(int x, int y, int w, String value, String hint, java.util.function.Consumer<String> to) {
        EditBox b = new EditBox(font, x, y, w, 15, Component.literal(hint));
        b.setMaxLength(8);
        b.setValue(value);
        b.setHint(Component.literal(hint));
        b.setResponder(to);
        return addRenderableWidget(b);
    }

    private List<Market.Order> orders() {
        Nation n = ClientState.myNation();
        List<Market.Order> l = new ArrayList<>(s().orders);
        l.sort(java.util.Comparator.comparing((Market.Order o) -> n == null || !o.nation.equals(n.id)).thenComparing(o -> !o.item.equals(item)).thenComparing(o -> o.item).thenComparing(o -> o.price));
        return l;
    }

    private int rows() { return Math.max(1, (h() - 116) / 17); }

    @Override
    protected void init() {
        seen = ClientState.version;
        Nation n = ClientState.myNation();
        boolean may = ClientState.may(Council.Power.TOWNS);
        int x = x0() + 8, y = y0() + 20, bottom = y0() + h() - 22;
        for (Tab t : Tab.values()) {
            Button b = button(t.title, x + t.ordinal() * 92, y, 88, t != tab, "", () -> { tab = t; scroll = 0; rebuildWidgets(); });
            b.setTooltip(null);
        }
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x, bottom, 50, 16).build());
        y += 22;
        switch (tab) {
            case EXCHANGE -> {
                if (n == null) return;
                if (town == null || myTowns().stream().noneMatch(t -> t.id().equals(town))) town = n.capital != null ? n.capital : myTowns().isEmpty() ? null : myTowns().getFirst().id();
                addRenderableWidget(new Dropdown<>(x, y, 132, 15, "", this::goods, item, v -> { item = v; price = ""; rebuildWidgets(); }));
                box(x + 136, y, 44, amount, "Amount", v -> amount = v);
                box(x + 184, y, 48, price.isEmpty() ? Market.money(Market.price(s(), item)) : price, "Price", v -> price = v);
                List<Choice<UUID>> tl = new ArrayList<>();
                for (TownRecord t : myTowns()) tl.add(new Choice<>(t.id(), t.name()));
                addRenderableWidget(new Dropdown<>(x + 236, y, 96, 15, "at", tl, town, v -> town = v));
                button("Buy", x + 336, y, 32, may && town != null, "A standing order to buy. Its money is set aside now and paid when the goods arrive", () -> order(Market.Op.BUY_ORDER));
                button("Sell", x + 371, y, 33, may && town != null, "A standing offer from this town's stores. Your wagons, trains or ships carry what is sold", () -> order(Market.Op.SELL_ORDER));
                List<Market.Order> l = orders();
                scroll = Math.max(0, Math.min(scroll, l.size() - rows()));
                for (int i = scroll; i < Math.min(l.size(), scroll + rows()); i++) {
                    Market.Order o = l.get(i);
                    int ry = y + 34 + (i - scroll) * 17;
                    if (o.nation.equals(n.id)) button("Cancel", x + 360, ry, 44, may, "Takes the order off the exchange; money set aside comes back", () -> send(Market.Op.CANCEL, o.id.toString(), "", 0, 0));
                    else button(o.buy ? "Sell" : "Buy", x + 360, ry, 44, may, (o.buy ? "Offer your own at their price from " : "Order them at their price to ") + (town == null ? "?" : townName(town)),
                            () -> { if (town != null) send(o.buy ? Market.Op.SELL_ORDER : Market.Op.BUY_ORDER, town.toString(), o.item, Math.min(o.left, Math.max(1, num(amount))), o.price); });
                }
            }
            case COUNTER -> {
                TownRecord t = here();
                addRenderableWidget(new Dropdown<>(x, y + 14, 180, 15, "", this::goods, item, v -> { item = v; rebuildWidgets(); }));
                box(x + 184, y + 14, 50, amount, "Amount", v -> amount = v);
                int k = Math.max(1, num(amount));
                button("Buy for " + Market.coins(s(), item, k, true), x + 238, y + 14, 82, t != null, "Coins from your purse into the town's treasury; the goods from its stores to you", () -> send(Market.Op.COUNTER_BUY, "", item, num(amount), 0));
                button("Draw 64 coins", x + 238, y + 33, 82, n != null && n.isLeader(minecraft.player.getUUID()), "From your treasury into your purse; stand in your capital", () -> minecraft.player.connection.sendCommand("treasury withdraw 64"));
                button("Pay coins in", x + 322, y + 33, 82, n != null, "All the coins you carry into your nation's treasury; stand in one of your towns", () -> minecraft.player.connection.sendCommand("treasury deposit"));
                button("Sell for " + Market.coins(s(), item, k, false), x + 322, y + 14, 82, t != null, "Goods you carry into the town's stores; coins from its treasury to you", () -> send(Market.Op.COUNTER_SELL, "", item, num(amount), 0));
            }
            case PURSE -> {
                if (n == null) return;
                int can = Market.credit(n);
                bond = Math.max(0, Math.min(bond, can));
                addRenderableWidget(new TermSlider(x, y + 24, 200, 16, 0, Math.max(1, can), bond, v -> Component.literal("Bonds for " + v + " money"), v -> bond = v));
                button("Sell bonds", x + 206, y + 24, 80, may && can >= 10, "Money now, paid back over " + Market.BOND_DAYS + " days with " + Math.round(Market.INTEREST * 100) + "% interest", () -> send(Market.Op.BOND, "", "", bond, 0));
                int ry = y + 56;
                List<TownRecord> l = myTowns();
                int rows = Math.max(1, (bottom - ry - 46) / 17);
                scroll = Math.max(0, Math.min(scroll, l.size() - rows));
                long now = minecraft.level.getGameTime();
                for (int i = scroll; i < Math.min(l.size(), scroll + rows); i++) {
                    TownRecord t = l.get(i);
                    TownState st = ClientTowns.state(t.id());
                    int pop = st == null ? 1 : Math.max(1, st.population);
                    boolean over = st != null && st.overtime > now, fete = st != null && st.festival > now;
                    button(over ? "On overtime" : "Overtime (" + (int) Math.ceil(pop * Market.OVERTIME_COST) + ")", x + 190, ry, 104, may && !over,
                            "Extra pay for a day: building goes half as fast again", () -> send(Market.Op.OVERTIME, t.id().toString(), "", 0, 0));
                    button(fete ? "Festival today" : "Festival (" + (int) Math.ceil(pop * Market.FESTIVAL_COST) + ")", x + 300, ry, 104, may && !fete,
                            "Music, beer and a day off: +" + (int) Market.FESTIVAL_JOY + " happiness for a day, once in three days", () -> send(Market.Op.FESTIVAL, t.id().toString(), "", 0, 0));
                    ry += 17;
                }
                List<Choice<UUID>> nl = new ArrayList<>();
                for (Nation o : s().nations.values()) if (o != n && !dev.octocraft.world.Tribes.isTribe(o)) nl.add(new Choice<>(o.id, o.name));
                if (!nl.isEmpty()) {
                    if (sendTo == null || !s().nations.containsKey(sendTo)) sendTo = nl.getFirst().value();
                    int most = (int) Math.max(1, Math.min(5000, n.treasury));
                    gift = Math.min(gift, most);
                    addRenderableWidget(new Dropdown<>(x, bottom - 20, 150, 15, "To", nl, sendTo, v -> sendTo = v));
                    addRenderableWidget(new TermSlider(x + 156, bottom - 20, 150, 16, 0, most, gift, v -> Component.literal(v + " money"), v -> gift = v));
                    button("Send money", x + 312, bottom - 20, 92, may && n.treasury >= 1, "From your treasury into theirs", () -> send(Market.Op.SEND_MONEY, sendTo.toString(), "", gift, 0));
                }
            }
        }
    }

    private List<Choice<String>> goods() {
        List<Choice<String>> l = new ArrayList<>();
        for (String k : Market.goods()) l.add(new Choice<>(k, TownState.item(k).getDescription().getString(), true, "Going price " + Market.money(Market.price(s(), k)) + " each"));
        return l;
    }

    private void order(Market.Op op) {
        double p = price.isEmpty() ? Math.max(0.01, dec(Market.money(Market.price(s(), item)))) : dec(price);
        send(op, town.toString(), item, num(amount), p);
    }

    @Override
    public void tick() { if (seen != ClientState.version && !(getFocused() instanceof EditBox e && e.isFocused())) rebuildWidgets(); }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) { scroll -= (int) Math.signum(dy); rebuildWidgets(); return true; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x50000000); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = x0() + 8, y = y0() + 42, bottom = y0() + h() - 22;
        Theme.panel(g, x0(), y0(), x0() + W, y0() + h());
        Theme.header(g, x0(), y0(), x0() + W, getTitle().getString());
        Nation n = ClientState.myNation();
        if (n != null) {
            String t = "Treasury " + (int) n.treasury;
            g.drawString(font, t, x0() + W - 8 - font.width(t), y0() + 24, Theme.BRASS, false);
        }
        switch (tab) {
            case EXCHANGE -> {
                if (n == null) { g.drawString(font, "Found or join a nation to trade.", x, y, Theme.PAPER, false); break; }
                g.drawString(font, "Going price " + Market.money(Market.price(s(), item)) + " each" + (town == null ? "" : ", " + stock(town, item) + " in " + townName(town)) + ", " + num(amount) + " for " + Market.money(num(amount) * (price.isEmpty() ? Market.price(s(), item) : dec(price))), x, y + 21, Theme.KHAKI, false);
                List<Market.Order> l = orders();
                if (l.isEmpty()) g.drawString(font, "No orders standing. Nations with a trade agreement can fill each other's.", x, y + 40, Theme.DIM, false);
                for (int i = scroll; i < Math.min(l.size(), scroll + rows()); i++) {
                    Market.Order o = l.get(i);
                    int ry = y + 34 + (i - scroll) * 17;
                    boolean ours = o.nation.equals(n.id);
                    g.renderItem(new ItemStack(TownState.item(o.item)), x, ry - 1);
                    Nation who = s().nations.get(o.nation);
                    g.drawString(font, font.plainSubstrByWidth((ours ? "We" : who == null ? "?" : who.name) + (ours ? o.buy ? " buy " : " sell " : o.buy ? " buys " : " sells ") + o.left + " " + Market.name(o.item)
                            + " at " + Market.money(o.price), 190), x + 20, ry + 4, ours ? Theme.BRASS : Theme.PAPER, false);
                    g.drawString(font, font.plainSubstrByWidth(ours ? o.status : townName(o.town), 140), x + 214, ry + 4, Theme.DIM, false);
                }
                if (n.duties >= 1) g.drawString(font, "Customs duties so far: " + (int) n.duties, x + 60, bottom + 4, Theme.KHAKI, false);
            }
            case COUNTER -> {
                TownRecord t = here();
                int coins = minecraft.player.getInventory().countItem(ModItems.COIN.get());
                g.drawString(font, t == null ? "Stand in a town to trade at its counter. You carry " + coins + " coins." : "The counter of " + t.name() + ". You carry " + coins + " coins.", x, y, Theme.KHAKI, false);
                int ly = y + 56;
                for (String line : new String[] {"Going price " + Market.money(Market.price(s(), item)) + " each; the counter adds a fifth when it sells and takes a fifth when it buys.",
                        "Strangers may buy what a town has above 100; its own people anything. Enemies are not served.",
                        "Coins are drawn from your treasury at your capital, and can be paid back in at any of your towns."})
                    for (var q : font.split(Component.literal(line), W - 16)) { g.drawString(font, q, x, ly, Theme.PAPER, false); ly += 11; }
            }
            case PURSE -> {
                if (n == null) { g.drawString(font, "You have no nation.", x, y, Theme.PAPER, false); break; }
                g.drawString(font, "Taxes " + Math.round(n.income) + " a day, spending " + Math.round(n.spending) + " a day" + (n.duties >= 1 ? ", duties so far " + (int) n.duties : ""), x, y, Theme.KHAKI, false);
                g.drawString(font, n.debt > 0 ? "Owed to the people: " + (int) Math.ceil(n.debt) + ", " + Market.money(n.repay) + " a day" : "No debts. The people would lend up to " + Market.credit(n) + ".", x, y + 12, Theme.PAPER, false);
                int ry = y + 56;
                List<TownRecord> l = myTowns();
                int rows = Math.max(1, (bottom - ry - 46) / 17);
                for (int i = scroll; i < Math.min(l.size(), scroll + rows); i++) {
                    TownRecord t = l.get(i);
                    TownState st = ClientTowns.state(t.id());
                    g.drawString(font, font.plainSubstrByWidth(t.name() + (st == null ? "" : ": " + st.population + " people, happiness " + st.stats.happiness), 186), x, ry + 4, Theme.PAPER, false);
                    ry += 17;
                }
            }
        }
        for (var w : renderables) w.render(g, mx, my, pt);
    }

    private static int stock(UUID town, String item) { TownState st = ClientTowns.state(town); return st == null ? 0 : st.stockpile.getOrDefault(item, 0); }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
