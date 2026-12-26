package dev.bazaarscout.hud.logic;

import dev.bazaarscout.hud.logic.OrderAnalysis.*;
import dev.bazaarscout.hud.logic.BazaarChat.Event;
import java.util.ArrayList;
import java.util.List;

public final class OrderAnalysisTest {
    private static final Params P = Params.DEFAULT;
    private static final long NOW = 10_000_000L;
    private static int failures;

    public static void main(String[] args) {
        BazaarChatTest.run();
        EarningsTest.run();
        OrderEndsTest.run();
        OrderClaimsTest.run();
        LinkCodeTest.run();
        SeenSnapshotTest.run();
        PriceCheckTest.run();
        LinkClickTest.run();
        SiteAddressTest.run();
        LeaderboardNoteTest.run();
        IconCoverageTest.run();
        SharingTest.run();
        BetaAccessTest.run();
        TokenGuardTest.run();
        check("filled order is claimable", OrderAnalysis.claimable(OrderAnalysis.Status.FILLED, 0, 3), "");
        check("expired and fully filled says claim", OrderAnalysis.claimable(OrderAnalysis.Status.EXPIRED, 0, 3), "");
        check("expired and partly filled says claim", OrderAnalysis.claimable(OrderAnalysis.Status.EXPIRED, 2, 3), "");
        check("expired with nothing filled stays expired", !OrderAnalysis.claimable(OrderAnalysis.Status.EXPIRED, 3, 3), "");
        check("open partly filled order is not a claim", !OrderAnalysis.claimable(OrderAnalysis.Status.TOP, 1, 3), "");
        PurseBucketTest.run();
        shardProductIds();
        shardAliases();
        unknownItems();
        iconSpecs();
        profileHours();
        shareSync();
        hypixelRank();
        goneFromBookIsNeverFilled();
        cancelOrRelistIsNotAClaim();
        rivalAtSamePriceCancellingIsNotAClaim();
        staleBookIsNotAClaim();
        bookEstimateNeverReachesZero();
        chatFillMatching();
        hypixelStreamingParser();
        pollCadence();
        check("book: Wisdom I is the ultimate", "ENCHANTMENT_ULTIMATE_WISDOM_1".equals(ProductIds.bookFromName("Wisdom I")), ProductIds.bookFromName("Wisdom I"));
        check("book: Ultimate Wise V", "ENCHANTMENT_ULTIMATE_WISE_5".equals(ProductIds.bookFromName("Ultimate Wise V")), ProductIds.bookFromName("Ultimate Wise V"));
        check("book: Crop Fever III", "ENCHANTMENT_ULTIMATE_CROP_FEVER_3".equals(ProductIds.bookFromName("Crop Fever III")), ProductIds.bookFromName("Crop Fever III"));
        check("book: plain enchant (Sharpness VI)", "ENCHANTMENT_SHARPNESS_6".equals(ProductIds.bookFromName("Sharpness VI")), ProductIds.bookFromName("Sharpness VI"));
        check("book: not a book", ProductIds.bookFromName("Enchanted Coal") == null && ProductIds.bookFromName("Fine Jasper Gemstone") == null, "");
        check("roman numerals", ProductIds.roman("IV") == 4 && ProductIds.roman("IX") == 9 && ProductIds.roman("X") == 10, "");
        check("item name drops a leading glyph", Names.itemName(" Fine Jasper Gemstone").equals("Fine Jasper Gemstone"), Names.itemName(" Fine Jasper Gemstone"));
        check("item name drops no-break spaces", Names.itemName(" Fine Jasper Gemstone ").equals("Fine Jasper Gemstone"), "");
        check("item name keeps plain names", Names.itemName("§aEnchanted Coal").equals("Enchanted Coal"), "");
        notFilledWhileNewOrderLagsTheApi();
        neverSeenInBookIsNeverFilled();
        menuSaysOpenBeatsTheBook();
        unknownWhenDeeperThanVisibleBook();
        ownOrdersAreNotCompetition();
        ownLevelGivesExactRemaining();
        samePriceQueueDrainsFromTheFront();
        outbidRelistsWhenFarBehind();
        outbidHoldsWhenRepricingCostsMoreThanTime();
        relistThatKillsMarginHoldsOrCancels();
        noFlowDependsOnTheQueue();
        deepQueueRelistsDespiteCost();
        undercutWithClosedSpreadHolds();
        expiredAndFilledShortCircuit();
        borderlineAdviceDoesNotFlip();
        topOfBookHasFillTime();
        undercutsPushYouDeeper();
        onTopFractionShape();
        tinyTimeSavingsHold();
        liveQueueSpeedRaisesFlow();
        recentFillHolds();
        quietLiveRateKeepsApiFlow();
        cancelledRivalAheadDropsOut();
        deepOrderIgnoresOwnVisibleLevels();
        fillsComeOffTheFront();
        volumeRatioDecides();
        if (failures > 0) {
            System.err.println(failures + " test(s) failed");
            System.exit(1);
        }
        System.out.println("All OrderAnalysis tests passed");
    }

    static Level lv(double price, long amount, int orders) { return new Level(price, amount, orders); }

    static Market market(List<Level> bids, List<Level> asks, double flowPerHour) {
        return new Market(bids, asks, flowPerHour, flowPerHour, 0.01);
    }

    static Result run(Own order, List<Own> own, Market m, Tracker t) {
        return OrderAnalysis.analyze(order, own, m, t, false, NOW, P);
    }

    static Tracker seen() { Tracker t = new Tracker(0); t.seenInBook = true; return t; }

    static void check(String name, boolean ok, Object detail) {
        if (ok) System.out.println("  ok   " + name);
        else { failures++; System.out.println("  FAIL " + name + " -> " + detail); }
    }

