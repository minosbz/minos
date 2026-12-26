package dev.bazaarscout.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.bazaarscout.hud.logic.BetaAccess;
import dev.bazaarscout.hud.logic.SiteAddress;
import dev.bazaarscout.hud.logic.Sharing;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

final class HudConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("bazaarhud.json");

    String apiBase = "https://minos.bz";
    double riskK = 1.0;
    double opportunityPerHour = 0.005;
    double relistMinutes = 2.0;
    boolean enabled = true;
    boolean toasts = true;
    boolean overlay = true;
    boolean sound = false;
    boolean dipAlerts = true;
    boolean priceGuard = true;
    boolean showClaims = true;
    java.util.concurrent.ConcurrentHashMap<String, Sharing> sharing = new java.util.concurrent.ConcurrentHashMap<>();
    String authToken = "";
    long authTokenExpiresAt = 0;
    String authTokenUuid = "";
    BetaAccess beta = new BetaAccess();
    int minSavedMinutes = 10;

    Sharing sharing() {
        return Sharing.of(sharing, Minecraft.getInstance().getUser().getProfileId());
    }

    boolean active() { return enabled && BetaClient.allowed(); }

    private static HudConfig instance;

    static HudConfig get() {
        if (instance == null) instance = load();
        return instance;
    }

    private static HudConfig load() {
        try {
            if (Files.exists(FILE)) {
                HudConfig loaded = GSON.fromJson(Files.readString(FILE), HudConfig.class);
                if (loaded != null) {
                    if (loaded.beta == null) loaded.beta = new BetaAccess();
                    if (!SiteAddress.trusted(loaded.apiBase)) {
                        loaded.apiBase = new HudConfig().apiBase;
                        loaded.save();
                    }
                    return loaded;
                }
            }
        } catch (Exception ignored) {
        }
        HudConfig fresh = new HudConfig();
        fresh.save();
        return fresh;
    }

    void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this));
        } catch (Exception ignored) {
        }
    }

    String api(String path) {
        return apiBase.replaceAll("/+$", "") + path;
    }
}
