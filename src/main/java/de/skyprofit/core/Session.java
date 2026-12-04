package de.skyprofit.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One grinding session. Item values are computed live from prices, so totals follow the market. */
public class Session {
    public String name = "Session";
    public long started;           // wall clock of the first gain
    public long activeMs;          // time that counts for coins/hour
    public Map<String, Long> items = new HashMap<>();
    public double coins;           // purse gains
    public List<Double> curve = new ArrayList<>(); // profit over active time
    public long curveStep = 1000;                   // ms of active time between two points

    // filled when the session is archived
    public double finalProfit;
    public Map<String, Double> finalValues = new HashMap<>();

    public boolean empty() { return items.isEmpty() && coins == 0; }

    public void add(String id, long n) { if (n > 0) items.merge(id, n, Long::sum); }

    public double perHour(double profit) {
        return activeMs < 60_000 ? 0 : profit / (activeMs / 3_600_000.0);
    }
}
