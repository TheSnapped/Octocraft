package dev.octocraft.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A nation's flag: a field laid out in up to three colours and an emblem on it, kept as a short text
 * ("H3|AE1C28,FFFFFF,21468B|NONE|FFFFFF|MIDDLE|" = layout, colours, emblem, its colour, its place, letters). It is worked
 * out pixel by pixel ({@link #pixel}), so a flag needs no picture file and every client draws the same one.
 * The emblems are drawn here by hand on a 15 x 15 grid.
 */
public record Flag(Layout layout, int a, int b, int c, Emblem emblem, int ink, Place place, String letters) {
    /** the size it is drawn at */
    public static final int W = 60, H = 40;
    public static final int LETTERS_MAX = 4, TEXT_MAX = 80;

    public enum Layout {
        PLAIN("Plain field", 1), H2("Two bands", 2), H3("Three bands", 3), H3_WIDE("Three bands, middle wide", 3), V2("Two pales", 2),
        V3("Three pales", 3), V3_WIDE("Three pales, middle wide", 3), NORDIC("Nordic cross", 3), CROSS("Cross", 3), SALTIRE("Saltire", 3),
        UNION("Cross and saltire", 3), QUARTERS("Quarters", 2), STRIPES("Thirteen stripes, canton", 3), STRIPES9("Nine stripes, canton", 3),
        CANTON("Field and canton", 2), TRIANGLE("Two bands, hoist triangle", 3), TRIANGLE3("Three bands, hoist triangle", 3),
        DIAGONAL("Diagonal", 2), BEND("Diagonal band", 3), BORDER("Border", 2), LOZENGES("Lozenges", 2), RAYS("Rays", 2),
        PALE_BANDS("Hoist pale, two bands", 3), DIAMOND("Diamond", 2);

        public final String title;
        /** how many of the three colours it uses */
        public final int colours;

        Layout(String title, int colours) { this.title = title; this.colours = colours; }
    }

    public enum Place {
        MIDDLE("Middle", 0.5, 0.5, 0.62), LARGE("Large", 0.5, 0.5, 0.86), CANTON("Canton", 0.2, 0.27, 0.42), HOIST("Hoist", 0.17, 0.5, 0.45), FLY("Fly", 0.78, 0.5, 0.5);

        public final String title;
        final double x, y, size;

        Place(String title, double x, double y, double size) { this.title = title; this.x = x; this.y = y; this.size = size; }
    }

    /** '#' the ink; '+' a darker shade of it; '.' nothing */
    public enum Emblem {
        NONE("No emblem"), LETTERS("Letters"),
        STAR("Star", ".......#.......", "......###......", "......###......", ".....#####.....", ".....#####.....", "###############", ".#############.",
                "..###########..", "...#########...", "...#########...", "..###########..", "..#####.#####..", ".####.....####.", ".##.........##.", "..............."),
        STARS("Ring of stars", "......###......", ".......#.......", "..#.........#..", ".###.......###.", "..#.........#..", "...............", "...............",
                "#.............#", "##...........##", "#.............#", "...............", "...#.......#...", "..###..#..###..", "...#..###..#...", ".......#......."),
        CRESCENT("Crescent and star", "....#####......", "..######.......", ".#####.........", ".####......#...", "####.......#...", "####.....#####.", "####......###..",
                "####......#.#..", "####...........", "####...........", ".####..........", ".#####.........", "..######.......", "....#####......", "..............."),
        DISC("Disc", ".....#####.....", "...#########...", "..###########..", ".#############.", ".#############.", "###############", "###############",
                "###############", "###############", "###############", ".#############.", ".#############.", "..###########..", "...#########...", ".....#####....."),
        SUN("Sun", ".......#.......", "..#....#....#..", "...#...#...#...", "....#.....#....", ".....#####.....", "....#######....", "....#######....",
                "####.#####.####", "....#######....", "....#######....", ".....#####.....", "....#.....#....", "...#...#...#...", "..#....#....#..", ".......#......."),
        EAGLE("Eagle", "......###......", ".##...##+...##.", "####..###..####", "#####.###.#####", "###############", "###############", ".####+###+####.",
                "..###+###+###..", "...##+###+##...", "....#######....", ".....#####.....", "....##.#.##....", "...##.###.##...", "..##..###..##..", ".....#.#.#....."),
        TWO_HEADS("Two-headed eagle", "....##...##....", ".##..##.##..##.", "####.##.##.####", "#####.###.#####", "###############", "#####+++++#####", ".####+#+#+####.",
                "..###+++++###..", "...##+#+#+##...", "....##+++##....", ".....#####.....", "....##.#.##....", "...##.###.##...", "..#...###...#..", ".....#.#.#....."),
        LION("Lion", "...###.........", "..#####....##..", ".##+####...#.#.", ".#######....##.", "..##+###...##..", "...######..#...", "####.#####.#...",
                "#..########....", ".##.#######....", ".....######....", "..########.....", ".##..#####.....", ".....##.##.....", "....##...##....", "...###..###...."),
        DRAGON("Dragon", "...........##..", "..........###+.", "...####..##.##.", "..######.###...", ".##+..##..##...", ".##...###.###..", ".###...######..",
                "..####..###....", "....####.......", "......####..##.", ".#......###..##", "##.......##..##", "###.....###.##.", ".####.####.##..", "...######......"),
        CROWN("Crown", "...............", ".......#.......", "......###......", ".......#.......", ".#.....#.....#.", "###...###...###", ".#...#####...#.",
                ".##..#####..##.", ".###.#####.###.", ".#############.", ".#############.", "..#+##+#+##+#..", "..###########..", "..###########..", "..............."),
        ANCHOR("Anchor", "......###......", "......#.#......", "......###......", ".......#.......", "...#########...", ".......#.......", ".......#.......",
                ".......#.......", "#......#......#", "##.....#.....##", "###....#....###", ".##....#....##.", "..###..#..###..", "...#########...", ".....#####....."),
        CROSS("Cross", ".....#####.....", ".....#####.....", ".....#####.....", ".....#####.....", ".....#####.....", "###############", "###############",
                "###############", "###############", "###############", ".....#####.....", ".....#####.....", ".....#####.....", ".....#####.....", ".....#####....."),
        LILY("Fleur-de-lis", ".......#.......", "......###......", ".....#####.....", ".....#####.....", "..#...###...#..", ".####.###.####.", "##.##.###.##.##",
                "##..#.###.#..##", ".#...#####...#.", "...#########...", "......###......", ".....#####.....", "....##.#.##....", "...#...#...#...", "......###......"),
        SHIELD("Shield", ".#############.", ".#+++++#+++++#.", ".#+++++#+++++#.", ".#+++++#+++++#.", ".#+++++#+++++#.", ".#############.", ".#+++++#+++++#.",
                ".#+++++#+++++#.", ".##++++#++++##.", "..#++++#++++#..", "..##+++#+++##..", "...##++#++##...", "....##+#+##....", ".....#####.....", ".......#......."),
        WREATH("Wreath", "....##...##....", "..##.......##..", ".##.##...##.##.", ".#.##.....##.#.", "##.#.......#.##", "#.##.......##.#", "#.#.........#.#",
                "##.##.....##.##", "#.##.......##.#", "##.#.......#.##", ".#.##.....##.#.", ".##.##...##.##.", "..##.#####.##..", "....###.###....", "......#.#......"),
        GEAR("Cog wheel", "......###......", "..#...###...#..", ".####.###.####.", "..###########..", "...#########...", ".#####...#####.", "#####.....#####",
                "#####.....#####", "#####.....#####", ".#####...#####.", "...#########...", "..###########..", ".####.###.####.", "..#...###...#..", "......###......"),
        WHEAT("Sheaf of wheat", "..#...#....#...", ".##..###..##...", ".#.#.###.#.##..", "..##..#..##.#..", "#..##.#.##..##.", "##..#####..##..", ".##..###..##...",
                "..##.###.##....", "...#######.....", "....#####......", "...#+++++#.....", "....#####......", "...#######.....", "..##.###.##....", ".##..###..##..."),
        SWORDS("Crossed swords", "#.............#", "##...........##", ".##.........##.", "..##.......##..", "...##.....##...", "....##...##....", ".....##.##.....",
                "......###......", ".....##.##.....", ".#..##...##..#.", ".####.....####.", "..##.......##..", ".####.....####.", "##..#.....#..##", "#.............#"),
        SHIP("Ship", ".......#.......", "...#...#...#...", "..##..###..##..", ".###.####.###..", ".###.####.###..", "..##..###..##..", "...#...#...#...",
                ".####.###.####.", ".####.###.####.", "...#...#...#...", "#..#...#...#..#", "###############", ".#+#+#+#+#+#+#.", "..###########..", "...#########..."),
        TREE("Tree", ".......#.......", "......###......", ".....#####.....", "....#######....", ".....#####.....", "....#######....", "...#########...",
                "....#######....", "...#########...", "..###########..", "...#########...", "..###########..", ".#############.", "......+++......", "......+++......");

        public final String title;
        final String[] rows;

        Emblem(String title, String... rows) { this.title = title; this.rows = rows; }
    }

    /** letters on a 5 x 7 grid: five columns from the left, a byte each, the lowest bit the top row */
    private static final String GLYPHS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final long[] GLYPH = {
            0x7E1111117EL, 0x7F49494936L, 0x3E41414122L, 0x7F4141221CL, 0x7F49494941L, 0x7F09090901L, 0x3E41495132L, 0x7F0808087FL, 0x00417F4100L,
            0x2040413F01L, 0x7F08142241L, 0x7F40404040L, 0x7F0204027FL, 0x7F0408107FL, 0x3E4141413EL, 0x7F09090906L, 0x3E4151215EL, 0x7F09192946L,
            0x4649494931L, 0x01017F0101L, 0x3F4040403FL, 0x1F2040201FL, 0x7F2018207FL, 0x6314081463L, 0x0304780403L, 0x6151494543L, 0x3E5149453EL,
            0x00427F4000L, 0x4261514946L, 0x2141454B31L, 0x1814127F10L, 0x2745454539L, 0x3C4A494930L, 0x0171090503L, 0x3649494936L, 0x064949291EL};

    // ------------------------------------------------------------------------------------------- drawing

    /** the colour (0xRRGGBB) at x of W, y of H */
    public int pixel(int x, int y) {
        int f = field(x, y);
        if (emblem == Emblem.NONE) return f;
        double s = place.size * H, x0 = place.x * W - s / 2, y0 = place.y * H - s / 2;
        if (layout == Layout.NORDIC && place == Place.MIDDLE) x0 = W * 0.36 - s / 2;                    // on the arms' crossing
        if (emblem == Emblem.LETTERS) {
            if (letters.isEmpty()) return f;
            int n = letters.length() * 6 - 1;
            double wide = place == Place.CANTON || place == Place.HOIST ? 0.36 : 0.92;
            double cell = Math.max(1, Math.floor(Math.min(s * 1.15 / 7, W * wide / n) * 2) / 2);
            double lx = place.x * W - n * cell / 2, ly = place.y * H - cell * 3.5;
            int cx = (int) Math.floor((x + 0.5 - lx) / cell), cy = (int) Math.floor((y + 0.5 - ly) / cell);
            if (cx < 0 || cy < 0 || cy > 6 || cx >= n || cx % 6 == 5) return f;
            int g = GLYPHS.indexOf(letters.charAt(cx / 6));
            return g >= 0 && (GLYPH[g] >> ((4 - cx % 6) * 8 + cy) & 1) == 1 ? ink : f;
        }
        int ex = (int) Math.floor((x + 0.5 - x0) / s * 15), ey = (int) Math.floor((y + 0.5 - y0) / s * 15);
        if (ex < 0 || ey < 0 || ex > 14 || ey > 14) return f;
        char q = emblem.rows[ey].charAt(ex);
        return q == '#' ? ink : q == '+' ? shade(ink) : f;
    }

    private static int shade(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        if (r + g + b < 120) return (r + 70) << 16 | (g + 70) << 8 | b + 70;
        return (int) (r * 0.62) << 16 | (int) (g * 0.62) << 8 | (int) (b * 0.62);
    }

    private int field(int x, int y) {
        double u = (x + 0.5) / W, v = (y + 0.5) / H;
        switch (layout) {
            case H2 -> { return v < 0.5 ? a : b; }
            case H3 -> { return v < 1 / 3.0 ? a : v < 2 / 3.0 ? b : c; }
            case H3_WIDE -> { return v < 0.25 ? a : v < 0.75 ? b : c; }
            case V2 -> { return u < 0.5 ? a : b; }
            case V3 -> { return u < 1 / 3.0 ? a : u < 2 / 3.0 ? b : c; }
            case V3_WIDE -> { return u < 0.25 ? a : u < 0.75 ? b : c; }
            case NORDIC -> {
                double dx = Math.abs(x + 0.5 - W * 0.36), dy = Math.abs(y + 0.5 - H / 2.0), d = Math.min(dx, dy);
                return d < 2.6 ? c : d < 5.2 ? b : a;
            }
            case CROSS -> {
                double d = Math.min(Math.abs(x + 0.5 - W / 2.0), Math.abs(y + 0.5 - H / 2.0));
                return d < 3.6 ? b : d < 5.4 ? c : a;
            }
            case SALTIRE -> {
                double d = diagonal(x, y);
                return d < 3.2 ? b : d < 5.0 ? c : a;
            }
            case UNION -> {
                double d = Math.min(Math.abs(x + 0.5 - W / 2.0), Math.abs(y + 0.5 - H / 2.0)), k = diagonal(x, y);
                return d < 3.6 ? b : d < 6 ? c : k < 1.5 ? b : k < 4.2 ? c : a;
            }
            case QUARTERS -> { return (u < 0.5) == (v < 0.5) ? a : b; }
            case STRIPES, STRIPES9 -> {
                int n = layout == Layout.STRIPES ? 13 : 9, i = Math.min(n - 1, y * n / H);
                if (u < 0.4 && i < (n + 1) / 2) return c;
                return i % 2 == 0 ? a : b;
            }
            case CANTON -> { return u < 0.42 && v < 0.54 ? b : a; }
            case TRIANGLE, TRIANGLE3 -> {
                if (x + 0.5 < (H / 2.0 - Math.abs(y + 0.5 - H / 2.0)) * 1.15) return c;
                return layout == Layout.TRIANGLE ? v < 0.5 ? a : b : v < 1 / 3.0 || v >= 2 / 3.0 ? a : b;
            }
            case DIAGONAL -> { return u + v < 1 ? a : b; }
            case BEND -> {
                double d = u - (1 - v);
                return Math.abs(d) < 0.17 ? b : d < 0 ? a : c;
            }
            case BORDER -> { return x < 5 || y < 5 || x >= W - 5 || y >= H - 5 ? b : a; }
            case LOZENGES -> { return Math.floorMod(Math.floorDiv(x + y, 8) + Math.floorDiv(x - y + 400, 8), 2) == 0 ? a : b; }
            case RAYS -> {
                double t = Math.atan2(y + 0.5 - H / 2.0, x + 0.5 - W / 2.0) / (2 * Math.PI) * 32 + 64.5;
                return (int) Math.floor(t) % 2 == 0 ? b : a;
            }
            case PALE_BANDS -> { return u < 0.34 ? a : v < 0.5 ? b : c; }
            case DIAMOND -> { return Math.abs(u - 0.5) / 0.44 + Math.abs(v - 0.5) / 0.42 < 1 ? b : a; }
            default -> { return a; }
        }
    }

    private static double diagonal(int x, int y) {
        double px = x + 0.5 - W / 2.0, py = y + 0.5 - H / 2.0, l = Math.hypot(W, H);
        return Math.min(Math.abs(px * H - py * W), Math.abs(px * H + py * W)) / l;
    }

    // ------------------------------------------------------------------------------------------- text

    public String text() {
        return String.format(Locale.ROOT, "%s|%06X,%06X,%06X|%s|%06X|%s|%s", layout, a & 0xFFFFFF, b & 0xFFFFFF, c & 0xFFFFFF, emblem, ink & 0xFFFFFF, place, letters);
    }

    /** null for text that is no flag (a client's word is checked with this before it is kept) */
    public static Flag parse(String t) {
        if (t == null || t.isEmpty() || t.length() > TEXT_MAX) return null;
        try {
            String[] p = t.split("\\|", -1), k = p[1].split(",");
            return new Flag(Layout.valueOf(p[0]), hex(k[0]), hex(k[1]), hex(k[2]), Emblem.valueOf(p[2]), hex(p[3]), Place.valueOf(p[4]), letters(p[5]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int hex(String s) { return Integer.parseInt(s, 16) & 0xFFFFFF; }

    /** what of s can stand on a flag */
    public static String letters(String s) {
        StringBuilder b = new StringBuilder();
        for (char q : s.toUpperCase(Locale.ROOT).toCharArray()) if (GLYPHS.indexOf(q) >= 0 && b.length() < LETTERS_MAX) b.append(q);
        return b.toString();
    }

    /** the flag a nation flies: its own, or a plain one in its map colour */
    public static Flag of(Nation n) {
        Flag f = parse(n.flag);
        return f != null ? f : new Flag(Layout.BORDER, n.colour, light(n.colour) ? 0x2A1F16 : 0xEDE3C4, 0, Emblem.NONE, 0xFFFFFF, Place.MIDDLE, "");
    }

    public static boolean light(int c) { return (c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255) > 1300; }

    // ------------------------------------------------------------------------------------------- presets

    public record Preset(String name, String group, Flag flag) {}

    private static Flag f(Layout l, int a, int b, int c) { return new Flag(l, a, b, c, Emblem.NONE, 0xFFFFFF, Place.MIDDLE, ""); }

    private static Flag f(Layout l, int a, int b, int c, Emblem e, int ink, Place p) { return new Flag(l, a, b, c, e, ink, p, ""); }

    private static Flag text(Layout l, int a, int b, int c, String letters, int ink, Place p) { return new Flag(l, a, b, c, Emblem.LETTERS, ink, p, letters); }

    private static List<Preset> presets;

    public static List<Preset> presets() {
        if (presets != null) return presets;
        List<Preset> o = new ArrayList<>();
        final int WHITE = 0xF4F1E6, BLACK = 0x1B1B1B, RED = 0xB5202B, BLUE = 0x1F3C7A, SKY = 0x7FB2DC, GREEN = 0x1E6B3A, GOLD = 0xE8B923;
        String g = "Europe";
        o.add(new Preset("Great Britain", g, f(Layout.UNION, 0x1B2A5C, RED, WHITE)));
        o.add(new Preset("France", g, f(Layout.V3, BLUE, WHITE, RED)));
        o.add(new Preset("Kingdom of France", g, f(Layout.PLAIN, WHITE, WHITE, WHITE, Emblem.LILY, GOLD, Place.LARGE)));
        o.add(new Preset("Prussia", g, f(Layout.H3_WIDE, BLACK, WHITE, BLACK, Emblem.EAGLE, BLACK, Place.MIDDLE)));
        o.add(new Preset("North Germany", g, f(Layout.H3, BLACK, WHITE, RED)));
        o.add(new Preset("German Confederation", g, f(Layout.H3, BLACK, RED, GOLD)));
        o.add(new Preset("Bavaria", g, f(Layout.LOZENGES, WHITE, 0x3F87C6, 0)));
        o.add(new Preset("Austria", g, f(Layout.H3, RED, WHITE, RED, Emblem.SHIELD, RED, Place.HOIST)));
        o.add(new Preset("Habsburg Empire", g, f(Layout.H2, BLACK, GOLD, 0, Emblem.TWO_HEADS, BLACK, Place.MIDDLE)));
        o.add(new Preset("Hungary", g, f(Layout.H3, RED, WHITE, GREEN, Emblem.CROWN, GOLD, Place.MIDDLE)));
        o.add(new Preset("Italy", g, f(Layout.V3, GREEN, WHITE, RED, Emblem.SHIELD, RED, Place.MIDDLE)));
        o.add(new Preset("Papal States", g, f(Layout.V2, GOLD, WHITE, 0, Emblem.CROSS, GOLD, Place.FLY)));
        o.add(new Preset("Spain", g, f(Layout.H3_WIDE, RED, GOLD, RED, Emblem.CROWN, RED, Place.HOIST)));
        o.add(new Preset("Portugal", g, f(Layout.V2, BLUE, WHITE, 0, Emblem.CROWN, GOLD, Place.MIDDLE)));
        o.add(new Preset("Russia", g, f(Layout.H3, WHITE, BLUE, RED)));
        o.add(new Preset("Imperial Russia", g, f(Layout.H3, BLACK, GOLD, WHITE, Emblem.TWO_HEADS, BLACK, Place.MIDDLE)));
        o.add(new Preset("Sweden", g, f(Layout.NORDIC, 0x1F5B99, GOLD, GOLD)));
        o.add(new Preset("Denmark", g, f(Layout.NORDIC, RED, RED, WHITE)));
        o.add(new Preset("Norway", g, f(Layout.NORDIC, RED, WHITE, BLUE)));
        o.add(new Preset("Finland", g, f(Layout.NORDIC, WHITE, WHITE, BLUE)));
        o.add(new Preset("Netherlands", g, f(Layout.H3, RED, WHITE, BLUE)));
        o.add(new Preset("Belgium", g, f(Layout.V3, BLACK, GOLD, RED)));
        o.add(new Preset("Switzerland", g, f(Layout.PLAIN, RED, RED, RED, Emblem.CROSS, WHITE, Place.MIDDLE)));
        o.add(new Preset("Greece", g, f(Layout.STRIPES9, 0x2E62A8, WHITE, 0x2E62A8, Emblem.CROSS, WHITE, Place.CANTON)));
        o.add(new Preset("Scotland", g, f(Layout.SALTIRE, BLUE, WHITE, WHITE)));
        o.add(new Preset("England", g, f(Layout.CROSS, WHITE, RED, RED)));
        o.add(new Preset("Ireland", g, f(Layout.PLAIN, GREEN, GREEN, GREEN, Emblem.SUN, GOLD, Place.MIDDLE)));
        o.add(new Preset("Poland", g, f(Layout.H2, WHITE, RED, 0, Emblem.EAGLE, WHITE, Place.MIDDLE)));
        g = "The Americas";
        o.add(new Preset("United States", g, f(Layout.STRIPES, RED, WHITE, 0x22305F, Emblem.STARS, WHITE, Place.CANTON)));
        o.add(new Preset("Texas", g, f(Layout.PALE_BANDS, BLUE, WHITE, RED, Emblem.STAR, WHITE, Place.HOIST)));
        o.add(new Preset("California", g, f(Layout.H3_WIDE, WHITE, WHITE, RED, Emblem.STAR, RED, Place.CANTON)));
        o.add(new Preset("Mexico", g, f(Layout.V3, GREEN, WHITE, RED, Emblem.EAGLE, 0x6B4423, Place.MIDDLE)));
        o.add(new Preset("Brazil", g, f(Layout.DIAMOND, GREEN, GOLD, 0, Emblem.DISC, BLUE, Place.MIDDLE)));
        o.add(new Preset("Argentina", g, f(Layout.H3, SKY, WHITE, SKY, Emblem.SUN, GOLD, Place.MIDDLE)));
        o.add(new Preset("Chile", g, f(Layout.CANTON, RED, BLUE, 0, Emblem.STAR, WHITE, Place.CANTON)));
        o.add(new Preset("Peru", g, f(Layout.V3, RED, WHITE, RED, Emblem.WREATH, GREEN, Place.MIDDLE)));
        o.add(new Preset("Colombia", g, f(Layout.H3, GOLD, BLUE, RED)));
        o.add(new Preset("Haiti", g, f(Layout.H2, BLUE, RED, 0, Emblem.TREE, GREEN, Place.MIDDLE)));
        g = "Asia and Africa";
        o.add(new Preset("Japan", g, f(Layout.PLAIN, WHITE, WHITE, WHITE, Emblem.DISC, RED, Place.MIDDLE)));
        o.add(new Preset("Rising sun", g, f(Layout.RAYS, WHITE, RED, 0, Emblem.DISC, RED, Place.MIDDLE)));
        o.add(new Preset("Great Qing", g, f(Layout.PLAIN, GOLD, GOLD, GOLD, Emblem.DRAGON, 0x1F4F9A, Place.LARGE)));
        o.add(new Preset("Joseon", g, f(Layout.BORDER, WHITE, BLUE, 0, Emblem.DISC, RED, Place.MIDDLE)));
        o.add(new Preset("Siam", g, f(Layout.PLAIN, RED, RED, RED, Emblem.LION, WHITE, Place.LARGE)));
        o.add(new Preset("Ottoman Empire", g, f(Layout.PLAIN, RED, RED, RED, Emblem.CRESCENT, WHITE, Place.MIDDLE)));
        o.add(new Preset("Egypt", g, f(Layout.PLAIN, GREEN, GREEN, GREEN, Emblem.CRESCENT, WHITE, Place.LARGE)));
        o.add(new Preset("Persia", g, f(Layout.H3_WIDE, GREEN, WHITE, RED, Emblem.LION, GOLD, Place.MIDDLE)));
        o.add(new Preset("Ethiopia", g, f(Layout.H3, GREEN, GOLD, RED, Emblem.LION, 0x6B4423, Place.MIDDLE)));
        o.add(new Preset("Liberia", g, f(Layout.STRIPES9, RED, WHITE, BLUE, Emblem.STAR, WHITE, Place.CANTON)));
        o.add(new Preset("Hawaii", g, f(Layout.STRIPES9, WHITE, RED, BLUE, Emblem.CROSS, RED, Place.CANTON)));
        g = "Companies";
        o.add(new Preset("Dutch East India Company", g, text(Layout.H3, RED, WHITE, BLUE, "VOC", BLACK, Place.MIDDLE)));
        o.add(new Preset("British East India Company", g, f(Layout.STRIPES, WHITE, RED, 0x1B2A5C, Emblem.CROSS, RED, Place.CANTON)));
        o.add(new Preset("Hudson's Bay Company", g, text(Layout.CANTON, RED, 0x1B2A5C, 0, "HBC", WHITE, Place.FLY)));
        o.add(new Preset("French East India Company", g, f(Layout.PLAIN, WHITE, WHITE, WHITE, Emblem.ANCHOR, BLUE, Place.LARGE)));
        o.add(new Preset("Russian-American Company", g, f(Layout.H3, WHITE, BLUE, RED, Emblem.TWO_HEADS, BLACK, Place.CANTON)));
        o.add(new Preset("Trading company", g, f(Layout.CROSS, BLUE, WHITE, GOLD, Emblem.SHIP, GOLD, Place.CANTON)));
        g = "Your own";
        o.add(new Preset("Republic", g, f(Layout.V3, GREEN, WHITE, 0xD9822B, Emblem.STAR, GOLD, Place.MIDDLE)));
        o.add(new Preset("Free city", g, f(Layout.H2, WHITE, RED, 0, Emblem.ANCHOR, BLACK, Place.MIDDLE)));
        o.add(new Preset("Kingdom", g, f(Layout.BORDER, 0x4A1E5C, GOLD, 0, Emblem.CROWN, GOLD, Place.LARGE)));
        o.add(new Preset("Farmers' union", g, f(Layout.H2, GREEN, GOLD, 0, Emblem.WHEAT, WHITE, Place.MIDDLE)));
        o.add(new Preset("Workshops", g, f(Layout.DIAGONAL, 0x6E2C00, BLACK, 0, Emblem.GEAR, 0xC9CCD0, Place.LARGE)));
        o.add(new Preset("Order of the Sword", g, f(Layout.QUARTERS, WHITE, BLACK, 0, Emblem.SWORDS, RED, Place.LARGE)));
        o.add(new Preset("Southern star", g, f(Layout.TRIANGLE3, SKY, WHITE, BLUE, Emblem.STAR, GOLD, Place.HOIST)));
        o.add(new Preset("Forest land", g, f(Layout.BEND, GREEN, WHITE, 0x0F3D22, Emblem.TREE, GREEN, Place.MIDDLE)));
        presets = List.copyOf(o);
        return presets;
    }
}
