package de.skyprofit.core;

import java.util.List;
import java.util.Locale;

public enum Activity {
    SLAYER("Slayer", "⚔", 0xFFFF5A5A, "diamond_sword"),
    FISHING("Fishing", "≈", 0xFF4FC3F7, "fishing_rod"),
    MINING("Mining", "⛏", 0xFF9FA8FF, "diamond_pickaxe"),
    FARMING("Farming", "✿", 0xFF8BE04E, "golden_hoe"),
    FORAGING("Foraging", "♣", 0xFFD39A55, "diamond_axe"),
    OTHER("Other", "✦", 0xFFFFC832, "chest");

    public final String label, symbol, icon;
    public final int color;

    Activity(String label, String symbol, int color, String icon) {
        this.label = label;
        this.symbol = symbol;
        this.color = color;
        this.icon = icon;
    }

    private static final List<String> MINING_PLACES = List.of("dwarven", "crystal", "glacite", "mineshaft", "gold mine",
            "deep caverns", "royal mines", "lava springs", "cliffside veins", "rampart", "upper mines", "divan", "goblin",
            "jungle temple", "mithril", "precursor", "magma fields", "fairy grotto", "forge", "great ice wall", "far reserve",
            "gunpowder mines", "obsidian sanctuary", "diamond reserve", "slimehill", "pigmen", "lapis quarry", "mist");
    private static final List<String> FARMING_PLACES = List.of("garden", "plot", "barn");

    /** Farming is only tracked on your Garden. */
    public static boolean inGarden(String loc) {
        if (loc == null) return false;
        String l = loc.toLowerCase(Locale.ROOT);
        for (String p : FARMING_PLACES) if (l.contains(p)) return true;
        return false;
    }
    private static final List<String> FORAGING_PLACES = List.of("park", "birch", "spruce", "dark thicket", "savanna",
            "jungle island", "howling cave", "galatea", "moonglade", "tangleburg", "wetlands", "drowned", "fusion house",
            "murkwater", "evergreen", "stride", "dive-ember", "reefguard", "kelpwoven", "side-coast");

    /** Guess from the held tool's SkyBlock id. */
    public static Activity fromTool(String id) {
        if (id == null) return null;
        String s = id.toUpperCase(Locale.ROOT);
        if (s.contains("ROD")) return FISHING;
        if (s.contains("PICKAXE") || s.contains("DRILL") || s.contains("GAUNTLET") || s.contains("PICKONIMBUS")) return MINING;
        if ((s.contains("AXE") && !s.contains("PICKAXE")) || s.contains("TREECAPITATOR")) return FORAGING;
        if (s.contains("HOE") || s.contains("DICER") || s.contains("CHOPPER") || s.contains("FUNGI_CUTTER")
                || s.contains("CACTUS_KNIFE") || s.contains("MELON_DICER") || s.contains("PUMPKIN_DICER")) return FARMING;
        return null;
    }

    public static Activity fromLocation(String loc) {
        if (loc == null || loc.isEmpty()) return null;
        String l = loc.toLowerCase(Locale.ROOT);
        for (String p : MINING_PLACES) if (l.contains(p)) return MINING;
        for (String p : FARMING_PLACES) if (l.contains(p)) return FARMING;
        for (String p : FORAGING_PLACES) if (l.contains(p)) return FORAGING;
        return null;
    }
}
