package de.skyprofit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import de.skyprofit.core.Activity;
import de.skyprofit.core.Config;
import de.skyprofit.core.Fmt;
import de.skyprofit.core.Session;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SkyProfitMod implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("skyprofit");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static Config config;
    public static final Watcher watcher = new Watcher();
    public static boolean debug;
    private static boolean dirty;
    private static int saveTimer;
    private static Screen toOpen;

    @Override
    public void onInitializeClient() {
        config = load();
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("skyprofit", "main"));
        KeyMapping menu = key("key.skyprofit.menu", InputConstants.KEY_P, cat);
        KeyMapping pause = key("key.skyprofit.pause", InputConstants.KEY_U, cat);
        KeyMapping hud = key("key.skyprofit.hud", InputConstants.KEY_Y, cat);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (menu.consumeClick()) toOpen = new MainScreen();
            while (pause.consumeClick()) togglePause();
            while (hud.consumeClick()) { config.hud = !config.hud; changed(); }
            if (toOpen != null && mc.gui.screen() == null) {
                mc.gui.setScreen(toOpen);
                toOpen = null;
            }
            Market.tick();
            watcher.tick(mc);
            if (dirty && ++saveTimer >= 100) save();
        });
        ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> watcher.broke(state));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) watcher.chat(message);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("skyprofit", "hud"), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (config.hud && mc.player != null && mc.gui.screen() == null
                    && (watcher.onSkyblock || !config.onlySkyblock || !current().empty())) Hud.draw(g, mc.font);
        });
        ClientCommandRegistrationCallback.EVENT.register((d, ctx) -> {
            for (String name : new String[] {"sp", "skyprofit"}) {
                d.register(ClientCommands.literal(name)
                        .executes(c -> { toOpen = new MainScreen(); return 1; })
                        .then(ClientCommands.literal("pause").executes(c -> { togglePause(); return 1; }))
                        .then(ClientCommands.literal("new").executes(c -> { newSessions(); feedback("All trackers saved and reset"); return 1; }))
                        .then(ClientCommands.literal("config").executes(c -> { toOpen = new ConfigScreen(null); return 1; }))
                        .then(ClientCommands.literal("debug").executes(c -> {
                            debug = !debug;
                            feedback("Debug " + (debug ? "§aon§f: fishing chat goes to latest.log, counted catches show here" : "§coff"));
                            return 1;
                        }))
                        .then(ClientCommands.literal("detect").executes(c -> {
                            Watcher w = watcher;
                            feedback("Active: §e" + w.activity.label + (config.lockedActivity.isEmpty() ? " §7(auto)" : " §7(locked)"));
                            StringBuilder sb = new StringBuilder();
                            w.scores().entrySet().stream().sorted(Map.Entry.<Activity, Double>comparingByValue().reversed())
                                    .forEach(e -> sb.append("§f").append(e.getKey().label).append(" §a")
                                            .append(String.format(java.util.Locale.US, "%.1f", e.getValue())).append("  "));
                            feedback("Points: " + sb);
                            feedback("Tool: §7" + w.lastTool + " §f-> §e" + (Activity.fromTool(w.lastTool) == null ? "nothing" : Activity.fromTool(w.lastTool).label));
                            feedback("Location: §7" + w.location + " §f-> §e" + (Activity.fromLocation(w.location) == null ? "nothing" : Activity.fromLocation(w.location).label));
                            feedback("Last block: §7" + w.lastBlock + "  §fLast loot hint: §7" + w.lastHint);
                            return 1;
                        }))
                        .then(ClientCommands.literal("sidebar").executes(c -> {
                            for (String l : Watcher.sidebar(Minecraft.getInstance())) c.getSource().sendFeedback(Component.literal("§7| §f" + l));
                            return 1;
                        })));
            }
        });
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category cat) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, InputConstants.Type.KEYSYM, code, cat));
    }

    public static void feedback(String text) {
        var p = Minecraft.getInstance().player;
        if (p != null) p.sendSystemMessage(Component.literal("§6[SkyProfit] §f" + text));
    }

    public static void togglePause() {
        watcher.paused = !watcher.paused;
        feedback(watcher.paused ? "§ePaused" : "§aResumed");
    }

    // ---- sessions ----
    public static Session current(Activity a) {
        return config.sessions.computeIfAbsent(a, k -> {
            Session n = new Session();
            n.activity = k.name();
            n.name = k.label;
            return n;
        });
    }

    public static Session current() { return current(watcher.activity); }

    // ---- values ----
    public static final long REFRESH = 30_000;
    private static final Map<Session, double[]> snapshots = new java.util.IdentityHashMap<>();

    /** Profit and coins/hour as shown: refreshed every 30 seconds so the numbers stay readable. {profit, perHour, time} */
    public static double[] display(Session s) {
        long now = System.currentTimeMillis();
        double[] d = snapshots.get(s);
        if (d == null || now - d[2] >= REFRESH || s.archived) {
            double p = profit(s);
            d = new double[] {p, s.perHour(p), now};
            snapshots.put(s, d);
        }
        return d;
    }

    public static double value(Session s, String id) {
        if (id.equals("COINS")) return s.coins;
        if (s.archived && s.finalValues.containsKey(id)) return s.finalValues.get(id);
        return Market.price(id) * s.items.getOrDefault(id, 0L);
    }

    public static double profit(Session s) {
        if (s.archived) return s.finalProfit;
        double sum = config.trackPurse ? s.coins : 0;
        if (config.subtractCosts) sum -= s.costs;
        for (var e : s.items.entrySet()) if (!config.hidden.contains(e.getKey())) sum += value(s, e.getKey());
        return sum;
    }

    /** Items (and coins) by value, hidden ones left out. */
    public static List<Map.Entry<String, Double>> sorted(Session s) {
        List<Map.Entry<String, Double>> out = new ArrayList<>();
        if (s.coins > 0 && config.trackPurse) out.add(Map.entry("COINS", s.coins));
        for (String id : s.items.keySet()) if (!config.hidden.contains(id)) out.add(Map.entry(id, value(s, id)));
        out.sort(Map.Entry.<String, Double>comparingByValue().reversed());
        return out;
    }

    /** Saves this activity's tracker to the history and starts it fresh. */
    public static void newSession(Activity a) {
        Session old = current(a);
        if (!old.empty() && old.activeMs > 30_000) {
            old.finalProfit = profit(old);
            for (String id : old.items.keySet()) old.finalValues.put(id, value(old, id));
            old.archived = true;
            config.history.add(0, old);
            if (config.history.size() > 100) config.history.remove(config.history.size() - 1);
        }
        config.sessions.remove(a);
        changed();
        save();
    }

    public static void newSessions() {
        for (Activity a : Activity.values()) if (config.sessions.containsKey(a)) newSession(a);
    }

    // ---- saving ----
    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("skyprofit.json"); }

    private static Config load() {
        if (!Files.exists(file())) return new Config();
        try {
            Config c = GSON.fromJson(Files.readString(file()), Config.class);
            if (c == null) return new Config();
            if (c.sessions == null) c.sessions = new java.util.EnumMap<>(Activity.class);
            if (c.session != null) {           // file from the first version: keep it as "Other"
                if (!c.session.empty()) {
                    c.session.activity = Activity.OTHER.name();
                    c.sessions.put(Activity.OTHER, c.session);
                }
                c.session = null;
            }
            for (Session s : c.history) s.archived = true;
            return c;
        } catch (Exception e) {
            LOG.error("[SkyProfit] save file broken, keeping a backup", e);
            try { Files.copy(file(), file().resolveSibling("skyprofit.broken.json"), StandardCopyOption.REPLACE_EXISTING); }
            catch (Exception ignored) { }
            return new Config();
        }
    }

    public static void changed() { dirty = true; }

    public static void save() {
        dirty = false;
        saveTimer = 0;
        try { Files.writeString(file(), GSON.toJson(config)); }
        catch (Exception e) { LOG.error("[SkyProfit] could not save", e); }
    }

    public static String summary(Session s) {
        double p = profit(s);
        return Fmt.coins(p) + " in " + Fmt.time(s.activeMs) + " (" + Fmt.coins(s.perHour(p)) + "/h)";
    }
}