    static void goneFromBookIsNeverFilled() {
        Own buy = new Own(Side.BUY, 100, 500);
        Tracker t = seen();
        Result top = run(buy, List.of(buy), market(List.of(lv(100, 500, 1), lv(99, 1000, 3)), List.of(lv(110, 100, 1)), 1000), t);
        Result gone = run(buy, List.of(buy), market(List.of(lv(99, 1000, 3), lv(98, 500, 2)), List.of(lv(110, 100, 1)), 1000), t);
        check("gone from a book that covers it: not filled", gone.status() != Status.FILLED && gone.remaining() == 500, gone);
        check("gone from the book keeps the last state", top.status() == Status.TOP && gone.status() == Status.TOP, gone);
        check("gone from the book asks for a look in game", gone.reason().contains("check in game") && gone.advice() == Advice.NONE, gone);
    }

    static void cancelOrRelistIsNotAClaim() {
        Own sell = new Own(Side.SELL, 200, 64);
        Tracker t = seen();
        run(sell, List.of(sell), market(List.of(lv(150, 10, 1)), List.of(lv(200, 64, 1), lv(201, 300, 2)), 500), t);
        Result r = run(sell, List.of(sell), market(List.of(lv(150, 10, 1)), List.of(lv(199.9, 64, 1), lv(201, 300, 2)), 500), t);
        check("cancelled or relisted: not a claim", r.status() != Status.FILLED && r.remaining() == 64, r);
    }

    static void rivalAtSamePriceCancellingIsNotAClaim() {
        Own buy = new Own(Side.BUY, 100, 500);
        Tracker t = seen();
        run(buy, List.of(buy), market(List.of(lv(100, 2500, 2)), List.of(lv(120, 10, 1)), 1000), t);
        Result r = run(buy, List.of(buy), market(List.of(lv(100, 500, 1)), List.of(lv(120, 10, 1)), 1000), t);
        check("rival at our price cancelling: still open, not a claim", r.status() != Status.FILLED && r.remaining() == 500, r);
    }

    static void staleBookIsNotAClaim() {
        Own buy = new Own(Side.BUY, 100, 500);
        Tracker t = seen();
        Market stale = market(List.of(lv(99, 1000, 3)), List.of(lv(110, 100, 1)), 1000);
        for (int i = 0; i < 5; i++) {
            Result r = run(buy, List.of(buy), stale, t);
            if (r.status() == Status.FILLED || r.remaining() <= 0) { check("stale book never a claim", false, r); return; }
        }
        check("stale book never a claim", true, "");
    }

    static void bookEstimateNeverReachesZero() {
        Own a = new Own(Side.BUY, 100, 5000);
        Own b = new Own(Side.BUY, 100, 5000);
        Result r = run(a, List.of(a, b), market(List.of(lv(100, 1, 2)), List.of(lv(120, 10, 1)), 1000), seen());
        check("partial estimate stays an estimate (>= 1, not filled)", r.status() != Status.FILLED && r.remaining() >= 1, r);
    }

    static void chatFillMatching() {
        Event e = BazaarChat.parse("[Bazaar] Your Buy Order for 1,280x Enchanted Coal was filled!").orElse(null);
        check("chat fill parses commas", e != null && e.units() == 1280, e);
        List<FillMatch.Candidate> book = List.of(
            new FillMatch.Candidate("low", Side.BUY, "Enchanted Coal", "ENCHANTED_COAL", 1280, 1280, 300),
            new FillMatch.Candidate("high", Side.BUY, "Enchanted Coal", "ENCHANTED_COAL", 1280, 900, 310),
            new FillMatch.Candidate("other", Side.BUY, "Enchanted Coal", "ENCHANTED_COAL", 64, 64, 400),
            new FillMatch.Candidate("sell", Side.SELL, "Enchanted Coal", "ENCHANTED_COAL", 1280, 1280, 500));
        check("same item twice: amount match, best price first", "high".equals(FillMatch.pick(Side.BUY, e.item(), "ENCHANTED_COAL", e.units(), book)), "");
        check("side must match", "sell".equals(FillMatch.pick(Side.SELL, "Enchanted Coal", null, 1280, book)), "");
        check("no amount match falls back to best price", "other".equals(FillMatch.pick(Side.BUY, "Enchanted Coal", null, 7, book)), "");
        List<FillMatch.Candidate> shard = List.of(new FillMatch.Candidate("s", Side.SELL, "Honeybuzz Shard", "SHARD_HONEYBUZZ", 10, 10, 50));
        check("names differ: product id matches", "s".equals(FillMatch.pick(Side.SELL, "Honeybuzz", "SHARD_HONEYBUZZ", 10, shard)), "");
        check("unrelated item: no match", FillMatch.pick(Side.SELL, "Cinderbat Shard", "SHARD_CINDERBAT", 10, shard) == null, "");
        List<FillMatch.Candidate> done = List.of(new FillMatch.Candidate("d", Side.BUY, "Enchanted Coal", "ENCHANTED_COAL", 1280, 0, 300));
        check("already filled order isn't matched again", FillMatch.pick(Side.BUY, "Enchanted Coal", null, 1280, done) == null, "");
        Result claim = run(new Own(Side.BUY, 310, 0), List.of(), null, seen());
        check("real chat fill becomes a claim", claim.status() == Status.FILLED, claim);
    }

    static void notFilledWhileNewOrderLagsTheApi() {
        Own buy = new Own(Side.BUY, 100, 500);
        Market m = market(List.of(lv(99, 1000, 3)), List.of(lv(110, 100, 1)), 1000);
        Result r = run(buy, List.of(buy), m, new Tracker(NOW - 30_000));
        check("a brand-new order missing from the API is not called filled", r.status() == Status.UNKNOWN, r);
    }

