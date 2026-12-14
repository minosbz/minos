package dev.bazaarscout.hud;

import dev.bazaarscout.hud.logic.SiteAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import net.fabricmc.loader.api.FabricLoader;

final class SiteRequests {
    private SiteRequests() {}

    private static final String VERSION = FabricLoader.getInstance().getModContainer("bazaarhud")
        .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("0");

    static HttpRequest.Builder to(String path) {
        return HttpRequest.newBuilder(URI.create(HudConfig.get().api(path))).header("X-Minos-Mod", VERSION);
    }

    static void requireTrustedSite() {
        if (!SiteAddress.trusted(HudConfig.get().api("/"))) {
            throw new IllegalStateException("apiBase in bazaarhud.json isn't the Minos site, so nothing was sent.");
        }
    }
}
