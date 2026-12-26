package dev.bazaarscout.hud.logic;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class OrderClaims {
    private OrderClaims() {}

    public static final long UNKNOWN = -1;

    private static final double SELL_TAX = 0.0125;

    private static final Pattern TO_CLAIM = Pattern.compile("You have ([\\d,]+(?:\\.\\d+)?) (coins|items) to claim", Pattern.CASE_INSENSITIVE);

    public static long fromLore(List<String> lines, boolean sell, double price, long filled, long amount) {
        for (String line : lines) {
            Matcher m = TO_CLAIM.matcher(line);
            if (!m.find()) continue;
            double n = Double.parseDouble(m.group(1).replace(",", ""));
            boolean coins = m.group(2).equalsIgnoreCase("coins");
            if (coins != sell || price <= 0) return UNKNOWN;
            long waiting = coins ? Math.round(n / (price * (1 - SELL_TAX))) : Math.round(n);
            return Math.max(0, Math.min(filled, filled - waiting));
        }
        if (filled >= amount) return UNKNOWN;
        return filled;
    }

    public record Candidate(String key, double price, long filled, long claimed) {}

    public static String pick(List<Candidate> candidates, boolean sell, long units, double coins) {
        if (units <= 0) return null;
        double each = coins / units / (sell ? 1 - SELL_TAX : 1);
        String best = null;
        double bestGap = Double.MAX_VALUE;
        for (Candidate c : candidates) {
            if (c.claimed() == UNKNOWN || c.filled() - c.claimed() < units) continue;
            double gap = Math.abs(c.price() - each);
            if (gap < bestGap) {
                bestGap = gap;
                best = c.key();
            }
        }
        return best;
    }
}