    static void neverSeenInBookIsNeverFilled() {
        Own sell = new Own(Side.SELL, 3756.0, 1649);
        Market m = market(List.of(lv(3500, 1000, 3)), List.of(lv(3798.7, 2000, 4), lv(3799.1, 777, 1)), 1000);
        Result r = run(sell, List.of(sell), m, new Tracker(NOW - 6 * 3_600_000L));
        check("missing from the book but never seen there: unknown, not filled", r.status() == Status.UNKNOWN && r.remaining() == 1649, r);
    }

    static void menuSaysOpenBeatsTheBook() {
        Own buy = new Own(Side.BUY, 100, 500);
        Market m = market(List.of(lv(99, 1000, 3)), List.of(lv(110, 100, 1)), 1000);
        Tracker t = seen();
        t.menuOpenMs = NOW - 30_000;
        Result r = run(buy, List.of(buy), m, t);
        check("the menu showed it open 30s ago: the book can't call it filled", r.status() == Status.UNKNOWN && r.remaining() == 500, r);
        t.menuOpenMs = NOW - 10 * 60_000L;
        Result later = run(buy, List.of(buy), m, t);
        check("long after the menu reading, gone from the book: still not filled", later.status() != Status.FILLED && later.remaining() == 500, later);
    }

    static void unknownWhenDeeperThanVisibleBook() {
        Own buy = new Own(Side.BUY, 50, 500);
        List<Level> bids = new ArrayList<>();
        for (int i = 0; i < P.bookDepth(); i++) bids.add(lv(100 - i, 100, 1));
        Result r = run(buy, List.of(buy), market(bids, List.of(lv(110, 1, 1)), 1000), seen());
        check("deeper than the visible book is outbid with a queue floor, not filled", r.status() == Status.OUTBID && r.remaining() == 500 && r.ahead() >= 1000 && r.advice() != Advice.NONE, r);
    }

    static void ownOrdersAreNotCompetition() {
        Own low = new Own(Side.BUY, 100, 500);
        Own high = new Own(Side.BUY, 101, 300);
        Market m = market(List.of(lv(101, 300, 1), lv(100, 500, 1)), List.of(lv(120, 10, 1)), 1000);
        Result r = run(low, List.of(low, high), m, seen());
        check("our own better order is not counted as outbidding us", r.status() == Status.TOP && r.ahead() == 0, r);
    }

    static void ownLevelGivesExactRemaining() {
        Own buy = new Own(Side.BUY, 100, 500);
        Market m = market(List.of(lv(100, 320, 1)), List.of(lv(120, 10, 1)), 1000);
        Result r = run(buy, List.of(buy), m, seen());
        check("sole order at a level: level size is our remaining", r.remaining() == 320, r);
    }

    static void samePriceQueueDrainsFromTheFront() {
        Own buy = new Own(Side.BUY, 100, 500);
        Tracker t = seen();
        Result first = run(buy, List.of(buy), market(List.of(lv(100, 2500, 2)), List.of(lv(120, 10, 1)), 1000), t);
        Result later = run(buy, List.of(buy), market(List.of(lv(100, 1000, 2)), List.of(lv(120, 10, 1)), 1000), t);
        check("tied behind earlier orders", first.status() == Status.TIED && first.ahead() == 2000, first);
        check("queue ahead shrinks as the level drains", later.ahead() == 500, later);
    }

    static void outbidRelistsWhenFarBehind() {
        Own buy = new Own(Side.BUY, 1000, 1000);
        Market m = market(List.of(lv(1001, 20_000, 5), lv(1000, 1000, 1)), List.of(lv(1100, 10, 1)), 2000);
        Result r = run(buy, List.of(buy), m, seen());
        check("outbid far back in the queue -> relist", r.status() == Status.OUTBID && r.advice() == Advice.RELIST, r);
        check("hold time counts the queue ahead", Math.abs(r.holdHours() - 10.5) < 1e-6, r.holdHours());
    }

    static void outbidHoldsWhenRepricingCostsMoreThanTime() {
        Own buy = new Own(Side.BUY, 1000, 1000);
        Market m = market(List.of(lv(1050, 50, 1), lv(1000, 1000, 1)), List.of(lv(1200, 10, 1)), 5000);
        Result r = run(buy, List.of(buy), m, seen());
        check("outbid by a lot with a short queue -> hold", r.advice() == Advice.HOLD, r);
    }

    static void noFlowDependsOnTheQueue() {
        Own buy = new Own(Side.BUY, 100, 10);
        Result shortQ = run(buy, List.of(buy), market(List.of(lv(101, 5, 1), lv(100, 10, 1)), List.of(lv(110, 10, 1)), 0), seen());
        check("no flow, short queue ahead -> hold", shortQ.advice() == Advice.HOLD, shortQ);
        Result deep = run(buy, List.of(buy), market(List.of(lv(101, 73_100, 40), lv(100, 10, 1)), List.of(lv(110, 10, 1)), 0), seen());
        check("no flow, 73k ahead -> relist", deep.advice() == Advice.RELIST, deep);
        Result noRoom = run(buy, List.of(buy), market(List.of(lv(101, 73_100, 40), lv(100, 10, 1)), List.of(lv(101.5, 10, 1)), 0), seen());
        check("no flow, 73k ahead, no margin above -> cancel", noRoom.advice() == Advice.CANCEL, noRoom);
    }

