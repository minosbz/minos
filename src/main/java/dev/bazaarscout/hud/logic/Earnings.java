package dev.bazaarscout.hud.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Earnings {
    static final long WINDOW_MS = 24 * 3_600_000L;
    static final double MIN_ORDER_HOURS = 2.0;
    static final int MIN_SALES = 3;
    private static final long BUCKET_MS = 60_000L;

    static final class Holding {
        double units;
        double cost;
    }

    Map<String, Holding> holdings = new HashMap<>();
    List<double[]> sales = new ArrayList<>();
    List<double[]> slotTime = new ArrayList<>();

    static final int MAX_HISTORY = 50_000;
    List<double[]> saleHistory = new ArrayList<>();
    List<double[]> tradeHistory = new ArrayList<>();
    List<double[]> activeHours = new ArrayList<>();
    private transient List<double[]> onlineTime = new ArrayList<>();

    public static final long FLIPPING_WINDOW_MS = 5 * 60_000L;
    private transient long flippingFrom, flippingUntil;

    public record Stats(double profit, double revenue, double cost, int flips, double traded, double onlineHours, double flippingHours) {
        public double profitPerHour() { return flippingHours > 0 ? profit / flippingHours : Double.NaN; }
        public double margin() { return cost > 0 ? profit / cost : Double.NaN; }
    }

    public Stats stats(long fromMs) {
        double profit = 0, revenue = 0, cost = 0, traded = 0, online = 0, flipping = 0;
        int flips = 0;
        for (double[] s : history(saleHistory)) if (s[0] >= fromMs) { profit += s[1]; revenue += s[2]; cost += s[3]; flips++; }
        for (double[] t : history(tradeHistory)) if (t[0] >= fromMs) traded += t[1];
        for (double[] h : history(onlineTime)) {
            double end = h[0] + SLOT_MS;
            if (end <= fromMs) continue;
            double share = h[0] >= fromMs ? 1 : (end - fromMs) / SLOT_MS;
            online += h[1] * share;
            flipping += h[2] * share;
        }
        return new Stats(profit, revenue, cost, flips, traded, online, flipping);
    }

    private transient int claimsRecorded;

    public int claimsRecorded() { return claimsRecorded; }

    public int historyRows() { return history(saleHistory).size() + history(tradeHistory).size(); }

    public Earnings snapshot() {
        Earnings copy = new Earnings();
        copy.holdings = new HashMap<>();
        if (holdings != null) holdings.forEach((k, h) -> {
            Holding c = new Holding();
            c.units = h.units;
            c.cost = h.cost;
            copy.holdings.put(k, c);
        });
        copy.sales = new ArrayList<>(history(sales));
        copy.slotTime = copyWithLast(slotTime);
        copy.saleHistory = new ArrayList<>(history(saleHistory));
        copy.tradeHistory = new ArrayList<>(history(tradeHistory));
        copy.activeHours = new ArrayList<>(history(activeHours));
        copy.untrackedCoins = untrackedCoins;
        copy.untrackedUnits = untrackedUnits;
        return copy;
    }

    private static List<double[]> copyWithLast(List<double[]> list) {
        List<double[]> copy = new ArrayList<>(history(list));
        if (!copy.isEmpty()) copy.set(copy.size() - 1, copy.get(copy.size() - 1).clone());
        return copy;
    }

    public List<double[]> salesSince(long fromMs) {
        List<double[]> out = new ArrayList<>();
        for (double[] s : history(saleHistory)) if (s[0] >= fromMs) out.add(new double[] {s[0], s[1]});
        return out;
    }

    public List<double[]> hourly() {
        java.util.TreeMap<Long, double[]> byHour = new java.util.TreeMap<>();
        for (double[] s : history(saleHistory)) {
            double[] h = byHour.computeIfAbsent(hourOf(s[0]), k -> new double[6]);
            h[1] += s[1];
            h[2] += 1;
            h[3] += s[2];
            h[4] += s[3];
        }
        for (double[] a : history(onlineTime)) byHour.computeIfAbsent(hourOf(a[0]), k -> new double[6])[5] += a[2];
        for (double[] a : history(activeHours)) byHour.computeIfAbsent(hourOf(a[0]), k -> new double[6]);
        List<double[]> out = new ArrayList<>(byHour.size());
        byHour.forEach((hour, h) -> {
            h[0] = hour;
            out.add(h);
        });
        return out;
    }

    public static final long SLOT_MS = 15 * 60_000L;

    private static long hourOf(double ms) {
        return Math.floorDiv((long) ms, SLOT_MS) * SLOT_MS;
    }

    public double firstRecordMs() {
        double first = Double.NaN;
        if (!history(saleHistory).isEmpty()) first = saleHistory.get(0)[0];
        if (!history(tradeHistory).isEmpty()) first = Double.isNaN(first) ? tradeHistory.get(0)[0] : Math.min(first, tradeHistory.get(0)[0]);
        return first;
    }

    private static List<double[]> history(List<double[]> list) {
        return list == null ? List.of() : list;
    }

    private void record(List<double[]> list, double[] entry) {
        list.add(entry);
        if (list.size() > MAX_HISTORY) list.subList(0, list.size() - MAX_HISTORY).clear();
    }

    private void ensureHistory() {
        if (saleHistory == null) saleHistory = new ArrayList<>();
        if (tradeHistory == null) tradeHistory = new ArrayList<>();
        if (activeHours == null) activeHours = new ArrayList<>();
    }

    public void onBuyClaim(String item, long units, double coins, long nowMs) {
        onBuyClaim(item, units, coins);
        if (units <= 0 || coins <= 0) return;
        ensureHistory();
        record(tradeHistory, new double[] {nowMs, coins});
        claimsRecorded++;
    }

    public void onBuyClaim(String item, long units, double coins) {
        if (units <= 0 || coins <= 0) return;
        Holding h = holdings.computeIfAbsent(key(item), k -> new Holding());
        h.units += units;
        h.cost += coins;
    }

    public double onSellClaim(String item, long units, double coins, long nowMs) {
        return onSellClaim(item, units, coins, nowMs, Recipes.EMPTY, null);
    }

    double untrackedCoins;
    double untrackedUnits;

    public double untrackedCoins() { return untrackedCoins; }
    public double untrackedUnits() { return untrackedUnits; }

    public double onSellClaim(String item, long units, double coins, long nowMs, Recipes recipes, java.util.function.Function<String, String> idOf) {
        if (units <= 0) return Double.NaN;
        double covered = 0, cost = 0;
        Holding h = holdings.get(key(item));
        if (h != null && h.units > 0) {
            covered = Math.min(units, h.units);
            double avg = h.cost / h.units;
            cost += avg * covered;
            h.units -= covered;
            h.cost -= avg * covered;
            if (h.units < 1e-9) holdings.remove(key(item));
        }
        if (covered < units && idOf != null && recipes != null) {
            double[] craft = craft(idOf.apply(key(item)), units - covered, recipes, idOf);
            covered += craft[0];
            cost += craft[1];
        }
        if (covered < units) {
            untrackedUnits += units - covered;
            untrackedCoins += coins * (units - covered) / units;
        }
        if (covered <= 0) return Double.NaN;
        ensureHistory();
        record(tradeHistory, new double[] {nowMs, coins});
        claimsRecorded++;
        double revenue = coins * (covered / units);
        double profit = revenue - cost;
        record(saleHistory, new double[] {nowMs, profit, revenue, cost});
        sales.add(new double[] {nowMs, profit});
        prune(nowMs);
        return profit;
    }

    private double[] craft(String productId, double wanted, Recipes recipes, java.util.function.Function<String, String> idOf) {
        Recipes.Recipe r = recipes.get(productId);
        if (r == null || r.inputs().isEmpty()) return new double[] {0, 0};
        Map<String, String> keyById = new HashMap<>();
        for (String k : holdings.keySet()) {
            String id = idOf.apply(k);
            if (id != null) keyById.put(id, k);
        }
        double npcCostPerUnit = 0;
        for (Map.Entry<String, Double> e : r.npc().entrySet()) {
            double p = recipes.npcPrice(e.getKey());
            if (Double.isNaN(p)) return new double[] {0, 0};
            npcCostPerUnit += p * e.getValue() / r.count();
        }
        double can = wanted;
        for (Map.Entry<String, Double> e : r.inputs().entrySet()) {
            String k = keyById.get(e.getKey());
            Holding ih = k == null ? null : holdings.get(k);
            if (ih == null || ih.units <= 0) return new double[] {0, 0};
            can = Math.min(can, ih.units / (e.getValue() / r.count()));
        }
        if (can <= 0) return new double[] {0, 0};
        double cost = npcCostPerUnit * can;
        for (Map.Entry<String, Double> e : r.inputs().entrySet()) {
            String k = keyById.get(e.getKey());
            Holding ih = holdings.get(k);
            double used = Math.min(ih.units, e.getValue() / r.count() * can);
            double avg = ih.cost / ih.units;
            cost += avg * used;
            ih.units -= used;
            ih.cost -= avg * used;
            if (ih.units < 1e-9) holdings.remove(k);
        }
        return new double[] {can, cost};
    }

    public void onBazaarAction(long nowMs) {
        if (nowMs > flippingUntil) flippingFrom = nowMs;
        flippingUntil = nowMs + FLIPPING_WINDOW_MS;
    }

    public void addOnlineTime(long dtMs, long nowMs) {
        if (dtMs <= 0) return;
        long slot = hourOf(nowMs);
        double hours = dtMs / 3_600_000.0;
        double[] last = onlineTime.isEmpty() ? null : onlineTime.get(onlineTime.size() - 1);
        double flipping = Math.max(0, Math.min(nowMs, flippingUntil) - Math.max(nowMs - dtMs, flippingFrom)) / 3_600_000.0;
        if (last != null && (long) last[0] == slot) {
            last[1] = Math.min(last[1] + hours, SLOT_MS / 3_600_000.0);
            last[2] = Math.min(last[2] + flipping, last[1]);
        } else {
            record(onlineTime, new double[] {slot, hours, flipping});
        }
    }

    public List<double[]> onlineTime() {
        return copyWithLast(onlineTime);
    }

    public void restoreOnlineTime(List<double[]> saved) {
        onlineTime = new ArrayList<>();
        java.util.Map<Long, Double> claimed = flippingFromClaims();
        for (double[] s : history(saved)) {
            if (s == null || s.length < 2) continue;
            onlineTime.add(s.length >= 3 ? s : withFlipping(s[0], s[1], claimed));
        }
        long known = onlineTime.isEmpty() ? Long.MIN_VALUE : (long) onlineTime.get(onlineTime.size() - 1)[0];
        for (double[] a : history(activeHours)) {
            if (a[0] <= known) continue;
            for (int i = 0; i < 4; i++) onlineTime.add(withFlipping(a[0] + i * SLOT_MS, Math.min(a[1], 1.0) / 4, claimed));
        }
    }

    private static double[] withFlipping(double slot, double online, java.util.Map<Long, Double> claimed) {
        return new double[] {slot, online, Math.min(online, claimed.getOrDefault((long) slot, 0.0))};
    }

    private java.util.Map<Long, Double> flippingFromClaims() {
        java.util.Map<Long, Double> bySlot = new HashMap<>();
        long counted = Long.MIN_VALUE;
        for (double[] t : history(tradeHistory)) {
            long from = Math.max((long) t[0], counted), until = (long) t[0] + FLIPPING_WINDOW_MS;
            while (from < until) {
                long slot = hourOf(from), end = Math.min(until, slot + SLOT_MS);
                bySlot.merge(slot, (end - from) / 3_600_000.0, Double::sum);
                from = end;
            }
            counted = Math.max(counted, until);
        }
        return bySlot;
    }

    public void addOrderTime(int activeOrders, long dtMs, long nowMs) {
        if (activeOrders <= 0 || dtMs <= 0) return;
        double hours = activeOrders * dtMs / 3_600_000.0;
        long bucket = nowMs - nowMs % BUCKET_MS;
        if (!slotTime.isEmpty() && (long) slotTime.get(slotTime.size() - 1)[0] == bucket) {
            slotTime.get(slotTime.size() - 1)[1] += hours;
        } else {
            slotTime.add(new double[] {bucket, hours});
        }
        prune(nowMs);
    }

    public double slotValuePerHour(long nowMs) {
        prune(nowMs);
        double hours = 0;
        for (double[] b : slotTime) hours += b[1];
        if (hours < MIN_ORDER_HOURS || sales.size() < MIN_SALES) return Double.NaN;
        double profit = 0;
        for (double[] s : sales) profit += s[1];
        return Math.max(0, profit / hours);
    }

    public double costBasis(String item) {
        Holding h = holdings.get(key(item));
        return h == null || h.units <= 0 ? Double.NaN : h.cost / h.units;
    }

    public int salesInWindow() { return sales.size(); }

    public double orderHoursInWindow() {
        double hours = 0;
        for (double[] b : slotTime) hours += b[1];
        return hours;
    }

    private void prune(long nowMs) {
        long cutoff = nowMs - WINDOW_MS;
        sales.removeIf(s -> s[0] < cutoff);
        slotTime.removeIf(b -> b[0] < cutoff);
    }

    private static String key(String item) {
        return Names.normalize(item);
    }
}
