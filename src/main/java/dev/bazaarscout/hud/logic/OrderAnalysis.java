package dev.bazaarscout.hud.logic;

import java.util.ArrayList;
import java.util.List;

public final class OrderAnalysis {
    private OrderAnalysis() {}

    public enum Side { BUY, SELL }

    public enum Status { TOP, TIED, OUTBID, UNDERCUT, FILLED, EXPIRED, UNKNOWN }

    public static boolean claimable(Status status, long remaining, long amount) {
        return status == Status.FILLED || (status == Status.EXPIRED && remaining < amount);
    }

    public enum Advice { NONE, HOLD, RELIST, CANCEL }

    public record Level(double price, long amount, int orders) {}

    public record Own(Side side, double price, long remaining, double costBasis) {
        public Own(Side side, double price, long remaining) { this(side, price, remaining, Double.NaN); }
    }

    public record Market(List<Level> bids, List<Level> asks, double buyOrderFillPerHour, double sellOfferFillPerHour, double sigmaHourly,
                         double undercutBuy, double undercutSell) {
        public Market(List<Level> bids, List<Level> asks, double buyOrderFillPerHour, double sellOfferFillPerHour, double sigmaHourly) {
            this(bids, asks, buyOrderFillPerHour, sellOfferFillPerHour, sigmaHourly, 0, 0);
        }
        List<Level> book(Side side) { return side == Side.BUY ? bids : asks; }
        double fillPerHour(Side side) { return side == Side.BUY ? buyOrderFillPerHour : sellOfferFillPerHour; }
        double undercutPerRival(Side side) { return side == Side.BUY ? undercutBuy : undercutSell; }
    }

    static final double RIVAL_BAND = 0.01;
    static final double MIN_FLOW_SHARE = 0.5;
    static final double LIVE_RATE_WINDOW_HOURS = 15.0 / 60.0;
    static final double LIVE_RATE_TRUST_HOURS = 10.0 / 60.0;
    static final long RECENT_FILL_MS = 10 * 60_000L;
    static final double RECOVERY_PER_HOUR = 0.6;

    static int rivals(Market market, Side side, List<Own> ownBook) {
        List<Level> book = market.book(side);
        if (book.isEmpty()) return 0;
        double top = book.get(0).price();
        int rivals = 0;
        for (Level l : book) {
            if (Math.abs(l.price() - top) > top * RIVAL_BAND) break;
            int ownOrders = 0;
            for (Own o : ownBook) if (o.side() == side && same(o.price(), l.price()) && o.remaining() > 0) ownOrders++;
            rivals += Math.max(0, l.orders() - ownOrders);
        }
        return rivals;
    }

    static double onTopFraction(double lambda, double rho, double hours) {
        if (lambda <= 0) return 1;
        double k = lambda + rho;
        double pi = rho / k;
        double x = k * hours;
        if (x < 1e-9) return 1;
        return pi + (1 - pi) * (1 - Math.exp(-x)) / x;
    }

    static double hoursToFill(double units, double flow, double lambda) {
        if (flow <= 0) return Double.POSITIVE_INFINITY;
        if (units <= 0) return 0;
        double t = units / flow;
        for (int i = 0; i < 50; i++) {
            double share = Math.max(MIN_FLOW_SHARE, onTopFraction(lambda, RECOVERY_PER_HOUR, t));
            double next = units / (flow * share);
            if (Math.abs(next - t) < 1e-9 * Math.max(1, t)) return next;
            t = next;
        }
        return t;
    }

    static double lambda(Market market, Side side, List<Own> ownBook) {
        return rivals(market, side, ownBook) * Math.max(0, market.undercutPerRival(side));
    }

