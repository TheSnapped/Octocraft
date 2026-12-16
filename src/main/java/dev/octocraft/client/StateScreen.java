package dev.octocraft.client;

import dev.octocraft.client.ui.Choice;
import dev.octocraft.client.ui.Dropdown;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Charter;
import dev.octocraft.world.Culture;
import dev.octocraft.world.Flag;
import dev.octocraft.world.Nation;
import dev.octocraft.world.StateAi;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The designer for AI-led states ({@link StateAi}): establish one (name, flag, capital, funds, how it is to be run), and
 * afterwards its page: the charter to change, its loyalty and what moves it, what its governor is about, gifts, and
 * taking it back.
 */
public class StateScreen extends Screen implements StrategicUi {
    private static final int W = 400;
    private static final int[] COLOURS = {0xB5202B, 0xD9822B, 0xE8B923, 0x6FA35A, 0x1E6B3A, 0x2A9D8F, 0x7FB2DC, 0x1F5B99, 0x1B2A5C, 0x6A3FA0, 0xB84A8C, 0x6B4423, 0x8A6A3A, 0x8B8F94};
    /** names to begin from, with the flag and the kind that go with them */
    private static final String[][] READY = {{"Dutch East India Company", "COMPANY", "DUTCH"}, {"British East India Company", "CONQUERORS", "BRITISH"}, {"Hudson's Bay Company", "COMPANY", "BRITISH"},
            {"French East India Company", "COMPANY", "FRENCH"}, {"Russian-American Company", "COMPANY", "RUSSIAN"}};

    private final Screen parent;
    /** the state shown, null when a new one is designed */
    @Nullable private final UUID state;
    private Charter charter = Charter.Kind.COMPANY.charter();
    private Charter.Kind kind = Charter.Kind.COMPANY;
    private String name = "", governor = "";
    private int colour = COLOURS[1], funds = 100, gift = 50;
    @Nullable private Flag flag;
    private Culture culture;
    private final List<UUID> towns = new ArrayList<>();
    private int seen;
    private boolean edited;

    public StateScreen(Screen parent, @Nullable Nation state) {
        super(Component.literal(state == null ? "Establish a state" : state.name));
        this.parent = parent;
        this.state = state == null ? null : state.id;
        Nation mine = ClientState.myNation();
        culture = Culture.byId(mine == null ? Culture.DEFAULT.id() : mine.culture);
        if (state != null && state.charter != null) charter = copy(state.charter);
    }

    private static Charter copy(Charter c) { Charter n = new Charter(); n.setTerms(c.terms()); return n; }

    /** may the player's nation set up states (its leader, with a second town to give)? */
    public static List<TownRecord> candidates() {
        Nation mine = ClientState.myNation();
        if (mine == null) return List.of();
        String home = ClientTowns.town(mine.capital).map(StateScreen::region).orElse("");
        return ClientTowns.towns().stream().filter(t -> mine.id.equals(t.nation()) && !t.id().equals(mine.capital))
                .sorted(java.util.Comparator.comparing((TownRecord t) -> region(t).equals(home)).thenComparing(StateScreen::region).thenComparing(TownRecord::name)).toList();   // the colonies first
    }

    /** the part of the world a town is in, "" off the known regions */
    private static String region(TownRecord t) {
        var r = dev.octocraft.world.Regions.at(t.centre().getX(), t.centre().getZ());
        return r == null ? "" : r.name().startsWith("the ") ? r.name().substring(4) : r.name();
    }

