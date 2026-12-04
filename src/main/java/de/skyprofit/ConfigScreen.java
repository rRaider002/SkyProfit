package de.skyprofit;

import de.skyprofit.core.Config;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class ConfigScreen extends Screen {
    private static final int ROW = 22, C_TEXT = 0xFFEEEEEE, C_MUTED = 0xFF8C8C9C, C_ACCENT = 0xFFFFC832,
            C_BORDER = 0xFF34344A, C_GREEN = 0xFF55FF55, C_RED = 0xFFFF5555;

    private interface Entry {}
    private record Header(String text) implements Entry {}
    private record Toggle(String label, String help, Supplier<Boolean> get, Consumer<Boolean> set) implements Entry {}
    private record Slider(String label, String help, int min, int max, String unit, IntSupplier get, IntConsumer set) implements Entry {}
    private record Action(String label, String help, String button, boolean danger, Runnable run) implements Entry {}
    private record Field(String label, String help) implements Entry {}

    private final Screen parent;
    private final List<Entry> entries = new ArrayList<>();
    private int px, py, pw, ph, mouseX, mouseY;
    private double scroll;
    private Slider dragging;
    private Action armed;
    private long armedUntil;

    public ConfigScreen(Screen parent) {
        super(Component.literal("SkyProfit Settings"));
        this.parent = parent;
        Config s = SkyProfitMod.config;

        entries.add(new Header("Prices"));
        entries.add(new Toggle("Use sell offer prices", "Off = instant sell (safer), on = sell offer (higher)", () -> s.sellOffer, v -> s.sellOffer = v));
        entries.add(new Toggle("NPC price if higher", "Some items sell for more to NPCs than on the Bazaar", () -> s.npcIfHigher, v -> s.npcIfHigher = v));

        entries.add(new Header("Tracking"));
        entries.add(new Toggle("Count purse coins", "Coins gained in your purse (menus, trades, bank ignored)", () -> s.trackPurse, v -> s.trackPurse = v));
        entries.add(new Toggle("Subtract slayer costs", "Spawn costs lower the profit, like SkyHanni", () -> s.subtractCosts, v -> s.subtractCosts = v));
        entries.add(new Toggle("Count sack items", "Reads the [Sacks] chat message", () -> s.trackSacks, v -> s.trackSacks = v));
        entries.add(new Toggle("Count inventory pickups", "New items while no menu is open", () -> s.trackInventory, v -> s.trackInventory = v));
        entries.add(new Toggle("Only on SkyBlock", "Pause when you are not on SkyBlock", () -> s.onlySkyblock, v -> s.onlySkyblock = v));
        entries.add(new Slider("AFK pause after", "Time stops when you do not move (0 = never)", 0, 300, "s", () -> s.afkSeconds, v -> s.afkSeconds = v));

        entries.add(new Header("HUD"));
        entries.add(new Toggle("Show HUD", "Turns the widget on or off (key Y)", () -> s.hud, v -> s.hud = v));
        entries.add(new Toggle("Compact", "Only profit and coins per hour", () -> s.hudCompact, v -> s.hudCompact = v));
        entries.add(new Toggle("Activity stats", "Bosses, trees, sea creatures... in the HUD", () -> s.hudStats, v -> s.hudStats = v));
        entries.add(new Toggle("Profit graph", "Profit over time", () -> s.hudGraph, v -> s.hudGraph = v));
        entries.add(new Slider("Top items", "How many items the HUD lists", 0, 10, "", () -> s.hudItems, v -> s.hudItems = v));
        entries.add(new Slider("Background", "Opacity of the widget background", 0, 100, "%", () -> s.hudOpacity, v -> s.hudOpacity = v));
        entries.add(new Slider("Size", "Scale of the widget", 50, 250, "%",
                () -> (int) Math.round(s.hudScale * 100), v -> s.hudScale = Math.round(v / 10.0) / 10.0));
        entries.add(new Action("Position", "Drag the widget where you want it", "Move HUD", false,
                () -> minecraft.gui.setScreen(new MoveHudScreen(this))));

        entries.add(new Header("Data"));
        entries.add(new Action("New sessions", "Saves every tracker to the history and resets them", "New", true, SkyProfitMod::newSessions));
        entries.add(new Action("Unhide all items", "Counts every hidden item again", "Unhide", false, () -> s.hidden.clear()));
        entries.add(new Action("Clear history", "Deletes all saved sessions", "Clear", true, () -> s.history.clear()));
    }

    @Override
    protected void init() {
        pw = Math.min(width - 16, 380);
        ph = height - 16;
        px = (width - pw) / 2;
        py = 8;
    }

    private int top() { return py + 30; }
    private int bottom() { return py + ph - 28; }
    private int left() { return px + 12; }
    private int right() { return px + pw - 12; }
    private double maxScroll() { return Math.max(0, entries.size() * ROW - (bottom() - top())); }
    private int rowY(int i) { return top() + i * ROW - (int) scroll; }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // control rectangles (x, width) on the right side of each row
    private int toggleX() { return right() - 30; }
    private int sliderX() { return right() - 130; }
    private int buttonX() { return right() - 70; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        if (armed != null && System.currentTimeMillis() > armedUntil) armed = null;

        g.fill(0, 0, width, height, 0xA0000000);
        g.fillGradient(px, py, px + pw, py + ph, 0xF61B1B26, 0xF60C0C12);
        g.outline(px, py, pw, ph, C_BORDER);
        for (int x = px + 1; x < px + pw - 1; x += 2) {
            float t = (float) (x - px) / pw;
            int gg = (int) (0xC8 + (0x8A - 0xC8) * t), b = (int) (0x32 + (0x2A - 0x32) * t);
            g.fill(x, py, Math.min(x + 2, px + pw - 1), py + 1, 0xFFFF0000 | gg << 8 | b);
        }
        g.text(font, "§l⚙ SKYPROFIT SETTINGS", px + 12, py + 10, C_ACCENT, true);
        g.fill(px + 12, py + 22, px + pw - 12, py + 23, C_BORDER);

        String hoverHelp = null;
        g.enableScissor(px + 1, top(), px + pw - 1, bottom());
        for (int i = 0; i < entries.size(); i++) {
            int y = rowY(i);
            if (y + ROW < top() || y > bottom()) continue;
            Entry e = entries.get(i);
            boolean over = in(mouseX, mouseY, left(), y, right() - left(), ROW) && mouseY >= top() && mouseY < bottom();

            if (e instanceof Header h) {
                g.text(font, "§l" + h.text().toUpperCase(), left(), y + 10, C_ACCENT, true);
                g.fill(left() + font.width("§l" + h.text().toUpperCase()) + 6, y + 14, right(), y + 15, C_BORDER);
                continue;
            }
            if (over) g.fill(left() - 4, y, right() + 4, y + ROW, 0xFF1E1E28);

            String label = switch (e) {
                case Toggle t -> t.label();
                case Slider s -> s.label();
                case Action a -> a.label();
                case Field f -> f.label();
                default -> "";
            };
            String help = switch (e) {
                case Toggle t -> t.help();
                case Slider s -> s.help();
                case Action a -> a.help();
                case Field f -> f.help();
                default -> "";
            };
            if (over) hoverHelp = help;
            g.text(font, label, left(), y + 7, C_TEXT, true);

            if (e instanceof Toggle t) {
                boolean on = t.get().get();
                int x = toggleX(), ty = y + 5;
                g.fill(x, ty, x + 26, ty + 12, on ? 0xFF1F7A35 : 0xFF3A2A2E);
                g.outline(x, ty, 26, 12, on ? C_GREEN : 0xFF6A4A50);
                int kx = on ? x + 15 : x + 1;
                g.fill(kx, ty + 1, kx + 10, ty + 11, on ? C_GREEN : 0xFFAA8890);
            } else if (e instanceof Slider s) {
                int x = sliderX(), sy = y + 10, w = 90, v = s.get().getAsInt();
                double share = (double) (v - s.min()) / (s.max() - s.min());
                g.fill(x, sy, x + w, sy + 2, 0xFF2A2A36);
                g.fill(x, sy, x + (int) (w * share), sy + 2, C_ACCENT);
                int kx = x + (int) (w * share) - 3;
                g.fill(kx, sy - 4, kx + 6, sy + 6, dragging == s ? 0xFFFFFFFF : 0xFFDDDDDD);
                String val = v + s.unit();
                g.text(font, val, right() - font.width(val), y + 7, C_TEXT, true);
            } else if (e instanceof Action a) {
                boolean isArmed = armed == a;
                String text = isArmed ? "Sure?" : a.button();
                int x = buttonX();
                boolean hover = in(mouseX, mouseY, x, y + 3, 70, 16);
                int fill = isArmed ? 0xFF7A1F1F : hover ? 0xFF34344A : 0xFF24242F;
                g.fill(x, y + 3, x + 70, y + 19, fill);
                g.outline(x, y + 3, 70, 16, a.danger() ? (hover || isArmed ? C_RED : 0xFF6A3A3A) : hover ? 0xFF8888A0 : C_BORDER);
                g.text(font, text, x + (70 - font.width(text)) / 2, y + 7, a.danger() ? 0xFFFF9090 : C_TEXT, true);
            }
        }
        g.disableScissor();

        g.fill(px + 1, bottom(), px + pw - 1, bottom() + 1, C_BORDER);
        String foot = hoverHelp != null ? hoverHelp : "Settings are saved automatically";
        g.text(font, font.plainSubstrByWidth(foot, pw - 100), px + 12, py + ph - 18, C_MUTED, false);
        boolean hb = in(mouseX, mouseY, px + pw - 72, py + ph - 22, 60, 16);
        g.fill(px + pw - 72, py + ph - 22, px + pw - 12, py + ph - 6, hb ? 0xFF2A7A3A : 0xFF1F5E2A);
        g.outline(px + pw - 72, py + ph - 22, 60, 16, 0xFF4FD35F);
        g.text(font, "Done", px + pw - 42 - font.width("Done") / 2, py + ph - 18, C_TEXT, true);

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private void setSlider(Slider s, double mx) {
        double share = Math.max(0, Math.min(1, (mx - sliderX()) / 90.0));
        s.set().accept((int) Math.round(s.min() + share * (s.max() - s.min())));
        SkyProfitMod.changed();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (in(mx, my, px + pw - 72, py + ph - 22, 60, 16)) { onClose(); return true; }
        if (my >= top() && my < bottom()) {
            for (int i = 0; i < entries.size(); i++) {
                int y = rowY(i);
                if (my < y || my >= y + ROW) continue;
                Entry e = entries.get(i);
                if (e instanceof Toggle t && in(mx, my, left(), y, right() - left(), ROW)) {
                    t.set().accept(!t.get().get());
                    SkyProfitMod.changed();
                    return true;
                }
                if (e instanceof Slider s && in(mx, my, sliderX() - 4, y, 98, ROW)) {
                    dragging = s;
                    setSlider(s, mx);
                    return true;
                }
                if (e instanceof Action a && in(mx, my, buttonX(), y + 3, 70, 16)) {
                    if (a.danger() && armed != a) {
                        armed = a;
                        armedUntil = System.currentTimeMillis() + 3000;
                    } else {
                        armed = null;
                        a.run().run();
                        SkyProfitMod.changed();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging != null) { setSlider(dragging, event.x()); return true; }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - scrollY * ROW));
        return true;
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    public void removed() { SkyProfitMod.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
