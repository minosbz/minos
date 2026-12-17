package dev.bazaarscout.hud;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.bazaarscout.hud.logic.BetaAccess;
import dev.bazaarscout.hud.logic.BetaNotice;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

final class BetaClient {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final long TESTER_MS = 15 * 60_000L, OPEN_MS = 3 * 3_600_000L, LOCKED_MS = 2 * 60_000L;
    private static final long MENU_MS = 15_000L;

    private static boolean asking;
    private static long askedAt;
    private static UUID askedFor;
    private static boolean failed;
    private static UUID told;

    private BetaClient() {}

    private static UUID player() { return Minecraft.getInstance().getUser().getProfileId(); }

    private static BetaAccess access() { return HudConfig.get().beta; }

    static boolean allowed() {
        return access().allows(String.valueOf(player()), System.currentTimeMillis());
    }

    static boolean closed() { return access().closedNow(System.currentTimeMillis()); }

    static String[] notice() {
        if (access().refuses(String.valueOf(player()), System.currentTimeMillis())) {
            return BetaNotice.menu(access().why);
        }
        if (failed && !asking) return new String[] {"Couldn't check your beta access.", "Trying again in a moment."};
        return new String[] {"Checking your beta access..."};
    }

    static void tick() {
        ask(!allowed() ? LOCKED_MS : closed() ? TESTER_MS : OPEN_MS);
    }

    static void menuOpen() {
        if (!allowed()) ask(MENU_MS);
    }

    private static void ask(long every) {
        UUID id = player();
        long now = System.currentTimeMillis();
        if (asking || id == null || !HudConfig.get().enabled) return;
        if (id.equals(askedFor) && askedAt > 0 && now - askedAt < (failed ? Math.min(every, LOCKED_MS) : every)) return;
        asking = true;
        askedAt = now;
        askedFor = id;
        HttpRequest question = SiteRequests.to("/api/beta").timeout(Duration.ofSeconds(15)).GET().build();
        HTTP.sendAsync(question, BodyHandlers.ofString())
            .thenCompose(r -> {
                if (!json(r).get("closed").getAsBoolean()) return CompletableFuture.completedFuture(r);
                return AuthClient.post("/api/beta", new JsonObject());
            })
            .thenApply(BetaClient::json)
            .whenComplete((answer, error) -> Minecraft.getInstance().execute(() -> {
                asking = false;
                failed = error != null;
                if (error != null) {
                    System.out.println("[bazaarhud] beta check failed: " + error.getMessage());
                    return;
                }
                apply(id, answer);
            }));
    }

    private static JsonObject json(HttpResponse<String> response) {
        if (response.statusCode() != 200) throw new CompletionException(new IllegalStateException("/api/beta -> " + response.statusCode()));
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static void apply(UUID id, JsonObject answer) {
        if (!id.equals(player())) {
            askedAt = 0;
            return;
        }
        if (!answer.get("closed").getAsBoolean()) {
            access().open();
        } else {
            long endsAt = answer.get("endsAt").isJsonNull() ? 0 : answer.get("endsAt").getAsLong();
            String why = answer.has("state") && answer.get("state").isJsonPrimitive() ? answer.get("state").getAsString() : "";
            access().answered(id.toString(), answer.get("allowed").getAsBoolean(), endsAt, System.currentTimeMillis(), why);
        }
        HudConfig.get().save();
        Minecraft mc = Minecraft.getInstance();
        if (access().refuses(id.toString(), System.currentTimeMillis()) && mc.player != null && !id.equals(told)) {
            told = id;
            mc.player.sendSystemMessage(Component.literal("[Minos] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(BetaNotice.chat(access().why)).withStyle(ChatFormatting.WHITE)));
        }
    }

    static <T> CompletableFuture<HttpResponse<T>> read(HttpClient http, Supplier<HttpRequest.Builder> request, BodyHandler<T> handler) {
        if (!closed()) return http.sendAsync(request.get().build(), handler);
        try {
            SiteRequests.requireTrustedSite();
        } catch (IllegalStateException e) {
            return CompletableFuture.failedFuture(e);
        }
        return AuthClient.token(false)
            .thenCompose(token -> http.sendAsync(request.get().header("Authorization", "Bearer " + token).build(), handler))
            .thenCompose(r -> r.statusCode() != 401 ? CompletableFuture.completedFuture(r)
                : AuthClient.token(true).thenCompose(token -> http.sendAsync(request.get().header("Authorization", "Bearer " + token).build(), handler)));
    }
}
