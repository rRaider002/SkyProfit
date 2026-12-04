package de.skyprofit.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One grinding session. Item values are computed live from prices, so totals follow the market. */
public class Session {
    public String name = "Session";
    public String activity = "OTHER";
    public long started;           // wall clock of the first gain
    public long activeMs;          // time that counts for coins/hour
    public Map<String, Long> items = new HashMap<>();
    public double coins;           // purse gains
    public double costs;           // slayer spawn costs
    public Map<String, Long> stats = new HashMap<>();      // bosses, trees, logs, blocks, crops, catches, double hooks
    public Map<String, Long> creatures = new HashMap<>();  // sea creature -> catches
    public List<Double> curve = new ArrayList<>(); // profit over active time
    public long curveStep = 30_000;                   // ms of active time between two points
    public transient long lastSample = -1;

    // filled when the session is archived
    public boolean archived;
    public double finalProfit;
    public Map<String, Double> finalValues = new HashMap<>();

    public boolean empty() { return items.isEmpty() && coins == 0 && stats.isEmpty() && creatures.isEmpty(); }

    public void add(String id, long n) { if (n > 0) items.merge(id, n, Long::sum); }

    public void stat(String key, long n) { stats.merge(key, n, Long::sum); }

    public long stat(String key) { return stats.getOrDefault(key, 0L); }

    public Activity act() {
        try { return Activity.valueOf(activity); } catch (RuntimeException e) { return Activity.OTHER; }
    }

    public double perHour(double value) {
        return activeMs < 60_000 ? 0 : value / (activeMs / 3_600_000.0);
    }
}
