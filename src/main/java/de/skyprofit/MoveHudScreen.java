package de.skyprofit;

import de.skyprofit.core.Config;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * HUD editor: drag the widget, it snaps to edges and the screen center.
 * Mouse wheel or +/- scales, arrow keys nudge (Shift = 10px), R resets, Esc/Done saves.
 */
public class MoveHudScreen extends Screen {
    private static final int SNAP = 6;
    private final Screen parent;
    private boolean dragging;
    private double grabX, grabY;
    private boolean snapX, snapY, centerX, centerY;
    private int mouseX, mouseY;

    public MoveHudScreen(Screen parent) {
        super(Component.literal("Move HUD"));
        this.parent = parent;
    }

    private Config s() { return SkyProfitMod.config; }

    private int w() { return (int) Math.round(Hud.WIDTH * s().hudScale); }

    private int h() { return (int) Math.round(Hud.height() * s().hudScale); }

    @Override
    protected void init() {
        clamp();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        g.fill(0, 0, width, height, 0x60000000);

        // grid
        for (int x = 0; x < width; x += 20) g.fill(x, 0, x + 1, height, 0x14FFFFFF);
        for (int y = 0; y < height; y += 20) g.fill(0, y, width, y + 1, 0x14FFFFFF);

        // guide lines while snapping
        if (dragging && centerX) g.fill(width / 2, 0, width / 2 + 1, height, 0xFFFFC832);
        if (dragging && centerY) g.fill(0, height / 2, width, height / 2 + 1, 0xFFFFC832);
        if (dragging && snapX) g.fill(s().hudX == 0 ? 0 : width - 1, 0, s().hudX == 0 ? 1 : width, height, 0xFF55FF55);
        if (dragging && snapY) g.fill(0, s().hudY == 0 ? 0 : height - 1, width, s().hudY == 0 ? 1 : height, 0xFF55FF55);

        super.extractRenderState(g, mouseX, mouseY, delta);
        Hud.draw(g, font);

        boolean over = overWidget(mouseX, mouseY);
        g.outline(s().hudX - 1, s().hudY - 1, w() + 2, h() + 2, dragging ? 0xFFFFC832 : over ? 0xFFFFFFFF : 0x80FFFFFF);
        String info = s().hudX + ", " + s().hudY + "  ·  " + Math.round(s().hudScale * 100) + "%";
        int iy = s().hudY + h() + 4 + 10 > height ? s().hudY - 12 : s().hudY + h() + 4;
        g.text(font, info, s().hudX, iy, 0xFFFFC832, true);

        // help panel
        String[] help = {
                "§e§lHUD EDITOR",
                "§7Drag §fto move (snaps to edges & center)",
                "§7Scroll §for §f+ / - §7to resize",
                "§7Arrows §fnudge 1px, §7Shift §f10px",
                "§7R §freset   §7Esc §fdone"};
        int pw = 0;
        for (String l : help) pw = Math.max(pw, font.width(l));
        int hx = (width - pw) / 2, hy = height - help.length * 10 - 34;
        if (overlaps(hx - 6, hy - 6, pw + 12, help.length * 10 + 8)) hy = 8;
        g.fill(hx - 6, hy - 6, hx + pw + 6, hy + help.length * 10 + 2, 0xD0101016);
        g.outline(hx - 6, hy - 6, pw + 12, help.length * 10 + 8, 0xFF34344A);
        for (int i = 0; i < help.length; i++) g.text(font, help[i], hx, hy + i * 10, 0xFFFFFFFF, true);

        button(g, width / 2 - 92, height - 24, 60, "Reset");
        button(g, width / 2 - 28, height - 24, 56, s().hud ? "HUD: on" : "HUD: off");
        button(g, width / 2 + 32, height - 24, 60, "Done");
    }

    private boolean overlaps(int x, int y, int w, int h) {
        return s().hudX < x + w && s().hudX + w() > x && s().hudY < y + h && s().hudY + h() > y;
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, String label) {
        boolean hover = in(mouseX, mouseY, x, y, w, 16);
        g.fill(x, y, x + w, y + 16, hover ? 0xFF34344A : 0xFF24242F);
        g.outline(x, y, w, 16, hover ? 0xFF8888A0 : 0xFF34344A);
        g.text(font, label, x + (w - font.width(label)) / 2, y + 4, 0xFFEEEEEE, true);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean overWidget(double mx, double my) { return in(mx, my, s().hudX, s().hudY, w(), h()); }

    private void clamp() {
        s().hudX = Math.max(0, Math.min(s().hudX, width - w()));
        s().hudY = Math.max(0, Math.min(s().hudY, height - h()));
    }

    private void reset() {
        s().hudX = 6;
        s().hudY = 60;
        s().hudScale = 1.0;
        SkyProfitMod.changed();
    }

    private void scale(double step) {
        // keep the widget's center in place
        double cx = s().hudX + w() / 2.0, cy = s().hudY + h() / 2.0;
        s().hudScale = Math.round(Math.max(0.5, Math.min(2.5, s().hudScale + step)) * 10) / 10.0;
        s().hudX = (int) Math.round(cx - w() / 2.0);
        s().hudY = (int) Math.round(cy - h() / 2.0);
        clamp();
        SkyProfitMod.changed();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (in(mx, my, width / 2 - 92, height - 24, 60, 16)) { reset(); return true; }
        if (in(mx, my, width / 2 - 28, height - 24, 56, 16)) { s().hud = !s().hud; SkyProfitMod.changed(); return true; }
        if (in(mx, my, width / 2 + 32, height - 24, 60, 16)) { onClose(); return true; }
        if (overWidget(mx, my)) {
            dragging = true;
            grabX = mx - s().hudX;
            grabY = my - s().hudY;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!dragging) return super.mouseDragged(event, dragX, dragY);
        int x = (int) Math.round(event.x() - grabX), y = (int) Math.round(event.y() - grabY);
        int w = w(), h = h();
        snapX = snapY = centerX = centerY = false;
        if (Math.abs(x) < SNAP) { x = 0; snapX = true; }
        else if (Math.abs(x + w - width) < SNAP) { x = width - w; snapX = true; }
        else if (Math.abs(x + w / 2 - width / 2) < SNAP) { x = width / 2 - w / 2; centerX = true; }
        if (Math.abs(y) < SNAP) { y = 0; snapY = true; }
        else if (Math.abs(y + h - height) < SNAP) { y = height - h; snapY = true; }
        else if (Math.abs(y + h / 2 - height / 2) < SNAP) { y = height / 2 - h / 2; centerY = true; }
        s().hudX = x;
        s().hudY = y;
        clamp();
        SkyProfitMod.changed();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        snapX = snapY = centerX = centerY = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        scale(Math.signum(scrollY) * 0.1);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int step = event.hasShiftDown() ? 10 : 1;
        switch (event.key()) {
            case 262 -> s().hudX += step;   // right
            case 263 -> s().hudX -= step;   // left
            case 264 -> s().hudY += step;   // down
            case 265 -> s().hudY -= step;   // up
            case 82 -> reset();             // R
            case 61, 334 -> scale(0.1);     // + and keypad +
            case 45, 333 -> scale(-0.1);    // - and keypad -
            default -> { return super.keyPressed(event); }
        }
        clamp();
        SkyProfitMod.changed();
        return true;
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    public void removed() {
        SkyProfitMod.save();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
