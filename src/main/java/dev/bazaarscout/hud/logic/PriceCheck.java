package dev.bazaarscout.hud.logic;

import dev.bazaarscout.hud.logic.OrderAnalysis.Side;
import java.util.List;
import java.util.Locale;

public final class PriceCheck {
    private PriceCheck() {}

    public record Order(Side side, String item, long amount, double price) {}

    public record Quote(double bid, double ask) {}

    public static Side confirmSide(String title) {
        return switch (Names.normalize(title)) {
            case "confirm buy order" -> Side.BUY;
            case "confirm sell offer" -> Side.SELL;
            default -> null;
        };
    }

    public static boolean settingUp(String title) {
        return switch (Names.normalize(title)) {
            case "how many do you want?", "how much do you want to pay?", "how many are you selling?", "at what price are you selling?" -> true;
            default -> false;
        };
    }

    public static Order parse(Side side, List<String> lore) {
        double price = 0;
        long amount = 0;
        String item = null;
        for (String raw : lore) {
            String line = Names.clean(raw);
            if (line.startsWith("Price per unit:")) {
                price = number(line.substring("Price per unit:".length()).replace("coins", ""));
            } else if (line.startsWith("Order:") || line.startsWith("Selling:")) {
                String rest = line.substring(line.indexOf(':') + 1).trim();
                int x = rest.indexOf('x');
                if (x <= 0) continue;
                amount = (long) number(rest.substring(0, x));
                item = Names.itemName(rest.substring(x + 1));
            }
        }
        return price > 0 && amount > 0 && item != null && !item.isEmpty() ? new Order(side, item, amount, price) : null;
    }

    private static double number(String text) {
        try {
            return Double.parseDouble(text.replace(",", "").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static double mistyped(Order order, Quote quote) {
        if (order == null || quote == null) return 0;
        boolean buy = order.side() == Side.BUY;
        double instant = buy ? quote.ask() : quote.bid();
        if (!(instant > 0)) return 0;
        double worse = buy ? order.price() - instant : instant - order.price();
        return worse > 0.05 ? instant : 0;
    }

    public static String coins(double value) {
        double tenths = Math.round(value * 10) / 10.0;
        return tenths == Math.rint(tenths) ? String.format(Locale.ROOT, "%,.0f", tenths) : String.format(Locale.ROOT, "%,.1f", tenths);
    }
}
