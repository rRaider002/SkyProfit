package de.skyprofit;

import de.skyprofit.core.Config;
import de.skyprofit.core.Fmt;
import de.skyprofit.core.Session;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class Hud {
    public static final int WIDTH = 176;

    public static int height() {
        Config c = SkyProfitMod.config;
        if (c.hudCompact) return 30;
        int h = 52;
        if (c.hudGraph) h += 30;
        int items = Math.min(c.hudItems, SkyProfitMod.sorted(c.session).size());
        if (items > 0) h += 6 + items * 12;
        return h;
    }

    public static void draw(GuiGraphicsExtractor g, Font font) {
        Config c = SkyProfitMod.config;
        Session s = c.session;
        Watcher w = SkyProfitMod.watcher;
        long now = System.currentTimeMillis();
        int h = height();
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(c.hudX, c.hudY);
        pose.scale((float) c.hudScale, (float) c.hudScale);

        g.fill(0, 0, WIDTH, h, (Math.round(c.hudOpacity * 2.55f) << 24) | 0x101016);
        if (c.hudOpacity > 0) g.outline(0, 0, WIDTH, h, 0xFF2E2E40);
        g.fill(0, 0, 2, h, Ui.GOLD);

        double profit = SkyProfitMod.profit(s), perHour = s.perHour(profit);
        String state = switch (w.status) {
            case RUNNING -> "§a● §f" + Fmt.time(s.activeMs);
            case PAUSED -> "§e❚❚ PAUSED";
            case AFK -> "§6☾ AFK";
            case OFF_SKYBLOCK -> "§7not on SkyBlock";
            case WAITING -> "§7waiting for loot";
        };
        g.text(font, "§lSkyProfit", 7, 5, Ui.GOLD, true);
        g.text(font, state, WIDTH - 6 - font.width(state), 5, Ui.TEXT, true);

        if (c.hudCompact) {
            g.text(font, "§a" + Fmt.coins(profit) + " §8· §b" + Fmt.coins(perHour) + "/h", 7, 17, Ui.TEXT, true);
            pose.popMatrix();
            return;
        }

        // big numbers, profit flashes when something new came in
        boolean flash = !w.recent.isEmpty();
        float glow = flash ? 0.5f + 0.5f * (float) Math.sin(now / 90.0) : 0;
        pose.pushMatrix();
        pose.translate(7, 17);
        pose.scale(1.5f, 1.5f);
        g.text(font, Fmt.coins(profit), 0, 0, Ui.lerp(Ui.GREEN, 0xFFFFFFFF, glow * 0.6f), true);
        pose.popMatrix();
        g.text(font, "profit", 7, 32, Ui.DIM, false);
        String ph = Fmt.coins(perHour) + "/h";
        pose.pushMatrix();
        pose.translate(WIDTH - 6 - font.width(ph) * 1.25f, 18);
        pose.scale(1.25f, 1.25f);
        g.text(font, ph, 0, 0, Ui.AQUA, true);
        pose.popMatrix();
        g.text(font, "coins / hour", WIDTH - 6 - font.width("coins / hour"), 32, Ui.DIM, false);
        Ui.bar(g, 7, 43, WIDTH - 13, 2, (s.activeMs % 60_000) / 60_000.0, 0xFF2A8AC0, Ui.AQUA);

        int y = 50;
        if (c.hudGraph) {
            Ui.graph(g, 7, y, WIDTH - 13, 26, s.curve, Ui.GREEN);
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
                boolean fresh = w.recent.containsKey(id);
                if (fresh) g.fill(4, y - 1, WIDTH - 4, y + 11, 0x3055FF55);
                pose.pushMatrix();
                pose.translate(7, y - 1);
                pose.scale(0.75f, 0.75f);
                if (id.equals("COINS")) g.fakeItem(Market.vanilla("gold_nugget"), 0, 0);
                else g.fakeItem(Market.icon(id), 0, 0);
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