    static void deepQueueRelistsDespiteCost() {
        Own buy = new Own(Side.BUY, 1000, 1000);
        Market m = market(List.of(lv(1900, 73_000, 40), lv(1000, 1000, 1)), List.of(lv(4000, 10, 1)), 1000);
        Result r = run(buy, List.of(buy), m, seen());
        check("days-long queue -> relist even when repricing is costly", r.advice() == Advice.RELIST && r.holdHours() > 24, r);
    }

    static void relistThatKillsMarginHoldsOrCancels() {
        Own buy = new Own(Side.BUY, 100, 1000);
        Market m = market(List.of(lv(101, 5000, 3), lv(100, 1000, 1)), List.of(lv(102, 10, 1)), 100_000);
        Result hold = run(buy, List.of(buy), m, seen());
        check("relisting would kill the margin -> hold", hold.advice() == Advice.HOLD, hold);
        Market slow = market(List.of(lv(101, 5000, 3), lv(100, 1000, 1)), List.of(lv(102, 10, 1)), 100);
        Result stuck = run(buy, List.of(buy), slow, seen());
        check("no margin to outbid and days to fill -> cancel", stuck.advice() == Advice.CANCEL && stuck.reason().contains("to fill"), stuck);
        Market worse = market(List.of(lv(101, 5000, 3), lv(100, 1000, 1)), List.of(lv(100.5, 10, 1)), 100);
        Result cancel = run(buy, List.of(buy), worse, seen());
        check("no margin at either price -> cancel", cancel.advice() == Advice.CANCEL, cancel);
    }

    static void undercutWithClosedSpreadHolds() {
        Own sell = new Own(Side.SELL, 105, 100);
        Market m = market(List.of(lv(103.9, 100, 1)), List.of(lv(104, 900, 3), lv(105, 100, 1)), 100);
        Result r = run(sell, List.of(sell), m, seen());
        check("undercut into a closed spread -> hold", r.status() == Status.UNDERCUT && r.advice() == Advice.HOLD, r);
    }

    static void expiredAndFilledShortCircuit() {
        Own buy = new Own(Side.BUY, 100, 0);
        Result filled = run(buy, List.of(buy), null, seen());
        Result expired = OrderAnalysis.analyze(new Own(Side.BUY, 100, 10), List.of(), null, seen(), true, NOW, P);
        check("zero remaining is filled", filled.status() == Status.FILLED, filled);
        check("expired wins", expired.status() == Status.EXPIRED, expired);
    }

    static void borderlineAdviceDoesNotFlip() {
        Own buy = new Own(Side.BUY, 1000, 1000);
        for (long ahead = 100; ahead < 100_000; ahead = ahead * 21 / 20 + 1) {
            Market m = market(List.of(lv(1001, ahead, 3), lv(1000, 1000, 1)), List.of(lv(1100, 10, 1)), 4000);
            Result probe = run(buy, List.of(buy), m, seen());
            double saved = (probe.holdHours() - probe.relistHours()) * 60;
            if (saved <= 8.2 || saved >= 9.8) continue;
            Result fresh = run(buy, List.of(buy), m, seen());
            Tracker wasRelist = seen();
            wasRelist.lastAdvice = Advice.RELIST;
            Result sticky = run(buy, List.of(buy), m, wasRelist);
            check("borderline: hold until clearly worth it", fresh.advice() == Advice.HOLD, fresh);
            check("borderline: keep relist until clearly not", sticky.advice() == Advice.RELIST, sticky);
            return;
        }
        check("found a borderline market", false, "none");
    }

    static void volumeRatioDecides() {
        Own buy = new Own(Side.BUY, 1000, 1000);
        Market fast = market(List.of(lv(1001, 24_500, 12), lv(1000, 1000, 1)), List.of(lv(1100, 10, 1)), 3500);
        Result deep = run(buy, List.of(buy), fast, seen());
        check("deep queue on a fast item -> relist", deep.advice() == Advice.RELIST, deep);
        check("relist reason names both waits", deep.reason().contains("here vs") && deep.reason().endsWith("relist."), deep.reason());
        Market quick = market(List.of(lv(1001, 1000, 2), lv(1000, 1000, 1)), List.of(lv(1100, 10, 1)), 16_000);
        Result shortQ = run(buy, List.of(buy), quick, seen());
        check("short queue on a fast item -> hold", shortQ.advice() == Advice.HOLD, shortQ);
        Market slow = market(List.of(lv(1001, 1500, 2), lv(1000, 1000, 1)), List.of(lv(1100, 10, 1)), 150);
        Result s = run(buy, List.of(buy), slow, seen());
        check("slow item, both waits long -> relist", s.advice() == Advice.RELIST && s.relistHours() > 1, s);
        Market same = market(List.of(lv(1001, 0, 0), lv(1000, 1000, 1)), List.of(lv(1100, 10, 1)), 200);
        Result e = run(buy, List.of(buy), same, seen());
        check("equal waits -> no relist", e.advice() != Advice.RELIST, e);
        Market squeezed = market(List.of(lv(1001, 24_500, 12), lv(1000, 1000, 1)), List.of(lv(1002, 10, 1)), 3500);
        Result m = run(buy, List.of(buy), squeezed, seen());
        check("margin check beats the volume ratio", m.advice() != Advice.RELIST, m);
    }

    static void topOfBookHasFillTime() {
        Own buy = new Own(Side.BUY, 1000, 500);
        Market m = market(List.of(lv(1000, 500, 1), lv(990, 9000, 4)), List.of(lv(1100, 10, 1)), 1000);
        Result r = run(buy, List.of(buy), m, seen());
        check("top of book: fill time is remaining / flow", r.status() == Status.TOP && Math.abs(r.holdHours() - 0.5) < 1e-9, r);
    }

