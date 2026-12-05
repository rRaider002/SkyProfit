package de.skyprofit;

import de.skyprofit.core.Activity;
import de.skyprofit.core.Config;
import de.skyprofit.core.Creatures;
import de.skyprofit.core.Parse;
import de.skyprofit.core.Session;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/** Watches inventory, sacks, purse, chat, blocks and movement. Read-only: it never clicks or sends anything. */
public class Watcher {
    public enum Status { RUNNING, PAUSED, AFK, OFF_SKYBLOCK, WAITING }

    private static final Set<String> CROPS = Set.of("wheat", "carrots", "potatoes", "beetroots", "nether_wart", "melon",
            "pumpkin", "sugar_cane", "cactus", "cocoa", "red_mushroom", "brown_mushroom", "sunflower", "rose_bush",
            "moonflower", "wild_rose");

    private Map<String, Long> inventory;
    private final Map<String, long[]> ignore = new HashMap<>(); // id -> {count, until}
    private Object level;
    private int levelTicks, noScreenTicks, screenCooldown;
    private Double purse;
    private double lastX, lastY, lastZ;
    private float lastYaw, lastPitch;
    private long lastMove = System.currentTimeMillis(), lastTick, lastBoss, expectCostUntil, lastHookGone, lastFishing;
    private double lastLoss;
    private long lastLossTime;
    private boolean hookOut;
    // sea creatures: one per reel (two on a double hook); the message can come just before or after the reel
    private final List<Object[]> pending = new ArrayList<>(); // {creature, time}
    private long lastReel, doubleHookAt;
    private int allowance;
    private Activity candidate = Activity.OTHER;
    private long candidateSince;
    public boolean paused;
    public Status status = Status.WAITING;
    public String location = "";
    public boolean onSkyblock, slayerQuest;
    public Activity activity = Activity.OTHER;
    /** Recent gains for the HUD animation: id -> time. */
    public final Map<String, Long> recent = new HashMap<>();

    private Config c() { return SkyProfitMod.config; }

    private Session s() { return SkyProfitMod.current(); }

    private static long now() { return System.currentTimeMillis(); }

    public void tick(Minecraft mc) {
        long now = now();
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
        fishing(mc, now);
        if (levelTicks % 20 == 0) {
            scoreboard(mc);
            detect(mc, now);
        }
        if (levelTicks % 2 == 0 && c().trackInventory) inventory(mc);

        Session s = s();
        if (paused) status = Status.PAUSED;
        else if (c().onlySkyblock && !onSkyblock) status = Status.OFF_SKYBLOCK;
        else if (c().afkSeconds > 0 && now - lastMove > c().afkSeconds * 1000L) status = Status.AFK;
        else if (s.empty()) status = Status.WAITING;
        else status = Status.RUNNING;

        if (status == Status.RUNNING) {
            s.activeMs += dt;
            long step = Math.max(SkyProfitMod.REFRESH, s.curveStep);
            // one point per second; when the graph gets long, halve its resolution so the whole session stays visible
            if (s.lastSample < 0 || s.activeMs - s.lastSample >= step) {
                s.lastSample = s.activeMs;
                s.curve.add(SkyProfitMod.profit(s));
                if (s.curve.size() > 600) {
                    List<Double> half = new ArrayList<>();
                    for (int i = 1; i < s.curve.size(); i += 2) half.add(s.curve.get(i));
                    s.curve = half;
                    s.curveStep = step * 2;
                }
            }
        }
        ignore.values().removeIf(v -> now > v[1]);
        recent.values().removeIf(t -> now - t > 4000);
    }

    // ---------------------------------------------------------------- activity
    /**
     * Every activity collects points from what you actually do (blocks you break, loot you get, fishing, slayer quest)
     * and a few from your tool and location. Points fade over ~30 seconds; the leader becomes the active tracker.
     */
    private final java.util.EnumMap<Activity, Double> score = new java.util.EnumMap<>(Activity.class);

    public void evidence(Activity a, double points) {
        if (a == null) return;
        if (a == Activity.FARMING && !Activity.inGarden(location)) return; // farming only counts on the Garden
        score.merge(a, points, Double::sum);
    }

    public Map<Activity, Double> scores() { return score; }

    public String lastTool, lastBlock = "", lastHint = "";

