package de.skyprofit.core;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Sea creatures and the words that identify their catch message. Longer names first so "Night Squid" beats "Squid". */
public final class Creatures {
    private record C(String name, String match) {}

    private static final List<C> ALL = java.util.stream.Stream.of(
            "Squid", "Night Squid", "Sea Walker", "Sea Guardian", "Sea Witch", "Sea Archer", "Rider of the Deep", "Catfish",
            "Carrot King", "Agarimoo", "Sea Leech", "Guardian Defender", "Deep Sea Protector", "Water Hydra", "Sea Emperor",
            "Loch Emperor", "Oasis Rabbit", "Oasis Sheep", "Water Worm", "Poisoned Water Worm", "Abyssal Miner",
            "Magma Slug", "Moogma", "Lava Leech", "Pyroclastic Worm", "Lava Flame", "Fire Eel", "Taurus", "Thunder",
            "Lord Jawbus", "Plhlegblast", "Flaming Worm", "Lava Blaze", "Lava Pigman", "Fried Chicken", "Fireproof Witch",
            "Fiery Scuttler", "Ragnarok", "Scarecrow", "Nightmare", "Werewolf", "Phantom Fisher", "Frozen Steve", "Grinch",
            "Nutcracker", "Reindrake", "Nurse Shark", "Blue Shark", "Tiger Shark", "Great White Shark", "Trash Gobbler",
            "Dumpster Diver", "Banshee", "Bayou Sludge", "Alligator", "Titanoboa", "Blue Ringed Octopus", "Wiki Tiki",
            "Frog Man", "Snapping Turtle", "Wetwing", "Tadgang", "Mithril Grubber", "Ent")
            .map(n -> new C(n, n.toLowerCase(Locale.ROOT)))
            .sorted(Comparator.comparingInt((C c) -> -c.name().length()))
            .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));

    static {
        // catch messages that do not contain the name
        ALL.add(0, new C("Grim Reaper", "manifestation of death"));
        ALL.add(0, new C("Yeti", "what is this creature"));
        ALL.add(0, new C("Frosty", "it's a snowman"));
    }

    /** The creature a catch message is about, or null. Player chat (with ": ") never matches. */
    public static String of(String message) {
        String m = Parse.clean(message).trim();
        if (m.contains(": ") || m.length() > 140) return null;
        String l = m.toLowerCase(Locale.ROOT);
        for (C c : ALL) {
            int i = l.indexOf(c.match());
            if (i < 0) continue;
            // whole words only ("Squid" must not match "Squidward")
            int end = i + c.match().length();
            boolean before = i == 0 || !Character.isLetter(l.charAt(i - 1));
            boolean after = end >= l.length() || !Character.isLetter(l.charAt(end));
            if (before && after) return c.name();
        }
        return null;
    }

    private Creatures() {}
}
