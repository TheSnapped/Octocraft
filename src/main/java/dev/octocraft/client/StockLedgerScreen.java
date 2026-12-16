package dev.octocraft.client;

import dev.octocraft.client.ui.Choice;
import dev.octocraft.client.ui.FilterSortBar;
import dev.octocraft.client.ui.Tips;
import dev.octocraft.network.TownOpPayload;
import dev.octocraft.town.BuildingType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Defs;
import dev.octocraft.town.Food;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.Labour;
import dev.octocraft.town.Luxuries;
import dev.octocraft.town.TownState;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.tech.TechService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * The stock ledger: every good the nation can make or gather, and anything else it has, for one town or all of them:
 * the stock, what was made and used today, how much is always kept ({@link TownState#reserve}), the stock at which no
 * more is made ({@link TownState#limit}), and whether the people and the builders may use it. With "All towns" the
 * stock is the nation's and a number typed in is set in each town.
 */
public class StockLedgerScreen extends Screen implements StrategicUi {
    private static final int MAX_W = 560, ROW = 18, MAX_STOCK = 1_000_000;
    private static final String TIP_KEEP = "Keep: this much always stays in the town. The people, builders, workshops, the market and shipments to other towns "
            + "leave it alone. The army, the navy and you can still take it. Empty = keep nothing back.";
    private static final String TIP_STOP = "Stop at: workshops and gatherers stop making it when the town has this much, and start again when a tenth has gone. "
            + "Their workers go to other jobs first. Empty = no limit.";
    /** a number the towns don't agree on */
    private static final int MIXED = -1;

    /** one good: where it comes from and the numbers of the towns shown */
    record Good(String key, ItemStack icon, String name, List<String> madeBy, int stock, int made, int used, int madeBefore, int usedBefore,
                int keep, int stop, boolean food, boolean luxury, boolean building, boolean arms, boolean peopleUse, boolean buildersUse) {}

    private final Screen parent;
    @Nullable private UUID town;
    private int W, H;
    private final Scroller scroll = new Scroller(this::rebuildWidgets);
    private final List<NumberBox> boxes = new ArrayList<>();
    private final FilterSortBar<Good> bar;
    private int seen;

    public StockLedgerScreen(Screen parent, @Nullable UUID town) {
        super(Component.literal("Stock ledger"));
        this.parent = parent;
        this.town = town;
        bar = new FilterSortBar<Good>("stockledger", this::rebuildWidgets)
                .filter("All goods", x -> true)
                .filter("In stock", x -> x.stock > 0)
                .filter("Not in stock", x -> x.stock <= 0)
                .filter("Changed by you", x -> x.keep != 0 || x.stop != 0 || (x.food || x.luxury) && !x.peopleUse || x.building && !x.buildersUse, "Goods you have set something for")
                .filter("Food", x -> x.food)
                .filter("Luxuries", x -> x.luxury)
                .filter("Building supplies", x -> x.building)
                .filter("Arms and ships", x -> x.arms)
                .filter("Other materials", x -> !x.food && !x.luxury && !x.building && !x.arms)
                .filter("Running down", x -> x.used > x.made, "More used than made today")
                .sort("Name", Comparator.comparing(Good::name, String.CASE_INSENSITIVE_ORDER))
                .sort("Most in stock", Comparator.comparingInt((Good x) -> -x.stock).thenComparing(Good::name))
                .sort("Least in stock", Comparator.comparingInt(Good::stock).thenComparing(Good::name))
                .sort("Most made today", Comparator.comparingInt((Good x) -> -x.made).thenComparing(Good::name))
                .sort("Most used today", Comparator.comparingInt((Good x) -> -x.used).thenComparing(Good::name))
                .search(x -> x.name + " " + String.join(" ", x.madeBy));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ---------------------------------------------------------------------------------------------- the goods

    private List<TownRecord> mine() {
        List<TownRecord> out = new ArrayList<>();
        var me = minecraft.player.getUUID();
        for (TownRecord t : ClientTowns.towns()) if (ClientTowns.ownsTown(me, t) && ClientTowns.state(t.id()) != null) out.add(t);
        out.sort(Comparator.comparing(TownRecord::name));
        return out;
    }

    /** the towns the page is about */
    private List<TownState> states() {
        List<TownState> out = new ArrayList<>();
        for (TownRecord t : mine()) if (town == null || t.id().equals(town)) out.add(ClientTowns.state(t.id()));
        return out;
    }

    /** item key -> the buildings (and jobs) that make it, for this nation's culture and the technologies it knows */
    private static Map<String, TreeSet<String>> makers() {
        Map<String, TreeSet<String>> out = new TreeMap<>();
        var n = ClientState.myNation();
        var w = ClientState.snapshot;
        for (var en : BuildingTypes.client().values()) {
            BuildingType t = en.type();
            if (!TechService.allowed(w, n, "building:" + en.id().getPath())) continue;
            if (!t.placeable() || !t.allowedFor(n == null ? null : n.culture) || t.production().isEmpty()) continue;
            var p = t.production().get();
            for (ItemReq r : p.outputs().keySet()) add(out, r, t.name());
            for (BuildingType.Recipe rc : p.recipes()) if (TechService.allowed(w, n, "recipe:" + rc.id()) && (rc.deposit().isEmpty() || TechService.sees(w, n, rc.deposit().get()))) for (ItemReq r : rc.outputs().keySet()) add(out, r, t.name());
        }
        for (Labour.Resource r : Labour.RESOURCES) out.computeIfAbsent(TownState.key(r.item()), k -> new TreeSet<>()).add("gatherers");
        return out;
    }

    private static void add(Map<String, TreeSet<String>> out, ItemReq r, String by) {
        ItemStack i = r.icon();
        if (!i.isEmpty()) out.computeIfAbsent(TownState.key(i.getItem()), k -> new TreeSet<>()).add(by);
    }

    List<Good> goods() {
        List<TownState> sts = states();
        Map<String, TreeSet<String>> makers = makers();
        TreeSet<String> keys = new TreeSet<>(makers.keySet());
        for (TownState s : sts) {
            keys.addAll(s.stockpile.keySet());
            keys.addAll(s.reserve.keySet());
            keys.addAll(s.limit.keySet());
        }
        long today = minecraft.level == null ? 0 : minecraft.level.getDayTime() / 24000L;
        List<Good> out = new ArrayList<>();
        for (String k : keys) {
            ItemStack icon = new ItemStack(TownState.item(k));
            if (icon.isEmpty()) continue;
            int stock = 0, keep = 0, stop = 0;
            int[] now = new int[2], before = new int[2];
            boolean first = true, people = true, builders = true;
            for (TownState s : sts) {
                stock += s.stockpile.getOrDefault(k, 0);
                int r = s.reserve.getOrDefault(k, 0), l = s.limit.getOrDefault(k, 0);
                keep = first || keep == r ? r : MIXED;
                stop = first || stop == l ? l : MIXED;
                first = false;
                people &= s.peopleMayUse(k);
                builders &= !s.neverSpend.contains(k);
                for (long d = today - 1; d <= today; d++) {
                    var day = s.ledger.get(d);
                    int[] v = day == null ? null : day.get(k);
                    if (v == null) continue;
                    int[] to = d == today ? now : before;
                    to[0] += v[0];
                    to[1] += v[1];
                }
            }
            boolean food = false, lux = false, build = false;
            for (var e : Defs.SUPPLIES.client().entrySet()) {
                if (e.getValue().value(icon.getItem()) <= 0) continue;
                if (e.getKey().equals(Food.SUPPLY)) food = true;
                else if (e.getKey().equals(Luxuries.SUPPLY)) lux = true;
                else build = true;
            }
            out.add(new Good(k, icon, icon.getHoverName().getString(), List.copyOf(makers.getOrDefault(k, new TreeSet<>())), stock, now[0], now[1], before[0], before[1],
                    keep, stop, food, lux, build, icon.getItem() instanceof dev.octocraft.war.EquipmentItem, people, builders));
        }
        return out;
    }

    /** sends an order to every town shown, and shows it at once */
    private void order(int op, String key, int value) {
        for (TownState s : states()) {
            switch (op) {
                case TownOpPayload.RESERVE -> put(s.reserve, key, value);
                case TownOpPayload.LIMIT -> put(s.limit, key, value);
                case TownOpPayload.KEEP -> {
                    if (value != 0) s.keptFromPeople.add(key);
                    else {
                        s.keptFromPeople.remove(key);
                        s.neverSpend.remove(key);
                    }
                }
                case TownOpPayload.NEVER_SPEND -> {
                    if (value != 0) s.neverSpend.add(key);
                    else s.neverSpend.remove(key);
                }
                default -> {}
            }
            PacketDistributor.sendToServer(new TownOpPayload(s.town, op, 0, 0, value, key));
        }
    }

    private static void put(Map<String, Integer> m, String key, int value) {
        if (value <= 0) m.remove(key);
        else m.put(key, value);
    }

    // ---------------------------------------------------------------------------------------------- the page

    /** a number typed in: sent on Enter, or when the player goes on to something else */
    private final class NumberBox extends EditBox {
        final String key;
        final int op;
        private final String was;
        private boolean sent;

        NumberBox(int x, int y, int w, String key, int op, int value) {
            super(StockLedgerScreen.this.font, x, y, w, 14, Component.literal(op == TownOpPayload.RESERVE ? "Keep" : "Stop at"));
            this.key = key;
            this.op = op;
            setMaxLength(7);
            setFilter(v -> v.chars().allMatch(c -> c >= '0' && c <= '9'));
            setHint(Component.literal(value == MIXED ? "varies" : "-"));
            was = value > 0 ? String.valueOf(value) : "";
            setValue(was);
            setTooltip(Tooltip.create(Component.literal(op == TownOpPayload.RESERVE ? TIP_KEEP : TIP_STOP)));
        }

        void commit() {
            if (sent || getValue().equals(was)) return;
            sent = true;
            order(op, key, getValue().isEmpty() ? 0 : Math.min(MAX_STOCK, Integer.parseInt(getValue())));
        }

        @Override
        public void setFocused(boolean on) {
            boolean had = isFocused();
            super.setFocused(on);
            if (had && !on) commit();
            else if (on) sent = false;
        }

        @Override
        public boolean keyPressed(int k, int sc, int mod) {
            if (isFocused() && (k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER)) {
                commit();
                StockLedgerScreen.this.rebuildWidgets();
                return true;
            }
            return super.keyPressed(k, sc, mod);
        }
    }

    private void commitAll() {
        for (NumberBox b : boxes) b.commit();
    }

    private int left() { return (width - W) / 2; }

    private int top() { return (height - H) / 2; }

    // the columns, from the right edge of the list
    private int cBuild() { return left() + W - 18 - 46; }

    private int cPeople() { return cBuild() - 46; }

    private int cStop() { return cPeople() - 54; }

    private int cKeep() { return cStop() - 54; }

    private int cUsed() { return cKeep() - 8; }                            // these three end here

    private int cMade() { return cUsed() - 38; }

    private int cStock() { return cMade() - 40; }

    @Override
    protected void init() {
        commitAll();
        boxes.clear();
        W = Theme.fit(width, MAX_W);
        H = Math.min(height - 8, 400);
        int x = left(), y = top();
        List<TownRecord> towns = mine();
        if (town != null && towns.stream().noneMatch(t -> t.id().equals(town))) town = null;
        if (town == null && towns.size() == 1) town = towns.getFirst().id();
        List<Choice<String>> cs = new ArrayList<>();
        if (towns.size() != 1) cs.add(new Choice<>("", "All towns", true, "The nation's stock added up. What you set is set in each town"));
        for (TownRecord t : towns) cs.add(new Choice<>(t.id().toString(), t.name()));
        addRenderableWidget(new dev.octocraft.client.ui.Dropdown<>(x + W - 8 - 170, y + 4, 170, 16, "Town", cs, town == null ? "" : town.toString(), v -> {
            commitAll();
            town = v.isEmpty() ? null : UUID.fromString(v);
            rebuildWidgets();
        }));
        bar.layout(x + Theme.PAD, y + 36, W - 2 * Theme.PAD).forEach(this::addRenderableWidget);
        bar.refocus(this);
        List<Good> rows = bar.apply(goods());
        seen = rows.stream().map(Good::key).toList().hashCode();
        scroll.place(x + 4, y + 72, x + W - 4, y + H - 30);
        scroll.content(rows.size() * ROW);
        for (int i = 0; i < rows.size(); i++) {
            int ry = scroll.y(i * ROW);
            if (!scroll.shows(ry, ROW)) continue;
            Good r = rows.get(i);
            for (int op : new int[] {TownOpPayload.RESERVE, TownOpPayload.LIMIT}) {
                boolean keep = op == TownOpPayload.RESERVE;
                NumberBox b = new NumberBox(keep ? cKeep() : cStop(), ry + 2, 48, r.key, op, keep ? r.keep : r.stop);
                boxes.add(b);
                addRenderableWidget(b);
            }
            if (r.food || r.luxury)
                toggle(cPeople(), ry, r.peopleUse, r.key, TownOpPayload.KEEP, "The people may " + (r.food ? "eat" : "enjoy") + " it", "The people may not touch it");
            if (r.building)
                toggle(cBuild(), ry, r.buildersUse, r.key, TownOpPayload.NEVER_SPEND, "Builders may use it as a building supply", "Builders never use it as a building supply");
        }
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + Theme.PAD, y + H - 24, 60, 18).build());
        addRenderableWidget(Theme.button(Component.literal("Clear these numbers"), b -> {
            boxes.clear();
            for (Good r : rows) {
                if (r.keep != 0) order(TownOpPayload.RESERVE, r.key, 0);
                if (r.stop != 0) order(TownOpPayload.LIMIT, r.key, 0);
            }
            rebuildWidgets();
        }).bounds(x + W - Theme.PAD - 130, y + H - 24, 130, 18)
                .tooltip(Tooltip.create(Component.literal("Takes Keep and Stop at off every good in the list as it is filtered now"))).build());
    }

    private void toggle(int x, int y, boolean on, String key, int op, String yes, String no) {
        addRenderableWidget(Theme.button(Component.literal(on ? "use" : "KEPT"), b -> {
            commitAll();
            order(op, key, on ? 1 : 0);
            rebuildWidgets();
        }).bounds(x, y + 1, 40, 16).tooltip(Tooltip.create(Component.literal((on ? yes : no) + ". Click to change"))).build());
    }

    private static String n(int v) { return v < 100_000 ? String.format("%,d", v) : TownStockPanel.shortCount(v); }

    private void right(GuiGraphics g, String s, int x, int y, int colour) { g.drawString(font, s, x - font.width(s), y, colour, false); }

    private void head(GuiGraphics g, String s, int right, int y, int mx, int my, String tip) {
        Tips.text(g, font, s, right - font.width(s), y, Theme.DIM, mx, my, tip);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Theme.panel(g, x, y, x + W, y + H);
        g.renderOutline(x, y, W, H, 0xFF6B5A3A);
        g.drawString(font, title, x + 8, y + 8, Theme.BRASS, false);
        List<Good> all = goods(), rows = bar.apply(all);
        long stored = 0, room = 0;
        for (TownState s : states()) {
            stored += s.total();
            room += s.stats.storage;
        }
        String head = String.format("Storage %,d of %,d", stored, room) + " · " + bar.count(rows.size(), all.size()) + " goods";
        g.drawString(font, dev.octocraft.client.army.MapKeys.ellipsis(font, head, W - 16), x + 8, y + 24, room > 0 && stored >= room * 0.95 ? Theme.RED : Theme.DIM, false);
        int hy = y + 59;
        g.drawString(font, "Good", x + 28, hy, Theme.DIM, false);
        head(g, "Stock", cStock(), hy, mouseX, mouseY, town == null ? "In all your towns together" : "In this town's stockpile");
        head(g, "Made", cMade(), hy, mouseX, mouseY, "Made and gathered today");
        head(g, "Used", cUsed(), hy, mouseX, mouseY, "Used today by workshops, builders and the people");
        Tips.text(g, font, "Keep", cKeep() + 2, hy, Theme.DIM, mouseX, mouseY, TIP_KEEP);
        Tips.text(g, font, "Stop at", cStop() + 2, hy, Theme.DIM, mouseX, mouseY, TIP_STOP);
        Tips.text(g, font, "People", cPeople() + 3, hy, Theme.DIM, mouseX, mouseY, "May the people eat or enjoy it?");
        Tips.text(g, font, "Builders", cBuild(), hy, Theme.DIM, mouseX, mouseY, "May builders use it as a building supply?");
        g.fill(x + 6, hy + 10, x + W - 6, hy + 11, 0xFF6B5A3A);
        if (rows.isEmpty()) g.drawString(font, states().isEmpty() ? "You have no town yet." : "No goods match.", x + 12, scroll.top + 6, Theme.DIM, false);
        scroll.scissor(g);
        for (int i = 0; i < rows.size(); i++) {
            int ry = scroll.y(i * ROW);
            if (!scroll.shows(ry, ROW)) continue;
            Good r = rows.get(i);
            boolean hot = mouseY >= ry && mouseY < ry + ROW && mouseX >= x + 6 && mouseX < scroll.barX - 2;
            if (hot) g.fill(x + 6, ry, scroll.barX - 2, ry + ROW, 0x30C8A45A);
            g.renderItem(r.icon, x + 8, ry + 1);
            int nameW = cStock() - 40 - (x + 28);
            g.drawString(font, dev.octocraft.client.army.MapKeys.ellipsis(font, r.name, nameW), x + 28, ry + 5, r.stock > 0 ? Theme.PAPER : Theme.DIM, false);
            boolean low = r.keep > 0 && town != null && r.stock <= r.keep, full = r.stop > 0 && town != null && r.stock >= r.stop * 0.9;
            right(g, n(r.stock), cStock(), ry + 5, low ? Theme.AMBER : full ? Theme.GREEN : r.stock > 0 ? Theme.KHAKI : Theme.DIM);
            right(g, r.made > 0 ? "+" + TownStockPanel.shortCount(r.made) : "-", cMade(), ry + 5, r.made > 0 ? Theme.GREEN : Theme.DIM);
            right(g, r.used > 0 ? "-" + TownStockPanel.shortCount(r.used) : "-", cUsed(), ry + 5, r.used > 0 ? Theme.RED : Theme.DIM);
            if (hot && mouseX < cKeep() - 4) {
                List<String> l = new ArrayList<>();
                l.add(r.name + ": " + String.format("%,d", r.stock) + " in stock");
                l.add(r.madeBy.isEmpty() ? "Nothing of yours makes it" : "Made by: " + String.join(", ", r.madeBy));
                l.add("Today +" + r.made + " / -" + r.used + " · yesterday +" + r.madeBefore + " / -" + r.usedBefore);
                if (low) l.add("At or below what you keep: only the army, the navy and you can take more");
                if (full) l.add("At or near its limit: no more is made once it is reached, until some is used");
                if (town == null) {                                        // where it lies, the most first
                    var at = mine().stream().map(t -> Map.entry(t.name(), ClientTowns.state(t.id()).stockpile.getOrDefault(r.key, 0))).filter(e -> e.getValue() > 0)
                            .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).toList();
                    for (int k = 0; k < Math.min(8, at.size()); k++) l.add("  " + at.get(k).getKey() + ": " + String.format("%,d", at.get(k).getValue()));
                    if (at.size() > 8) l.add("  and " + (at.size() - 8) + " more towns");
                }
                Tips.show(String.join("\n", l));
            }
        }
        g.disableScissor();
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        scroll.renderBar(g, mouseX, mouseY);
    }

    /** a good came into the list or left it: lay the rows out anew (not while a number is being typed) */
    @Override
    public void tick() {
        super.tick();
        if (minecraft.level == null || minecraft.level.getGameTime() % 20 != 0 || getFocused() instanceof EditBox b && b.isFocused()) return;
        if (bar.apply(goods()).stream().map(Good::key).toList().hashCode() != seen) rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        return super.mouseScrolled(mx, my, dx, dy) || scroll.scrolled(mx, my, dy);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && scroll.clicked(mx, my)) return true;
        boolean hit = super.mouseClicked(mx, my, button);
        if (!hit) setFocused(null);                                         // a click beside the box: what was typed is sent
        return hit;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return scroll.dragged(my) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        scroll.released();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public void onClose() {
        commitAll();
        minecraft.setScreen(parent);
    }
}
