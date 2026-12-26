package dev.bazaarscout.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.bazaarscout.hud.logic.Earnings;
import dev.bazaarscout.hud.logic.ProfileSync;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

final class ProfileHoursClient {
    private static final int MAX_PER_UPLOAD = 500;

    private static String loadedFor;
    private static final Map<Long, String> sent = new HashMap<>();

    private ProfileHoursClient() {}

    static List<double[]> attach(JsonObject body, Earnings earnings) {
        if (earnings == null) return null;
        load();
        List<double[]> changed = ProfileSync.changed(earnings.hourly(), sent, MAX_PER_UPLOAD, System.currentTimeMillis());
        if (changed.isEmpty()) return null;
        JsonArray hours = new JsonArray();
        for (double[] h : changed) {
            JsonObject o = new JsonObject();
            o.addProperty("h", (long) h[0]);
            o.addProperty("p", Math.round(h[1]));
            o.addProperty("f", Math.round(h[2]));
            o.addProperty("r", Math.round(h[3]));
            o.addProperty("c", Math.round(h[4]));
            o.addProperty("a", Math.round(h[5] * 100) / 100.0);
            hours.add(o);
        }
        body.add("hours", hours);
        body.addProperty("flipping", true);
        return changed;
    }

    static void sentOk(List<double[]> hours) {
        if (hours == null) return;
        Minecraft.getInstance().execute(() -> {
            for (double[] h : hours) sent.put((long) h[0], ProfileSync.signature(h));
            save();
        });
    }

    private static Path file(String account) {
        return FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-profile-sync-" + account + ".json");
    }

    private static void load() {
        UUID id = Minecraft.getInstance().getUser().getProfileId();
        String account = id == null ? "unknown" : id.toString();
        if (account.equals(loadedFor)) return;
        loadedFor = account;
        sent.clear();
        try {
            Path f = file(account);
            if (Files.exists(f)) {
                JsonParser.parseString(Files.readString(f)).getAsJsonObject().entrySet()
                    .forEach(e -> sent.put(Long.parseLong(e.getKey()), e.getValue().getAsString()));
            }
        } catch (Exception ignored) {
        }
    }

    private static void save() {
        if (loadedFor == null) return;
        JsonObject root = new JsonObject();
        sent.forEach((hour, sig) -> root.addProperty(Long.toString(hour), sig));
        String json = root.toString();
        Path f = file(loadedFor);
        BazaarHudClient.writeAsync(() -> BazaarHudClient.writeFile(f, json));
    }
}