    private void detect(Minecraft mc, long now) {
        if (!c().lockedActivity.isEmpty()) {
            try { activity = Activity.valueOf(c().lockedActivity); return; } catch (RuntimeException ignored) { }
        }
        score.replaceAll((k, v) -> v * 0.95);
        if (!Activity.inGarden(location)) {
            score.remove(Activity.FARMING);
            if (activity == Activity.FARMING) activity = Activity.OTHER; // left the Garden
        }
        if (slayerQuest) evidence(Activity.SLAYER, 6);
        if (now - lastFishing < 15_000) evidence(Activity.FISHING, 5);
        lastTool = Market.id(mc.player.getMainHandItem());
        evidence(Activity.fromTool(lastTool), 2.5);
        evidence(Activity.fromLocation(location), 0.5);

        Activity best = null;
        double bestScore = 0;
        for (var e : score.entrySet()) if (e.getValue() > bestScore) { best = e.getKey(); bestScore = e.getValue(); }
        if (best == null || best == activity || bestScore < 3) return;
        double cur = score.getOrDefault(activity, 0.0);
        // switch when clearly ahead (or right away if the current tracker has nothing yet)
        if (bestScore > cur * 1.5 + 2 || SkyProfitMod.current(activity).empty()) activity = best;
    }

    /** Which activity a looted item hints at. */
    private static Activity itemHint(String id) {
        if (id.contains("LOG") || id.contains("WOOD") || id.contains("SAPLING") || id.contains("FIG") || id.contains("MANGROVE")) return Activity.FORAGING;
        if (id.matches(".*(WHEAT|CARROT|POTATO|MELON|PUMPKIN|CACTUS|SUGAR_CANE|COCOA|NETHER_STALK|NETHER_WART|MUSHROOM|SEEDS|SUNFLOWER|MOONFLOWER|WILD_ROSE|COMPOST|PEST|BEETROOT).*")) return Activity.FARMING;
        if (id.matches(".*(MITHRIL|GEMSTONE|ROUGH_|FLAWED_|FINE_|COBBLESTONE|COAL|IRON_INGOT|GOLD_INGOT|DIAMOND|REDSTONE|LAPIS|EMERALD|QUARTZ|GLACITE|TUNGSTEN|UMBER|HARD_STONE|TITANIUM|OBSIDIAN|SULPHUR|STARFALL|POWDER).*")) return Activity.MINING;
        return null;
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

    private void fishing(Minecraft mc, long now) {
        boolean out = mc.player.fishing != null;
        if (out || mc.player.getMainHandItem().getItem() instanceof FishingRodItem) lastFishing = now;
        if (hookOut && !out) reel(now);
        hookOut = out;
    }

    private void reel(long now) {
        lastHookGone = now;
        lastReel = now;
        allowance = now - doubleHookAt < 3000 ? 2 : 1;
        pending.removeIf(p -> now - (long) p[1] > 3000);
        for (Object[] p : new ArrayList<>(pending)) {
            if (allowance <= 0) break;
            caught((String) p[0]);
            allowance--;
        }
        pending.clear();
    }

    private void caught(String creature) {
        Session s = SkyProfitMod.current(Activity.FISHING);
        if (s.empty()) start(s);
        s.creatures.merge(creature, 1L, Long::sum);
        s.stat("Catches", 1);
        SkyProfitMod.changed();
        if (SkyProfitMod.debug) SkyProfitMod.feedback("§8counted §b" + creature);
    }

    private void creatureMessage(String line, long now) {
        if (now - lastFishing > 30_000 || !countsNow()) return;
        if (SkyProfitMod.debug) {
            SkyProfitMod.LOG.info("[SkyProfit] fishing chat: {}", Parse.clean(line));
        }
        if (Parse.doubleHook(line)) {
            stat(Activity.FISHING, "Double hooks", 1);
            if (now - lastReel < 3000) allowance++;
            else doubleHookAt = now;
            return;
        }
        String creature = Creatures.of(line);
        if (creature == null) return;
        if (now - lastReel < 3000) {
            if (allowance > 0) { allowance--; caught(creature); }
        } else {
            pending.removeIf(p -> now - (long) p[1] > 3000);
            if (pending.size() < 2) pending.add(new Object[] {creature, now});
        }
    }

    // ---------------------------------------------------------------- scoreboard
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
        boolean quest = false;
        for (String l : lines) {
            Double p = Parse.purse(l);
            if (p != null) now = p;
            String loc = Parse.location(l);
            if (loc != null) location = loc;
            if (Parse.clean(l).contains("Slayer Quest")) quest = true;
        }
        slayerQuest = quest;
        if (now == null) return;
        if (purse != null && levelTicks > 100 && c().trackPurse) {
            double gain = now - purse;
            long t = now();
            if (gain < 0) {
                if (t < expectCostUntil) cost(-gain);
                else { lastLoss = -gain; lastLossTime = t; }
            } else if (gain > 0 && gain < 25_000_000 && screenCooldown == 0 && countsNow()) {
                // big jumps are trades or bank withdrawals, not grinding
                Session s = s();
                if (s.empty()) start(s);
                s.coins += gain;
                recent.put("COINS", t);
                SkyProfitMod.changed();
            }
        }
        purse = now;
    }

