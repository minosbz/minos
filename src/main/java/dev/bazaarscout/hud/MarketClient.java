package dev.bazaarscout.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.bazaarscout.hud.logic.OrderAnalysis.Level;
import dev.bazaarscout.hud.logic.OrderAnalysis.Market;
import java.util.function.Supplier;
import java.net.http.HttpResponse;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;

final class MarketClient {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final Path NAMES_FILE = FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-names.json");
    private static final long NAMES_MAX_AGE_MS = 24 * 3_600_000L;
    static final int MAX_ITEMS = 30;

    private MarketClient() {}

    record Poll(Map<String, Market> markets, long observedAt, boolean consistent, boolean unchanged) {}

    private static final long VOLATILITY_MAX_AGE_MS = 3_600_000L;
    private static final Map<String, double[]> volatility = new java.util.concurrent.ConcurrentHashMap<>();

    static CompletableFuture<Poll> fetchMarket(Collection<String> productIds) {
        return fetchMarket(productIds, 0);
    }

    private static int probeIndex;

    static CompletableFuture<Poll> fetchMarket(Collection<String> productIds, long knownObservedAt) {
        List<String> ids = productIds.stream().distinct().sorted().limit(MAX_ITEMS).toList();
        refreshVolatility(ids);
        refreshUndercut(ids);
        if (knownObservedAt <= 0 || ids.size() < 2) return fetchAll(ids, List.of());
        int pi = Math.floorMod(probeIndex++, ids.size());
        String probeId = ids.get(pi);
        List<String> others = new java.util.ArrayList<>(ids);
        others.remove(pi);
        CompletableFuture<JsonObject> probe = marketCall(probeId);
        return probe.thenCompose(root -> {
            if (root != null && observedAt(root) > 0 && observedAt(root) <= knownObservedAt) {
                return CompletableFuture.completedFuture(new Poll(Map.of(), knownObservedAt, true, true));
            }
            return fetchAll(others, root == null ? List.of(probeId) : List.of())
                .thenApply(rest -> merge(root, rest, ids.size()));
        });
    }

    private static CompletableFuture<JsonObject> marketCall(String id) {
        return getJson("/api/market?items=" + URLEncoder.encode(id, StandardCharsets.UTF_8) + "&volatility=0")
            .exceptionally(error -> null);
    }

    private static CompletableFuture<Poll> fetchAll(List<String> ids, List<String> retry) {
        List<String> all = new ArrayList<>(retry);
        all.addAll(ids);
        List<CompletableFuture<JsonObject>> calls = all.stream().map(MarketClient::marketCall).toList();
        return CompletableFuture.allOf(calls.toArray(CompletableFuture[]::new)).thenApply(ignored -> {
            Map<String, Market> result = new HashMap<>();
            long newest = 0, oldest = Long.MAX_VALUE;
            int failed = 0;
            for (CompletableFuture<JsonObject> call : calls) {
                JsonObject root = call.join();
                if (root == null) { failed++; continue; }
                long at = observedAt(root);
                newest = Math.max(newest, at);
                oldest = Math.min(oldest, at);
                addItems(root, result);
            }
            if (failed == all.size() && !all.isEmpty()) throw new IllegalStateException("all " + failed + " market requests failed");
            return new Poll(result, newest, failed == 0 && oldest == newest, false);
        });
    }

    private static Poll merge(JsonObject probe, Poll rest, int total) {
        if (probe == null) return rest;
        Map<String, Market> markets = new HashMap<>(rest.markets());
        addItems(probe, markets);
        long at = observedAt(probe);
        boolean consistent = rest.consistent() && (total < 2 || at == rest.observedAt());
        return new Poll(markets, Math.max(at, rest.observedAt()), consistent, false);
    }

    private static long observedAt(JsonObject root) {
        JsonElement at = root.get("observedAt");
        return at == null || at.isJsonNull() ? 0 : at.getAsLong();
    }

    private static final Map<String, Long> seenAt = new java.util.concurrent.ConcurrentHashMap<>();

