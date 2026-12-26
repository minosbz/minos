package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;
import static dev.bazaarscout.hud.logic.OrderAnalysisTest.lv;
import static dev.bazaarscout.hud.logic.OrderAnalysisTest.market;
import static dev.bazaarscout.hud.logic.OrderAnalysisTest.seen;

import dev.bazaarscout.hud.logic.OrderAnalysis.*;
import java.util.List;

final class EarningsTest {
    private EarningsTest() {}

    private static final long H = 3_600_000L;

    static void run() {
        profitUsesAverageCost();
        unknownCostIsNotProfit();
        slotValueNeedsEnoughData();
        oldDataFallsOutOfTheWindow();
        measuredSlotValueFlipsHoldToRelist();
        neverRelistASellBelowCost();
        profileStatsFollowThePeriod();
        onlineTime();
        flippingTime();
        craftFlips();
    }

    static void profileStatsFollowThePeriod() {
        Earnings e = new Earnings();
        e.onBuyClaim("Wheat", 100, 1_000, 1 * H);
        for (int i = 0; i < 8; i++) e.addOnlineTime(H / 4, H + i * H / 4);
        for (int i = 0; i < 12 * 60; i++) {
            long t = 4 * H + i * 5_000L;
            if (i % 60 == 0) e.onBazaarAction(t);
            e.addOnlineTime(5_000, t + 5_000);
        }
        e.addOrderTime(1, 20 * H, 3 * H);
        e.onSellClaim("Wheat", 50, 750, 3 * H);
        e.onBuyClaim("Coal", 10, 100, 10 * H);
        e.onSellClaim("Wheat", 50, 600, 10 * H);
        Earnings.Stats all = e.stats(0);
        check("profile: profit sums sales", Math.abs(all.profit() - 350) < 1e-9, all.profit());
        check("profile: flips counts sales", all.flips() == 2, all.flips());
        check("profile: traded counts buys and sells", Math.abs(all.traded() - 2_450) < 1e-9, all.traded());
        check("profile: margin = profit / cost", Math.abs(all.margin() - 0.35) < 1e-9, all.margin());
        check("profile: profit per hour of flipping, not online", Math.abs(all.profitPerHour() - 350) < 1e-6 && all.onlineHours() > 2.9, all);
        Earnings.Stats late = e.stats(5 * H);
        check("profile: period drops older sales", late.flips() == 1 && Math.abs(late.profit() - 100) < 1e-9, late.profit());
        check("profile: graph points since start", e.salesSince(5 * H).size() == 1, e.salesSince(5 * H).size());
    }

    static void onlineTime() {
        Earnings e = new Earnings();
        for (int i = 0; i < 30 * 60; i++) e.addOnlineTime(1_000, H + i * 1_000L);
        check("online: 30 minutes over two slots", e.onlineTime().size() == 2 && Math.abs(e.stats(0).onlineHours() - 0.5) < 1e-6, e.stats(0).onlineHours());
        check("online: period cuts the first slot", Math.abs(e.stats(H + H / 8).onlineHours() - 0.375) < 1e-6, e.stats(H + H / 8).onlineHours());
        List<double[]> copy = e.onlineTime();
        e.addOnlineTime(1_000, H + H / 2 - 1_000);
        check("online: copy doesn't change", copy.get(1)[1] <= 0.25 && copy.get(1) != e.onlineTime().get(1), "");

        Earnings old = new Earnings();
        old.activeHours.add(new double[] {2 * H, 11.5});
        old.activeHours.add(new double[] {5 * H, 0.4});
        old.restoreOnlineTime(null);
        check("online: estimated from open-order time", Math.abs(old.stats(0).onlineHours() - 1.4) < 1e-9, old.stats(0).onlineHours());
        old.restoreOnlineTime(List.of(new double[] {3 * H, 0.1}));
        check("online: saved time wins over the estimate", Math.abs(old.stats(0).onlineHours() - 0.5) < 1e-9, old.stats(0).onlineHours());
        check("online: replaced slots are still sent, as zero", old.hourly().get(0)[0] == 2 * H && old.hourly().get(0)[5] == 0, old.hourly().size());

        java.util.Map<Long, String> sent = new java.util.HashMap<>();
        Earnings live = new Earnings();
        live.addOnlineTime(60_000, H + 60_000);
        check("sync: running slot waits", ProfileSync.changed(live.hourly(), sent, 10, H + 60_000).isEmpty(), "");
        check("sync: ended slot goes", ProfileSync.changed(live.hourly(), sent, 10, 2 * H).size() == 1, "");
        live.onBuyClaim("Oak", 1, 10, H + 60_000);
        live.onSellClaim("Oak", 1, 20, H + 60_000);
        check("sync: a sale sends it now", ProfileSync.changed(live.hourly(), sent, 10, H + 60_000).size() == 1, "");
    }

