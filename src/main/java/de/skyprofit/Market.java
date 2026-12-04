package de.skyprofit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.skyprofit.core.Names;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;

/** Prices (Bazaar, lowest BIN, NPC), item names and icons. All downloads run in the background. */
public final class Market {
    private static final String BAZAAR = "https://api.hypixel.net/v2/skyblock/bazaar";
    private static final String BIN = "https://moulberry.codes/lowestbin.json";
    private static final String ITEMS = "https://api.hypixel.net/v2/resources/skyblock/items";
    private static final String[] TIERS = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"};

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final Map<String, double[]> bazaar = new ConcurrentHashMap<>();   // id -> {instant sell, sell offer}
    private static final Map<String, Double> bin = new ConcurrentHashMap<>();
    private static final Map<String, JsonObject> items = new ConcurrentHashMap<>();  // id -> api entry
    private static final Map<String, String> byName = new ConcurrentHashMap<>();    // name key -> id
    private static final Map<String, ItemStack> icons = new HashMap<>();
    private static long lastBazaar, lastBin, lastItems;
    public static volatile long updated;

    // ---- downloads ----
    public static void tick() {
        long now = System.currentTimeMillis();
        if (now - lastItems > 6 * 3_600_000L) { lastItems = now; load(ITEMS, "skyprofit-items.json", Market::parseItems); }
        if (now - lastBazaar > 180_000) { lastBazaar = now; load(BAZAAR, null, Market::parseBazaar); }
        if (now - lastBin > 300_000) { lastBin = now; load(BIN, "skyprofit-bin.json", Market::parseBin); }
    }

    private static void load(String url, String cache, Consumer<JsonElement> parser) {
        Path file = cache == null ? null : FabricLoader.getInstance().getConfigDir().resolve(cache);
        if (file != null && Files.exists(file) && (cache.contains("items") ? items.isEmpty() : bin.isEmpty())) {
            try { parser.accept(JsonParser.parseString(Files.readString(file))); } catch (Exception ignored) { }
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "SkyProfit").build();
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenAccept(r -> {
            if (r.statusCode() != 200) return;
            parser.accept(JsonParser.parseString(r.body()));
            updated = System.currentTimeMillis();
            if (file != null) try { Files.writeString(file, r.body()); } catch (Exception ignored) { }
        }).exceptionally(e -> {
            SkyProfitMod.LOG.warn("[SkyProfit] download failed: {} ({})", url, e.toString());
            return null;
        });
    }

    private static void parseItems(JsonElement root) {
        JsonArray arr = root.getAsJsonObject().getAsJsonArray("items");
        for (JsonElement el : arr) {
            JsonObject o = el.getAsJsonObject();
            if (!o.has("id")) continue;
            String id = o.get("id").getAsString();
            items.put(id, o);
            if (o.has("name")) byName.putIfAbsent(Names.key(o.get("name").getAsString()), id);
        }
        Minecraft.getInstance().execute(icons::clear);
    }

    private static void parseBazaar(JsonElement root) {
        JsonObject products = root.getAsJsonObject().getAsJsonObject("products");
        for (var e : products.entrySet()) {
            JsonObject q = e.getValue().getAsJsonObject().getAsJsonObject("quick_status");
            if (q == null) continue;
            bazaar.put(e.getKey(), new double[] {q.get("sellPrice").getAsDouble(), q.get("buyPrice").getAsDouble()});
        }
    }

    private static void parseBin(JsonElement root) {
        for (var e : root.getAsJsonObject().entrySet()) bin.put(e.getKey(), e.getValue().getAsDouble());
    }

    public static boolean ready() { return !bazaar.isEmpty() || !bin.isEmpty(); }

    // ---- prices ----
    public static double npc(String id) {
        JsonObject o = items.get(id);
        return o != null && o.has("npc_sell_price") ? o.get("npc_sell_price").getAsDouble() : 0;
    }

    public static boolean onBazaar(String id) { return bazaar.containsKey(id); }

    public static double price(String id) {
        var c = SkyProfitMod.config;
        double v = 0;
        double[] b = bazaar.get(id);
        if (b != null) v = c.sellOffer ? b[1] : b[0];
        else {
            Double l = bin.get(id);
            if (l != null) v = l;
        }
        double npc = npc(id);
        if (v <= 0 || c.npcIfHigher) v = Math.max(v, npc);
        return v;
    }

    // ---- ids and names ----
    public static String idOfName(String name) {
        String id = byName.get(Names.key(name));
        return id != null ? id : Names.key(name).toUpperCase(Locale.ROOT).replace(' ', '_');
    }

    public static String name(String id) {
        if (id.contains(";")) {
            String[] p = id.split(";");
            int t = Integer.parseInt(p[1]);
            return (t >= 0 && t < TIERS.length ? Names.pretty(TIERS[t]) + " " : "") + Names.pretty(p[0]) + " Pet";
        }
        JsonObject o = items.get(id);
        if (o != null && o.has("name")) return o.get("name").getAsString();
        return Names.pretty(id);
    }

