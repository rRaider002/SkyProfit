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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class MainScreen extends Screen {
    private static final int SIDE = 164, CARD = 30, ROW = 20, FOOT = 28, PANEL = 58;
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
    private Session viewing;
    private EditBox searchBox;

    public MainScreen() {
        super(Component.literal("SkyProfit"));
        if (selected == null && !historyTab) selected = SkyProfitMod.watcher.activity;
    }

    // ---- layout ----
    private int mainX() { return px + SIDE + 10; }
    private int mainR() { return px + pw - 12; }
    private int panelY() { return py + 64; }
    private int toolY() { return panelY() + PANEL + 6; }
    private int listTop() { return toolY() + 32; }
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

    private boolean itemsView() { return !historyTab || viewing != null; }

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
            activityPanel(g);
            hover = items(g, now);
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

    private void activityPanel(GuiGraphicsExtractor g) {
        Session s = shown();
        Activity a = s.act();
        int x = mainX(), y = panelY(), w = mainR() - x;
        g.fillGradient(x, y, x + w, y + PANEL, Ui.alpha(a.color, 0.10f), 0x20000000);
        g.outline(x, y, w, PANEL, Ui.alpha(a.color, 0.45f));
        List<String[]> st = Hud.stats(s);
        boolean creatures = a == Activity.FISHING;
        int tilesW = creatures ? w / 2 - 6 : w;
        if (st.isEmpty()) {
            String t = a == Activity.OTHER ? "Loot that fits no category lands here" : "Stats appear once you start " + a.label.toLowerCase(Locale.ROOT);
            g.text(font, t, x + 8, y + PANEL / 2 - 4, Ui.MUTED, false);
        }
        int cols = Math.max(1, Math.min(4, st.size() > 2 && !creatures ? 4 : 2));
        int tw = (tilesW - 8 - (cols - 1) * 4) / cols;
        for (int i = 0; i < st.size(); i++) {
            int tx = x + 4 + (i % cols) * (tw + 4), ty = y + 4 + (i / cols) * 26;
            if (ty + 24 > y + PANEL) break;
            g.fill(tx, ty, tx + tw, ty + 24, 0x40000000);
            g.text(font, st.get(i)[0].toUpperCase(Locale.ROOT), tx + 5, ty + 3, Ui.DIM, false);
            g.text(font, "§l" + st.get(i)[1], tx + 5, ty + 13, st.get(i)[1].startsWith("-") ? Ui.RED : Ui.TEXT, true);
        }
        if (creatures) {
            int cx = x + w / 2 + 2, cw = w / 2 - 6;
            g.text(font, "§lTOP SEA CREATURES", cx, y + 4, Ui.DIM, false);
            List<Map.Entry<String, Long>> top = Hud.topCreatures(s, 5);
            if (top.isEmpty()) g.text(font, "none yet", cx, y + 16, Ui.MUTED, false);
            long max = top.isEmpty() ? 1 : top.get(0).getValue();
            long total = Math.max(1, s.stat("Catches"));
            int[] medal = {0xFFFFD700, 0xFFC0C0C0, 0xFFCD7F32, a.color, a.color};
            for (int i = 0; i < top.size(); i++) {
                int ry = y + 14 + i * 9;
                var e = top.get(i);
                int bw = (int) (cw * (double) e.getValue() / max);
                Ui.hgrad(g, cx, ry, cx + bw, ry + 8, Ui.alpha(medal[i], 0.45f), Ui.alpha(medal[i], 0.05f));
                g.text(font, (i + 1) + ". " + e.getKey(), cx + 2, ry, medal[i], true);
                String n = e.getValue() + " §8(" + Math.round(100.0 * e.getValue() / total) + "%)";
                g.text(font, n, cx + cw - font.width(n), ry, Ui.TEXT, true);
            }
        }
    }

    private List<Map.Entry<String, Double>> rows() {
        Session s = shown();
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

    private String items(GuiGraphicsExtractor g, long now) {
        Session s = shown();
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
        if (viewing != null) button(g, lx + 136, ty, 60, "◀ Back", false, false, "back");

        List<Map.Entry<String, Double>> rows = rows();
        double total = Math.max(1, SkyProfitMod.profit(s) + (c.subtractCosts ? s.costs : 0));
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() * ROW - (bot - top))));
        g.text(font, "ITEM", lx + 26, top - 11, Ui.DIM, false);
        String[] cols = {"AMOUNT", "EACH", "TOTAL"};
        int[] colX = {lr - 170, lr - 100, lr - 8};
        for (int i = 0; i < 3; i++) g.text(font, cols[i], colX[i] - font.width(cols[i]), top - 11, Ui.DIM, false);
        if (rows.isEmpty()) {
            String t = s.empty() ? "Start grinding: loot, sacks and coins show up here" : "Nothing matches your search";
            g.text(font, t, lx + (lr - lx - font.width(t)) / 2, top + 24, Ui.MUTED, true);
            return null;
        }
        String hovered = null;
        g.enableScissor(lx, top, lr, bot);
        for (int i = 0; i < rows.size(); i++) {
            int y = top + i * ROW - (int) scroll;
            if (y + ROW < top || y > bot) continue;
            String id = rows.get(i).getKey();
            double v = rows.get(i).getValue();
            boolean coins = id.equals("COINS"), hidden = c.hidden.contains(id);
            boolean over = Ui.in(mouseX, mouseY, lx, Math.max(y, top), lr - lx, Math.min(ROW, bot - y)) && mouseY < bot;
            float h = ease(id, over);
            if (over) hovered = id;
            boolean fresh = viewing == null && SkyProfitMod.watcher.recent.containsKey(id);
            if (i % 2 == 1) g.fill(lx, y, lr, y + ROW, 0x10FFFFFF);
            int share = (int) ((lr - lx) * Math.max(0, Math.min(1, v / total)));
            if (!hidden) Ui.hgrad(g, lx, y + 1, lx + share, y + ROW - 1, 0x2855FF77, 0x0855FF77);
            if (fresh) g.fill(lx, y + 1, lr, y + ROW - 1, Ui.alpha(0x6055FF55, 0.5f + 0.5f * (float) Math.sin(now / 120.0)));
            if (h > 0.01) g.fill(lx, y + 1, lr, y + ROW - 1, Ui.alpha(0x30FFFFFF, h));
            g.fill(lx, y + 3, lx + 2, y + ROW - 3, coins ? Ui.GOLD : Market.tierColor(id));

            g.fakeItem(coins ? Market.vanilla("gold_nugget") : Market.icon(id), lx + 6, y + 2);
            String name = coins ? "Coins (purse)" : Market.name(id);
            int nameColor = hidden ? Ui.DIM : coins ? Ui.GOLD : Market.tierColor(id);
            name = font.plainSubstrByWidth(name, colX[0] - 60 - (lx + 26));
            g.text(font, (hidden ? "§m" : "") + name, lx + 26 + (int) (2 * h), y + 6, nameColor, true);

            String amount = coins ? "" : Fmt.count(s.items.getOrDefault(id, 0L));
            String each = coins ? "" : Fmt.coins(Market.price(id));
            String tot = Fmt.coins(v);
            g.text(font, amount, colX[0] - font.width(amount), y + 6, Ui.TEXT, false);
            g.text(font, each, colX[1] - font.width(each), y + 6, Ui.MUTED, false);
            g.text(font, "§l" + tot, colX[2] - font.width("§l" + tot), y + 6, hidden ? Ui.DIM : Ui.GREEN, true);
        }
        g.disableScissor();
        g.fillGradient(lx, top, lr, top + 6, 0xA0101016, 0x00101016);
        g.fillGradient(lx, bot - 6, lr, bot, 0x00101016, 0xA0101016);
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
        } else if (key.equals("COINS")) {
            col = Ui.GOLD;
            t.add("§lCoins");
            t.add("§7Gained in your purse while grinding.");
            t.add("§8Trades, bank and menus are ignored.");
        } else {
            Session s = shown();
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
            if (viewing != null && Ui.in(mx, my, mainX() + 136, ty, 60, 16)) { viewing = null; return true; }
            if (event.button() == 1 && Ui.in(mx, my, mainX(), listTop(), mainR() - mainX(), listBottom() - listTop())) {
                int i = (int) ((my - listTop() + scroll) / ROW);
                List<Map.Entry<String, Double>> rows = rows();
                if (i >= 0 && i < rows.size() && !rows.get(i).getKey().equals("COINS")) {
                    String id = rows.get(i).getKey();
                    if (!c.hidden.remove(id)) c.hidden.add(id);
                    SkyProfitMod.changed();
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
                        viewing = c.history.get(i);
                        scroll = 0;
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
