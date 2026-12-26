package dev.bazaarscout.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.bazaarscout.hud.logic.OrderAnalysis.Status;
import dev.bazaarscout.hud.logic.OrderEnds;
import dev.bazaarscout.hud.logic.OrderAnalysis.Tracker;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;

final class OrdersShareClient {
    private static final long CHECK_MS = 60_000L;
    private static final long HEARTBEAT_MS = 30 * 60_000L;

    private static CompletableFuture<?> submitting;
    private static long checkedAt;
    private static long sentAt;
    private static String lastSent;
    private static final Map<String, Long> filledSeenAt = new HashMap<>();
    private static final java.util.Set<String> exactFills = new HashSet<>();
    private static OrderEnds ends = new OrderEnds();
    private static volatile String uploadError = "";

    private OrdersShareClient() {}

    static String uploadError() { return uploadError; }

    static void accountChanged() {
        ends = new OrderEnds();
        filledSeenAt.clear();
        exactFills.clear();
        submitting = null;
        checkedAt = 0;
        sentAt = 0;
        lastSent = null;
        uploadError = "";
    }

    static void chatFilled(BazaarHudClient.TrackedOrder t, long now) {
        filledSeenAt.putIfAbsent(t.order.key(), now);
        exactFills.add(t.order.key());
        ends.add(OrderEnds.chatFill(t.order.key(), filledSeenAt.get(t.order.key())));
    }

    static void cancelled(BazaarHudClient.TrackedOrder t, long now) {
        ends.add(OrderEnds.cancelled(t.order.key(), now, lastOpenAt(t)));
    }

    static void vanished(BazaarHudClient.TrackedOrder t, long now) {
        String key = t.order.key();
        long seen = filledSeenAt.getOrDefault(key, 0L);
        long open = exactFills.contains(key) ? seen : lastOpenAt(t);
        ends.add(OrderEnds.vanished(key, t.remaining, t.order.amount(), seen, open, now));
    }

    static void revived(String key) { ends.revive(key); }

    private static long lastOpenAt(BazaarHudClient.TrackedOrder t) {
        return Math.max(t.tracker.state().lastPollMs(), t.tracker.menuOpenMs);
    }

    static CompletableFuture<?> flush(Collection<BazaarHudClient.TrackedOrder> orders, dev.bazaarscout.hud.logic.Earnings earnings) {
        checkedAt = 0;
        lastSent = null;
        submitting = null;
        maybeSubmit(orders, earnings);
        return submitting == null ? CompletableFuture.completedFuture(null) : submitting;
    }

    static void maybeSubmit(Collection<BazaarHudClient.TrackedOrder> orders, dev.bazaarscout.hud.logic.Earnings earnings) {
        long now = System.currentTimeMillis();
        for (BazaarHudClient.TrackedOrder t : orders) {
            if (t.status() == Status.FILLED) filledSeenAt.putIfAbsent(t.order.key(), now);
        }
        if (!HudConfig.get().sharing().orders || !BazaarHudClient.dataIsCurrentAccounts()) return;
        if (submitting != null && !submitting.isDone()) return;
        if (now - checkedAt < CHECK_MS) return;
        checkedAt = now;

        JsonArray list = new JsonArray();
        for (BazaarHudClient.TrackedOrder t : orders) list.add(order(t));
        List<OrderEnds.End> ended = ends.pending();
        JsonArray endList = new JsonArray();
        for (OrderEnds.End e : ended) endList.add(end(e));
        String key = Minecraft.getInstance().getUser().getProfileId() + list.toString() + endList;
        JsonObject body = new JsonObject();
        body.add("orders", list);
        if (!endList.isEmpty()) body.add("ended", endList);
        java.util.List<double[]> hours = HudConfig.get().sharing().leaderboard ? null : ProfileHoursClient.attach(body, earnings);
        LeaderboardClient.addShare(body);
        RankReader.attach(body);
        if (hours == null && key.equals(lastSent) && now - sentAt < HEARTBEAT_MS) return;
        if (hours == null && lastSent == null && list.isEmpty() && sentAt > 0) return;

        java.util.UUID account = Minecraft.getInstance().getUser().getProfileId();
        submitting = AuthClient.post("/api/orders", body).thenAccept(response -> {
            if (response.statusCode() / 100 == 2) {
                ProfileHoursClient.sentOk(hours);
                ends.ack(ended);
                LeaderboardClient.applyShare(account, response.body());
                uploadError = "";
                lastSent = key;
                sentAt = now;
            } else {
                fail(LeaderboardClient.errorOf(response));
            }
        }).exceptionally(e -> {
            Throwable c = e.getCause() == null ? e : e.getCause();
            fail(c.getClass().getSimpleName() + (c.getMessage() == null ? "" : ": " + c.getMessage()));
            return null;
        });
    }

    private static JsonObject order(BazaarHudClient.TrackedOrder t) {
        Tracker.State s = t.tracker.state();
        Status status = t.status();
        JsonObject o = new JsonObject();
        o.addProperty("key", t.order.key());
        o.addProperty("item", t.order.item());
        o.addProperty("productId", t.order.productId() == null ? "UNKNOWN" : t.order.productId());
        o.addProperty("side", t.order.side().name());
        o.addProperty("price", t.order.price());
        o.addProperty("amount", t.order.amount());
        o.addProperty("remaining", Math.max(0, Math.min(t.remaining, t.order.amount())));
        long filledUnits = t.order.amount() - Math.max(0, Math.min(t.remaining, t.order.amount()));
        if (t.claimed >= 0) o.addProperty("claimed", Math.min(t.claimed, filledUnits));
        o.addProperty("status", status.name());
        o.addProperty("advice", t.advice().name());
        o.addProperty("ahead", t.result == null ? 0 : Math.max(0, t.result.ahead()));
        double eta = t.result == null ? Double.NaN : t.result.holdHours();
        if (Double.isFinite(eta) && eta >= 0) o.addProperty("etaHours", Math.round(eta * 1e4) / 1e4);
        if (s.liveHours() > 0 && s.liveRate() >= 0) {
            o.addProperty("liveRate", Math.round(s.liveRate() * 10) / 10.0);
            o.addProperty("liveHours", Math.round(s.liveHours() * 1e4) / 1e4);
        }
        Long filled = filledSeenAt.get(t.order.key());
        if (status == Status.FILLED && filled != null) o.addProperty("filledAt", filled);
        long open = filled != null && exactFills.contains(t.order.key()) ? filled : s.lastPollMs();
        if (open > 0) o.addProperty("lastOpenAt", open);
        return o;
    }

    private static JsonObject end(OrderEnds.End e) {
        JsonObject o = new JsonObject();
        o.addProperty("key", e.key());
        o.addProperty("reason", e.reason().name());
        o.addProperty("endedAt", e.endedAt());
        if (e.filledAt() > 0) o.addProperty("filledAt", e.filledAt());
        if (e.lastOpenAt() > 0) o.addProperty("lastOpenAt", e.lastOpenAt());
        return o;
    }

    static void sharingChanged(boolean on) {
        checkedAt = 0;
        lastSent = null;
        if (on) return;
        JsonObject body = new JsonObject();
        body.addProperty("optOut", true);
        AuthClient.post("/api/orders", body).exceptionally(e -> null);
    }

    private static void fail(String reason) {
        uploadError = reason;
        System.out.println("[bazaarhud] orders upload failed: " + reason);
    }
}
