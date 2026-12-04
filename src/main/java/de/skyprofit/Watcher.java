package de.skyprofit;

import de.skyprofit.core.Config;
import de.skyprofit.core.Parse;
import de.skyprofit.core.Session;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/** Watches inventory, sacks, purse and movement. Read-only: it never clicks or sends anything. */
public class Watcher {
    public enum Status { RUNNING, PAUSED, AFK, OFF_SKYBLOCK, WAITING }

    private Map<String, Long> inventory;
    private final Map<String, long[]> ignore = new HashMap<>(); // id -> {count, until}
    private Object level;
    private int levelTicks, noScreenTicks, screenCooldown;
    private Double purse;
    private double lastX, lastY, lastZ;
    private float lastYaw, lastPitch;
    private long lastMove = System.currentTimeMillis(), lastTick, lastSample;
    public boolean paused;
    public Status status = Status.WAITING;
    public String location = "";
    public boolean onSkyblock;
    /** Recent gains for the HUD animation: id -> time. */
    public final Map<String, Long> recent = new HashMap<>();

    private Config c() { return SkyProfitMod.config; }

    private long step() { return Math.max(1000, s().curveStep); }

    private Session s() { return c().session; }

    public void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        long dt = lastTick == 0 ? 0 : Math.min(1000, now - lastTick);
        lastTick = now;
        if (mc.player == null || mc.level == null) {
            inventory = null;
            level = null;
            purse = null;
            status = Status.WAITING;
            return;
        }
        if (mc.level != level) {
            level = mc.level;
            levelTicks = 0;
            inventory = null;
            purse = null;
        }
        levelTicks++;
        boolean screen = mc.gui.screen() != null;
        noScreenTicks = screen ? 0 : noScreenTicks + 1;
        // containers (bazaar, NPC shop, AH, bank) change purse and inventory: ignore a moment after them
        screenCooldown = screen ? 60 : Math.max(0, screenCooldown - 1);

        movement(mc, now);
        if (levelTicks % 20 == 0) scoreboard(mc);
        if (levelTicks % 10 == 0 && c().trackInventory) inventory(mc);

        if (paused) status = Status.PAUSED;
        else if (c().onlySkyblock && !onSkyblock) status = Status.OFF_SKYBLOCK;
        else if (c().afkSeconds > 0 && now - lastMove > c().afkSeconds * 1000L) status = Status.AFK;
        else if (s().empty()) status = Status.WAITING;
        else status = Status.RUNNING;

        if (status == Status.RUNNING) {
            s().activeMs += dt;
            // one point per second; when the graph gets long, halve its resolution so the whole session stays visible
            if (s().activeMs - lastSample >= step() || s().curve.isEmpty()) {
                lastSample = s().activeMs;
                s().curve.add(SkyProfitMod.profit(s()));
                if (s().curve.size() > 600) {
                    List<Double> half = new ArrayList<>();
                    for (int i = 1; i < s().curve.size(); i += 2) half.add(s().curve.get(i));
                    s().curve = half;
                    s().curveStep = step() * 2;
                }
            }
        }
        ignore.values().removeIf(v -> now > v[1]);
        recent.values().removeIf(t -> now - t > 4000);
    }

    private void movement(Minecraft mc, long now) {
        var p = mc.player;
        if (Math.abs(p.getX() - lastX) > 0.05 || Math.abs(p.getY() - lastY) > 0.05 || Math.abs(p.getZ() - lastZ) > 0.05
                || Math.abs(p.getYRot() - lastYaw) > 1 || Math.abs(p.getXRot() - lastPitch) > 1) {
            lastMove = now;
        }
        lastX = p.getX(); lastY = p.getY(); lastZ = p.getZ();
        lastYaw = p.getYRot(); lastPitch = p.getXRot();
    }

    /** Sidebar lines, top to bottom. */
    public static List<String> sidebar(Minecraft mc) {
        List<String> out = new ArrayList<>();
        Scoreboard sb = mc.player.connection.scoreboard();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj == null) return out;
        out.add(obj.getDisplayName().getString());
        List<PlayerScoreEntry> entries = new ArrayList<>(sb.listPlayerScores(obj));
        entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed());
        for (PlayerScoreEntry e : entries) {
            PlayerTeam team = sb.getPlayersTeam(e.owner());
            out.add(PlayerTeam.formatNameForTeam(team, e.ownerName()).getString());
        }
        return out;
    }

    private void scoreboard(Minecraft mc) {
        List<String> lines;
        try {
            lines = sidebar(mc);
        } catch (RuntimeException e) {
            return;
        }
        onSkyblock = !lines.isEmpty() && Parse.clean(lines.get(0)).toUpperCase().contains("SKYBLOCK");
        Double now = null;
        for (String l : lines) {
            Double p = Parse.purse(l);
            if (p != null) now = p;
            String loc = Parse.location(l);
            if (loc != null) location = loc;
        }
        if (now == null) return;
        if (purse != null && c().trackPurse && screenCooldown == 0 && levelTicks > 100 && countsNow()) {
            double gain = now - purse;
            // big jumps are trades or bank withdrawals, not grinding
            if (gain > 0 && gain < 25_000_000) {
                if (s().empty()) start();
                s().coins += gain;
                recent.put("COINS", System.currentTimeMillis());
                SkyProfitMod.changed();
            }
        }
        purse = now;
    }

    private boolean countsNow() {
        return !paused && (!c().onlySkyblock || onSkyblock);
    }

    private void start() {
        s().started = System.currentTimeMillis();
        if (!location.isEmpty()) s().name = location;
        lastSample = 0;
    }

    public void chat(Component message) {
        String text = message.getString();
        Parse.Gain moved = Parse.movedFromSacks(text);
        if (moved != null) {
            String id = Market.idOfName(moved.name());
            ignore.merge(id, new long[] {moved.count(), System.currentTimeMillis() + 8000},
                    (a, b) -> new long[] {a[0] + b[0], b[1]});
            return;
        }
        if (!c().trackSacks || !Parse.sackMessage(text) || !countsNow()) return;
        List<Component> parts = new ArrayList<>();
        collect(message, parts);
        // Hypixel puts the same hover list on several parts of the message: read each list once
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Component part : parts) {
            if (part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText show) {
                String hover = show.value().getString();
                if (!seen.add(hover)) continue;
                for (Parse.Gain g : Parse.sackHover(hover)) gain(Market.idOfName(g.name()), g.count());
            }
        }
    }

    private static void collect(Component c, List<Component> out) {
        out.add(c);
        for (Component s : c.getSiblings()) collect(s, out);
    }

    private void inventory(Minecraft mc) {
        Map<String, Long> current = new HashMap<>();
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            String id = Market.id(stack);
            if (id != null) current.merge(id, (long) stack.getCount(), Long::sum);
        }
        if (inventory != null && levelTicks > 200 && noScreenTicks > 40 && screenCooldown == 0 && countsNow()) {
            for (var e : current.entrySet()) {
                long diff = e.getValue() - inventory.getOrDefault(e.getKey(), 0L);
                if (diff <= 0 || e.getKey().equals("SKYBLOCK_MENU")) continue;
                long[] ig = ignore.get(e.getKey());
                if (ig != null) {
                    long take = Math.min(diff, ig[0]);
                    diff -= take;
                    ig[0] -= take;
                }
                gain(e.getKey(), diff);
            }
        }
        inventory = current;
    }

    private void gain(String id, long n) {
        if (n <= 0) return;
        if (s().empty()) start();
        s().add(id, n);
        recent.put(id, System.currentTimeMillis());
        SkyProfitMod.changed();
    }
}