    static void undercutsPushYouDeeper() {
        Own buy = new Own(Side.BUY, 1000, 1000);
        List<Level> bids = List.of(lv(1030, 3000, 3), lv(1000, 1000, 1));
        List<Level> asks = List.of(lv(1200, 10, 1));
        Result quiet = run(buy, List.of(buy), new Market(bids, asks, 2000, 2000, 0.01, 0, 0), seen());
        Result busy = run(buy, List.of(buy), new Market(bids, asks, 2000, 2000, 0.01, 0.5, 0.5), seen());
        check("no undercuts: plain queue / flow", Math.abs(quiet.holdHours() - 2.0) < 1e-9, quiet.holdHours());
        check("undercuts slow the fill, at most 2x", busy.holdHours() > 2 && busy.holdHours() <= 4 + 1e-9, busy.holdHours());
        check("busy item: relisting saves more time", busy.holdHours() - busy.relistHours() > quiet.holdHours() - quiet.relistHours(), busy);
        Result swamped = run(buy, List.of(buy), new Market(bids, asks, 2000, 2000, 0.01, 50, 50), seen());
        check("flow never drops below half", Math.abs(swamped.holdHours() - 4000.0 / 1000) < 1e-6, swamped.holdHours());
    }

    static void onTopFractionShape() {
        double lambda = 1.5, rho = OrderAnalysis.RECOVERY_PER_HOUR;
        check("on top at the start", Math.abs(OrderAnalysis.onTopFraction(lambda, rho, 0) - 1) < 1e-9, "");
        double pi = rho / (lambda + rho);
        check("long run: ρ/(λ+ρ)", Math.abs(OrderAnalysis.onTopFraction(lambda, rho, 1e6) - pi) < 1e-5, OrderAnalysis.onTopFraction(lambda, rho, 1e6));
        check("falls with time", OrderAnalysis.onTopFraction(lambda, rho, 1) > OrderAnalysis.onTopFraction(lambda, rho, 3), "");
        double withRecovery = OrderAnalysis.hoursToFill(4000, 2000, 0.3);
        check("fixed point: T = units / (flow × f(T))",
            Math.abs(withRecovery - 4000 / (2000 * OrderAnalysis.onTopFraction(0.3, rho, withRecovery))) < 1e-6, withRecovery);
    }

    static void tinyTimeSavingsHold() {
        Own buy = new Own(Side.BUY, 2300, 4000);
        Market m = market(List.of(lv(2300.3, 800, 1), lv(2300, 4000, 1)), List.of(lv(2600, 10, 1)), 7000);
        Result r = OrderAnalysis.analyze(buy, List.of(buy), m, seen(), false, NOW, P.withSlotValue(5e6));
        check("a couple of minutes saved -> hold", r.advice() == Advice.HOLD && r.reason().contains("only save"), r);
    }

    static void liveQueueSpeedRaisesFlow() {
        Own sell = new Own(Side.SELL, 5009.5, 1900);
        List<Level> bids = List.of(lv(2503, 100, 1));
        Tracker t = seen();
        Result before = OrderAnalysis.analyze(sell, List.of(sell),
            market(bids, List.of(lv(5009.4, 560, 2), lv(5009.5, 1900, 1)), 200), t, false, NOW, P);
        long at = NOW;
        Result after = before;
        for (long left = 500; left >= 260; left -= 60) {
            at += 75_000;
            after = OrderAnalysis.analyze(sell, List.of(sell),
                market(bids, List.of(lv(5009.4, left, 2), lv(5009.5, 1900, 1)), 200), t, false, at, P);
        }
        check("weekly average alone: hours away", before.holdHours() > 5, before.holdHours());
        check("a fast-moving queue shortens the estimate", after.holdHours() < before.holdHours() / 3, after.holdHours());
    }

    static void recentFillHolds() {
        Own buy = new Own(Side.BUY, 1000, 1000);
        List<Level> asks = List.of(lv(1100, 10, 1));
        Tracker t = seen();
        run(buy, List.of(buy), market(List.of(lv(1001, 20_000, 5), lv(1000, 1000, 1)), asks, 2000), t);
        Own partly = new Own(Side.BUY, 1000, 800);
        Result r = OrderAnalysis.analyze(partly, List.of(partly),
            market(List.of(lv(1001, 20_000, 5), lv(1000, 800, 1)), asks, 2000), t, false, NOW + 60_000, P);
        check("own order filling -> hold, not relist", r.advice() == Advice.HOLD && r.reason().startsWith("Filling now"), r);
        Result later = OrderAnalysis.analyze(partly, List.of(partly),
            market(List.of(lv(1001, 20_000, 5), lv(1000, 800, 1)), asks, 2000), t, false, NOW + 60_000 + 11 * 60_000, P);
        check("fill goes stale -> back to relist", later.advice() == Advice.RELIST, later);
    }

    static void quietLiveRateKeepsApiFlow() {
        Own buy = new Own(Side.BUY, 1000, 1000);
        Market m = market(List.of(lv(1001, 20_000, 5), lv(1000, 1000, 1)), List.of(lv(1100, 10, 1)), 2000);
        Tracker t = seen();
        Result first = run(buy, List.of(buy), m, t);
        Result r = OrderAnalysis.analyze(buy, List.of(buy), m, t, false, NOW + 30 * 60_000, P);
        check("a quiet half hour never makes it slower than the API rate", Math.abs(r.holdHours() - first.holdHours()) < 1e-9, r.holdHours());
    }

