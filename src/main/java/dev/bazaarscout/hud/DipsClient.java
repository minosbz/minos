package dev.bazaarscout.hud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent.RunCommand;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent.ShowText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

final class DipsClient {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    static final long POLL_MS = 40_000L;
    static final int PINNED = 3;

    record Dip(String id, String name, double bid, double ask, double margin, long since, ItemStack icon) {}

    private static List<Dip> dips = List.of();
    private static String etag;
    private static long lastPollAt;
    private static int failures;
    private static CompletableFuture<?> inFlight;
    private static final Set<String> announced = new HashSet<>();

    private DipsClient() {}

    static List<Dip> dips() { return dips; }

    static void tick(Minecraft mc) {
        HudConfig cfg = HudConfig.get();
        if (!cfg.active() || !cfg.dipAlerts || mc.player == null || !onHypixel(mc)) return;
        if (inFlight != null && !inFlight.isDone()) return;
        long now = System.currentTimeMillis();
        if (now - lastPollAt < POLL_MS << Math.min(failures, 3)) return;
        lastPollAt = now;
        String known = etag;
        inFlight = BetaClient.read(HTTP, () -> {
            HttpRequest.Builder request = SiteRequests.to("/api/dips")
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "Minos mod");
            return known == null ? request : request.header("If-None-Match", known);
        }, BodyHandlers.ofString())
            .thenAccept(response -> mc.execute(() -> handle(response)))
            .exceptionally(e -> {
                mc.execute(() -> failures++);
                return null;
            });
    }

    private static boolean onHypixel(Minecraft mc) {
        var server = mc.getCurrentServer();
        return server != null && server.ip.toLowerCase(Locale.ROOT).contains("hypixel");
    }

    private static void handle(HttpResponse<String> response) {
        if (response.statusCode() == 304) {
            failures = 0;
            return;
        }
        if (response.statusCode() / 100 != 2) {
            failures++;
            return;
        }
        failures = 0;
        etag = response.headers().firstValue("ETag").orElse(null);
        List<Dip> parsed = new ArrayList<>();
        try {
            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            for (JsonElement el : root.getAsJsonArray("dips")) {
                JsonObject d = el.getAsJsonObject();
                String id = d.get("id").getAsString();
                String name = d.get("name").getAsString();
                parsed.add(new Dip(id, name, d.get("bid").getAsDouble(), d.get("ask").getAsDouble(),
                    d.get("margin").getAsDouble(), d.get("since").getAsLong(), FlipIcons.icon(name, id)));
            }
        } catch (Exception e) {
            etag = null;
            return;
        }
        dips = parsed.size() > PINNED ? List.copyOf(parsed.subList(0, PINNED)) : List.copyOf(parsed);
        Set<String> open = new HashSet<>();
        for (Dip dip : parsed) {
            open.add(dip.id());
            if (announced.add(dip.id())) announce(dip);
        }
        announced.retainAll(open);
    }

    private static void announce(Dip dip) {
        String detail = detail(dip);
        BazaarHudClient.showDipToast(dip.id(), dip.icon().copy(), dip.name(), detail);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        MutableComponent open = Component.literal("[Open Bazaar]").withStyle(style -> style
            .withColor(ChatFormatting.AQUA)
            .withUnderlined(true)
            .withClickEvent(new RunCommand("/bz " + dip.name()))
            .withHoverEvent(new ShowText(Component.literal("Runs /bz " + dip.name() + " (needs the Cookie Buff)"))));
        mc.player.sendSystemMessage(Component.literal("[Minos] ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal("Dip: " + dip.name() + " " + detail + " ").withStyle(ChatFormatting.WHITE))
            .append(open));
    }

    static String detail(Dip dip) {
        return price(dip.bid()) + " → " + price(dip.ask()) + " · " + String.format(Locale.ROOT, "%.2fx", dip.margin());
    }

    static String price(double value) {
        if (value >= 1_000_000) return String.format(Locale.ROOT, "%.2fM", value / 1_000_000);
        if (value >= 100_000) return String.format(Locale.ROOT, "%.1fk", value / 1_000);
        if (value < 100) {
            String s = String.format(Locale.ROOT, "%.1f", value);
            return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
        }
        return String.format(Locale.ROOT, "%,d", Math.round(value));
    }
}