    static void flippingTime() {
        long m = 60_000L, six = 6 * H;
        Earnings e = new Earnings();
        for (int s = 0; s < 45 * 60; s++) {
            long t = six + s * 1_000L;
            if (s == 0 || s == 180 || s == 360 || s == 2400) e.onBazaarAction(t);
            e.addOnlineTime(1_000, t + 1_000);
        }
        check("flipping: 16 of 45 minutes", Math.abs(e.stats(0).flippingHours() * 60 - 16) < 1e-6 && Math.abs(e.stats(0).onlineHours() * 60 - 45) < 1e-6, e.stats(0));

        Earnings left = new Earnings();
        left.onBazaarAction(six);
        left.addOnlineTime(m, six + m);
        left.addOnlineTime(m, six + 30 * m);
        check("flipping: logging off ends it", Math.abs(left.stats(0).flippingHours() * 60 - 1) < 1e-6, left.stats(0));

        Earnings old = new Earnings();
        old.onBuyClaim("Wheat", 1, 10, six + 12 * m);
        old.onBuyClaim("Wheat", 1, 10, six + 13 * m);
        old.restoreOnlineTime(List.of(new double[] {six, 0.25}, new double[] {six + 15 * m, 1 / 60.0}));
        check("flipping: older slots use claims, never above online time", Math.abs(old.stats(0).flippingHours() * 60 - 4) < 1e-6, old.stats(0));
        check("flipping: that is what the site gets", Math.abs(old.hourly().get(0)[5] * 60 - 3) < 1e-6, old.hourly().get(0)[5]);
        Earnings again = new Earnings();
        again.restoreOnlineTime(old.onlineTime());
        check("flipping: saved and read back", Math.abs(again.stats(0).flippingHours() * 60 - 4) < 1e-6, again.stats(0));
    }

    static void profitUsesAverageCost() {
        Earnings e = new Earnings();
        e.onBuyClaim("Enchanted Coal", 100, 1_000);
        e.onBuyClaim("Enchanted Coal", 100, 3_000);
        check("cost basis averages buys", Math.abs(e.costBasis("enchanted coal") - 20) < 1e-9, e.costBasis("Enchanted Coal"));
        double profit = e.onSellClaim("Enchanted Coal", 50, 1_500, 0);
        check("sell profit = net coins - avg cost", Math.abs(profit - 500) < 1e-9, profit);
        check("cost basis shrinks with the sale", Math.abs(e.costBasis("Enchanted Coal") - 20) < 1e-9, e.costBasis("Enchanted Coal"));
    }

    static void unknownCostIsNotProfit() {
        Earnings e = new Earnings();
        check("sale without a known buy is ignored", Double.isNaN(e.onSellClaim("Wheat", 10, 100, 0)), "");
        e.onBuyClaim("Wheat", 10, 50);
        double profit = e.onSellClaim("Wheat", 20, 200, 0);
        check("only covered units count", Math.abs(profit - (100 - 50)) < 1e-9, profit);
    }

    static void slotValueNeedsEnoughData() {
        Earnings e = new Earnings();
        long now = 10 * H;
        e.onBuyClaim("A", 300, 3_000);
        for (int i = 0; i < 3; i++) e.onSellClaim("A", 100, 2_000, now);
        check("no slot time yet -> unknown", Double.isNaN(e.slotValuePerHour(now)), e.slotValuePerHour(now));
        e.addOrderTime(4, H, now);
        check("profit per slot-hour", Math.abs(e.slotValuePerHour(now) - 750) < 1e-9, e.slotValuePerHour(now));
    }