    static void cancelledRivalAheadDropsOut() {
        Own top = new Own(Side.BUY, 2072.1, 8000);
        Own low = new Own(Side.BUY, 1353.0, 6789);
        List<Own> own = List.of(top, low);
        List<Level> asks = List.of(lv(4058.8, 146, 1));
        Tracker t = seen();
        Market withRival = market(List.of(lv(2072.1, 8000, 1), lv(1400.0, 28_400, 1), lv(1353.0, 6789, 1), lv(1352.5, 873, 1)), asks, 5000);
        Result before = OrderAnalysis.analyze(low, own, withRival, t, false, NOW, P);
        check("rival between our orders is counted, our own top order is not", before.ahead() == 28_400, before);
        Market gone = market(List.of(lv(2072.1, 7928, 1), lv(1353.0, 6789, 1), lv(1352.5, 873, 1)), asks, 5000);
        Result after = OrderAnalysis.analyze(low, own, gone, t, false, NOW + 60_000, P);
        check("a cancelled rival level stops counting as ahead", after.ahead() == 0 && after.status() == Status.TOP, after);
        check("a cancel behind a surviving level is not fill speed", Math.abs(t.liveRate - 72 * 60) < 1, t.liveRate);
    }

    static void deepOrderIgnoresOwnVisibleLevels() {
        Own mine = new Own(Side.BUY, 2000, 8000);
        Own deep = new Own(Side.BUY, 50, 100);
        List<Level> bids = new java.util.ArrayList<>(List.of(lv(2000, 8000, 1)));
        for (int i = 1; i < P.bookDepth(); i++) bids.add(lv(1000 - i, 10, 1));
        Market m = market(bids, List.of(lv(4000, 10, 1)), 1000);
        Result r = run(deep, List.of(mine, deep), m, seen());
        check("our own visible order is not counted ahead of our deep order", r.ahead() == 10L * (P.bookDepth() - 1), r);
    }

    static void fillsComeOffTheFront() {
        List<Level> prev = List.of(lv(100, 50, 1), lv(99, 1000, 1), lv(98, 300, 1));
        check("top level shrinking is a fill",
            OrderAnalysis.frontFills(prev, List.of(lv(100, 30, 1), lv(99, 1000, 1), lv(98, 300, 1))) == 20, "");
        check("a level vanishing behind a surviving one is a cancel",
            OrderAnalysis.frontFills(prev, List.of(lv(100, 50, 1), lv(98, 300, 1))) == 0, "");
        check("top cleared, next level partly eaten: both fills",
            OrderAnalysis.frontFills(prev, List.of(lv(99, 400, 1), lv(98, 300, 1))) == 650, "");
        check("top cleared, then a cancel two levels down",
            OrderAnalysis.frontFills(prev, List.of(lv(99, 1000, 1))) == 50, "");
    }

    private static void shardAliases() {
        check("alias: Zealot Bruiser", "SHARD_BRUISER".equals(ProductIds.shardFromName("Zealot Bruiser Shard")), ProductIds.shardFromName("Zealot Bruiser Shard"));
        check("alias: Loch Emperor", "SHARD_SEA_EMPEROR".equals(ProductIds.shardFromName("Loch Emperor Shard")), "");
        check("alias: Shredded Sinew", "SHARD_OF_THE_SHREDDED".equals(ProductIds.shardFromName("Shredded Sinew Shard")), "");
        check("alias table loaded", ProductIds.aliases().size() >= 12, "" + ProductIds.aliases().size());
        check("plain shard spells its id", "SHARD_COD".equals(ProductIds.shardFromName("Cod Shard")), ProductIds.shardFromName("Cod Shard"));
        check("not a shard", ProductIds.shardFromName("Enchanted Bone") == null, "");
        java.util.Map<String, String> none = java.util.Map.of();
        check("unique suffix match", "SHARD_BRUISER".equals(ProductIds.shardFromName("Zealot Bruiser Shard", none, java.util.Set.of("SHARD_BRUISER", "SHARD_COD"))), "");
        check("ambiguous suffix keeps the guess", "SHARD_BIG_RED_FISH".equals(ProductIds.shardFromName("Big Red Fish Shard", none, java.util.Set.of("SHARD_FISH", "SHARD_RED_FISH"))), "");
        check("exact known beats suffix", "SHARD_RED_FISH".equals(ProductIds.shardFromName("Red Fish Shard", none, java.util.Set.of("SHARD_FISH", "SHARD_RED_FISH"))), "");
        check("no partial-word suffix", "SHARD_SEAFISH".equals(ProductIds.shardFromName("Seafish Shard", none, java.util.Set.of("SHARD_FISH"))), "");
    }

    private static void unknownItems() {
        ProductIds.reportFromSite(java.util.List.of("SHARD_ZEALOT_BRUISER"), java.util.List.of("SHARD_COD"));
        check("site-unknown id is flagged", ProductIds.isUnknown("SHARD_ZEALOT_BRUISER"), "");
        check("known id is not flagged", !ProductIds.isUnknown("SHARD_COD"), "");
        ProductIds.reportFromSite(java.util.List.of(), java.util.List.of("SHARD_ZEALOT_BRUISER"));
        check("flag clears once the site knows it", !ProductIds.isUnknown("SHARD_ZEALOT_BRUISER"), "");
    }

