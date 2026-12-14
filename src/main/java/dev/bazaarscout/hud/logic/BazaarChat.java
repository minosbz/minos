package dev.bazaarscout.hud.logic;

import dev.bazaarscout.hud.logic.OrderAnalysis.Side;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BazaarChat {
    private BazaarChat() {}

    public enum Type { SETUP, FILLED, CANCELLED, CLAIMED, FLIPPED }

    public record Event(Type type, Side side, String item, long units, double coins) {
        public double unitPrice() { return units > 0 ? Math.round(coins / units * 10.0) / 10.0 : 0; }
    }

    private static final String SIDE = "(Buy Order|Sell Offer)";
    private static final String NUM = "([\\d,]+(?:\\.\\d+)?)";
    private static final Pattern SETUP = Pattern.compile("^" + SIDE + " Setup! ([\\d,]+)x (.+?) for " + NUM + " coins\\.?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern FILLED = Pattern.compile("^Your " + SIDE + " for ([\\d,]+)x (.+?) was filled!?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CANCEL_COINS = Pattern.compile("^Cancelled! Refunded " + NUM + " coins from cancelling (?:a |an |your )?" + SIDE + "!?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CANCEL_ITEMS = Pattern.compile("^Cancelled! Refunded ([\\d,]+)x (.+?) from cancelling (?:a |an |your )?" + SIDE + "!?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLAIM_BUY = Pattern.compile("^Claimed ([\\d,]+)x (.+?) worth " + NUM + " coins bought for .+$", Pattern.CASE_INSENSITIVE);
    private static final Pattern FLIPPED = Pattern.compile("^Order Flipped! ([\\d,]+)x (.+?) for " + NUM + " coins of total expected profit\\.?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLAIM_SELL = Pattern.compile("^Claimed " + NUM + " coins from selling ([\\d,]+)x (.+?) at .+$", Pattern.CASE_INSENSITIVE);

    public static boolean isBazaarLine(String raw) {
        return clean(raw).startsWith("[Bazaar]");
    }

    public static Optional<Event> parse(String raw) {
        String text = clean(raw);
        if (!text.startsWith("[Bazaar]")) return Optional.empty();
        text = text.substring("[Bazaar]".length()).trim();
        Matcher m;
        if ((m = SETUP.matcher(text)).matches()) return Optional.of(new Event(Type.SETUP, side(m.group(1)), m.group(3).trim(), units(m.group(2)), coins(m.group(4))));
        if ((m = FILLED.matcher(text)).matches()) return Optional.of(new Event(Type.FILLED, side(m.group(1)), m.group(3).trim(), units(m.group(2)), 0));
        if ((m = CANCEL_COINS.matcher(text)).matches()) return Optional.of(new Event(Type.CANCELLED, side(m.group(2)), "", 0, coins(m.group(1))));
        if ((m = CANCEL_ITEMS.matcher(text)).matches()) return Optional.of(new Event(Type.CANCELLED, side(m.group(3)), m.group(2).trim(), units(m.group(1)), 0));
        if ((m = CLAIM_BUY.matcher(text)).matches()) return Optional.of(new Event(Type.CLAIMED, Side.BUY, m.group(2).trim(), units(m.group(1)), coins(m.group(3))));
        if ((m = FLIPPED.matcher(text)).matches()) return Optional.of(new Event(Type.FLIPPED, Side.BUY, m.group(2).trim(), units(m.group(1)), coins(m.group(3))));
        if ((m = CLAIM_SELL.matcher(text)).matches()) return Optional.of(new Event(Type.CLAIMED, Side.SELL, m.group(3).trim(), units(m.group(2)), coins(m.group(1))));
        return Optional.empty();
    }

    static String clean(String raw) {
        return Names.clean(raw);
    }

    private static Side side(String s) { return s.toLowerCase(Locale.ROOT).startsWith("buy") ? Side.BUY : Side.SELL; }
    private static long units(String s) { return Long.parseLong(s.replace(",", "")); }
    private static double coins(String s) { return Double.parseDouble(s.replace(",", "")); }
}
