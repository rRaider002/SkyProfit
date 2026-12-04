package de.skyprofit.core;

import java.util.Locale;

public final class Fmt {
    /** 1234 -> 1.2k, 3_400_000 -> 3.4M */
    public static String coins(double v) {
        double a = Math.abs(v);
        String s;
        if (a >= 1e9) s = String.format(Locale.US, "%.2fB", a / 1e9);
        else if (a >= 1e6) s = String.format(Locale.US, "%.2fM", a / 1e6);
        else if (a >= 1e4) s = String.format(Locale.US, "%.1fk", a / 1e3);
        else s = String.format(Locale.US, "%,.0f", a);
        return (v < 0 ? "-" : "") + s;
    }

    public static String count(long n) {
        return n >= 100_000 ? coins(n) : String.format(Locale.US, "%,d", n);
    }

    public static String time(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** "12,345,678.9" -> 12345678.9; null if not a number. */
    public static Double number(String s) {
        try {
            return Double.parseDouble(s.replace(",", "").trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Fmt() {}
}
