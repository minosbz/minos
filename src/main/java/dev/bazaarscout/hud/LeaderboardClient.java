package dev.bazaarscout.hud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.bazaarscout.hud.logic.Earnings;
import java.math.BigInteger;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;

final class LeaderboardClient {
    record Entry(int rank, String name, double profit, int flips, java.util.UUID uuid) {}

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long ERROR_RETRY_MS = 10_000L;
    private static final long SUBMIT_MS = 15 * 60_000L;

    private static final class Board {
        List<Entry> top = List.of();
        Entry you;
        long fetchedAt;
        int fetchedOpen = -1;
        JsonObject response;
        long receivedAt;
        String error = "";
        int failures;
        String query;
        CompletableFuture<?> fetching;
    }

    private static final java.util.Map<ProfilePage.Period, Board> boards = new java.util.EnumMap<>(ProfilePage.Period.class);
    private static ProfilePage.Period current = ProfilePage.Period.WEEK;
    private static int opens;
    private static boolean cacheLoaded;
    private static CompletableFuture<?> submitting;
    private static long submittedAt;

    private LeaderboardClient() {}

    private static Board board(ProfilePage.Period period) {
        return boards.computeIfAbsent(period, p -> new Board());
    }

    static List<Entry> top() { return board(current).top; }
    static Entry you() { return board(current).you; }
    static long receivedAt() { return board(current).receivedAt; }
    static String error() { return board(current).error; }
    static boolean loading() {
        Board b = board(current);
        return b.fetching != null && !b.fetching.isDone();
    }

    static void screenOpened() {
        opens++;
    }

    static void tick(ProfilePage.Period period) {
        loadCache();
        current = period;
        Board b = board(period);
        if (b.fetching != null && !b.fetching.isDone()) return;
        long now = System.currentTimeMillis();
        java.util.UUID id = HudConfig.get().sharing().leaderboard ? Minecraft.getInstance().getUser().getProfileId() : null;
        String query = "/api/leaderboard?limit=" + LeaderboardPage.TOP + "&period=" + key(period) + (id != null ? "&uuid=" + id : "");
        boolean due = b.fetchedOpen != opens || !query.equals(b.query);
        boolean retry = !b.error.isEmpty() && now - b.fetchedAt >= ERROR_RETRY_MS << Math.min(Math.max(0, b.failures - 1), 3);
        if (!due && !retry) return;
        if (!query.equals(b.query)) b.you = null;
        b.query = query;
        b.fetchedAt = now;
        b.fetchedOpen = opens;
        b.fetching = MarketClient.getJson(query, Duration.ofSeconds(15))
            .thenAccept(root -> Minecraft.getInstance().execute(() -> {
                if (!query.equals(b.query)) return;
                apply(b, root);
                b.error = "";
                b.failures = 0;
                b.receivedAt = System.currentTimeMillis();
                saveCache();
            }))
            .exceptionally(e -> {
                Minecraft.getInstance().execute(() -> {
                    b.failures++;
                    b.error = "Couldn't reach the site";
                });
                return null;
            });
    }

    private static void apply(Board b, JsonObject root) {
        List<Entry> parsed = new ArrayList<>();
        for (JsonElement e : root.getAsJsonArray("top")) parsed.add(entry(e.getAsJsonObject()));
        b.top = parsed;
        JsonElement y = root.get("you");
        Entry parsedYou = y == null || y.isJsonNull() ? null : entry(y.getAsJsonObject());
        if (parsedYou != null && parsedYou.uuid() == null) {
            parsedYou = new Entry(parsedYou.rank(), parsedYou.name(), parsedYou.profit(), parsedYou.flips(), Minecraft.getInstance().getUser().getProfileId());
        }
        b.you = parsedYou;
        b.response = root;
    }

    private static void refreshAll() {
        for (Board b : boards.values()) b.fetchedOpen = -1;
    }