    private void cost(double amount) {
        Session s = SkyProfitMod.current(Activity.SLAYER);
        if (s.empty()) start(s);
        s.costs += amount;
        expectCostUntil = 0;
        lastLoss = 0;
        SkyProfitMod.changed();
    }

    private boolean countsNow() {
        return !paused && (!c().onlySkyblock || onSkyblock);
    }

    private void start(Session s) {
        s.started = now();
        if (!location.isEmpty()) s.name = location;
        s.lastSample = -1;
    }

    // ---------------------------------------------------------------- chat
    public void chat(Component message) {
        String text = message.getString();
        long now = now();
        for (String line : text.split("\n")) {
            if (Parse.slayerStarted(line)) {
                // the spawn cost can show in the purse just before or after this message
                if (now - lastLossTime < 4000 && lastLoss > 0) cost(lastLoss);
                else expectCostUntil = now + 6000;
            }
            if (Parse.slayerDone(line) && now - lastBoss > 5000 && countsNow()) {
                lastBoss = now;
                Session s = SkyProfitMod.current(Activity.SLAYER);
                if (s.empty()) start(s);
                s.stat("Bosses", 1);
                SkyProfitMod.changed();
            }
            if (Parse.treeGift(line) && countsNow()) stat(Activity.FORAGING, "Trees", 1);
            creatureMessage(line, now);
        }

        Parse.Gain moved = Parse.movedFromSacks(text);
        if (moved != null) {
            String id = Market.idOfName(moved.name());
            ignore.merge(id, new long[] {moved.count(), now + 8000}, (a, b) -> new long[] {a[0] + b[0], b[1]});
            return;
        }
        if (!c().trackSacks || !Parse.sackMessage(text) || !countsNow()) return;
        List<Component> parts = new ArrayList<>();
        collect(message, parts);
        // Hypixel puts the same hover list on several parts of the message: read each list once
        Set<String> seen = new HashSet<>();
        for (Component part : parts) {
            if (part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText show) {
                String hover = show.value().getString();
                if (!seen.add(hover)) continue;
                for (Parse.Gain g : Parse.sackHover(hover)) gain(Market.idOfName(g.name()), g.count());
            }
        }
    }

    private void stat(Activity a, String key, long n) {
        Session s = SkyProfitMod.current(a);
        if (s.empty()) start(s);
        s.stat(key, n);
        SkyProfitMod.changed();
    }

    private static void collect(Component c, List<Component> out) {
        out.add(c);
        for (Component s : c.getSiblings()) collect(s, out);
    }

    // ---------------------------------------------------------------- blocks
    public void broke(BlockState state) {
        if (!countsNow()) return;
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        lastBlock = path;
        if (path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_stem") || path.endsWith("_hyphae")) {
            evidence(Activity.FORAGING, 3);
            stat(Activity.FORAGING, "Logs", 1);
        } else if (CROPS.contains(path) && Activity.inGarden(location)) {
            evidence(Activity.FARMING, 3);
            stat(Activity.FARMING, "Crops", 1);
        } else if (path.contains("ore") || path.contains("stone") || path.contains("glass") || path.contains("prismarine")
                || path.contains("wool") || path.contains("ice") || path.contains("clay") || path.contains("terracotta")
                || path.contains("obsidian") || path.contains("deepslate") || path.contains("netherrack")) {
            evidence(Activity.MINING, 2);
            if (activity == Activity.MINING) stat(Activity.MINING, "Blocks", 1);
        }
    }

    // ---------------------------------------------------------------- inventory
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
        Activity hint = itemHint(id);
        if (hint != null) lastHint = id + " -> " + hint.label;
        evidence(hint, 2);
        Session s = s();
        if (s.empty()) start(s);
        s.add(id, n);
        recent.put(id, now());
        SkyProfitMod.changed();
    }
}
