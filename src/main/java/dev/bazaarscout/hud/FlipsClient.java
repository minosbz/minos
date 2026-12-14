package dev.bazaarscout.hud;

import dev.bazaarscout.hud.logic.PurseBucket;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.PlayerTeam;

final class FlipsClient {
    static final int SHOWN = 10;
    private static final long DEFAULT_PURSE = 10_000_000L;
    private static final Pattern PURSE = Pattern.compile("(?:Purse|Piggy): ([\\d,]+(?:\\.\\d+)?)");

    record Flip(String id, String name, double entry, double exit, long quantity, double profitPerCycle,
                double profitPerUnit, double roi, double capital, double cycleHours, double buyHours,
                double sellHours, double relists, String limitedBy, boolean verified, ItemStack icon) {}

    private static List<Flip> flips = List.of();
    private static long fetchedAt;
    private static long receivedAt;
    private static long observedAt;
    private static String error = "";
    private static CompletableFuture<?> inFlight;
    private static long purse = -1;
    private static boolean purseLive;
    private static boolean cacheLoaded;
    private static boolean refreshDue = true;

    private FlipsClient() {}

    static List<Flip> flips() { return flips; }
    static long fetchedAt() { return fetchedAt; }
    static long receivedAt() { return receivedAt; }
    static long observedAt() { return observedAt; }
    static String error() { return error; }
    static boolean loading() { return inFlight != null && !inFlight.isDone(); }

    static long purse() {
        return purse > 0 ? purse : DEFAULT_PURSE;
    }

    static long readLivePurse() {
        readPurse();
        return purse;
    }

    static boolean purseLive() {
        return purseLive;
    }

    static boolean purseKnown() {
        return purse > 0;
    }

    static void screenOpened() {
        if (System.currentTimeMillis() - receivedAt < FRESH_MS && error.isEmpty() && !flips.isEmpty()) return;
        refreshDue = true;
    }

    static void tick() {
        loadCache();
        if (loading()) return;
        long now = System.currentTimeMillis();
        boolean retry = !error.isEmpty() && now - fetchedAt >= ERROR_RETRY_MS << Math.min(Math.max(0, failures - 1), 3);
        if (!refreshDue && !retry) return;
        refreshDue = false;
        fetchedAt = now;
        readPurse();
        long bucket = PurseBucket.of(purse());
        inFlight = AuthClient.get("/api/flips?purse=" + bucket, Duration.ofSeconds(30))
            .thenAccept(root -> Minecraft.getInstance().execute(() -> {
                long at = root.has("observedAt") && !root.get("observedAt").isJsonNull() ? root.get("observedAt").getAsLong() : 0;
                error = "";
                failures = 0;
                receivedAt = System.currentTimeMillis();
                if (at > 0 && at == observedAt && bucket == fetchedBucket && !flips.isEmpty()) return;
                flips = parse(root);
                observedAt = at;
                fetchedBucket = bucket;
                saveCache(root);
            }))
            .exceptionally(e -> {
                Minecraft.getInstance().execute(() -> {
                    failures++;
                    error = "Couldn't reach the site";
                });
                return null;
            });
    }

    private static final long ERROR_RETRY_MS = 10_000L;
    private static final long FRESH_MS = 30_000L;
    private static int failures;
    private static long fetchedBucket;

    private static Path cacheFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-flips.json");
    }

    private static void loadCache() {
        if (cacheLoaded) return;
        cacheLoaded = true;
        try {
            Path f = cacheFile();
            if (!Files.exists(f)) return;
            JsonObject saved = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject root = saved.getAsJsonObject("response");
            flips = parse(root);
            observedAt = root.has("observedAt") && !root.get("observedAt").isJsonNull() ? root.get("observedAt").getAsLong() : 0;
            receivedAt = saved.get("receivedAt").getAsLong();
            if (saved.has("purse")) fetchedBucket = saved.get("purse").getAsLong();
        } catch (Exception ignored) {
        }
    }

    private static void saveCache(JsonObject root) {
        JsonObject saved = new JsonObject();
        saved.addProperty("receivedAt", receivedAt);
        saved.addProperty("purse", fetchedBucket);
        saved.add("response", root);
        String json = saved.toString();
        Path file = cacheFile();
        BazaarHudClient.writeAsync(() -> BazaarHudClient.writeFile(file, json));
    }

    private static List<Flip> parse(JsonObject root) {
        List<Flip> result = new ArrayList<>();
        if (root == null || !root.has("flips")) return result;
        for (JsonElement el : root.getAsJsonArray("flips")) {
            if (result.size() >= SHOWN) break;
            JsonObject f = el.getAsJsonObject();
            String id = str(f, "id");
            String name = str(f, "name");
            result.add(new Flip(id, name, num(f, "entry"), num(f, "exit"), (long) num(f, "quantity"),
                num(f, "profitPerCycle"), num(f, "profitPerUnit"), num(f, "roi"), num(f, "capital"),
                num(f, "cycleHours"), num(f, "buyHours"), num(f, "sellHours"), num(f, "relists"), str(f, "limitedBy"),
                f.has("verified") && f.get("verified").getAsBoolean(), FlipIcons.icon(name, id)));
        }
        return result;
    }

    private static double num(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? 0 : e.getAsDouble();
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static void readPurse() {
        purseLive = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (PlayerTeam team : mc.level.getScoreboard().getPlayerTeams()) {
            String line = dev.bazaarscout.hud.logic.Names.stripFormatting(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString());
            Matcher m = PURSE.matcher(line);
            if (m.find()) {
                try {
                    purse = (long) Double.parseDouble(m.group(1).replace(",", ""));
                    purseLive = true;
                } catch (NumberFormatException ignored) {
                }
                return;
            }
        }
    }
}
