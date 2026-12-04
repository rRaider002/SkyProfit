package de.skyprofit.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** All Hypixel text formats SkyProfit reads. */
public final class Parse {
    public record Gain(String name, long count) {}

    private static final Pattern SACK_LINE = Pattern.compile("^\\s*\\+([\\d,]+) (.+?) \\((.+?Sack)\\)\\s*$");
    private static final Pattern PURSE = Pattern.compile("^(?:Purse|Piggy): ([\\d,]+(?:\\.\\d+)?)");
    private static final Pattern MOVED = Pattern.compile("^Moved ([\\d,]+) (.+?) from your Sacks to your inventory\\.?$");

    public static String clean(String s) { return s.replaceAll("§.", ""); }

    public static boolean sackMessage(String line) { return clean(line).trim().startsWith("[Sacks]"); }

    /** "+12 Enchanted Rotten Flesh (Combat Sack)" lines of the sack hover. */
    public static List<Gain> sackHover(String hover) {
        List<Gain> out = new ArrayList<>();
        for (String l : clean(hover).split("\n")) {
            Matcher m = SACK_LINE.matcher(l);
            if (m.matches()) out.add(new Gain(m.group(2).trim(), Fmt.number(m.group(1)).longValue()));
        }
        return out;
    }

    public static Double purse(String scoreboardLine) {
        Matcher m = PURSE.matcher(clean(scoreboardLine).trim());
        if (!m.find()) return null;
        return Fmt.number(m.group(1));
    }

    /** Items taken out of sacks must not count as loot. */
    public static Gain movedFromSacks(String line) {
        Matcher m = MOVED.matcher(clean(line).trim());
        return m.matches() ? new Gain(m.group(2), Fmt.number(m.group(1)).longValue()) : null;
    }

    public static boolean slayerDone(String line) {
        String c = clean(line).trim();
        return !c.contains(": ") && (c.startsWith("SLAYER QUEST COMPLETE!") || c.startsWith("NICE! SLAYER BOSS SLAIN!"));
    }

    public static boolean slayerStarted(String line) {
        String c = clean(line).trim();
        return !c.contains(": ") && c.startsWith("SLAYER QUEST STARTED!");
    }

    public static boolean treeGift(String line) {
        String c = clean(line).trim().toUpperCase(java.util.Locale.ROOT);
        return !c.contains(": ") && c.contains("TREE GIFT");
    }

    public static boolean doubleHook(String line) {
        String c = clean(line).trim();
        return !c.contains(": ") && c.toLowerCase(java.util.Locale.ROOT).contains("double hook");
    }

    /** "⏣ Spider's Den" -> "Spider's Den" */
    public static String location(String scoreboardLine) {
        String c = clean(scoreboardLine).trim();
        if (c.startsWith("⏣") || c.startsWith("ф")) return c.substring(1).trim();
        return null;
    }

    private Parse() {}
}