    /** the towns to pick from: every one of the nation's but its capital */
    private final Scroller list = new Scroller(this::rebuildWidgets);

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        return state == null && list.scrolled(mx, my, sy) || super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return state == null && list.dragged(my) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        list.released();
        return super.mouseReleased(mx, my, button);
    }

    @Nullable private Nation nation() { return state == null ? null : ClientState.snapshot.nations.get(state); }

    private boolean mine() {
        Nation m = ClientState.myNation(), n = nation();
        return ClientState.may(dev.octocraft.world.Council.Power.DIPLOMACY) && m != null && (state == null || n != null && m.id.equals(ClientState.snapshot.overlordOf(n.id)));
    }

    @Override public boolean isPauseScreen() { return false; }

    private int h() { return Math.min(height - 6, state == null ? 310 : 268); }
    private int x0() { return (width - W) / 2; }
    private int y0() { return (height - h()) / 2; }

    private Flag shown() {
        if (flag != null) return flag;
        Nation n = nation();
        if (n != null) return Flag.of(n);
        for (Flag.Preset p : Flag.presets()) if (p.name().equals(name)) return p.flag();
        for (Flag.Preset p : Flag.presets()) if (p.name().equals("Trading company")) return p.flag();
        return Flag.presets().getFirst().flag();
    }

    @Override
    protected void init() {
        seen = ClientState.version;
        int x = x0() + 8, y = y0() + 18, right = x0() + 204;
        boolean may = mine();
        if (state == null) {
            List<Choice<String>> ready = new ArrayList<>();
            ready.add(new Choice<>("", "Your own"));
            for (String[] r : READY) ready.add(new Choice<>(r[0], r[0]));
            addRenderableWidget(new Dropdown<>(x, y, 184, 16, "Begin from", ready, "", v -> {
                for (String[] r : READY) if (r[0].equals(v)) {
                    name = v; flag = null; kind = Charter.Kind.valueOf(r[1]); charter = kind.charter(); culture = Culture.valueOf(r[2]);
                }
                rebuildWidgets();
            }));
            EditBox box = new EditBox(font, x, y + 28, 184, 14, Component.literal("Name"));
            box.setMaxLength(32);
            box.setValue(name);
            box.setHint(Component.literal("Name of the state"));
            box.setResponder(v -> name = v);
            addRenderableWidget(box);
            addRenderableWidget(Theme.button(Component.literal("Flag…"), b -> minecraft.setScreen(new FlagScreen(this, shown(), f -> flag = f))).bounds(x + 66, y + 46, 50, 14)
                    .tooltip(Tooltip.create(Component.literal("Choose or design its flag"))).build());
            List<Choice<Culture>> cs = new ArrayList<>();
            for (Culture c : Culture.values()) cs.add(new Choice<>(c, c.title().getString()));
            addRenderableWidget(new Dropdown<>(x + 66, y + 63, 118, 14, "", cs, culture, c -> culture = c));
            EditBox gov = new EditBox(font, x, y + 112, 184, 14, Component.literal("Governor"));
            gov.setMaxLength(32);
            gov.setValue(governor);
            gov.setHint(Component.literal("Governor (blank: one is found)"));
            gov.setResponder(v -> governor = v);
            addRenderableWidget(gov);
            // its towns: the first picked is the capital
            List<TownRecord> all = candidates();
            list.place(x, y + 140, x + 188, y0() + h() - 46);
            list.content(all.size() * 16);
            for (int i = 0; i < all.size(); i++) {
                TownRecord t = all.get(i);
                int at = towns.indexOf(t.id());
                String where = region(t);
                addRenderableWidget(list.clip(Theme.button(Component.literal((at == 0 ? "★ " : at > 0 ? "» " : "") + t.name() + (where.isEmpty() ? "" : " · " + where)), b -> {
                    if (!towns.remove(t.id())) towns.add(t.id());
                    rebuildWidgets();
                }).bounds(x, list.y(i * 16), list.scrolls() ? 178 : 184, 14).tooltip(Tooltip.create(Component.literal(at == 0 ? "Its capital. Click to keep the town yourself" : at > 0 ? "Goes to the new state. Click to keep it"
                        : "Click to give this town to the new state (the first one is its capital)"))).build()));
            }
            Nation m = ClientState.myNation();
            int most = m == null ? 0 : (int) Math.min(5000, m.treasury);
            funds = Math.min(funds, most);
            Amount am = addRenderableWidget(new Amount(x, y0() + h() - 42, 184, "Funds from your treasury", most, funds, v -> funds = v));
            am.active = most > 0;
        } else {
            addRenderableWidget(Theme.button(Component.literal("Flag…"), b -> minecraft.setScreen(new FlagScreen(this, shown(), f -> {
                CompoundTag t = new CompoundTag();
                t.putString("flag", f.text());
                send(StateAi.Op.SET_FLAG, t);
            }))).bounds(x + 66, y + 2, 50, 14).build()).active = may;
            addRenderableWidget(Theme.button(Component.literal("Send aid…"), b -> minecraft.setScreen(new AidScreen(this, state))).bounds(x + 120, y + 2, 64, 14)
                    .tooltip(Tooltip.create(Component.literal("Settlers and goods from one of your towns to one of theirs, by road or sea. A state under harsh laws needs them to grow"))).build()).active = may;
            Nation m = ClientState.myNation();
            int most = m == null ? 0 : (int) Math.min(2000, m.treasury);
            gift = Math.min(gift, most);
            int by = y0() + h() - 42;
            addRenderableWidget(new Amount(x, by, 124, "Gift", most, gift, v -> gift = v)).active = most > 0 && may;
            addRenderableWidget(Theme.button(Component.literal("Send"), b -> { CompoundTag t = new CompoundTag(); t.putInt("money", gift); send(StateAi.Op.GIFT, t); })
                    .bounds(x + 128, by, 56, 16).tooltip(Tooltip.create(Component.literal("Money from your treasury into theirs: it raises their loyalty"))).build()).active = most > 0 && may;
        }
        // the charter
        List<Choice<Charter.Kind>> kinds = new ArrayList<>();
        for (Charter.Kind k : Charter.Kind.values()) kinds.add(new Choice<>(k, k.title));
        var kb = addRenderableWidget(new Dropdown<>(right, y, 188, 16, "Kind", kinds, kind, k -> { kind = k; charter = k.charter(); edited = true; rebuildWidgets(); }));
        kb.setTooltip(Tooltip.create(Component.literal("A ready charter to begin from; every part can be changed below")));
        kb.active = may;
        int cy = y + 32;
        for (Charter.Aim a : Charter.Aim.values()) {
            Button less = addRenderableWidget(Theme.button(Component.literal("-"), b -> set(a, -1)).bounds(right + 112, cy, 14, 13).build());
            Button more = addRenderableWidget(Theme.button(Component.literal("+"), b -> set(a, 1)).bounds(right + 174, cy, 14, 13).build());
            less.active = may && charter.aim(a) > 0;
            more.active = may && charter.aim(a) < Charter.MAX_AIM;
            cy += 15;
        }
        cy += 4;
        choice(right, cy, "Land", Charter.Expansion.values(), charter.expansion, v -> v.title, v -> v.what, v -> charter.expansion = v, may);
        choice(right, cy + 18, "Natives", Charter.Natives.values(), charter.natives, v -> v.title, v -> v.what, v -> charter.natives = v, may);
        choice(right, cy + 36, "War", Charter.War.values(), charter.war, v -> v.title, v -> v.what, v -> charter.war = v, may);
        choice(right, cy + 54, "Rule", Charter.Freedom.values(), charter.freedom, v -> v.title, v -> v.what, v -> charter.freedom = v, may);
        int by = y0() + h() - 22;
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x, by, 50, 16).build());
        if (state == null) {
            Button go = addRenderableWidget(Theme.button(Component.literal("Establish"), b -> establish()).bounds(right + 98, by, 90, 16).build());
            go.active = may && !towns.isEmpty();
            go.setTooltip(Tooltip.create(Component.literal(candidates().isEmpty() ? "You need a second town to give it: your capital stays yours. Send settlers to found one first"
                    : "The towns picked, their people and stores and the funds pass to the new state. It is your subject, led by its governor")));
        } else {
            Button go = addRenderableWidget(Theme.button(Component.literal("Change charter"), b -> {
                CompoundTag t = new CompoundTag();
                t.put("terms", charter.terms());
                edited = false;
                send(StateAi.Op.SET_TERMS, t);
            }).bounds(right + 98, by, 90, 16).tooltip(Tooltip.create(Component.literal("Costs loyalty: nothing when tied to you, a little when self-governing, more with a free hand"))).build());
            go.active = may && edited;
            addRenderableWidget(Theme.button(Component.literal("Take back"), b -> minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
                if (yes) { send(StateAi.Op.ANNEX, new CompoundTag()); minecraft.setScreen(parent); } else minecraft.setScreen(this);
            }, Component.literal("Take " + title.getString() + " back into your nation?"), Component.literal("Its towns, regiments and treasury become yours and the state is no more.")))).bounds(right, by, 70, 16).build()).active = may;
        }
    }

    private void set(Charter.Aim a, int d) {
        charter.aims[a.ordinal()] = Math.max(0, Math.min(Charter.MAX_AIM, charter.aim(a) + d));
        edited = true;
        rebuildWidgets();
    }

    private <T> void choice(int x, int y, String label, T[] all, T now, java.util.function.Function<T, String> title, java.util.function.Function<T, String> what,
                            java.util.function.Consumer<T> set, boolean may) {
        List<Choice<T>> l = new ArrayList<>();
        for (T v : all) l.add(new Choice<>(v, title.apply(v), true, what.apply(v)));
        var d = addRenderableWidget(new Dropdown<>(x, y, 188, 16, label, l, now, v -> { set.accept(v); edited = true; rebuildWidgets(); }));
        d.setTooltip(Tooltip.create(Component.literal(what.apply(now))));
        d.active = may;
    }

    private void send(StateAi.Op op, CompoundTag t) { PacketDistributor.sendToServer(new OctoNetwork.StateOp(op.ordinal(), state == null ? "" : state.toString(), t)); }

    private void establish() {
        CompoundTag t = new CompoundTag();
        t.putString("name", name);
        t.putString("governor", governor);
        t.putInt("colour", colour);
        t.putString("culture", culture.id());
        t.putString("flag", shown().text());
        t.putInt("funds", funds);
        t.putString("towns", String.join(",", towns.stream().map(UUID::toString).toList()));
        t.put("terms", charter.terms());
        send(StateAi.Op.ESTABLISH, t);
        onClose();
    }

    @Override
    public void tick() {
        if (seen == ClientState.version || state == null) return;
        Nation n = nation();
        if (n == null || n.charter == null) { onClose(); return; }
        if (!edited) charter = copy(n.charter);
        rebuildWidgets();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x50000000); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = x0(), y = y0(), right = x + 204;
        Theme.panel(g, x, y, x + W, y + h());
        Theme.header(g, x, y, x + W, getTitle().getString());
        g.fill(x + 198, y + 18, x + 199, y + h() - 26, 0xFF6B5A3A);
        int lx = x + 8, ly = y + 18;
        if (state == null) {
            FlagArt.draw(g, shown(), lx, ly + 47, 60);
            int i = 0;
            for (int c : COLOURS) {
                int sx = lx + (i++) * 13, sy = ly + 93;
                if (c == colour) g.fill(sx - 1, sy - 1, sx + 12, sy + 12, 0xFFFFFFFF);
                g.fill(sx, sy, sx + 11, sy + 11, 0xFF000000 | c);
            }
            g.drawString(font, candidates().size() > 1 ? "Pick its towns (★ capital)" : "Its town", lx, ly + 130, Theme.KHAKI, false);
            if (candidates().isEmpty()) g.drawWordWrap(font, Component.literal("You have no town but your capital. Send settlers to found another, and give it to the new state."), lx, ly + 144, 184, 0xFFC8553D);
        } else page(g, lx, ly);
        g.drawString(font, "What it puts its people into", right, y + 39, Theme.KHAKI, false);
        int cy = y + 50;
        Charter.Aim over = null;
        for (Charter.Aim a : Charter.Aim.values()) {
            g.drawString(font, a.title, right, cy + 3, Theme.PAPER, false);
            for (int i = 0; i < Charter.MAX_AIM; i++) {
                int bx = right + 129 + i * 11;
                g.fill(bx, cy + 2, bx + 9, cy + 11, i < charter.aim(a) ? Theme.BRASS : 0xFF3A2B1E);
            }
            if (mx >= right && mx < right + 110 && my >= cy && my < cy + 14) over = a;
            cy += 15;
        }
        for (var w : renderables) w.render(g, mx, my, pt);
        if (state == null) list.renderBar(g, mx, my);
        if (over != null) g.renderTooltip(font, Component.literal(over.what), mx, my);
    }

    /** a standing state's own side of the page */
    private void page(GuiGraphics g, int x, int y) {
        Nation n = nation();
        if (n == null || n.charter == null) return;
        Charter c = n.charter;
        FlagArt.draw(g, shown(), x, y + 2, 60);
        Theme.line(g, font, c.governor, 118, x + 66, y + 20, Theme.PAPER, false);
        long towns = ClientTowns.towns().stream().filter(t -> n.id.equals(t.nation())).count();
        g.drawString(font, towns + (towns == 1 ? " town, " : " towns, ") + n.population + " people", x + 66, y + 31, Theme.KHAKI, false);
        long men = ClientState.snapshot.divisions.stream().filter(d -> n.id.equals(d.nation)).mapToInt(d -> d.men).sum();
        g.drawString(font, "Treasury " + (int) n.treasury + ", " + men + " men", x, y + 46, Theme.KHAKI, false);
        // loyalty
        int col = c.loyalty >= 50 ? 0xFF9FBF6A : c.loyalty >= 25 ? 0xFFE0A34A : 0xFFC8553D;
        g.drawString(font, "Loyalty " + (int) c.loyalty, x, y + 58, col, false);
        g.fill(x + 62, y + 59, x + 184, y + 66, 0xFF3A2B1E);
        g.fill(x + 62, y + 59, x + 62 + (int) (122 * c.loyalty / 100), y + 66, col);
        int ly = y + 70;
        for (Object[] f : StateAi.feelings(ClientState.snapshot, n)) {
            double v = (double) f[1];
            g.drawString(font, String.format("%+.1f a day: %s", v, f[0]), x + 4, ly, v >= 0 ? 0xFF9FBF6A : 0xFFC8553D, false);
            ly += 10;
        }
        ly += 3;
        for (var line : font.split(Component.literal("Now: " + c.doing), 184)) { if (ly > y0() + h() - 64) return; g.drawString(font, line, x, ly, Theme.PAPER, false); ly += 10; }
        ly += 2;
        for (String l : c.log) {
            int i = l.indexOf('|');
            for (var line : font.split(Component.literal("Day " + l.substring(0, Math.max(0, i)) + ": " + l.substring(i + 1)), 184)) {
                if (ly > y0() + h() - 54) return;
                g.drawString(font, line, x, ly, Theme.KHAKI, false);
                ly += 10;
            }
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && state == null && list.clicked(mx, my)) return true;
        if (super.mouseClicked(mx, my, button)) return true;
        if (state != null) return false;
        int i = (int) Math.floor((mx - x0() - 8) / 13), sy = y0() + 18 + 93;
        if (my >= sy && my < sy + 12 && i >= 0 && i < COLOURS.length) { colour = COLOURS[i]; return true; }
        return false;
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    /** a sum of money from nothing to the most there is */
    private static final class Amount extends net.minecraft.client.gui.components.AbstractSliderButton {
        private final String label;
        private final int most;
        private final java.util.function.IntConsumer set;

        Amount(int x, int y, int w, String label, int most, int now, java.util.function.IntConsumer set) {
            super(x, y, w, 16, Component.empty(), most <= 0 ? 0 : now / (double) most);
            this.label = label;
            this.most = most;
            this.set = set;
            updateMessage();
        }

        private int amount() { int v = (int) Math.round(value * most); return v >= most ? most : v / 10 * 10; }

        @Override protected void updateMessage() { setMessage(Component.literal(label + ": " + amount())); }
        @Override protected void applyValue() { set.accept(amount()); }
    }
}
