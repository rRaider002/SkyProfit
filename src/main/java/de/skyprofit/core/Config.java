package de.skyprofit.core;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Everything saved to config/skyprofit.json. */
public class Config {
    public Session session;                                    // old single session, moved into sessions on load
    public Map<Activity, Session> sessions = new EnumMap<>(Activity.class);
    public List<Session> history = new ArrayList<>();
    public Set<String> hidden = new HashSet<>();
    public String lockedActivity = "";                         // "" = detect automatically

    // prices
    public boolean sellOffer = false;     // false = instant sell
    public boolean npcIfHigher = true;
    public boolean trackPurse = true;
    public boolean subtractCosts = true;
    public boolean trackSacks = true;
    public boolean trackInventory = true;
    // pausing
    public int afkSeconds = 90;           // 0 = never
    public boolean onlySkyblock = true;
    // hud
    public boolean hud = true;
    public boolean hudGraph = true;
    public boolean hudStats = true;
    public boolean hudCompact = false;
    public int hudItems = 5;
    public int hudOpacity = 80;
    public int hudX = 6, hudY = 60;
    public double hudScale = 1.0;
}
