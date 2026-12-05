package de.skyprofit;

import de.skyprofit.core.Activity;
import de.skyprofit.core.Config;
import de.skyprofit.core.Fmt;
import de.skyprofit.core.Session;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class MainScreen extends Screen {
    private static final int SIDE = 164, CARD = 30, ROW = 18, FOOT = 28, HEAD = 34;
    private static final String[] SORTS = {"Value", "Amount", "Price", "Name"};
    private static Activity selected;      // null = history
    private static boolean historyTab;
    private static int sort;
    private static String search = "";

    private final Config c = SkyProfitMod.config;
    private final Map<Object, Float> anim = new HashMap<>();
    private int px, py, pw, ph, mouseX, mouseY;
    private double scroll;
    private long lastFrame, opened, armedUntil;
    private float frame;
    private String armed;
    private Session viewing;            // unused, kept so the history tab code stays simple
    private EditBox searchBox;
    /** Expanded session cards (by identity); the live session starts expanded. */
    private static final Set<Session> expanded = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private static final Set<Session> collapsedLive = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private record Card(Session s, int top, int height, boolean live) {}
    private List<Card> cards = new ArrayList<>();
    private int contentHeight;
    private Session jumpTo;

    public MainScreen() {
        super(Component.literal("SkyProfit"));
        if (selected == null && !historyTab) selected = SkyProfitMod.watcher.activity;
    }

    // ---- layout ----
    private int mainX() { return px + SIDE + 10; }
    private int mainR() { return px + pw - 12; }
    private int toolY() { return py + 64; }
    private int listTop() { return toolY() + 22; }
    private int listBottom() { return py + ph - FOOT; }
    private int footY() { return py + ph - 22; }
    private int sideButtonsY() { return py + 32 + (Activity.values().length + 1) * (CARD + 2) + 8; }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 680);
        ph = height - 12;
        px = (width - pw) / 2;
        py = 6;
        if (opened == 0) opened = System.currentTimeMillis();
        searchBox = new EditBox(font, mainX() + 4, toolY() + 4, 120, 12, Component.literal("Search"));
        searchBox.setBordered(false);
        searchBox.setHint(Component.literal("Search items..."));
        searchBox.setValue(search);
        searchBox.setResponder(s -> { search = s; scroll = 0; });
        addRenderableWidget(searchBox);
    }

    private float ease(Object key, boolean on) {
        float v = anim.getOrDefault(key, 0f);
        v += ((on ? 1 : 0) - v) * Math.min(1, frame * 15);
        anim.put(key, v);
        return v;
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean active, boolean danger, String key) {
        boolean confirm = key.equals(armed) && System.currentTimeMillis() < armedUntil;
        Ui.button(g, font, x, y, w, confirm ? "§lSure?" : label, active, ease("b" + key, Ui.in(mouseX, mouseY, x, y, w, 16)), danger || confirm);
    }

    private Session shown() {
        if (viewing != null) return viewing;
        return SkyProfitMod.current(selected != null ? selected : SkyProfitMod.watcher.activity);
    }

    private boolean itemsView() { return !historyTab; }

    private Activity cat() { return selected != null ? selected : SkyProfitMod.watcher.activity; }

    private boolean isOpen(Session s, boolean live) {
        return live ? !collapsedLive.contains(s) : expanded.contains(s);
    }

    private void toggle(Session s, boolean live) {
        if (live) { if (!collapsedLive.remove(s)) collapsedLive.add(s); }
        else if (!expanded.remove(s)) expanded.add(s);
    }

    // ---------------------------------------------------------------- drawing
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        long now = System.currentTimeMillis();
        frame = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        searchBox.visible = itemsView();
        g.fill(0, 0, width, height, Ui.alpha(0xB0000000, Math.min(1, (now - opened) / 200f)));
        Ui.panel(g, px, py, pw, ph);

        sidebar(g, now);
        String hover;
        if (itemsView()) {
            header(g);
            hover = sessions(g, now);
        } else {
            hover = history(g);
        }
        footer(g);
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (hover != null) tooltip(g, hover);
    }

    private void sidebar(GuiGraphicsExtractor g, long now) {
        g.fill(px + 1, py + 1, px + SIDE + 2, listBottom(), 0x40000000);
        g.fill(px + SIDE + 2, py + 1, px + SIDE + 3, listBottom(), Ui.BORDER);
        g.fakeItem(Market.vanilla("gold_block"), px + 8, py + 8);
        g.text(font, "§l✦ SKYPROFIT", px + 28, py + 9, Ui.GOLD, true);
        String mode = c.lockedActivity.isEmpty() ? "§7auto-detect" : "§e⚑ locked";
        g.text(font, mode, px + 28, py + 19, Ui.TEXT, false);

        int y = py + 32;
        Activity live = SkyProfitMod.watcher.activity;
        for (Activity a : Activity.values()) {
            Session s = SkyProfitMod.current(a);
            boolean active = !historyTab && viewing == null && selected == a;
            boolean hover = Ui.in(mouseX, mouseY, px + 4, y, SIDE - 4, CARD);
            float h = ease("cat" + a, hover || active);
            if (active) Ui.hgrad(g, px + 4, y, px + SIDE, y + CARD, Ui.alpha(a.color, 0.4f), Ui.alpha(a.color, 0f));
            else if (h > 0.01) g.fill(px + 4, y, px + SIDE, y + CARD, Ui.alpha(0x28FFFFFF, h));
            g.fill(px + 4, y, px + 6, y + CARD, active ? a.color : Ui.alpha(a.color, 0.35f));
            int x = px + 10 + (int) (2 * h);
            g.fakeItem(Market.vanilla(a.icon), x, y + 7);
            g.text(font, "§l" + a.label, x + 20, y + 5, active ? a.color : Ui.TEXT, true);
            if (a == live) {
                float pulse = 0.5f + 0.5f * (float) Math.sin(now / 250.0);
                g.fill(x + 24 + font.width("§l" + a.label), y + 7, x + 28 + font.width("§l" + a.label), y + 11, Ui.alpha(Ui.GREEN, 0.4f + 0.6f * pulse));
            }
            double[] d = SkyProfitMod.display(s);
            String line = s.empty() ? "§8no data" : "§a" + Fmt.coins(d[0]) + " §8· §b" + Fmt.coins(d[1]) + "/h";
            g.text(font, line, x + 20, y + 17, Ui.TEXT, false);
            y += CARD + 2;
        }
        // history entry
        boolean hActive = historyTab;
        boolean hHover = Ui.in(mouseX, mouseY, px + 4, y, SIDE - 4, CARD);
        float hh = ease("hist", hHover || hActive);
        if (hActive) Ui.hgrad(g, px + 4, y, px + SIDE, y + CARD, 0x60FFC832, 0x00FFC832);
        else if (hh > 0.01) g.fill(px + 4, y, px + SIDE, y + CARD, Ui.alpha(0x28FFFFFF, hh));
        g.fill(px + 4, y, px + 6, y + CARD, hActive ? Ui.GOLD : Ui.alpha(Ui.GOLD, 0.35f));
        g.fakeItem(Market.vanilla("clock"), px + 10, y + 7);
        g.text(font, "§lHistory", px + 30, y + 5, hActive ? Ui.GOLD : Ui.TEXT, true);
        g.text(font, "§8" + c.history.size() + " saved sessions", px + 30, y + 17, Ui.TEXT, false);

        int by = sideButtonsY(), bw = SIDE - 12;
        Activity target = selected != null ? selected : live;
        button(g, px + 6, by, bw, SkyProfitMod.watcher.paused ? "▶ Resume" : "❚❚ Pause", SkyProfitMod.watcher.paused, false, "pause");
        boolean locked = !c.lockedActivity.isEmpty();
        button(g, px + 6, by + 19, bw, locked ? "⚑ Unlock (auto)" : "⚑ Lock to " + target.label, locked, false, "lock");
        button(g, px + 6, by + 38, bw, "✚ New " + target.label + " session", false, true, "new");
    }

    private void header(GuiGraphicsExtractor g) {
        Session s = shown();
        Activity a = s.act();
        double[] shownNow = SkyProfitMod.display(s);
        double profit = shownNow[0];
        int x = mainX();
        String title = (viewing != null ? "§7History · " : "") + "§l" + a.symbol + " " + (viewing != null ? s.name : a.label + " Tracker");
        g.text(font, title, x, py + 9, a.color, true);
        String sub = s.empty() ? "Waiting for loot…" : s.name + " · started " + new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(s.started));
        if (!Market.ready()) sub += " · §eloading prices…";
        g.text(font, sub, x, py + 20, Ui.MUTED, false);

        String[][] cards = {
                {"PROFIT", Fmt.coins(profit), profit < 0 ? "§c" : "§a"},
                {"PER HOUR", Fmt.coins(shownNow[1]), "§b"},
                {"TIME", Fmt.time(s.activeMs), "§f"}};
        int cw = 86, cx = mainR() - cards.length * (cw + 6) + 6;
        for (String[] card : cards) {
            g.fillGradient(cx, py + 6, cx + cw, py + 36, 0x60000000, 0x30000000);
            g.outline(cx, py + 6, cw, 30, Ui.BORDER);
            g.text(font, card[0], cx + 6, py + 9, Ui.DIM, false);
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(cx + 6, py + 21);
            pose.scale(1.3f, 1.3f);
            g.text(font, card[2] + card[1], 0, 0, Ui.TEXT, true);
            pose.popMatrix();
            cx += cw + 6;
        }
        Ui.graph(g, x, py + 42, mainR() - x, 16, s.curve, profit < 0 ? Ui.RED : a.color);
        if (viewing == null) {
            long left = Math.max(0, (SkyProfitMod.REFRESH - (System.currentTimeMillis() - (long) shownNow[2])) / 1000);
            String r = "↻ " + left + "s";
            g.text(font, r, mainR() - 2 - font.width(r) - 230 - 18, py + 20, Ui.DIM, false);
        }
    }

    /** The most telling rate per activity, for collapsed cards. */
    private static String[] keyRate(Session s) {
        double h = s.activeMs / 3_600_000.0;
        if (h < 0.01) return null;
        return switch (s.act()) {
            case SLAYER -> new String[] {"Bosses/h", String.format(Locale.US, "%.1f", s.stat("Bosses") / h)};
            case FISHING -> new String[] {"Creatures/h", Fmt.count(Math.round(s.stat("Catches") / h))};
            case FORAGING -> new String[] {"Trees/h", Fmt.count(Math.round(s.stat("Trees") / h))};
            case MINING -> new String[] {"Blocks/h", Fmt.count(Math.round(s.stat("Blocks") / h))};
            case FARMING -> new String[] {"Crops/s", String.format(Locale.US, "%.1f", s.stat("Crops") / (s.activeMs / 1000.0))};
            default -> null;
        };
    }

    private List<Map.Entry<String, Double>> rows(Session s) {
        List<Map.Entry<String, Double>> out = new ArrayList<>();
        String q = search.toLowerCase(Locale.ROOT);
        if (s.coins > 0 && "coins".contains(q)) out.add(Map.entry("COINS", s.coins));
        for (String id : s.items.keySet()) {
            if (!Market.name(id).toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(Map.entry(id, SkyProfitMod.value(s, id)));
        }
        Comparator<Map.Entry<String, Double>> cmp = switch (sort) {
            case 1 -> Comparator.comparingLong(e -> -s.items.getOrDefault(e.getKey(), 0L));
            case 2 -> Comparator.comparingDouble(e -> e.getKey().equals("COINS") ? 0 : -Market.price(e.getKey()));
            case 3 -> Comparator.comparing(e -> e.getKey().equals("COINS") ? "" : Market.name(e.getKey()));
            default -> Comparator.comparingDouble(e -> -e.getValue());
        };
        out.sort(cmp);
        return out;
    }

    private int tilesHeight(Session s) { return Hud.stats(s).isEmpty() ? 0 : 30; }

    private int creaturesHeight(Session s) {
        return s.act() == Activity.FISHING && !s.creatures.isEmpty() ? 14 + Math.min(5, s.creatures.size()) * 10 : 0;
    }

    private int bodyHeight(Session s) {
        int rows = Math.max(1, rows(s).size());
        return 6 + tilesHeight(s) + creaturesHeight(s) + 26 + 12 + rows * ROW + 4;
    }

    private void layout() {
        cards = new ArrayList<>();
        Activity a = cat();
        int y = 0;
        List<Session> list = new ArrayList<>();
        Session live = SkyProfitMod.current(a);
        list.add(live);
        for (Session h : c.history) if (h.act() == a) list.add(h);
        for (Session s : list) {
            boolean isLive = s == live;
            int h = HEAD + (isOpen(s, isLive) ? bodyHeight(s) : 0);
            cards.add(new Card(s, y, h, isLive));
            if (s == jumpTo) scroll = y;
            y += h + 6;
        }
        jumpTo = null;
        contentHeight = y;
    }

    private String sessions(GuiGraphicsExtractor g, long now) {
        int lx = mainX(), lr = mainR(), top = listTop(), bot = listBottom(), ty = toolY();
        // toolbar
        g.fill(lx, ty, lx + 130, ty + 16, 0xFF101018);
        g.outline(lx, ty, 130, 16, Ui.BORDER);
        int bx = lr;
        for (int i = SORTS.length - 1; i >= 0; i--) {
            int w = font.width(SORTS[i]) + 12;
            bx -= w + 2;
            button(g, bx, ty, w, SORTS[i], sort == i, false, "sort" + i);
        }
        g.text(font, "Sort", bx - 26, ty + 4, Ui.DIM, false);
        button(g, lx + 136, ty, 82, "▼ Expand all", false, false, "expand");
        button(g, lx + 222, ty, 82, "▲ Collapse all", false, false, "collapse");

        layout();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentHeight - (bot - top))));
        String hovered = null;
        g.enableScissor(lx, top, lr, bot);
        for (Card card : cards) {
            int y = top + card.top() - (int) scroll;
            if (y + card.height() < top || y > bot) continue;
            String h = card(g, card, lx, lr, y, top, bot, now);
            if (h != null) hovered = h;
        }
        g.disableScissor();
        g.fillGradient(lx, top, lr, top + 6, 0xA0101016, 0x00101016);
        g.fillGradient(lx, bot - 6, lr, bot, 0x00101016, 0xA0101016);
        return hovered;
    }

    private String card(GuiGraphicsExtractor g, Card card, int lx, int lr, int y, int top, int bot, long now) {
        Session s = card.s();
        Activity a = s.act();
        boolean open = isOpen(s, card.live());
        boolean headOver = Ui.in(mouseX, mouseY, lx, Math.max(y, top), lr - lx, HEAD) && mouseY < bot && mouseY >= top;
        float h = ease(s, headOver);
        String hovered = null;

        // card background
        g.fillGradient(lx, y, lr, y + card.height(), 0x50000000, 0x28000000);
        g.outline(lx, y, lr - lx, card.height(), Ui.lerp(Ui.alpha(a.color, card.live() ? 0.7f : 0.3f), a.color, h));
        Ui.hgrad(g, lx, y, lr, y + HEAD, Ui.alpha(a.color, 0.18f + 0.15f * h), Ui.alpha(a.color, 0.02f));
        g.fill(lx, y, lx + 3, y + card.height(), a.color);

        // header line
        g.text(font, open ? "▼" : "▶", lx + 8, y + 13, Ui.lerp(Ui.MUTED, Ui.TEXT, h), false);
        g.fakeItem(Market.vanilla(a.icon), lx + 18, y + 9);
        String title = card.live() ? "§lCurrent session" : "§l" + s.name;
        g.text(font, title, lx + 38, y + 6, card.live() ? a.color : Ui.TEXT, true);
        if (card.live()) {
            String badge = switch (SkyProfitMod.watcher.activity == a ? SkyProfitMod.watcher.status : Watcher.Status.PAUSED) {
                case RUNNING -> "§a● LIVE";
                case AFK -> "§6☾ AFK";
                case WAITING -> "§7waiting";
                default -> "§7idle";
            };
            g.text(font, badge, lx + 44 + font.width(title), y + 6, Ui.TEXT, true);
        }
        String when = s.started == 0 ? "no data yet" : new SimpleDateFormat("dd.MM. HH:mm", Locale.ROOT).format(new Date(s.started))
                + " · " + Fmt.time(s.activeMs);
        g.text(font, (card.live() ? "" : s.name.equals(a.label) ? "" : "") + when, lx + 38, y + 18, Ui.DIM, false);

        // key numbers (always visible)
        double[] d = card.live() ? SkyProfitMod.display(s) : new double[] {SkyProfitMod.profit(s), s.perHour(SkyProfitMod.profit(s))};
        List<String[]> keys = new ArrayList<>();
        keys.add(new String[] {"PROFIT", (d[0] < 0 ? "§c" : "§a") + Fmt.coins(d[0])});
        keys.add(new String[] {"PER HOUR", "§b" + Fmt.coins(d[1])});
        String[] rate = keyRate(s);
        if (rate != null) keys.add(new String[] {rate[0].toUpperCase(Locale.ROOT), "§f" + rate[1]});
        int kx = lr - 10;
        for (int i = keys.size() - 1; i >= 0; i--) {
            String v = "§l" + keys.get(i)[1];
            int w = Math.max(font.width(v), font.width(keys.get(i)[0])) + 4;
            kx -= w;
            g.text(font, keys.get(i)[0], kx + w - 4 - font.width(keys.get(i)[0]), y + 6, Ui.DIM, false);
            g.text(font, v, kx + w - 4 - font.width(v), y + 18, Ui.TEXT, true);
            kx -= 12;
        }
        if (headOver) hovered = card.live() ? null : "C" + c.history.indexOf(s);
        if (!open) return hovered;

        // ---- expanded body
        int by = y + HEAD + 6;
        List<String[]> st = Hud.stats(s);
        if (!st.isEmpty()) {
            int cols = Math.min(4, st.size()), tw = (lr - lx - 16 - (cols - 1) * 4) / cols;
            for (int i = 0; i < Math.min(st.size(), 4); i++) {
                int tx = lx + 8 + i * (tw + 4);
                g.fill(tx, by, tx + tw, by + 24, 0x40000000);
                g.text(font, st.get(i)[0].toUpperCase(Locale.ROOT), tx + 5, by + 3, Ui.DIM, false);
                g.text(font, "§l" + st.get(i)[1], tx + 5, by + 13, st.get(i)[1].startsWith("-") ? Ui.RED : Ui.TEXT, true);
            }
            by += 30;
        }
        if (creaturesHeight(s) > 0) {
            int cx = lx + 8, cw = lr - lx - 16;
            g.text(font, "§lTOP SEA CREATURES", cx, by, Ui.DIM, false);
            List<Map.Entry<String, Long>> topC = Hud.topCreatures(s, 5);
            long max = topC.get(0).getValue(), total = Math.max(1, s.stat("Catches"));
            int[] medal = {0xFFFFD700, 0xFFC0C0C0, 0xFFCD7F32, a.color, a.color};
            for (int i = 0; i < topC.size(); i++) {
                int ry = by + 11 + i * 10;
                var e = topC.get(i);
                Ui.hgrad(g, cx, ry, cx + (int) (cw * (double) e.getValue() / max), ry + 9, Ui.alpha(medal[i], 0.45f), Ui.alpha(medal[i], 0.05f));
                g.text(font, (i + 1) + ". " + e.getKey(), cx + 2, ry + 1, medal[i], true);
                String n = e.getValue() + " §8(" + Math.round(100.0 * e.getValue() / total) + "%)";
                g.text(font, n, cx + cw - 2 - font.width(n), ry + 1, Ui.TEXT, true);
            }
            by += creaturesHeight(s);
        }
        Ui.graph(g, lx + 8, by, lr - lx - 16, 20, s.curve, d[0] < 0 ? Ui.RED : a.color);
        by += 26;

        // items
        int ix = lx + 8, ir = lr - 8;
        int[] colX = {ir - 170, ir - 100, ir - 6};
        g.text(font, "ITEM", ix + 24, by, Ui.DIM, false);
        String[] cols = {"AMOUNT", "EACH", "TOTAL"};
        for (int i = 0; i < 3; i++) g.text(font, cols[i], colX[i] - font.width(cols[i]), by, Ui.DIM, false);
        by += 12;
        List<Map.Entry<String, Double>> rows = rows(s);
        if (rows.isEmpty()) {
            g.text(font, s.empty() ? "Start grinding: loot, sacks and coins show up here" : "Nothing matches your search", ix + 4, by + 5, Ui.MUTED, false);
            return hovered;
        }
        double total = Math.max(1, SkyProfitMod.profit(s) + (c.subtractCosts ? s.costs : 0));
        for (int i = 0; i < rows.size(); i++) {
            int ry = by + i * ROW;
            if (ry + ROW < top || ry > bot) continue;
            String id = rows.get(i).getKey();
            double v = rows.get(i).getValue();
            boolean coins = id.equals("COINS"), hidden = c.hidden.contains(id);
            boolean over = Ui.in(mouseX, mouseY, ix, ry, ir - ix, ROW) && mouseY >= top && mouseY < bot;
            float rh = ease(s.toString() + id, over);
            if (over) hovered = "I" + System.identityHashCode(s) + ":" + id;
            if (i % 2 == 1) g.fill(ix, ry, ir, ry + ROW, 0x10FFFFFF);
            int share = (int) ((ir - ix) * Math.max(0, Math.min(1, v / total)));
            if (!hidden) Ui.hgrad(g, ix, ry + 1, ix + share, ry + ROW - 1, 0x2855FF77, 0x0855FF77);
            if (card.live() && SkyProfitMod.watcher.recent.containsKey(id))
                g.fill(ix, ry + 1, ir, ry + ROW - 1, Ui.alpha(0x6055FF55, 0.5f + 0.5f * (float) Math.sin(now / 120.0)));
            if (rh > 0.01) g.fill(ix, ry + 1, ir, ry + ROW - 1, Ui.alpha(0x30FFFFFF, rh));
            g.fill(ix, ry + 3, ix + 2, ry + ROW - 3, coins ? Ui.GOLD : Market.tierColor(id));
            g.fakeItem(coins ? Market.vanilla("gold_nugget") : Market.icon(id), ix + 5, ry + 1);
            String name = coins ? "Coins (purse)" : Market.name(id);
            name = font.plainSubstrByWidth(name, colX[0] - 60 - (ix + 24));
            g.text(font, (hidden ? "§m" : "") + name, ix + 24 + (int) (2 * rh), ry + 5, hidden ? Ui.DIM : coins ? Ui.GOLD : Market.tierColor(id), true);
            String amount = coins ? "" : Fmt.count(s.items.getOrDefault(id, 0L));
            String each = coins ? "" : Fmt.coins(Market.price(id));
            String tot = "§l" + Fmt.coins(v);
            g.text(font, amount, colX[0] - font.width(amount), ry + 5, Ui.TEXT, false);
            g.text(font, each, colX[1] - font.width(each), ry + 5, Ui.MUTED, false);
            g.text(font, tot, colX[2] - font.width(tot), ry + 5, hidden ? Ui.DIM : Ui.GREEN, true);
        }
        return hovered;
    }

    private int historyTop() { return py + 30; }

    private String history(GuiGraphicsExtractor g) {
        int lx = mainX(), lr = mainR(), top = historyTop(), bot = listBottom();
        g.text(font, "§l⌚ SESSION HISTORY", lx, py + 10, Ui.GOLD, true);
        double sum = 0;
        long ms = 0;
        for (Session s : c.history) { sum += SkyProfitMod.profit(s); ms += s.activeMs; }
        String tot = "§7Total §a" + Fmt.coins(sum) + " §7in §f" + Fmt.time(ms);
        g.text(font, tot, lr - font.width(tot), py + 10, Ui.TEXT, false);
        if (c.history.isEmpty()) {
            String t = "Finished sessions appear here (✚ New session saves the current one)";
            g.text(font, t, lx + (lr - lx - font.width(t)) / 2, top + 40, Ui.MUTED, true);
            return null;
        }
        int rh = 32;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, c.history.size() * rh - (bot - top))));
        SimpleDateFormat df = new SimpleDateFormat("dd.MM. HH:mm", Locale.ROOT);
        double best = 1;
        for (Session s : c.history) best = Math.max(best, s.perHour(SkyProfitMod.profit(s)));
        String hovered = null;
        g.enableScissor(lx, top, lr, bot);
        for (int i = 0; i < c.history.size(); i++) {
            Session s = c.history.get(i);
            Activity a = s.act();
            int y = top + i * rh - (int) scroll;
            if (y + rh < top || y > bot) continue;
            boolean over = Ui.in(mouseX, mouseY, lx, Math.max(y, top), lr - lx, rh - 2) && mouseY < bot;
            float h = ease(s, over);
            if (over) hovered = "H" + i;
            double p = SkyProfitMod.profit(s), ph2 = s.perHour(p);
            Ui.hgrad(g, lx, y, lr, y + rh - 2, Ui.alpha(a.color, 0.15f + 0.2f * h), 0x10000000);
            g.outline(lx, y, lr - lx, rh - 2, Ui.lerp(Ui.BORDER, a.color, h));
            g.fill(lx, y, lx + 2, y + rh - 2, a.color);
            g.fakeItem(Market.vanilla(a.icon), lx + 7, y + 7);
            g.text(font, "§l" + s.name, lx + 28, y + 5, a.color, true);
            g.text(font, a.label + " · " + df.format(new Date(s.started)) + " · " + Fmt.time(s.activeMs), lx + 28, y + 17, Ui.DIM, false);
            String m = Hud.stats(s).isEmpty() ? "" : Hud.stats(s).get(0)[0] + " " + Hud.stats(s).get(0)[1];
            g.text(font, m, lr - 230 - font.width(m), y + 11, Ui.MUTED, false);
            String pa = Fmt.coins(p), pb = Fmt.coins(ph2) + "/h";
            g.text(font, "§l" + pa, lr - 120 - font.width("§l" + pa), y + 5, p < 0 ? Ui.RED : Ui.GREEN, true);
            g.text(font, pb, lr - 8 - font.width(pb), y + 5, Ui.AQUA, true);
            Ui.bar(g, lr - 110, y + 18, 102, 3, ph2 / best, Ui.alpha(a.color, 0.5f), a.color);
        }
        g.disableScissor();
        return hovered;
    }

    private void footer(GuiGraphicsExtractor g) {
        g.fill(px + 1, py + ph - FOOT, px + pw - 1, py + ph - FOOT + 1, Ui.BORDER);
        g.fill(px + 1, py + ph - FOOT + 1, px + pw - 1, py + ph - 1, 0x30000000);
        int y = footY();
        button(g, px + 10, y, 74, "⇱ Move HUD", false, false, "move");
        button(g, px + 88, y, 70, "⚙ Settings", false, false, "cfg");
        String help = itemsView() ? "Right-click an item to hide it from the profit" : "Click a session to open it · right-click to delete";
        g.text(font, font.plainSubstrByWidth(help, pw - 180), px + pw - 10 - Math.min(font.width(help), pw - 180), y + 4, Ui.DIM, false);
    }

    private void tooltip(GuiGraphicsExtractor g, String key) {
        List<String> t = new ArrayList<>();
        int col;
        if (key.startsWith("H")) {
            Session s = c.history.get(Integer.parseInt(key.substring(1)));
            col = s.act().color;
            t.add("§l" + s.act().symbol + " " + s.name);
            t.add("§7" + SkyProfitMod.summary(s));
            for (String[] st : Hud.stats(s)) t.add("§7" + st[0] + ": §f" + st[1]);
            t.add("");
            s.finalValues.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(8)
                    .forEach(e -> t.add("§8" + Fmt.count(s.items.getOrDefault(e.getKey(), 0L)) + "x §f" + Market.name(e.getKey())
                            + " §7" + Fmt.coins(e.getValue())));
            if (s.coins > 0) t.add("§6Coins §7" + Fmt.coins(s.coins));
        } else if (key.startsWith("C")) {
            int idx = Integer.parseInt(key.substring(1));
            if (idx < 0) return;
            Session s = c.history.get(idx);
            col = s.act().color;
            t.add("§l" + s.name);
            t.add("§7" + SkyProfitMod.summary(s));
            t.add("");
            t.add("§eClick: expand · Right-click: delete");
        } else if (key.startsWith("I") && key.endsWith(":COINS")) {
            col = Ui.GOLD;
            t.add("§lCoins");
            t.add("§7Gained in your purse while grinding.");
            t.add("§8Trades, bank and menus are ignored.");
        } else {
            Session s = sessionOf(key);
            key = key.substring(key.indexOf(':') + 1);
            col = Market.tierColor(key);
            long n = s.items.getOrDefault(key, 0L);
            t.add("§l" + Market.name(key));
            t.add("§8" + key);
            t.add("");
            t.add("§7Amount: §f" + Fmt.count(n));
            t.add("§7Price each: §f" + Fmt.coins(Market.price(key)) + (Market.onBazaar(key) ? " §8(Bazaar)" : " §8(BIN / NPC)"));
            if (Market.npc(key) > 0) t.add("§7NPC price: §f" + Fmt.coins(Market.npc(key)));
            t.add("§7Total: §a" + Fmt.coins(SkyProfitMod.value(s, key)));
            double ph = s.perHour(SkyProfitMod.value(s, key));
            if (ph > 0) t.add("§7Per hour: §b" + Fmt.coins(ph));
            t.add("");
            t.add(c.hidden.contains(key) ? "§eRight-click: count it again" : "§eRight-click: hide from profit");
        }
        int w = 0;
        for (String s : t) w = Math.max(w, font.width(s));
        int h = t.size() * 10;
        int x = Math.min(mouseX + 14, width - w - 10), y = Math.max(6, Math.min(mouseY + 12, height - h - 10));
        g.fillGradient(x - 6, y - 6, x + w + 6, y + h + 4, 0xF4140C1E, 0xF40A0810);
        g.outline(x - 6, y - 6, w + 12, h + 10, Ui.alpha(col, 0.8f));
        g.fill(x - 6, y - 6, x + w + 6, y - 5, col);
        for (int i = 0; i < t.size(); i++) g.text(font, t.get(i), x, y + i * 10, i == 0 ? col : Ui.TEXT, true);
    }

    private Session sessionOf(String key) {
        int code = Integer.parseInt(key.substring(1, key.indexOf(':')));
        for (Card card : cards) if (System.identityHashCode(card.s()) == code) return card.s();
        return SkyProfitMod.current(cat());
    }

    // ---------------------------------------------------------------- input
    private boolean confirm(String key) {
        if (key.equals(armed) && System.currentTimeMillis() < armedUntil) {
            armed = null;
            return true;
        }
        armed = key;
        armedUntil = System.currentTimeMillis() + 3000;
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int y = py + 32;
        for (Activity a : Activity.values()) {
            if (Ui.in(mx, my, px + 4, y, SIDE - 4, CARD)) {
                selected = a;
                historyTab = false;
                viewing = null;
                scroll = 0;
                return true;
            }
            y += CARD + 2;
        }
        if (Ui.in(mx, my, px + 4, y, SIDE - 4, CARD)) { historyTab = true; viewing = null; scroll = 0; return true; }
        int by = sideButtonsY(), bw = SIDE - 12;
        Activity target = selected != null ? selected : SkyProfitMod.watcher.activity;
        if (Ui.in(mx, my, px + 6, by, bw, 16)) { SkyProfitMod.togglePause(); return true; }
        if (Ui.in(mx, my, px + 6, by + 19, bw, 16)) {
            c.lockedActivity = c.lockedActivity.isEmpty() ? target.name() : "";
            if (!c.lockedActivity.isEmpty()) SkyProfitMod.watcher.activity = target;
            SkyProfitMod.changed();
            return true;
        }
        if (Ui.in(mx, my, px + 6, by + 38, bw, 16)) {
            if (confirm("new")) { SkyProfitMod.newSession(target); viewing = null; }
            return true;
        }
        if (Ui.in(mx, my, px + 10, footY(), 74, 16)) { minecraft.gui.setScreen(new MoveHudScreen(this)); return true; }
        if (Ui.in(mx, my, px + 88, footY(), 70, 16)) { minecraft.gui.setScreen(new ConfigScreen(this)); return true; }

        if (itemsView()) {
            int ty = toolY(), bx = mainR();
            for (int i = SORTS.length - 1; i >= 0; i--) {
                int w = font.width(SORTS[i]) + 12;
                bx -= w + 2;
                if (Ui.in(mx, my, bx, ty, w, 16)) { sort = i; return true; }
            }
            if (Ui.in(mx, my, mainX() + 136, ty, 82, 16)) {
                for (Card card : cards) { if (card.live()) collapsedLive.remove(card.s()); else expanded.add(card.s()); }
                return true;
            }
            if (Ui.in(mx, my, mainX() + 222, ty, 82, 16)) {
                for (Card card : cards) { if (card.live()) collapsedLive.add(card.s()); else expanded.remove(card.s()); }
                return true;
            }
            if (Ui.in(mx, my, mainX(), listTop(), mainR() - mainX(), listBottom() - listTop())) {
                double cy = my - listTop() + scroll;
                for (Card card : cards) {
                    if (cy < card.top() || cy >= card.top() + card.height()) continue;
                    Session s = card.s();
                    if (cy < card.top() + HEAD) {
                        if (event.button() == 1 && !card.live()) {
                            if (confirm("del" + System.identityHashCode(s))) { c.history.remove(s); SkyProfitMod.changed(); }
                            else SkyProfitMod.feedback("Right-click again to delete this session");
                        } else toggle(s, card.live());
                        return true;
                    }
                    if (event.button() == 1) {
                        // which item row?
                        int rowsStart = card.top() + HEAD + 6 + tilesHeight(s) + creaturesHeight(s) + 26 + 12;
                        int i = (int) Math.floor((cy - rowsStart) / ROW);
                        List<Map.Entry<String, Double>> rows = rows(s);
                        if (cy >= rowsStart && i >= 0 && i < rows.size() && !rows.get(i).getKey().equals("COINS")) {
                            String id = rows.get(i).getKey();
                            if (!c.hidden.remove(id)) c.hidden.add(id);
                            SkyProfitMod.changed();
                        }
                    }
                    return true;
                }
            }
        } else {
            int top = historyTop();
            if (Ui.in(mx, my, mainX(), top, mainR() - mainX(), listBottom() - top)) {
                int i = (int) ((my - top + scroll) / 32);
                if (i >= 0 && i < c.history.size()) {
                    if (event.button() == 1) {
                        if (confirm("del" + i)) { c.history.remove(i); SkyProfitMod.changed(); }
                        else SkyProfitMod.feedback("Right-click again to delete this session");
                    } else {
                        Session h = c.history.get(i);
                        selected = h.act();
                        historyTab = false;
                        expanded.add(h);
                        jumpTo = h;
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll - scrollY * ROW * 2);
        return true;
    }

    @Override
    public void removed() { SkyProfitMod.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
