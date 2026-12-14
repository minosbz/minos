package dev.bazaarscout.hud;

import com.google.gson.JsonObject;
import dev.bazaarscout.hud.logic.PurseBucket;
import java.util.UUID;
import net.minecraft.client.Minecraft;

final class PurseClient {
    private static final long MIN_GAP_MS = 15_000L;

    private static UUID sentFor;
    private static long sent = -1;
    private static long triedAt;

    private PurseClient() {}

    static void maybeSubmit() {
        long now = System.currentTimeMillis();
        if (now - triedAt < MIN_GAP_MS || !(AuthClient.isLinked() || HudConfig.get().sharing().orders)) return;
        long purse = FlipsClient.readLivePurse();
        if (!FlipsClient.purseLive()) return;
        UUID id = Minecraft.getInstance().getUser().getProfileId();
        long bucket = PurseBucket.of(purse);
        if (id == null || id.equals(sentFor) && bucket == sent) return;
        triedAt = now;
        JsonObject body = new JsonObject();
        body.addProperty("purse", bucket);
        AuthClient.post("/api/purse", body).thenAccept(r -> {
            if (r.statusCode() / 100 != 2) return;
            Minecraft.getInstance().execute(() -> {
                sentFor = id;
                sent = bucket;
            });
        }).exceptionally(e -> null);
    }
}