    static void oldDataFallsOutOfTheWindow() {
        Earnings e = new Earnings();
        e.onBuyClaim("A", 300, 3_000);
        for (int i = 0; i < 3; i++) e.onSellClaim("A", 100, 2_000, 0);
        e.addOrderTime(4, H, 0);
        check("older than 24h -> unknown again", Double.isNaN(e.slotValuePerHour(25 * H)), e.slotValuePerHour(25 * H));
    }

    static void measuredSlotValueFlipsHoldToRelist() {
        Own sell = new Own(Side.SELL, 2_570, 1_800);
        Market m = market(List.of(lv(2_000, 100, 1)), List.of(lv(2_280, 7_400, 6), lv(2_570, 1_800, 1)), 3_400);
        Result fixed = OrderAnalysisTest.run(sell, List.of(sell), m, seen());
        check("fixed 0.5%/h: relist on volume", fixed.advice() == Advice.RELIST, fixed);
        Result measured = OrderAnalysis.analyze(sell, List.of(sell), m, seen(), false, 0, Params.DEFAULT.withSlotValue(1_000_000));
        check("1M per slot-hour: same call", measured.advice() == Advice.RELIST, measured);
    }

    static void neverRelistASellBelowCost() {
        Own sell = new Own(Side.SELL, 105, 1_000, 104);
        Market m = market(List.of(lv(90, 100, 1)), List.of(lv(100, 50_000, 9), lv(105, 1_000, 1)), 1_000);
        Result r = OrderAnalysis.analyze(sell, List.of(sell), m, seen(), false, 0, Params.DEFAULT.withSlotValue(1e9));
        check("undercutting below cost -> hold", r.advice() == Advice.HOLD && r.reason().contains("below what you paid"), r);
    }
    static void craftFlips() {
        Recipes bait = new Recipes(java.util.Map.of("HOTSPOT_BAIT", new Recipes.Recipe(32,
            java.util.Map.of("ENCHANTED_PUFFERFISH", 1.0, "SCORCHED_CRAB_STICK", 1.0), java.util.Map.of())), java.util.Map.of());
        java.util.function.Function<String, String> id = n -> n.toUpperCase(java.util.Locale.ROOT).replace(' ', '_');

        Earnings full = new Earnings();
        full.onBuyClaim("Enchanted Pufferfish", 2, 2_000);
        full.onBuyClaim("Scorched Crab Stick", 2, 6_000);
        double p = full.onSellClaim("Hotspot Bait", 64, 10_000, 0, bait, id);
        check("craft: fully covered profit = coins - ingredient cost", Math.abs(p - 2_000) < 1e-9, p);
        check("craft: ingredients used up", Double.isNaN(full.costBasis("Enchanted Pufferfish")) && Double.isNaN(full.costBasis("Scorched Crab Stick")), "");
        check("craft: nothing untracked", full.untrackedUnits() == 0, full.untrackedUnits());
        check("craft: ingredient can't pay twice", Double.isNaN(full.onSellClaim("Hotspot Bait", 32, 5_000, 0, bait, id)), "");

        Earnings part = new Earnings();
        part.onBuyClaim("Enchanted Pufferfish", 1, 1_000);
        part.onBuyClaim("Scorched Crab Stick", 5, 15_000);
        double q = part.onSellClaim("Hotspot Bait", 64, 10_000, 0, bait, id);
        check("craft: partial covers only what ingredients make", Math.abs(q - (5_000 - 4_000)) < 1e-9, q);
        check("craft: partial leftover untracked", Math.abs(part.untrackedUnits() - 32) < 1e-9 && Math.abs(part.untrackedCoins() - 5_000) < 1e-9, part.untrackedCoins());
        check("craft: unused ingredient stays", Math.abs(part.costBasis("Scorched Crab Stick") - 3_000) < 1e-9, part.costBasis("Scorched Crab Stick"));

        Earnings none = new Earnings();
        check("craft: no ingredients, not counted", Double.isNaN(none.onSellClaim("Hotspot Bait", 32, 5_000, 0, bait, id)), "");
        check("craft: no ingredients, untracked", none.untrackedUnits() == 32, none.untrackedUnits());
        check("craft: no ingredients, no flip", none.stats(0).flips() == 0, none.stats(0).flips());

        check("craft: bundled recipes have Hotspot Bait", Recipes.bundled().get("HOTSPOT_BAIT") != null, "");
    }
}
