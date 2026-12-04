package de.skyprofit;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Shared look: colors, gradients, buttons. */
public final class Ui {
    public static final int TEXT = 0xFFEEEEF4, MUTED = 0xFF8C8CA0, DIM = 0xFF5A5A6E, BORDER = 0xFF33334A,
            GOLD = 0xFFFFC832, ORANGE = 0xFFFF8A2A, GREEN = 0xFF5CFF7A, RED = 0xFFFF5A5A, AQUA = 0xFF55FFFF;

    public static int alpha(int color, float a) {
        int al = (int) (((color >>> 24) & 0xFF) * Math.max(0, Math.min(1, a)));
        return (al << 24) | (color & 0xFFFFFF);
    }

    public static int lerp(int a, int b, float t) {
        int r = 0;
        for (int s = 0; s <= 24; s += 8) {
            int ca = (a >>> s) & 0xFF, cb = (b >>> s) & 0xFF;
            r |= ((int) (ca + (cb - ca) * t) & 0xFF) << s;
        }
        return r;
    }

    public static void hgrad(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c1, int c2) {
        int w = Math.max(1, x2 - x1);
        for (int x = x1; x < x2; x += 2) g.fill(x, y1, Math.min(x + 2, x2), y2, lerp(c1, c2, (float) (x - x1) / w));
    }

    public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xF61B1B26, 0xF60C0C12);
        g.outline(x, y, w, h, BORDER);
        hgrad(g, x + 1, y, x + w - 1, y + 1, GOLD, ORANGE);
    }

    public static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static void button(GuiGraphicsExtractor g, Font font, int x, int y, int w, String label, boolean active, float hover, boolean danger) {
        if (active) g.fillGradient(x, y, x + w, y + 16, 0xFF2E8A40, 0xFF1C5A2A);
        else if (danger) g.fillGradient(x, y, x + w, y + 16, lerp(0xFF3A2228, 0xFF7A2A2A, hover), lerp(0xFF261418, 0xFF5A1C1C, hover));
        else g.fillGradient(x, y, x + w, y + 16, lerp(0xFF262632, 0xFF3A3A50, hover), lerp(0xFF1A1A24, 0xFF2A2A3A, hover));
        int border = active ? lerp(0xFF4FD35F, 0xFF9CFFAC, hover) : danger ? lerp(0xFF6A3A3A, RED, hover) : lerp(BORDER, 0xFF9090B0, hover);
        g.outline(x, y, w, 16, border);
        g.text(font, label, x + (w - font.width(label)) / 2, y + 4, TEXT, true);
    }

    public static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, double share, int c1, int c2) {
        g.fill(x, y, x + w, y + h, 0xFF24242F);
        int f = (int) Math.round(w * Math.max(0, Math.min(1, share)));
        if (f > 0) hgrad(g, x, y, x + f, y + h, c1, c2);
    }

    /** Small area chart of a series; the last point is highlighted. */
    public static void graph(GuiGraphicsExtractor g, int x, int y, int w, int h, java.util.List<Double> pts, int color) {
        g.fill(x, y, x + w, y + h, 0x30000000);
        for (int i = 1; i < 4; i++) g.fill(x, y + h * i / 4, x + w, y + h * i / 4 + 1, 0x14FFFFFF);
        if (pts.size() < 2) {
            g.text(net.minecraft.client.Minecraft.getInstance().font, "collecting data…", x + 4, y + h / 2 - 4, DIM, false);
            return;
        }
        double min = 0, max = 1;
        for (double p : pts) { max = Math.max(max, p); min = Math.min(min, p); }
        int n = pts.size(), lastY = y + h;
        for (int col = 0; col < w; col++) {
            double pos = (double) col / Math.max(1, w - 1) * (n - 1);
            int i = (int) pos;
            double v = i + 1 < n ? pts.get(i) + (pts.get(i + 1) - pts.get(i)) * (pos - i) : pts.get(n - 1);
            int py = y + h - 1 - (int) Math.round((v - min) / (max - min) * (h - 2));
            g.fill(x + col, py, x + col + 1, y + h, alpha(color, 0.18f));
            g.fill(x + col, Math.min(py, lastY), x + col + 1, Math.max(py, lastY) + 1, color);
            lastY = py;
        }
        g.fill(x + w - 2, lastY - 1, x + w + 1, lastY + 2, 0xFFFFFFFF);
    }

    private Ui() {}
}
