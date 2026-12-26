package dev.bazaarscout.hud.logic;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import dev.bazaarscout.hud.logic.OrderAnalysis.Level;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class HypixelBazaar {
    private HypixelBazaar() {}

    public static final int DEPTH = 10;

    public record Product(List<Level> bids, List<Level> asks, double buyOrderFillPerHour, double sellOfferFillPerHour,
                          long bidUnits, long bidOrders, long askUnits, long askOrders) {}

    public record Snapshot(long lastUpdated, Map<String, Product> products, boolean unchanged) {}

    public static Snapshot parse(Reader in, Set<String> ids, long known) throws IOException {
        JsonReader r = new JsonReader(in);
        long lastUpdated = 0;
        boolean success = true;
        Map<String, Product> out = new HashMap<>();
        r.beginObject();
        while (r.hasNext()) {
            String name = r.nextName();
            switch (name) {
                case "success" -> success = r.peek() == JsonToken.BOOLEAN ? r.nextBoolean() : skipTrue(r);
                case "lastUpdated" -> {
                    lastUpdated = r.nextLong();
                    if (known > 0 && lastUpdated == known) return new Snapshot(lastUpdated, Map.of(), true);
                }
                case "products" -> {
                    r.beginObject();
                    while (r.hasNext()) {
                        String id = r.nextName();
                        if (ids.contains(id)) out.put(id, product(r));
                        else r.skipValue();
                    }
                    r.endObject();
                }
                default -> r.skipValue();
            }
        }
        if (!success) throw new IOException("Hypixel bazaar: success=false");
        return new Snapshot(lastUpdated, out, false);
    }

    public static Map<String, PriceCheck.Quote> quotes(Reader in) throws IOException {
        JsonReader r = new JsonReader(in);
        Map<String, PriceCheck.Quote> out = new HashMap<>();
        r.beginObject();
        while (r.hasNext()) {
            if (!r.nextName().equals("products")) { r.skipValue(); continue; }
            r.beginObject();
            while (r.hasNext()) {
                String id = r.nextName();
                double bid = 0, ask = 0;
                r.beginObject();
                while (r.hasNext()) {
                    switch (r.nextName()) {
                        case "sell_summary" -> bid = firstPrice(r);
                        case "buy_summary" -> ask = firstPrice(r);
                        default -> r.skipValue();
                    }
                }
                r.endObject();
                out.put(id, new PriceCheck.Quote(bid, ask));
            }
            r.endObject();
        }
        if (out.isEmpty()) throw new IOException("Hypixel bazaar: no products");
        return out;
    }

    private static double firstPrice(JsonReader r) throws IOException {
        double price = 0;
        boolean first = true;
        r.beginArray();
        while (r.hasNext()) {
            if (!first) { r.skipValue(); continue; }
            first = false;
            r.beginObject();
            while (r.hasNext()) {
                if (r.nextName().equals("pricePerUnit")) price = r.nextDouble();
                else r.skipValue();
            }
            r.endObject();
        }
        r.endArray();
        return price;
    }

    private static boolean skipTrue(JsonReader r) throws IOException { r.skipValue(); return true; }

    private static Product product(JsonReader r) throws IOException {
        List<Level> bids = List.of(), asks = List.of();
        double sellWeek = 0, buyWeek = 0;
        long sellVolume = 0, sellOrders = 0, buyVolume = 0, buyOrders = 0;
        r.beginObject();
        while (r.hasNext()) {
            switch (r.nextName()) {
                case "sell_summary" -> bids = levels(r);
                case "buy_summary" -> asks = levels(r);
                case "quick_status" -> {
                    r.beginObject();
                    while (r.hasNext()) {
                        switch (r.nextName()) {
                            case "sellMovingWeek" -> sellWeek = r.nextDouble();
                            case "buyMovingWeek" -> buyWeek = r.nextDouble();
                            case "sellVolume" -> sellVolume = r.nextLong();
                            case "sellOrders" -> sellOrders = r.nextLong();
                            case "buyVolume" -> buyVolume = r.nextLong();
                            case "buyOrders" -> buyOrders = r.nextLong();
                            default -> r.skipValue();
                        }
                    }
                    r.endObject();
                }
                default -> r.skipValue();
            }
        }
        r.endObject();
        return new Product(bids, asks, sellWeek / 168, buyWeek / 168, sellVolume, sellOrders, buyVolume, buyOrders);
    }

    private static List<Level> levels(JsonReader r) throws IOException {
        List<Level> out = new ArrayList<>();
        r.beginArray();
        while (r.hasNext()) {
            if (out.size() >= DEPTH) { r.skipValue(); continue; }
            double price = 0; long amount = 0; int orders = 0;
            r.beginObject();
            while (r.hasNext()) {
                switch (r.nextName()) {
                    case "pricePerUnit" -> price = r.nextDouble();
                    case "amount" -> amount = r.nextLong();
                    case "orders" -> orders = r.nextInt();
                    default -> r.skipValue();
                }
            }
            r.endObject();
            out.add(new Level(price, amount, orders));
        }
        r.endArray();
        return out;
    }
}
