package de.skyprofit.core;

import java.util.Locale;

public final class Names {
    /** Comparable form of an item name. */
    public static String key(String raw) {
        return Parse.clean(raw).toLowerCase(Locale.ROOT).replace("'", "").replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** ENCHANTED_ROTTEN_FLESH -> Enchanted Rotten Flesh */
    public static String pretty(String id) {
        String s = id;
        if (s.startsWith("ENCHANTMENT_")) s = s.substring(12);
        if (s.contains(";")) s = s.substring(0, s.indexOf(';'));
        StringBuilder b = new StringBuilder();
        for (String w : s.toLowerCase(Locale.ROOT).split("_")) {
            if (w.isEmpty()) continue;
            if (!b.isEmpty()) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }

    private Names() {}
}