    public record Params(double tax, double tick, double riskK, double opportunityPerHour, double relistHours, double defaultSigma, int bookDepth,
                         double slotValuePerHour, double minSavedHours) {
        public static final Params DEFAULT = new Params(0.0125, 0.1, 1.0, 0.005, 2.0 / 60.0, 0.01, 10, Double.NaN, 10.0 / 60.0);

        public Params withSlotValue(double coinsPerHour) {
            return new Params(tax, tick, riskK, opportunityPerHour, relistHours, defaultSigma, bookDepth, coinsPerHour, minSavedHours);
        }

        public Params withMinSaved(double hours) {
            return new Params(tax, tick, riskK, opportunityPerHour, relistHours, defaultSigma, bookDepth, slotValuePerHour, hours);
        }
    }

    public static final class Tracker {
        long sameAhead = -1;
        long lastLevelAmount = -1;
        long lastOwnAtPrice = -1;
        boolean seenInBook;
        public long menuOpenMs;
        Advice lastAdvice = Advice.NONE;
        Status lastStatus = Status.UNKNOWN;
        long lastQueue = -1;
        long lastPollMs;
        double liveRate = -1;
        double liveHours;
        long lastRemaining = -1;
        long lastFillMs;
        List<Level> lastFront;
        final long firstSeenMs;

        public Tracker(long firstSeenMs) { this.firstSeenMs = firstSeenMs; }

        public record State(long firstSeenMs, long sameAhead, long lastLevelAmount, long lastOwnAtPrice, boolean seenInBook, Advice lastAdvice,
                            long lastQueue, long lastPollMs, double liveRate, double liveHours, long lastRemaining, long lastFillMs) {}

        public State state() {
            return new State(firstSeenMs, sameAhead, lastLevelAmount, lastOwnAtPrice, seenInBook, lastAdvice,
                lastQueue, lastPollMs, liveRate, liveHours, lastRemaining, lastFillMs);
        }

        public static Tracker of(State s) {
            Tracker t = new Tracker(s.firstSeenMs());
            t.sameAhead = s.sameAhead();
            t.lastLevelAmount = s.lastLevelAmount();
            t.lastOwnAtPrice = s.lastOwnAtPrice();
            t.seenInBook = s.seenInBook();
            t.lastAdvice = s.lastAdvice() == null ? Advice.NONE : s.lastAdvice();
            t.lastPollMs = s.lastPollMs();
            t.lastQueue = s.lastPollMs() > 0 ? s.lastQueue() : -1;
            t.liveRate = s.liveHours() > 0 ? s.liveRate() : -1;
            t.liveHours = s.liveHours();
            t.lastRemaining = s.lastPollMs() > 0 ? s.lastRemaining() : -1;
            t.lastFillMs = s.lastFillMs();
            return t;
        }

        void observe(long nowMs, long queue, long filled, long remaining) {
            if (filled >= 0 && lastPollMs > 0 && nowMs > lastPollMs) {
                double dt = (nowMs - lastPollMs) / 3_600_000.0;
                double instant = filled / dt;
                double alpha = 1 - Math.exp(-dt / LIVE_RATE_WINDOW_HOURS);
                liveRate = liveRate < 0 ? instant : liveRate + alpha * (instant - liveRate);
                liveHours += dt;
            }
            if (lastRemaining >= 0 && remaining < lastRemaining) lastFillMs = nowMs;
            lastQueue = queue;
            lastRemaining = remaining;
            lastPollMs = nowMs;
        }

        double flow(double apiFlow) {
            if (liveRate < 0) return apiFlow;
            double w = Math.min(1, liveHours / LIVE_RATE_TRUST_HOURS);
            return Math.max(apiFlow, w * liveRate + (1 - w) * apiFlow);
        }

        boolean fillingNow(long nowMs) {
            return lastFillMs > 0 && nowMs - lastFillMs < RECENT_FILL_MS;
        }
    }

    public record Result(
        Status status, long remaining, long ahead, double bestOther,
        double holdHours, double relistHours, double relistPrice,
        double repriceCost, double timeValue, Advice advice, String reason) {}

    private static final double EPS = 1e-4;
    private static final long BOOK_LAG_MS = 3 * 60_000L;
    static final double HYSTERESIS = 0.2;
    static final double LONG_WAIT_HOURS = 24;