    public static int tierColor(String id) {
        String tier = "";
        if (id.contains(";")) {
            int t = Integer.parseInt(id.split(";")[1]);
            if (t >= 0 && t < TIERS.length) tier = TIERS[t];
        } else {
            JsonObject o = items.get(id);
            if (o != null && o.has("tier")) tier = o.get("tier").getAsString();
        }
        return switch (tier) {
            case "UNCOMMON" -> 0xFF55FF55;
            case "RARE" -> 0xFF5555FF;
            case "EPIC" -> 0xFFAA00AA;
            case "LEGENDARY" -> 0xFFFFAA00;
            case "MYTHIC" -> 0xFFFF55FF;
            case "DIVINE" -> 0xFF55FFFF;
            case "SPECIAL", "VERY_SPECIAL" -> 0xFFFF5555;
            default -> 0xFFFFFFFF;
        };
    }

    /** SkyBlock id of a real item, in the format the price lists use. */
    public static String id(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag tag = data.copyTag();
        String id = tag.getStringOr("id", "");
        if (id.isEmpty()) return null;
        switch (id) {
            case "ENCHANTED_BOOK" -> {
                CompoundTag ench = tag.getCompoundOrEmpty("enchantments");
                if (ench.keySet().size() == 1) {
                    String n = ench.keySet().iterator().next();
                    return "ENCHANTMENT_" + n.toUpperCase(Locale.ROOT) + "_" + ench.getIntOr(n, 1);
                }
            }
            case "PET" -> {
                try {
                    JsonObject p = JsonParser.parseString(tag.getStringOr("petInfo", "")).getAsJsonObject();
                    int t = java.util.Arrays.asList(TIERS).indexOf(p.get("tier").getAsString());
                    return p.get("type").getAsString() + ";" + Math.max(0, t);
                } catch (RuntimeException ignored) { }
            }
            default -> { }
        }
        return id;
    }

    // ---- icons ----
    public static ItemStack icon(String id) {
        return icons.computeIfAbsent(id, Market::buildIcon);
    }

    private static ItemStack buildIcon(String id) {
        if (id.startsWith("ENCHANTMENT_")) return new ItemStack(Items.ENCHANTED_BOOK);
        if (id.contains(";")) {
            ItemStack egg = vanilla(id.split(";")[0].toLowerCase(Locale.ROOT) + "_spawn_egg");
            return egg.isEmpty() ? new ItemStack(Items.BONE) : egg;
        }
        JsonObject e = items.get(id);
        if (e == null) return new ItemStack(Items.PAPER);
        ItemStack s = vanilla(material(e));
        if (s.is(Items.PLAYER_HEAD)) skin(s, e);
        if (e.has("item_model")) {
            Identifier model = Identifier.tryParse(e.get("item_model").getAsString());
            if (model != null && Minecraft.getInstance().getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath(model.getNamespace(), "items/" + model.getPath() + ".json")).isPresent()) {
                if (s.isEmpty()) s = new ItemStack(Items.PAPER);
                s.set(DataComponents.ITEM_MODEL, model);
            }
        }
        if (s.isEmpty()) s = new ItemStack(Items.PAPER);
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);   // lets texture packs (FurfSky via Catharsis) recognise it
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return s;
    }

    private static String material(JsonObject e) {
        if (!e.has("material")) return "";
        String m = e.get("material").getAsString().toLowerCase(Locale.ROOT);
        return switch (m) {
            case "skull_item" -> "player_head";
            case "ink_sack" -> "ink_sac";
            case "wood_sword" -> "wooden_sword";
            case "gold_sword" -> "golden_sword";
            case "gold_ingot" -> "gold_ingot";
            case "watch" -> "clock";
            case "raw_fish" -> "cod";
            case "eye_of_ender" -> "ender_eye";
            case "fireball" -> "fire_charge";
            case "sulphur" -> "gunpowder";
            case "log" -> "oak_log";
            case "wool" -> "white_wool";
            case "enchanted_book" -> "enchanted_book";
            default -> m;
        };
    }

    public static ItemStack vanilla(String path) {
        Identifier id = Identifier.tryParse("minecraft:" + path);
        if (id == null || path.isEmpty()) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.getValue(id);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static void skin(ItemStack stack, JsonObject e) {
        if (!e.has("skin")) return;
        try {
            JsonElement skin = e.get("skin");
            String value = skin.isJsonObject() ? skin.getAsJsonObject().get("value").getAsString() : skin.getAsString();
            JsonObject prop = new JsonObject();
            prop.addProperty("name", "textures");
            prop.addProperty("value", value);
            JsonArray props = new JsonArray();
            props.add(prop);
            JsonObject profile = new JsonObject();
            profile.addProperty("name", "SkyProfit");
            JsonArray uuid = new JsonArray();
            int h = value.hashCode();
            uuid.add(h); uuid.add(0x53500000); uuid.add(~h); uuid.add(0x4242);
            profile.add("id", uuid);
            profile.add("properties", props);
            ResolvableProfile.CODEC.parse(JsonOps.INSTANCE, profile).result()
                    .ifPresent(p -> stack.set(DataComponents.PROFILE, p));
        } catch (RuntimeException ignored) { }
    }

    private Market() {}
}
