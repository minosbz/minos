package dev.bazaarscout.hud;

import com.google.gson.JsonObject;
import dev.bazaarscout.hud.logic.LinkCode;
import com.google.gson.JsonParser;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class AuthClient {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final long RENEW_BEFORE_MS = 3L * 24 * 3_600_000L;

    private static CompletableFuture<String> pending;
    private static UUID pendingFor;

    private AuthClient() {}

    private static final long LINK_CHECK_MS = 60_000L;
    private static UUID linkAccount;
    private static Boolean linked;
    private static long linkCheckedAt;
    private static volatile String linkMessage = "";
    private static volatile boolean linking;

    static String linkMessage() { return linkMessage; }

    static synchronized void checkLink() {
        UUID id = Minecraft.getInstance().getUser().getProfileId();
        long now = System.currentTimeMillis();
        if (id == null || !HudConfig.get().enabled) return;
        if (!id.equals(linkAccount)) {
            linkAccount = id;
            linked = null;
            linkMessage = "";
        } else if (now - linkCheckedAt < LINK_CHECK_MS) {
            return;
        }
        linkCheckedAt = now;
        post("/api/auth/link/status", new JsonObject()).thenAccept(r -> {
            if (r.statusCode() / 100 != 2) return;
            setLinked(id, JsonParser.parseString(r.body()).getAsJsonObject().get("linked").getAsBoolean());
        }).exceptionally(e -> null);
    }

    private static synchronized void setLinked(UUID id, boolean value) {
        if (id.equals(linkAccount)) linked = value;
    }

    static synchronized boolean notLinked() {
        return Boolean.FALSE.equals(linked) && linkAccount.equals(Minecraft.getInstance().getUser().getProfileId());
    }

    static synchronized boolean isLinked() {
        return Boolean.TRUE.equals(linked) && linkAccount.equals(Minecraft.getInstance().getUser().getProfileId());
    }

    static synchronized CompletableFuture<String> token(boolean forceNew) {
        HudConfig c = HudConfig.get();
        UUID id = Minecraft.getInstance().getUser().getProfileId();
        boolean usable = !forceNew && !c.authToken.isEmpty() && id != null && id.toString().equals(c.authTokenUuid)
            && c.authTokenExpiresAt - System.currentTimeMillis() > RENEW_BEFORE_MS;
        if (usable) return CompletableFuture.completedFuture(c.authToken);
        if (pending != null && !pending.isDone() && java.util.Objects.equals(id, pendingFor)) return pending;
        pendingFor = id;
        pending = LeaderboardClient.signedPost("/api/auth/token", new JsonObject()).thenApply(response -> {
            if (response.statusCode() / 100 != 2) throw new CompletionException(new IllegalStateException(LeaderboardClient.errorOf(response)));
            JsonObject o = JsonParser.parseString(response.body()).getAsJsonObject();
            String token = o.get("token").getAsString();
            synchronized (AuthClient.class) {
                c.authToken = token;
                c.authTokenExpiresAt = o.get("expiresAt").getAsLong();
                c.authTokenUuid = o.get("uuid").getAsString();
                c.save();
            }
            return token;
        });
        return pending;
    }

    static CompletableFuture<HttpResponse<String>> send(String method, String path, JsonObject body) {
        return token(false)
            .thenCompose(t -> request(method, path, body, t))
            .thenCompose(r -> r.statusCode() != 401 ? CompletableFuture.completedFuture(r)
                : token(true).thenCompose(t -> request(method, path, body, t)));
    }

    static CompletableFuture<JsonObject> get(String path, Duration timeout) {
        return token(false)
            .thenCompose(t -> MarketClient.getJson(path, timeout, t))
            .exceptionallyCompose(e -> String.valueOf(e.getMessage()).endsWith("-> 401")
                ? token(true).thenCompose(t -> MarketClient.getJson(path, timeout, t))
                : CompletableFuture.failedFuture(e));
    }

    static CompletableFuture<HttpResponse<String>> post(String path, JsonObject body) {
        return token(false).handle((t, e) -> e).thenCompose(tokenError -> {
            if (tokenError != null) return LeaderboardClient.signedPost(path, body.deepCopy());
            return send("POST", path, body.deepCopy()).thenCompose(r -> siteTooOld(r)
                ? LeaderboardClient.signedPost(path, body.deepCopy())
                : CompletableFuture.completedFuture(r));
        });
    }

    private static boolean siteTooOld(HttpResponse<String> response) {
        return response.statusCode() == 400 && LeaderboardClient.errorOf(response).contains("name and serverId are required");
    }

    private static CompletableFuture<HttpResponse<String>> request(String method, String path, JsonObject body, String token) {
        try {
            SiteRequests.requireTrustedSite();
        } catch (IllegalStateException e) {
            return CompletableFuture.failedFuture(e);
        }
        HttpRequest request = SiteRequests.to(path)
            .timeout(Duration.ofSeconds(20))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + token)
            .method(method, HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();
        return HTTP.sendAsync(request, BodyHandlers.ofString());
    }

    private record PendingLink(String code, UUID player, String account, String replaces, long askedAt) {}
    private static volatile PendingLink pendingLink;
    private static final long CODE_MS = 10 * 60_000L;

    private static boolean fresh(PendingLink p) {
        return System.currentTimeMillis() - p.askedAt() < CODE_MS && p.player().equals(Minecraft.getInstance().getUser().getProfileId());
    }

    static void link(String typed) {
        if (!LinkCode.plausible(typed)) {
            linkMessage = "That doesn't look like a code.";
            say(Component.literal(LinkCode.HINT).withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (linking) return;
        UUID id = Minecraft.getInstance().getUser().getProfileId();
        if (id == null) return;
        linking = true;
        pendingLink = null;
        linkMessage = "Checking the code…";
        String code = LinkCode.clean(typed);
        JsonObject body = new JsonObject();
        body.addProperty("code", code);
        post("/api/auth/link/preview", body).whenComplete((r, e) -> {
            linking = false;
            if (linkFailed(r, e)) return;
            String account, replaces;
            try {
                JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
                account = o.get("account").getAsString();
                replaces = o.has("replaces") && !o.get("replaces").isJsonNull() ? o.get("replaces").getAsString() : null;
            } catch (RuntimeException parse) {
                linkMessage = "The site's answer made no sense. Try again.";
                say(Component.literal(linkMessage).withStyle(ChatFormatting.RED));
                return;
            }
            linkMessage = "";
            pendingLink = new PendingLink(code, id, account, replaces, System.currentTimeMillis());
            Minecraft.getInstance().execute(() -> {
                if (!canAsk() && !(Minecraft.getInstance().gui.screen() instanceof LinkConfirmScreen)) say(Component.literal("Close this menu to finish linking.").withStyle(ChatFormatting.YELLOW));
            });
        });
    }

    private static boolean canAsk() {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        return mc.player != null && (screen == null || screen instanceof BazaarScoutScreen);
    }

    static void tick() {
        PendingLink p = pendingLink;
        if (p == null) return;
        if (!fresh(p)) {
            if (!(Minecraft.getInstance().gui.screen() instanceof LinkConfirmScreen)) pendingLink = null;
        } else if (canAsk()) {
            Minecraft mc = Minecraft.getInstance();
            mc.gui.setScreen(new LinkConfirmScreen(mc.gui.screen(), p.account(), p.replaces()));
        }
    }

    static void cancelLink() {
        pendingLink = null;
        linkMessage = "";
        say(Component.literal("Not linked."));
    }

    static void confirmLink() {
        PendingLink pending = pendingLink;
        if (linking) return;
        if (pending == null || !fresh(pending)) {
            pendingLink = null;
            linkMessage = "That code ran out. Get a new one.";
            say(Component.literal(LinkCode.HINT).withStyle(ChatFormatting.YELLOW));
            return;
        }
        pendingLink = null;
        linking = true;
        linkMessage = "Linking…";
        UUID id = pending.player();
        JsonObject body = new JsonObject();
        body.addProperty("code", pending.code());
        post("/api/auth/link", body).whenComplete((r, e) -> {
            linking = false;
            if (linkFailed(r, e)) return;
            String name;
            try {
                name = JsonParser.parseString(r.body()).getAsJsonObject().get("name").getAsString();
            } catch (Exception parse) {
                name = Minecraft.getInstance().getUser().getName();
            }
            String linkedName = name;
            linkMessage = "";
            setLinked(id, true);
            Minecraft.getInstance().execute(() -> {
                if (id != null && id.equals(Minecraft.getInstance().getUser().getProfileId())) enableSync();
                say(Component.literal("Linked " + linkedName + " to your Minos account.").withStyle(ChatFormatting.GREEN));
            });
        });
    }

    private static boolean linkFailed(HttpResponse<String> r, Throwable e) {
        if (e != null) {
            linkMessage = "Couldn't reach the site. Try again.";
            say(Component.literal("Couldn't link: " + reason(e)).withStyle(ChatFormatting.RED));
            return true;
        }
        if (r.statusCode() / 100 != 2) {
            String error = LeaderboardClient.errorOf(r);
            System.out.println("[bazaarhud] link failed: " + r.statusCode() + " " + error);
            linkMessage = error;
            say(Component.literal(error).withStyle(ChatFormatting.RED));
            return true;
        }
        return false;
    }

    private static void enableSync() {
        HudConfig cfg = HudConfig.get();
        var share = cfg.sharing();
        if (!share.leaderboard) {
            share.leaderboard = true;
            share.leaderboardChangedAt = System.currentTimeMillis();
            LeaderboardClient.sharingChanged(true);
        }
        if (!share.orders) {
            share.orders = true;
            OrdersShareClient.sharingChanged(true);
        }
        cfg.save();
    }

    private static String reason(Throwable e) {
        Throwable c = e;
        while (c instanceof CompletionException && c.getCause() != null) c = c.getCause();
        String reason = c instanceof IllegalStateException && c.getMessage() != null ? c.getMessage()
            : c.getClass().getSimpleName() + (c.getMessage() == null ? "" : ": " + c.getMessage());
        System.out.println("[bazaarhud] site login failed: " + reason);
        return reason;
    }

    private static void say(Component message) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(message);
        });
    }
}