    static long frontFills(List<Level> prev, List<Level> cur) {
        long fills = 0;
        boolean cleared = true;
        for (Level l : prev) {
            long now = 0;
            for (Level c : cur) if (same(c.price(), l.price())) { now = c.amount(); break; }
            if (cleared) fills += Math.max(0, l.amount() - now);
            cleared = cleared && now == 0;
        }
        return fills;
    }

    static boolean same(double a, double b) { return Math.abs(a - b) < EPS; }

    static boolean better(Side side, double a, double b) { return side == Side.BUY ? a > b + EPS : a < b - EPS; }

    public static Result analyze(Own order, List<Own> ownBook, Market market, Tracker tracker, boolean expired, long nowMs, Params p) {
        Result result = analyzeOnce(order, ownBook, market, tracker, expired, nowMs, p);
        tracker.lastAdvice = result.advice();
        Status s = result.status();
        if (s == Status.TOP || s == Status.TIED || s == Status.OUTBID || s == Status.UNDERCUT) tracker.lastStatus = s;
        return result;
    }

    private static Result analyzeOnce(Own order, List<Own> ownBook, Market market, Tracker tracker, boolean expired, long nowMs, Params p) {
        if (expired) return simple(Status.EXPIRED, order.remaining(), "Expired: claim it from Manage Orders.");
        if (order.remaining() <= 0) return simple(Status.FILLED, 0, "Filled: ready to claim.");
        if (market == null) return simple(Status.UNKNOWN, order.remaining(), "No market data for this item.");

        Side side = order.side();
        List<Level> book = market.book(side);
        long ownAtPrice = 0;
        int ownOrdersAtPrice = 0;
        for (Own o : ownBook) {
            if (o.side() == side && same(o.price(), order.price()) && o.remaining() > 0) {
                ownAtPrice += o.remaining();
                ownOrdersAtPrice++;
            }
        }

        Level atPrice = null;
        for (Level l : book) if (same(l.price(), order.price())) { atPrice = l; break; }
        boolean visible = book.size() < p.bookDepth()
            || (!book.isEmpty() && !better(side, book.get(book.size() - 1).price(), order.price()));

        long remaining = order.remaining();
        if (atPrice == null) {
            boolean menuSaysOpen = tracker.menuOpenMs > 0 && nowMs - tracker.menuOpenMs < BOOK_LAG_MS;
            if (visible && tracker.seenInBook && !menuSaysOpen) {
                return simple(tracker.lastStatus, remaining, "Gone from the book: check in game.");
            }
            if (!visible) {
                long aheadVisible = 0;
                for (Level l : book) aheadVisible += Math.max(0, l.amount() - Math.min(ownAt(ownBook, side, l.price()), l.amount()));
                Status deep = side == Side.BUY ? Status.OUTBID : Status.UNDERCUT;
                return advise(deep, order, remaining, aheadVisible, book.get(0).price(), market, p, tracker.lastAdvice, lambda(market, side, ownBook),
                    market.fillPerHour(side), false);
            }
            return simple(Status.UNKNOWN, remaining, tracker.seenInBook
                ? "Not in the book right now; the menu still shows it open."
                : "Not in the book yet: open Manage Orders to check it.");
        }
        tracker.seenInBook = true;
        if (atPrice.orders() <= ownOrdersAtPrice) {
            long levelTotal = atPrice.amount();
            remaining = ownAtPrice > 0 ? Math.min(remaining, Math.max(1, Math.round((double) levelTotal * remaining / ownAtPrice))) : remaining;
        } else {
            remaining = Math.min(remaining, Math.max(1, atPrice.amount() - (atPrice.orders() - ownOrdersAtPrice)));
        }
        long ownAtPriceNow = Math.min(ownAtPrice, atPrice.amount());
        long othersAtPrice = Math.max(0, atPrice.amount() - ownAtPriceNow);

        if (tracker.sameAhead < 0) {
            tracker.sameAhead = othersAtPrice;
        } else if (tracker.lastLevelAmount >= 0) {
            long ownFilled = Math.max(0, tracker.lastOwnAtPrice - ownAtPriceNow);
            long drained = Math.max(0, tracker.lastLevelAmount - atPrice.amount() - ownFilled);
            tracker.sameAhead = Math.max(0, tracker.sameAhead - drained);
        }
        tracker.sameAhead = Math.min(tracker.sameAhead, othersAtPrice);
        tracker.lastLevelAmount = atPrice.amount();
        tracker.lastOwnAtPrice = ownAtPriceNow;

        long ahead = tracker.sameAhead;
        double bestOther = Double.NaN;
        for (Level l : book) {
            long own = 0;
            int ownOrders = 0;
            for (Own o : ownBook) {
                if (o.side() == side && same(o.price(), l.price()) && o.remaining() > 0) { own += o.remaining(); ownOrders++; }
            }
            boolean hasOthers = l.orders() > ownOrders;
            if (hasOthers && Double.isNaN(bestOther)) bestOther = l.price();
            if (better(side, l.price(), order.price())) ahead += Math.max(0, l.amount() - Math.min(own, l.amount()));
        }

        List<Level> front = new ArrayList<>();
        for (Level l : book) if (!better(side, order.price(), l.price())) front.add(l);
        long filled = tracker.lastFront == null ? -1 : frontFills(tracker.lastFront, front);
        tracker.lastFront = front;
        tracker.observe(nowMs, ahead + remaining, filled, remaining);
        double flow = tracker.flow(market.fillPerHour(side));

        Status status;
        if (Double.isNaN(bestOther) || better(side, order.price(), bestOther)) status = Status.TOP;
        else if (same(bestOther, order.price())) status = tracker.sameAhead > 0 ? Status.TIED : Status.TOP;
        else status = side == Side.BUY ? Status.OUTBID : Status.UNDERCUT;

        if (status == Status.TOP) {
            double eta = hoursToFill(tracker.sameAhead + remaining, flow, lambda(market, side, ownBook));
            return new Result(status, remaining, tracker.sameAhead, bestOther, eta, 0, order.price(), 0, 0, Advice.NONE, "Top of the book.");
        }
        return advise(status, order, remaining, ahead, bestOther, market, p, tracker.lastAdvice, lambda(market, side, ownBook),
            flow, tracker.fillingNow(nowMs));
    }