    private static void shardProductIds() {
        check("salmon shard maps to SHARD_SALMON", "SHARD_SALMON".equals(ProductIds.shard("SALMON_SHARD")), ProductIds.shard("SALMON_SHARD"));
        check("foxtrot shard maps", "SHARD_FOXTROT".equals(ProductIds.shard("FOXTROT_SHARD")), ProductIds.shard("FOXTROT_SHARD"));
        check("honeybuzz shard maps", "SHARD_HONEYBUZZ".equals(ProductIds.shard("HONEYBUZZ_SHARD")), ProductIds.shard("HONEYBUZZ_SHARD"));
        check("honeybuzz via names list", "SHARD_HONEYBUZZ".equals(ProductIds.fromNamesList("Honeybuzz Shard", "HONEYBUZZ_SHARD")), ProductIds.fromNamesList("Honeybuzz Shard", "HONEYBUZZ_SHARD"));
        check("honeybuzz via item id", "SHARD_HONEYBUZZ".equals(ProductIds.shard("HONEYBUZZ_SHARD")), "");
        check("honeybuzz via name guess", "SHARD_HONEYBUZZ".equals(ProductIds.shardFromName("Honeybuzz Shard")), ProductIds.shardFromName("Honeybuzz Shard"));
        check("honeybuzz via saved state", "SHARD_HONEYBUZZ".equals(ProductIds.shard("SHARD_HONEYBUZZ")), "");
        check("aliased shard via names list", "SHARD_CINDER_BAT".equals(ProductIds.fromNamesList("Cinderbat Shard", "CINDERBAT_SHARD")), ProductIds.fromNamesList("Cinderbat Shard", "CINDERBAT_SHARD"));
        check("normal items untouched", "BLESSED_BAIT".equals(ProductIds.fromNamesList("Blessed Bait", "BLESSED_BAIT")), "");
        check("bazaar shard list loaded", ProductIds.knownShards().contains("SHARD_HONEYBUZZ") && ProductIds.knownShards().contains("SHARD_INVISIBUG"), "");
        check("already-right ids stay", "SHARD_SALMON".equals(ProductIds.shard("SHARD_SALMON")), ProductIds.shard("SHARD_SALMON"));
        check("prismarine shard is a normal item", "PRISMARINE_SHARD".equals(ProductIds.shard("PRISMARINE_SHARD")), ProductIds.shard("PRISMARINE_SHARD"));
        check("enchanted prismarine too", "ENCHANTED_PRISMARINE_SHARD".equals(ProductIds.shard("ENCHANTED_PRISMARINE_SHARD")), ProductIds.shard("ENCHANTED_PRISMARINE_SHARD"));
        check("other items unchanged", "ENCHANTED_DARK_OAK_LOG".equals(ProductIds.shard("ENCHANTED_DARK_OAK_LOG")), ProductIds.shard("ENCHANTED_DARK_OAK_LOG"));
    }

    private static void iconSpecs() {
        check("vanilla mob head shard is an item icon", "item:minecraft:zombie_head".equals(IconSpec.of(null, "minecraft:zombie_head", "minecraft:zombie_head", true)), IconSpec.of(null, "minecraft:zombie_head", "minecraft:zombie_head", true));
        check("skin hash wins", "skull:abc".equals(IconSpec.of("abc", null, "minecraft:player_head", true)), "");
        check("pack model wins over item", "model:hypixel:x".equals(IconSpec.of(null, "hypixel:x", "minecraft:paper", true)), "");
        check("menu filler is not recorded", IconSpec.of(null, "minecraft:black_stained_glass_pane", "minecraft:black_stained_glass_pane", false) == null, "");
    }

    private static void hypixelRank() {
        java.util.List<HypixelRank.Segment> line = java.util.List.of(
            new HypixelRank.Segment("[", 0x555555), new HypixelRank.Segment("284", 0x55FFFF), new HypixelRank.Segment("] ", 0x555555),
            new HypixelRank.Segment("[MVP", 0x55FFFF), new HypixelRank.Segment("+", 0xFF5555), new HypixelRank.Segment("] 94mb", 0x55FFFF),
            new HypixelRank.Segment(" \u2672", 0xAAAAAA));
        java.util.List<HypixelRank.Segment> rank = HypixelRank.find(line, "94mb");
        check("rank text and colours", rank != null && rank.size() == 3 && rank.get(0).text().equals("[MVP") && rank.get(1).rgb() == 0xFF5555 && rank.get(2).text().equals("]"), String.valueOf(rank));
        check("no rank: empty", HypixelRank.find(java.util.List.of(new HypixelRank.Segment("[12] 94mb", 0xAAAAAA)), "94mb").isEmpty(), "");
        check("other player's line: null", HypixelRank.find(line, "Notch") == null, "");
        check("name must be a whole word", HypixelRank.find(java.util.List.of(new HypixelRank.Segment("[VIP] 94mbx", 0x55FF55)), "94mb") == null, "");
    }

    private static void shareSync() {
        check("site turned it off later: adopt off", Boolean.FALSE.equals(ProfileSync.adoptShare(true, 100, false, 200)), "");
        check("site turned it on later: adopt on", Boolean.TRUE.equals(ProfileSync.adoptShare(false, 100, true, 200)), "");
        check("our change is newer: keep ours", ProfileSync.adoptShare(true, 300, false, 200) == null, "");
        check("same value: nothing to do", ProfileSync.adoptShare(true, 100, true, 200) == null, "");
    }

