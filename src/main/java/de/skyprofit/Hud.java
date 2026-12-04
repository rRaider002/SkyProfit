package de.skyprofit;

import de.skyprofit.core.Activity;
import de.skyprofit.core.Config;
import de.skyprofit.core.Fmt;
import de.skyprofit.core.Session;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class Hud {
    public static final int WIDTH = 180;

    /** Activity specific numbers: label -> value text. */
    public static List<String[]> stats(Session s) {
        List<String[]> out = new ArrayList<>();
        double hours = s.activeMs / 3_600_000.0;
        switch (s.act()) {
            case SLAYER -> {
                long b = s.stat("Bosses");
                out.add(new String[] {"Bosses", Fmt.count(b)});
                if (hours > 0.02) out.add(new String[] {"Bosses/h", String.format(java.util.Locale.US, "%.1f", b / hours)});
                if (b > 0) out.add(new String[] {"Per boss", Fmt.coins(SkyProfitMod.profit(s) / b)});
                if (s.costs > 0) out.add(new String[] {"Spawn costs", "-" + Fmt.coins(s.costs)});
            }
            case FISHING -> {
                long c = s.stat("Catches");
                out.add(new String[] {"Sea creatures", Fmt.count(c)});
                if (hours > 0.02) out.add(new String[] {"Per hour", Fmt.count(Math.round(c / hours))});
                if (s.stat("Double hooks") > 0) out.add(new String[] {"Double hooks", Fmt.count(s.stat("Double hooks"))});
            }
            case FORAGING -> {
                out.add(new String[] {"Trees", Fmt.count(s.stat("Trees"))});
                out.add(new String[] {"Logs", Fmt.count(s.stat("Logs"))});
                if (hours > 0.02) out.add(new String[] {"Trees/h", Fmt.count(Math.round(s.stat("Trees") / hours))});
            }
            case MINING -> {
                out.add(new String[] {"Blocks", Fmt.count(s.stat("Blocks"))});
                if (hours > 0.02) out.add(new String[] {"Blocks/h", Fmt.count(Math.round(s.stat("Blocks") / hours))});
            }
            case FARMING -> {
                out.add(new String[] {"Crops", Fmt.count(s.stat("Crops"))});
                if (s.activeMs > 10_000) out.add(new String[] {"Crops/s", String.format(java.util.Locale.US, "%.1f", s.stat("Crops") / (s.activeMs / 1000.0))});
            }
            default -> { }
        }
        return out;
    }

    public static List<Map.Entry<String, Long>> topCreatures(Session s, int n) {
        return s.creatures.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(n).toList();
    }

    public static int height() {
        Config c = SkyProfitMod.config;
        Session s = SkyProfitMod.current();
        if (c.hudCompact) return 30;
        int h = 52;
        if (c.hudStats) {
            int rows = (stats(s).size() + 1) / 2;
            if (rows > 0) h += 4 + rows * 10;
            if (s.act() == Activity.FISHING && !s.creatures.isEmpty()) h += 4 + Math.min(5, s.creatures.size()) * 10;
        }
        if (c.hudGraph) h += 30;
        int items = Math.min(c.hudItems, SkyProfitMod.sorted(s).size());
        if (items > 0) h += 6 + items * 12;
        return h;
    }

    public static void draw(GuiGraphicsExtractor g, Font font) {
        Config c = SkyProfitMod.config;
        Session s = SkyProfitMod.current();
        Activity a = s.act();
        Watcher w = SkyProfitMod.watcher;
        long now = System.currentTimeMillis();
        int h = height();
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(c.hudX, c.hudY);
        pose.scale((float) c.hudScale, (float) c.hudScale);

        g.fill(0, 0, WIDTH, h, (Math.round(c.hudOpacity * 2.55f) << 24) | 0x101016);
        if (c.hudOpacity > 0) g.outline(0, 0, WIDTH, h, 0xFF2E2E40);
        Ui.hgrad(g, 0, 0, WIDTH, 1, a.color, 0x00000000);
        g.fill(0, 0, 2, h, a.color);

        double[] shown = SkyProfitMod.display(s);
        double profit = shown[0], perHour = shown[1];
        String state = switch (w.status) {
            case RUNNING -> "§a● §f" + Fmt.time(s.activeMs);
            case PAUSED -> "§e❚❚ PAUSED";
            case AFK -> "§6☾ AFK";
            case OFF_SKYBLOCK -> "§7off SkyBlock";
            case WAITING -> "§7waiting…";
        };
        g.text(font, "§l" + a.symbol + " " + a.label, 7, 5, a.color, true);
        g.text(font, state, WIDTH - 6 - font.width(state), 5, Ui.TEXT, true);

        if (c.hudCompact) {
            g.text(font, "§a" + Fmt.coins(profit) + " §8· §b" + Fmt.coins(perHour) + "/h", 7, 17, Ui.TEXT, true);
            pose.popMatrix();
            return;
        }

        boolean flash = !w.recent.isEmpty();
        float glow = flash ? 0.5f + 0.5f * (float) Math.sin(now / 90.0) : 0;
        pose.pushMatrix();
        pose.translate(7, 17);
        pose.scale(1.5f, 1.5f);
        g.text(font, Fmt.coins(profit), 0, 0, Ui.lerp(profit < 0 ? Ui.RED : Ui.GREEN, 0xFFFFFFFF, glow * 0.6f), true);
        pose.popMatrix();
        g.text(font, "profit", 7, 32, Ui.DIM, false);
        String ph = Fmt.coins(perHour) + "/h";
        pose.pushMatrix();
        pose.translate(WIDTH - 6 - font.width(ph) * 1.25f, 18);
        pose.scale(1.25f, 1.25f);
        g.text(font, ph, 0, 0, Ui.AQUA, true);
        pose.popMatrix();
        g.text(font, "coins / hour", WIDTH - 6 - font.width("coins / hour"), 32, Ui.DIM, false);
        // fills up until the numbers refresh
        Ui.bar(g, 7, 43, WIDTH - 13, 2, (now - shown[2]) / (double) SkyProfitMod.REFRESH, Ui.alpha(a.color, 0.6f), a.color);

        int y = 50;
        if (c.hudStats) {
            List<String[]> st = stats(s);
            if (!st.isEmpty()) {
                y += 2;
                for (int i = 0; i < st.size(); i++) {
                    int x = i % 2 == 0 ? 7 : WIDTH / 2 + 2, cw = WIDTH / 2 - 9;
                    int yy = y + (i / 2) * 10;
                    g.text(font, st.get(i)[0], x, yy, Ui.MUTED, false);
                    g.text(font, st.get(i)[1], x + cw - font.width(st.get(i)[1]), yy, Ui.TEXT, true);
                }
                y += (st.size() + 1) / 2 * 10 + 2;
            }
            if (a == Activity.FISHING && !s.creatures.isEmpty()) {
                y += 2;
                List<Map.Entry<String, Long>> top = topCreatures(s, 5);
                long max = top.get(0).getValue();
                for (var e : top) {
                    int bw = (int) ((WIDTH - 13) * (double) e.getValue() / Math.max(1, max));
                    Ui.hgrad(g, 7, y, 7 + bw, y + 9, Ui.alpha(a.color, 0.35f), Ui.alpha(a.color, 0.05f));
                    g.text(font, e.getKey(), 9, y + 1, Ui.TEXT, true);
                    String n = "x" + e.getValue();
                    g.text(font, n, WIDTH - 8 - font.width(n), y + 1, a.color, true);
                    y += 10;
                }
                y += 2;
            }
        }
        if (c.hudGraph) {
            Ui.graph(g, 7, y, WIDTH - 13, 26, s.curve, profit < 0 ? Ui.RED : Ui.GREEN);
            y += 30;
        }
        List<Map.Entry<String, Double>> top = SkyProfitMod.sorted(s);
        int n = Math.min(c.hudItems, top.size());
        if (n > 0) {
            g.fill(7, y, WIDTH - 6, y + 1, 0xFF2E2E40);
            y += 4;
            for (int i = 0; i < n; i++) {
                String id = top.get(i).getKey();
                double v = top.get(i).getValue();
                if (w.recent.containsKey(id)) g.fill(4, y - 1, WIDTH - 4, y + 11, 0x3055FF55);
                pose.pushMatrix();
                pose.translate(7, y - 1);
                pose.scale(0.75f, 0.75f);
                g.fakeItem(id.equals("COINS") ? Market.vanilla("gold_nugget") : Market.icon(id), 0, 0);
                pose.popMatrix();
                String cnt = id.equals("COINS") ? "" : "§8" + Fmt.count(s.items.getOrDefault(id, 0L)) + "x ";
                String val = Fmt.coins(v);
                String name = id.equals("COINS") ? "Coins" : Market.name(id);
                name = font.plainSubstrByWidth(name, WIDTH - 30 - font.width(val) - font.width(cnt) - 6);
                g.text(font, cnt + "§r" + name, 21, y + 1, id.equals("COINS") ? Ui.GOLD : Market.tierColor(id), true);
                g.text(font, val, WIDTH - 6 - font.width(val), y + 1, Ui.TEXT, true);
                y += 12;
            }
        }
        pose.popMatrix();
    }

    private Hud() {}
}