    private static long ownAt(List<Own> ownBook, Side side, double price) {
        long own = 0;
        for (Own o : ownBook) if (o.side() == side && same(o.price(), price) && o.remaining() > 0) own += o.remaining();
        return own;
    }

    private static Result advise(Status status, Own order, long remaining, long ahead, double bestOther, Market market, Params p, Advice previous,
                                 double lambda, double flow, boolean fillingNow) {
        Side side = order.side();
        double relistPrice = side == Side.BUY ? bestOther + p.tick() : bestOther - p.tick();
        Level bestAsk = market.asks().isEmpty() ? null : market.asks().get(0);
        Level bestBid = market.bids().isEmpty() ? null : market.bids().get(0);
        if (flow <= 0) {
            if (ahead <= remaining) {
                return new Result(status, remaining, ahead, bestOther, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
                    relistPrice, 0, 0, Advice.HOLD, "Nothing is trading: relisting won't speed it up.");
            }
            boolean noMargin = side == Side.BUY && bestAsk != null && (bestAsk.price() - p.tick()) * (1 - p.tax()) - relistPrice <= 0
                || side == Side.SELL && !Double.isNaN(order.costBasis()) && relistPrice * (1 - p.tax()) <= order.costBasis();
            return new Result(status, remaining, ahead, bestOther, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
                relistPrice, 0, 0, noMargin ? Advice.CANCEL : Advice.RELIST,
                noMargin ? "Nothing is trading and " + compact(ahead) + " are ahead; moving up leaves no margin: cancel."
                         : "Nothing is trading and " + compact(ahead) + " are ahead: only the front gets the next trade.");
        }

        double holdHours = hoursToFill(ahead + remaining, flow, lambda);
        double relistHours = hoursToFill(remaining, flow, lambda) + p.relistHours();
        double perUnit = Math.abs(relistPrice - order.price()) * (side == Side.SELL ? 1 - p.tax() : 1);
        double slotCost = Double.isNaN(p.slotValuePerHour())
            ? p.opportunityPerHour() * remaining * order.price() * p.relistHours()
            : p.slotValuePerHour() * p.relistHours();
        double repriceCost = perUnit * remaining + slotCost;

        if (side == Side.BUY && bestAsk != null) {
            double exit = (bestAsk.price() - p.tick()) * (1 - p.tax());
            if (exit - relistPrice <= 0) {
                boolean stillProfitable = exit - order.price() > 0;
                if (stillProfitable && holdHours > LONG_WAIT_HOURS) {
                    return new Result(status, remaining, ahead, bestOther, holdHours, relistHours, relistPrice, repriceCost, 0,
                        Advice.CANCEL, "Profitable but ~" + hours(holdHours) + " to fill, and outbidding leaves no margin: cancel.");
                }
                return new Result(status, remaining, ahead, bestOther, holdHours, relistHours, relistPrice, repriceCost, 0,
                    stillProfitable ? Advice.HOLD : Advice.CANCEL,
                    stillProfitable ? "Outbidding leaves no margin after tax; your price still has one."
                                    : "No margin left at either price: cancel.");
            }
        }
        if (side == Side.SELL && !Double.isNaN(order.costBasis()) && relistPrice * (1 - p.tax()) <= order.costBasis()) {
            return new Result(status, remaining, ahead, bestOther, holdHours, relistHours, relistPrice, repriceCost, 0,
                Advice.HOLD, "Undercutting would sell below what you paid.");
        }
        if (side == Side.SELL && bestBid != null && relistPrice <= bestBid.price() + p.tick() + EPS) {
            return new Result(status, remaining, ahead, bestOther, holdHours, relistHours, relistPrice, repriceCost, 0,
                Advice.HOLD, "Spread has closed: undercutting gains nothing over selling instantly.");
        }

        double saved = holdHours - relistHours;
        if (fillingNow) {
            return new Result(status, remaining, ahead, bestOther, holdHours, relistHours, relistPrice, repriceCost, 0,
                Advice.HOLD, "Filling now: buyers are reaching your price.");
        }
        if (saved <= 0) {
            return new Result(status, remaining, ahead, bestOther, holdHours, relistHours, relistPrice, repriceCost, 0,
                Advice.HOLD, "Relisting wouldn't fill any faster.");
        }
        double bar = p.minSavedHours() * (previous == Advice.RELIST ? 1 - HYSTERESIS : 1);
        if (saved < bar) {
            return new Result(status, remaining, ahead, bestOther, holdHours, relistHours, relistPrice, repriceCost, 0,
                Advice.HOLD, "Relisting would only save " + hours(saved) + ".");
        }
        return new Result(status, remaining, ahead, bestOther, holdHours, relistHours, relistPrice, repriceCost, 0,
            Advice.RELIST, "~" + hours(holdHours) + " here vs ~" + hours(relistHours) + " at the top: relist.");
    }

    private static Result simple(Status status, long remaining, String reason) {
        return new Result(status, remaining, 0, Double.NaN, 0, 0, Double.NaN, 0, 0, Advice.NONE, reason);
    }

    public static String hours(double h) {
        if (h < 1) return Math.max(1, Math.round(h * 60)) + "m";
        if (h < 48) return String.format(java.util.Locale.ROOT, "%.1fh", h);
        return Math.round(h / 24) + "d";
    }

    public static String compact(double v) {
        if (v >= 1e6) return String.format(java.util.Locale.ROOT, "%.1fM", v / 1e6);
        if (v >= 1e3) return String.format(java.util.Locale.ROOT, "%.1fk", v / 1e3);
        return String.format(java.util.Locale.ROOT, "%.0f", v);
    }
}
