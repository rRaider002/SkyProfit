package de.skyprofit;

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
    private static final int SIDE = 150, HEAD = 64, FOOT = 28, ROW = 20;
    private static final String[] SORTS = {"Value", "Amount", "Unit price", "Name"};
    private static int tab, sort;
    private static String search = "";

    private final Config c = SkyProfitMod.config;
    private final Map<Object, Float> anim = new HashMap<>();
    private int px, py, pw, ph, mouseX, mouseY;
    private double scroll;
    private long lastFrame, opened, armedUntil;
    private float frame;
    private String armed;
    private Session viewing;

    public MainScreen() { super(Component.literal("SkyProfit")); }

    private int listX() { return px + SIDE + 10; }
    private int listR() { return px + pw - 12; }
    private int listTop() { return py + HEAD + 20; }
    private int listBottom() { return py + ph - FOOT; }
    private int footY() { return py + ph - 22; }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 660);
        ph = height - 12;
        px = (width - pw) / 2;
        py = 6;
        if (opened == 0) opened = System.currentTimeMillis();
        EditBox box = new EditBox(font, listX() + 4, py + HEAD + 1, 120, 12, Component.literal("Search"));
        box.setBordered(false);
        box.setHint(Component.literal("Search items..."));
        box.setValue(search);
        box.setResponder(s -> { search = s; scroll = 0; });
        addRenderableWidget(box);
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

    private Session shown() { return viewing != null ? viewing : c.session; }

    // ---------------------------------------------------------------- drawing
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        long now = System.currentTimeMillis();
        frame = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        g.fill(0, 0, width, height, Ui.alpha(0xB0000000, Math.min(1, (now - opened) / 200f)));
        Ui.panel(g, px, py, pw, ph);

        header(g, now);
        sidebar(g);
        String hover = tab == 0 ? items(g) : history(g);
        footer(g);
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (hover != null) tooltip(g, hover);
    }

    private void header(GuiGraphicsExtractor g, long now) {
        Session s = shown();
        double profit = SkyProfitMod.profit(s);
        g.fakeItem(Market.vanilla("gold_block"), px + 10, py + 9);
        g.text(font, "§l✦ SKYPROFIT", px + 30, py + 9, Ui.GOLD, true);
        String sub = viewing != null ? "§7History · §f" + s.name : "§7" + (s.empty() ? "Waiting for loot" : s.name)
                + (Market.ready() ? "" : " §8· loading prices…");
        g.text(font, sub, px + 30, py + 20, Ui.TEXT, false);

        // stat cards
        String[][] cards = {
                {"PROFIT", Fmt.coins(profit), "§a"},
                {"PER HOUR", Fmt.coins(s.perHour(profit)), "§b"},
                {"TIME", Fmt.time(s.activeMs), "§f"}};
        int cw = 92, cx = px + pw - 12 - cards.length * (cw + 6) + 6;
        for (String[] card : cards) {
            g.fillGradient(cx, py + 8, cx + cw, py + 40, 0x60000000, 0x30000000);
            g.outline(cx, py + 8, cw, 32, Ui.BORDER);
            g.text(font, card[0], cx + 6, py + 12, Ui.DIM, false);
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(cx + 6, py + 24);
            pose.scale(1.3f, 1.3f);
            g.text(font, card[2] + card[1], 0, 0, Ui.TEXT, true);
            pose.popMatrix();
            cx += cw + 6;
        }
        Ui.graph(g, px + 10, py + 44, pw - 20, 12, s.curve, Ui.GREEN);
    }

    private void sidebar(GuiGraphicsExtractor g) {
        int x = px + 6, y = py + HEAD, w = SIDE - 4;
        g.fill(px + 1, y - 2, px + SIDE + 2, listBottom(), 0x40000000);
        g.fill(px + SIDE + 2, y - 2, px + SIDE + 3, listBottom(), Ui.BORDER);
        String[] tabs = {"☰ Session", "⌚ History"};
        for (int i = 0; i < tabs.length; i++) {
            boolean active = tab == i;
            float h = ease("tab" + i, active || Ui.in(mouseX, mouseY, x, y, w, 20));
            if (active) Ui.hgrad(g, x, y, x + w, y + 20, 0x60FFC832, 0x00FFC832);
            else if (h > 0.01) g.fill(x, y, x + w, y + 20, Ui.alpha(0x30FFFFFF, h));
            if (active) g.fill(x, y, x + 2, y + 20, Ui.GOLD);
            String label = tabs[i] + (i == 1 ? " §8" + c.history.size() : "");
            g.text(font, label, x + 8 + (int) (3 * h), y + 6, active ? Ui.GOLD : Ui.TEXT, true);
            y += 22;
        }

        // live details
        y += 8;
        Session s = c.session;
        Watcher w2 = SkyProfitMod.watcher;
        String status = switch (w2.status) {
            case RUNNING -> "§a● Tracking";
            case PAUSED -> "§e❚❚ Paused";
            case AFK -> "§6☾ AFK (auto pause)";
            case OFF_SKYBLOCK -> "§7Not on SkyBlock";
            case WAITING -> "§7Waiting for loot";
        };
        g.text(font, "§lSTATUS", x + 4, y, Ui.DIM, false);
        g.text(font, status, x + 4, y + 11, Ui.TEXT, true);
        y += 28;
        String[][] rows = {
                {"Items", Fmt.count(s.items.values().stream().mapToLong(Long::longValue).sum())},
                {"Types", String.valueOf(s.items.size())},
                {"Purse coins", Fmt.coins(s.coins)},
                {"Hidden", String.valueOf(c.hidden.size())},
                {"Prices", c.sellOffer ? "Sell offer" : "Instant sell"}};
        g.text(font, "§lCURRENT SESSION", x + 4, y, Ui.DIM, false);
        y += 12;
        for (String[] r : rows) {
            g.text(font, r[0], x + 4, y, Ui.MUTED, false);
            g.text(font, r[1], x + w - 4 - font.width(r[1]), y, Ui.TEXT, false);
            y += 11;
        }
        y += 8;
        int bw = w - 8;
        button(g, x + 4, y, bw, SkyProfitMod.watcher.paused ? "▶ Resume" : "❚❚ Pause", SkyProfitMod.watcher.paused, false, "pause");
        button(g, x + 4, y + 20, bw, "✚ New session", false, true, "new");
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

    private void toolbarItems(GuiGraphicsExtractor g) {
        int y = py + HEAD - 2;
        g.fill(listX(), y, listX() + 130, y + 16, 0xFF101018);
        g.outline(listX(), y, 130, 16, Ui.BORDER);
        int x = listR();
        for (int i = SORTS.length - 1; i >= 0; i--) {
            int w = font.width(SORTS[i]) + 12;
            x -= w + 2;
            button(g, x, y, w, SORTS[i], sort == i, false, "sort" + i);
        }
        g.text(font, "Sort:", x - 30, y + 4, Ui.DIM, false);
        if (viewing != null) button(g, listX() + 136, y, 60, "◀ Back", false, false, "back");
    }

    private String items(GuiGraphicsExtractor g) {
        toolbarItems(g);
        Session s = shown();
        List<Map.Entry<String, Double>> rows = rows();
        double total = Math.max(1, SkyProfitMod.profit(s));
        int lx = listX(), lr = listR(), top = listTop(), bot = listBottom();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() * ROW - (bot - top))));
        // column titles
        g.text(font, "ITEM", lx + 26, top - 11, Ui.DIM, false);
        String[] cols = {"AMOUNT", "EACH", "TOTAL"};
        int[] colX = {lr - 170, lr - 100, lr - 8};
        for (int i = 0; i < 3; i++) g.text(font, cols[i], colX[i] - font.width(cols[i]), top - 11, Ui.DIM, false);
        if (rows.isEmpty()) {
            String t = s.empty() ? "Start grinding: loot, sacks and coins show up here" : "Nothing matches your search";
            g.text(font, t, lx + (lr - lx - font.width(t)) / 2, top + 30, Ui.MUTED, true);
            return null;
        }
        String hovered = null;
        g.enableScissor(lx, top, lr, bot);
        long now = System.currentTimeMillis();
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
            // share of profit as a background bar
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
            if (!coins && !Market.onBazaar(id) && Market.price(id) == Market.npc(id) && Market.npc(id) > 0)
                g.text(font, "NPC", lx + 30 + font.width(name), y + 6, Ui.DIM, false);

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

    private String history(GuiGraphicsExtractor g) {
        int lx = listX(), lr = listR(), top = listTop() - 16, bot = listBottom();
        g.text(font, "§lPAST SESSIONS", lx, py + HEAD + 2, Ui.DIM, false);
        if (c.history.isEmpty()) {
            String t = "Finished sessions appear here (✚ New session saves the current one)";
            g.text(font, t, lx + (lr - lx - font.width(t)) / 2, top + 40, Ui.MUTED, true);
            return null;
        }
        int rh = 30;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, c.history.size() * rh - (bot - top))));
        SimpleDateFormat df = new SimpleDateFormat("dd.MM. HH:mm", Locale.ROOT);
        double best = 1;
        for (Session s : c.history) best = Math.max(best, s.perHour(SkyProfitMod.profit(s)));
        String hovered = null;
        g.enableScissor(lx, top, lr, bot);
        for (int i = 0; i < c.history.size(); i++) {
            Session s = c.history.get(i);
            int y = top + i * rh - (int) scroll;
            if (y + rh < top || y > bot) continue;
            boolean over = Ui.in(mouseX, mouseY, lx, Math.max(y, top), lr - lx, rh - 2) && mouseY < bot;
            float h = ease(s, over);
            if (over) hovered = "H" + i;
            double p = SkyProfitMod.profit(s), ph2 = s.perHour(p);
            g.fillGradient(lx, y, lr, y + rh - 2, Ui.alpha(0x40FFFFFF, 0.3f + 0.5f * h), 0x10000000);
            g.outline(lx, y, lr - lx, rh - 2, Ui.lerp(Ui.BORDER, Ui.GOLD, h));
            String top1 = s.finalValues.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            if (top1 != null) g.fakeItem(Market.icon(top1), lx + 6, y + 6);
            g.text(font, "§l" + s.name, lx + 28, y + 5, Ui.TEXT, true);
            g.text(font, df.format(new Date(s.started)) + " · " + Fmt.time(s.activeMs), lx + 28, y + 16, Ui.DIM, false);
            String a = Fmt.coins(p), b = Fmt.coins(ph2) + "/h";
            g.text(font, "§l" + a, lr - 120 - font.width("§l" + a), y + 5, Ui.GREEN, true);
            g.text(font, b, lr - 8 - font.width(b), y + 5, Ui.AQUA, true);
            Ui.bar(g, lr - 110, y + 17, 102, 3, ph2 / best, 0xFF2A8AC0, Ui.AQUA);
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
        String help = tab == 0 ? "Right-click an item to hide it from the profit" : "Click a session to open it · right-click to delete";
        g.text(font, font.plainSubstrByWidth(help, pw - 180), px + pw - 10 - Math.min(font.width(help), pw - 180), y + 4, Ui.DIM, false);
    }

    private void tooltip(GuiGraphicsExtractor g, String key) {
        List<String> t = new ArrayList<>();
        if (key.startsWith("H")) {
            Session s = c.history.get(Integer.parseInt(key.substring(1)));
            t.add("§6§l" + s.name);
            t.add("§7" + SkyProfitMod.summary(s));
            t.add("");
            s.finalValues.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(8)
                    .forEach(e -> t.add("§8" + Fmt.count(s.items.getOrDefault(e.getKey(), 0L)) + "x §f" + Market.name(e.getKey())
                            + " §7" + Fmt.coins(e.getValue())));
            if (s.coins > 0) t.add("§6Coins §7" + Fmt.coins(s.coins));
        } else if (key.equals("COINS")) {
            t.add("§6§lCoins");
            t.add("§7Gained in your purse while grinding.");
            t.add("§8Trades, bank and menus are ignored.");
        } else {
            Session s = shown();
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
        int col = key.startsWith("H") || key.equals("COINS") ? Ui.GOLD : Market.tierColor(key);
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
        int x = px + 6, y = py + HEAD, w = SIDE - 4;
        for (int i = 0; i < 2; i++) {
            if (Ui.in(mx, my, x, y + i * 22, w, 20)) { tab = i; scroll = 0; viewing = null; return true; }
        }
        int by = py + HEAD + 44 + 8 + 28 + 12 + 5 * 11 + 8;
        if (Ui.in(mx, my, x + 4, by, w - 8, 16)) { SkyProfitMod.togglePause(); return true; }
        if (Ui.in(mx, my, x + 4, by + 20, w - 8, 16)) {
            if (confirm("new")) { SkyProfitMod.newSession(); viewing = null; }
            return true;
        }
        if (Ui.in(mx, my, px + 10, footY(), 74, 16)) { minecraft.gui.setScreen(new MoveHudScreen(this)); return true; }
        if (Ui.in(mx, my, px + 88, footY(), 70, 16)) { minecraft.gui.setScreen(new ConfigScreen(this)); return true; }

        if (tab == 0) {
            int ty = py + HEAD - 2, bx = listR();
            for (int i = SORTS.length - 1; i >= 0; i--) {
                int bw = font.width(SORTS[i]) + 12;
                bx -= bw + 2;
                if (Ui.in(mx, my, bx, ty, bw, 16)) { sort = i; return true; }
            }
            if (viewing != null && Ui.in(mx, my, listX() + 136, ty, 60, 16)) { viewing = null; tab = 1; return true; }
            if (event.button() == 1 && Ui.in(mx, my, listX(), listTop(), listR() - listX(), listBottom() - listTop())) {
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
            int top = listTop() - 16;
            if (Ui.in(mx, my, listX(), top, listR() - listX(), listBottom() - top)) {
                int i = (int) ((my - top + scroll) / 30);
                if (i >= 0 && i < c.history.size()) {
                    if (event.button() == 1) {
                        if (confirm("del" + i)) { c.history.remove(i); SkyProfitMod.changed(); }
                        else SkyProfitMod.feedback("Right-click again to delete this session");
                    } else {
                        viewing = c.history.get(i);
                        tab = 0;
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