    private static void profileHours() {
        long h0 = 1_796_000_000_000L / 3_600_000L * 3_600_000L;
        Earnings e = new Earnings();
        e.onBuyClaim("Oak", 10, 100, h0 + 1_000);
        e.onSellClaim("Oak", 10, 150, h0 + 2_000);
        e.onBuyClaim("Oak", 10, 100, h0 + 3_600_000L + 5);
        e.onSellClaim("Oak", 5, 80, h0 + 3_600_000L + 10);
        java.util.List<double[]> hours = e.hourly();
        check("two hours with sales", hours.size() == 2, hours.size());
        check("first hour profit", hours.get(0)[0] == h0 && Math.round(hours.get(0)[1]) == 50 && hours.get(0)[2] == 1, java.util.Arrays.toString(hours.get(0)));
        check("second hour profit", Math.round(hours.get(1)[1]) == 30, java.util.Arrays.toString(hours.get(1)));
        java.util.Map<Long, String> sent = new java.util.HashMap<>();
        check("all new at first", ProfileSync.changed(hours, sent, 10, Long.MAX_VALUE).size() == 2, "");
        sent.put((long) hours.get(0)[0], ProfileSync.signature(hours.get(0)));
        java.util.List<double[]> changed = ProfileSync.changed(hours, sent, 10, Long.MAX_VALUE);
        check("only the unsent hour", changed.size() == 1 && changed.get(0)[0] == hours.get(1)[0], changed.size());
        check("max caps the batch, newest first", ProfileSync.changed(hours, new java.util.HashMap<>(), 1, Long.MAX_VALUE).get(0)[0] == hours.get(1)[0], "");
        e.onBuyClaim("Oak", 10, 100, h0 + 20 * 60_000L);
        e.onSellClaim("Oak", 10, 140, h0 + 21 * 60_000L);
        java.util.List<double[]> slots = e.hourly();
        check("15-minute slots", slots.size() == 3 && slots.get(1)[0] == h0 + 15 * 60_000L && Math.round(slots.get(1)[1]) == 40, slots.size());
    }

    static void hypixelStreamingParser() {
        StringBuilder sells = new StringBuilder();
        for (int i = 0; i < 12; i++) sells.append(i == 0 ? "" : ",").append("{\"amount\":").append(100 + i)
            .append(",\"pricePerUnit\":").append(50 - i).append(",\"orders\":").append(i + 1).append("}");
        String doc = "{\"success\":true,\"lastUpdated\":1765000000000,\"products\":{"
            + "\"OTHER\":{\"product_id\":\"OTHER\",\"sell_summary\":[{\"amount\":1,\"pricePerUnit\":1,\"orders\":1}],\"buy_summary\":[],\"quick_status\":{\"x\":[1,{\"y\":2}]}},"
            + "\"COAL\":{\"product_id\":\"COAL\",\"sell_summary\":[" + sells + "],"
            + "\"buy_summary\":[{\"amount\":7,\"pricePerUnit\":60.5,\"orders\":2}],"
            + "\"quick_status\":{\"productId\":\"COAL\",\"sellPrice\":50,\"sellVolume\":900,\"sellMovingWeek\":16800,"
            + "\"sellOrders\":12,\"buyPrice\":60.5,\"buyVolume\":7,\"buyMovingWeek\":3360,\"buyOrders\":2}}}}";
        try {
            HypixelBazaar.Snapshot snap = HypixelBazaar.parse(new java.io.StringReader(doc), java.util.Set.of("COAL", "MISSING"), 0);
            HypixelBazaar.Product c = snap.products().get("COAL");
            check("hypixel: lastUpdated read", snap.lastUpdated() == 1765000000000L && !snap.unchanged(), snap.lastUpdated());
            check("hypixel: untracked products skipped", !snap.products().containsKey("OTHER") && snap.products().size() == 1, snap.products().keySet());
            check("hypixel: bids are sell_summary (top 10)", c.bids().size() == 10 && c.bids().get(0).price() == 50 && c.bids().get(0).amount() == 100 && c.bids().get(0).orders() == 1, c.bids());
            check("hypixel: asks are buy_summary", c.asks().size() == 1 && c.asks().get(0).price() == 60.5 && c.asks().get(0).orders() == 2, c.asks());
            check("hypixel: buy orders fill from sellMovingWeek/168", c.buyOrderFillPerHour() == 100 && c.sellOfferFillPerHour() == 20, c);
            check("hypixel: quick_status units/orders by side", c.bidUnits() == 900 && c.bidOrders() == 12 && c.askUnits() == 7 && c.askOrders() == 2, c);
            HypixelBazaar.Snapshot same = HypixelBazaar.parse(new java.io.StringReader(doc), java.util.Set.of("COAL"), 1765000000000L);
            check("hypixel: same lastUpdated skips processing", same.unchanged() && same.products().isEmpty(), same);
            boolean threw = false;
            try { HypixelBazaar.parse(new java.io.StringReader("{\"success\":false,\"cause\":\"x\"}"), java.util.Set.of(), 0); }
            catch (java.io.IOException e) { threw = true; }
            check("hypixel: success=false fails the poll", threw, "");
        } catch (Exception e) {
            check("hypixel parser threw", false, e);
        }
    }

    static void pollCadence() {
        Result far = new Result(Status.OUTBID, 100, 5000, 1, 5, 1, 1, 0, 0, Advice.HOLD, "");
        Result soon = new Result(Status.TOP, 100, 0, 1, 0.2, 0, 1, 0, 0, Advice.NONE, "");
        long never = Long.MAX_VALUE;
        check("cadence: idle when nothing is near", PollCadence.intervalMs(true, false, never, List.of(far)) == PollCadence.IDLE_MS, "");
        check("cadence: fast with the Bazaar open", PollCadence.intervalMs(true, true, never, List.of(far)) == PollCadence.FAST_MS, "");
        check("cadence: fast when an order is about to fill", PollCadence.intervalMs(true, false, never, List.of(far, soon)) == PollCadence.FAST_MS, "");
        check("cadence: fast right after a status change", PollCadence.intervalMs(true, false, 30_000, List.of(far)) == PollCadence.FAST_MS, "");
        check("cadence: slow again later", PollCadence.intervalMs(true, false, 10 * 60_000L, List.of(far)) == PollCadence.IDLE_MS, "");
        check("cadence: unfocused is slowest, even near", PollCadence.intervalMs(false, true, 0, List.of(soon)) == PollCadence.UNFOCUSED_MS, "");
        check("cadence: idle within 2-5 min", PollCadence.IDLE_MS >= 120_000 && PollCadence.IDLE_MS <= 300_000, "");
    }
}