    private static void addItems(JsonObject root, Map<String, Market> into) {
        JsonObject items = root.getAsJsonObject("items");
        if (items == null) return;
        List<String> unknown = new ArrayList<>();
        if (root.get("unknown") instanceof com.google.gson.JsonArray list) list.forEach(e -> unknown.add(e.getAsString()));
        dev.bazaarscout.hud.logic.ProductIds.reportFromSite(unknown, items.keySet());
        long at = observedAt(root);
        for (Map.Entry<String, JsonElement> entry : items.entrySet()) {
            Long previous = seenAt.get(entry.getKey());
            if (at > 0 && previous != null && at < previous) continue;
            if (at > 0) seenAt.merge(entry.getKey(), at, Math::max);
            double[] vol = volatility.get(entry.getKey());
            into.put(entry.getKey(), parseMarket(entry.getKey(), entry.getValue().getAsJsonObject(), vol == null ? 0 : vol[0]));
        }
    }

    private static final String HYPIXEL_BAZAAR = "https://api.hypixel.net/v2/skyblock/bazaar";
    private static volatile dev.bazaarscout.hud.logic.SeenSnapshot hypixelSeen = dev.bazaarscout.hud.logic.SeenSnapshot.NONE;
    static final double FALLBACK_UNDERCUT_BUY = 0.64, FALLBACK_UNDERCUT_SELL = 1.2;
    private static final long UNDERCUT_MAX_AGE_MS = 3_600_000L, UNDERCUT_RETRY_MS = 5 * 60_000L;
    private static final Map<String, double[]> undercut = new java.util.concurrent.ConcurrentHashMap<>();