    private static Path cacheFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-leaderboard.json");
    }

    private static void loadCache() {
        if (cacheLoaded) return;
        cacheLoaded = true;
        try {
            Path f = cacheFile();
            if (!Files.exists(f)) return;
            JsonObject saved = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            for (ProfilePage.Period period : ProfilePage.Period.values()) {
                if (!saved.has(key(period))) continue;
                JsonObject o = saved.getAsJsonObject(key(period));
                Board b = board(period);
                apply(b, o.getAsJsonObject("response"));
                b.query = o.get("query").getAsString();
                b.receivedAt = o.get("receivedAt").getAsLong();
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveCache() {
        JsonObject saved = new JsonObject();
        boards.forEach((period, b) -> {
            if (b.response == null) return;
            JsonObject o = new JsonObject();
            o.addProperty("query", b.query);
            o.addProperty("receivedAt", b.receivedAt);
            o.add("response", b.response);
            saved.add(key(period), o);
        });
        String json = saved.toString();
        Path file = cacheFile();
        BazaarHudClient.writeAsync(() -> BazaarHudClient.writeFile(file, json));
    }

    static void maybeSubmit(Earnings earnings) {
        syncShare();
        if (!HudConfig.get().sharing().leaderboard || earnings == null || !BazaarHudClient.dataIsCurrentAccounts()) return;
        if (submitting != null && !submitting.isDone()) return;
        long now = System.currentTimeMillis();
        if (now - submittedAt < SUBMIT_MS) return;
        submittedAt = now;
        JsonObject body = new JsonObject();
        long midnight = ProfilePage.midnight();
        body.add("today", stats(earnings.stats(midnight)));
        body.addProperty("dayEndsAt", midnight + 24 * 3_600_000L);
        body.add("week", stats(earnings.stats(now - 7 * 24 * 3_600_000L)));
        body.add("all", stats(earnings.stats(0)));
        String key = Minecraft.getInstance().getUser().getProfileId() + body.toString();
        java.util.List<double[]> hours = ProfileHoursClient.attach(body, earnings);
        addShare(body);
        RankReader.attach(body);
        if (hours == null && key.equals(lastSentStats) && now - lastSentAt < RESEND_MS) return;
        submitting = send(body).thenAccept(ok -> {
            if (!ok) return;
            ProfileHoursClient.sentOk(hours);
            lastSentStats = key;
            lastSentAt = now;
            if (refreshAfterUpload) {
                refreshAfterUpload = false;
                Minecraft.getInstance().execute(LeaderboardClient::refreshAll);
            }
        });
    }

    static void skyblockJoined() {
        syncedAt = 0;
        syncShare();
    }

    private static final long SYNC_MS = 2 * 60_000L;
    private static volatile long syncedAt;

    static void syncShare() {
        long now = System.currentTimeMillis();
        if (now - syncedAt < SYNC_MS) return;
        syncedAt = now;
        JsonObject body = new JsonObject();
        body.addProperty("syncOnly", true);
        addShare(body);
        send(body);
    }

    private static final long RESEND_MS = 30 * 60_000L;
    private static volatile String lastSentStats;
    private static volatile long lastSentAt;

    static void accountChanged() {
        submittedAt = 0;
        lastSentStats = null;
        refreshAfterUpload = false;
        uploadError = "";
        underReview = false;
    }

    static void sharingChanged(boolean on) {
        submittedAt = 0;
        lastSentStats = null;
        if (on) {
            refreshAfterUpload = true;
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("optOut", true);
        addShare(body);
        send(body).thenAccept(ok -> { if (ok) Minecraft.getInstance().execute(LeaderboardClient::refreshAll); });
    }

    static void addShare(JsonObject body) {
        HudConfig cfg = HudConfig.get();
        var mine = cfg.sharing();
        if (mine.leaderboardChangedAt <= 0) return;
        JsonObject share = new JsonObject();
        share.addProperty("on", mine.leaderboard);
        share.addProperty("changedAt", mine.leaderboardChangedAt);
        body.add("share", share);
    }

    static void applyShare(java.util.UUID account, String responseBody) {
        boolean on;
        long at;
        try {
            JsonObject share = com.google.gson.JsonParser.parseString(responseBody).getAsJsonObject().getAsJsonObject("share");
            if (share == null) return;
            on = share.get("on").getAsBoolean();
            at = share.get("changedAt").getAsLong();
        } catch (RuntimeException e) {
            return;
        }
        Minecraft.getInstance().execute(() -> {
            HudConfig cfg = HudConfig.get();
            if (account == null || !account.equals(Minecraft.getInstance().getUser().getProfileId())) return;
            var mine = cfg.sharing();
            if (at <= mine.leaderboardChangedAt || on && mine.leaderboardChangedAt <= 0) return;
            Boolean adopt = dev.bazaarscout.hud.logic.ProfileSync.adoptShare(mine.leaderboard, mine.leaderboardChangedAt, on, at);
            mine.leaderboardChangedAt = at;
            if (adopt != null) {
                mine.leaderboard = adopt;
                submittedAt = 0;
                lastSentStats = null;
                if (adopt) refreshAfterUpload = true;
                else refreshAll();
            }
            cfg.save();
        });
    }

    private static volatile boolean refreshAfterUpload;

    private static CompletableFuture<Boolean> send(JsonObject body) {
        java.util.UUID account = Minecraft.getInstance().getUser().getProfileId();
        return AuthClient.post("/api/leaderboard", body).thenApply(response -> {
            if (response.statusCode() / 100 == 2) {
                uploadError = "";
                underReview = response.body().contains("\"held\":true");
                applyShare(account, response.body());
                return true;
            }
            return fail(errorOf(response));
        }).exceptionally(e -> {
            Throwable c = e.getCause() == null ? e : e.getCause();
            return fail(c.getClass().getSimpleName() + (c.getMessage() == null ? "" : ": " + c.getMessage()));
        });
    }

    static synchronized CompletableFuture<HttpResponse<String>> signedPost(String path, JsonObject body) {
        CompletableFuture<HttpResponse<String>> next = signedQueue
            .handle((ignored, error) -> null)
            .thenCompose(ignored -> signedPostNow(path, body));
        signedQueue = next;
        return next;
    }

    private static CompletableFuture<?> signedQueue = CompletableFuture.completedFuture(null);

    private static CompletableFuture<HttpResponse<String>> signedPostNow(String path, JsonObject body) {
        Minecraft mc = Minecraft.getInstance();
        User user = mc.getUser();
        String serverId = new BigInteger(130, RANDOM).toString(16);
        UUID id = user.getProfileId();
        String token = user.getAccessToken();
        body.addProperty("name", user.getName());
        body.addProperty("serverId", serverId);
        return CompletableFuture.supplyAsync(() -> {
            try {
                SiteRequests.requireTrustedSite();
                mc.services().sessionService().joinServer(id, token, serverId);
                HttpRequest request = SiteRequests.to(path)
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
                return HTTP.send(request, BodyHandlers.ofString());
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        });
    }

    static String errorOf(HttpResponse<String> response) {
        try {
            return com.google.gson.JsonParser.parseString(response.body()).getAsJsonObject().get("error").getAsString();
        } catch (Exception ignored) {
            return "site said " + response.statusCode();
        }
    }

    private static volatile String uploadError = "";

    static String uploadError() { return uploadError; }

    private static volatile boolean underReview;

    static boolean underReview() { return underReview; }

    private static boolean fail(String reason) {
        uploadError = reason;
        System.out.println("[bazaarhud] leaderboard upload failed: " + reason);
        return false;
    }

    private static JsonObject stats(Earnings.Stats s) {
        JsonObject o = new JsonObject();
        o.addProperty("profit", Math.round(s.profit() * 10.0) / 10.0);
        o.addProperty("flips", s.flips());
        return o;
    }

    private static Entry entry(JsonObject o) {
        java.util.UUID uuid = null;
        try {
            if (o.has("uuid") && !o.get("uuid").isJsonNull()) uuid = java.util.UUID.fromString(o.get("uuid").getAsString());
        } catch (IllegalArgumentException ignored) {
        }
        return new Entry(o.get("rank").getAsInt(), o.get("name").getAsString(), o.get("profit").getAsDouble(), o.get("flips").getAsInt(), uuid);
    }

    static String key(ProfilePage.Period p) {
        return p.name().toLowerCase(Locale.ROOT);
    }
}