    static CompletableFuture<Poll> fetchHypixel(Collection<String> productIds, long knownLastUpdated) {
        List<String> ids = productIds.stream().distinct().sorted().toList();
        refreshVolatility(ids);
        refreshUndercut(ids);
        java.util.Set<String> wanted = java.util.Set.copyOf(ids);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(HYPIXEL_BAZAAR))
            .timeout(Duration.ofSeconds(20))
            .header("Accept", "application/json")
            .header("Accept-Encoding", "gzip")
            .GET();
        String since = hypixelSeen.modifiedSince(knownLastUpdated);
        if (since != null) request.header("If-Modified-Since", since);
        return HTTP.sendAsync(request.build(), BodyHandlers.ofInputStream()).thenApply(response -> {
            try (java.io.InputStream raw = response.body()) {
                if (since != null && response.statusCode() == 304) return new Poll(Map.of(), knownLastUpdated, true, true);
                if (response.statusCode() != 200) throw new IllegalStateException("Hypixel bazaar -> " + response.statusCode());
                boolean gzip = response.headers().firstValue("Content-Encoding").map(e -> e.equalsIgnoreCase("gzip")).orElse(false);
                java.io.InputStream in = new java.io.BufferedInputStream(gzip ? new java.util.zip.GZIPInputStream(raw, 64 * 1024) : raw, 64 * 1024);
                dev.bazaarscout.hud.logic.HypixelBazaar.Snapshot snap = dev.bazaarscout.hud.logic.HypixelBazaar.parse(
                    new java.io.InputStreamReader(in, StandardCharsets.UTF_8), wanted, knownLastUpdated);
                hypixelSeen = new dev.bazaarscout.hud.logic.SeenSnapshot(snap.lastUpdated(), response.headers().firstValue("Last-Modified").orElse(null));
                if (snap.unchanged()) return new Poll(Map.of(), knownLastUpdated, true, true);
                Map<String, Market> markets = new HashMap<>();
                snap.products().forEach((id, p) -> markets.put(id, toMarket(id, p)));
                List<String> missing = ids.stream().filter(id -> !markets.containsKey(id)).toList();
                dev.bazaarscout.hud.logic.ProductIds.reportFromSite(missing, markets.keySet());
                return new Poll(markets, snap.lastUpdated(), true, false);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    static CompletableFuture<Map<String, dev.bazaarscout.hud.logic.PriceCheck.Quote>> fetchQuotes() {
        HttpRequest request = HttpRequest.newBuilder(URI.create(HYPIXEL_BAZAAR))
            .timeout(Duration.ofSeconds(20))
            .header("Accept", "application/json")
            .header("Accept-Encoding", "gzip")
            .GET().build();
        return HTTP.sendAsync(request, BodyHandlers.ofInputStream()).thenApply(response -> {
            try (java.io.InputStream raw = response.body()) {
                if (response.statusCode() != 200) throw new IllegalStateException("Hypixel bazaar -> " + response.statusCode());
                boolean gzip = response.headers().firstValue("Content-Encoding").map(e -> e.equalsIgnoreCase("gzip")).orElse(false);
                java.io.InputStream in = new java.io.BufferedInputStream(gzip ? new java.util.zip.GZIPInputStream(raw, 64 * 1024) : raw, 64 * 1024);
                return dev.bazaarscout.hud.logic.HypixelBazaar.quotes(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    private static Market toMarket(String id, dev.bazaarscout.hud.logic.HypixelBazaar.Product p) {
        double[] vol = volatility.get(id);
        double[] u = undercutRates(id);
        return new Market(p.bids(), p.asks(), p.buyOrderFillPerHour(), p.sellOfferFillPerHour(), vol == null ? 0 : vol[0], u[0], u[1]);
    }

    private static double[] undercutRates(String id) {
        double[] u = undercut.get(id);
        return u != null && u[0] >= 0 ? u : new double[] {FALLBACK_UNDERCUT_BUY, FALLBACK_UNDERCUT_SELL};
    }

    private static void refreshUndercut(List<String> ids) {
        long now = System.currentTimeMillis();
        List<String> due = new ArrayList<>();
        for (String id : ids) {
            double[] hit = undercut.get(id);
            if (hit != null && now - (long) hit[2] < UNDERCUT_MAX_AGE_MS) continue;
            undercut.put(id, hit == null ? new double[] {-1, -1, now} : new double[] {hit[0], hit[1], now});
            due.add(id);
        }
        for (int i = 0; i < due.size(); i += MAX_ITEMS) {
            List<String> batch = due.subList(i, Math.min(i + MAX_ITEMS, due.size()));
            AuthClient.get("/api/undercut?items=" + URLEncoder.encode(String.join(",", batch), StandardCharsets.UTF_8), Duration.ofSeconds(15)).thenAccept(root -> {
                JsonObject items = root.getAsJsonObject("items");
                for (String id : batch) {
                    JsonObject o = items.getAsJsonObject(id);
                    undercut.put(id, new double[] {o.get("buy").getAsDouble(), o.get("sell").getAsDouble(), now});
                }
            }).exceptionally(error -> {
                long retryFrom = now - UNDERCUT_MAX_AGE_MS + UNDERCUT_RETRY_MS;
                for (String id : batch) undercut.computeIfPresent(id, (k, u) -> new double[] {u[0], u[1], retryFrom});
                return null;
            });
        }
    }

    private static void refreshVolatility(List<String> ids) {
        long now = System.currentTimeMillis();
        for (String id : ids) {
            double[] hit = volatility.get(id);
            if (hit != null && now - (long) hit[1] < VOLATILITY_MAX_AGE_MS) continue;
            volatility.put(id, new double[] {hit == null ? 0 : hit[0], now});
            getJson("/api/volatility?items=" + URLEncoder.encode(id, StandardCharsets.UTF_8)).thenAccept(root -> {
                JsonObject items = root.getAsJsonObject("items");
                JsonElement v = items == null ? null : items.get(id);
                volatility.put(id, new double[] {v != null && v.isJsonObject() ? sigma(v.getAsJsonObject()) : 0, now});
            }).exceptionally(error -> null);
        }
    }

    static CompletableFuture<JsonObject> getJson(String path) {
        return getJson(path, Duration.ofSeconds(15));
    }

    static CompletableFuture<JsonObject> getJson(String path, Duration timeout) {
        return getJson(path, timeout, null);
    }

    static CompletableFuture<JsonObject> getJson(String path, Duration timeout, String token) {
        Supplier<HttpRequest.Builder> request = () -> {
            HttpRequest.Builder builder = SiteRequests.to(path)
                .timeout(timeout)
                .header("Accept", "application/json")
                .header("Accept-Encoding", "gzip")
                .GET();
            return token == null ? builder : builder.header("Authorization", "Bearer " + token);
        };
        CompletableFuture<HttpResponse<byte[]>> sent;
        if (token == null) {
            sent = BetaClient.read(HTTP, request, BodyHandlers.ofByteArray());
        } else {
            try {
                SiteRequests.requireTrustedSite();
            } catch (IllegalStateException e) {
                return CompletableFuture.failedFuture(e);
            }
            sent = HTTP.sendAsync(request.get().build(), BodyHandlers.ofByteArray());
        }
        return sent.thenApply(response -> {
            if (response.statusCode() != 200) throw new IllegalStateException(path + " -> " + response.statusCode());
            byte[] body = response.body();
            boolean gzip = response.headers().firstValue("Content-Encoding").map(e -> e.equalsIgnoreCase("gzip")).orElse(false);
            try {
                if (gzip) body = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(body)).readAllBytes();
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
        });
    }

    static double sigma(JsonObject v) {
        int samples = v.has("samples") && !v.get("samples").isJsonNull() ? v.get("samples").getAsInt() : 0;
        double robust = v.has("sigmaHourlyRobust") && !v.get("sigmaHourlyRobust").isJsonNull() ? v.get("sigmaHourlyRobust").getAsDouble() : 0;
        double plain = v.has("sigmaHourly") && !v.get("sigmaHourly").isJsonNull() ? v.get("sigmaHourly").getAsDouble() : 0;
        if (samples < 12) return 0;
        return robust > 0 ? robust : plain;
    }

    static Market parseMarket(String id, JsonObject item, double sigma) {
        double[] u = undercutRates(id);
        return new Market(levels(item.getAsJsonArray("bids")), levels(item.getAsJsonArray("asks")),
            item.get("buyOrderFillPerHour").getAsDouble(), item.get("sellOfferFillPerHour").getAsDouble(), sigma,
            u[0], u[1]);
    }

    private static List<Level> levels(JsonArray array) {
        List<Level> out = new ArrayList<>();
        if (array == null) return out;
        for (JsonElement e : array) {
            JsonArray l = e.getAsJsonArray();
            out.add(new Level(l.get(0).getAsDouble(), l.get(1).getAsLong(), l.get(2).getAsInt()));
        }
        return out;
    }

    static CompletableFuture<Map<String, String>> loadNames() {
        try {
            if (Files.exists(NAMES_FILE) && System.currentTimeMillis() - Files.getLastModifiedTime(NAMES_FILE).toMillis() < NAMES_MAX_AGE_MS) {
                return CompletableFuture.completedFuture(parseNames(Files.readString(NAMES_FILE)));
            }
        } catch (Exception ignored) {
        }
        HttpRequest request = SiteRequests.to("/api/items").timeout(Duration.ofSeconds(15)).GET().build();
        return HTTP.sendAsync(request, BodyHandlers.ofString()).thenApply(response -> {
            if (response.statusCode() != 200) throw new IllegalStateException("items " + response.statusCode());
            Map<String, String> names = parseNames(response.body());
            try {
                Files.writeString(NAMES_FILE, response.body());
            } catch (Exception ignored) {
            }
            return names;
        });
    }

    private static Map<String, String> parseNames(String body) {
        Map<String, String> names = new HashMap<>();
        JsonObject root = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("names");
        for (Map.Entry<String, JsonElement> e : root.entrySet()) names.put(normalize(e.getKey()), e.getValue().getAsString());
        return names;
    }

    static String normalize(String name) {
        return dev.bazaarscout.hud.logic.Names.normalize(name);
    }
}
