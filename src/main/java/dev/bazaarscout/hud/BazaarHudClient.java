package dev.bazaarscout.hud;

import dev.bazaarscout.hud.logic.BazaarChat;
import dev.bazaarscout.hud.logic.LinkCode;
import dev.bazaarscout.hud.logic.Earnings;
import dev.bazaarscout.hud.logic.Names;
import dev.bazaarscout.hud.logic.OrderAnalysis;
import dev.bazaarscout.hud.logic.OrderAnalysis.Advice;
import dev.bazaarscout.hud.logic.OrderAnalysis.Market;
import dev.bazaarscout.hud.logic.OrderAnalysis.Own;
import dev.bazaarscout.hud.logic.OrderAnalysis.Result;
import dev.bazaarscout.hud.logic.OrderAnalysis.Side;
import dev.bazaarscout.hud.logic.OrderAnalysis.Status;
import dev.bazaarscout.hud.logic.OrderAnalysis.Tracker;
import dev.bazaarscout.hud.mixin.AbstractContainerScreenAccessor;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent.CopyToClipboard;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent.ShowText;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;

public final class BazaarHudClient implements ClientModInitializer {
    private static final Identifier HUD_ID = Identifier.fromNamespaceAndPath("bazaarhud", "order_attention");
    private static final long HOUSEKEEPING_TICKS = 20L;
    private static final long FULL_SCAN_TICKS = 200L;
    private static final long SAVE_INTERVAL_MS = 30_000L;
    private static final long POLL_INTERVAL_MS = 20_000L;
    private static final long POLL_SAME_SNAPSHOT_MS = 10_000L;
    private static final long FULL_FETCH_MAX_MS = 60_000L;
    private static long lastFullFetchAt;
    private static final long POLL_MAX_BACKOFF_MS = 5 * 60_000L;
    private static final long TOAST_COOLDOWN_MS = 3 * 60_000L;
    private static final Gson GSON = new Gson();
    private static final Pattern FILLED = Pattern.compile("Filled:\\s*([\\d,]+)\\s*/\\s*([\\d,.]+[kKmM]?)");

    static final KeyMapping TOGGLE_KEY = new KeyMapping("key.bazaarhud.toggle", InputConstants.UNKNOWN.getValue(),
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath("bazaarhud", "minos")));
    private static boolean visible = true;
    private static long ticks;
    private static long nextPollAt;
    private static int pollFailures;
    private static long lastObservedAt;
    private static List<String> lastPolledProducts = List.of();
    private static int version;
    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "bazaarhud-io");
        thread.setDaemon(true);
        return thread;
    });
    private static long lastSaveMs;
    private static String lastOrdersJson;
    private static boolean onSkyBlockNow;
    private static final Map<Integer, String> slotKeys = new HashMap<>();
    private static Object slotKeysScreen;
    private static boolean dirty;
    private static String loadedFor;
    private static java.util.UUID loadedUuid;
    private static final Map<String, ItemStack> iconsByName = new HashMap<>();
    private static final Map<String, JsonElement> savedIcons = new HashMap<>();
    private static final int MAX_SAVED_ICONS = 300;
    private static boolean iconsLoaded;
    private static boolean iconsDirty;
    private static Earnings earnings = new Earnings();
    private static long lastOrderTimeMs;
    private static long lastOnlineMs;
    private static boolean polling;
    private static boolean namesLoading;
    private static long lastNamesAttempt;
    private static String lastScanInfo = "Minos: no Manage Orders screen has been scanned yet.";
    private static String lastPollInfo = "Minos: no market poll yet.";
    private static String lastChatInfo = "Minos: no Bazaar chat seen yet.";
    private static boolean firstMarketPass = true;

    private static final Map<String, TrackedOrder> orders = new LinkedHashMap<>();
    private static final Map<String, String> productIdsByName = new HashMap<>();
    private static final ArrayDeque<Alert> toastQueue = new ArrayDeque<>();
    private static BazaarAlertToast activeToast;

    static final class TrackedOrder {
        BazaarOrder order;
        long remaining;
        final Tracker tracker;
        Result result;
        long lastToastMs;
        long claimed = dev.bazaarscout.hud.logic.OrderClaims.UNKNOWN;

        TrackedOrder(BazaarOrder order, long remaining) {
            this(order, remaining, new Tracker(System.currentTimeMillis()));
        }

        TrackedOrder(BazaarOrder order, long remaining, Tracker tracker) {
            this.order = order;
            this.remaining = remaining;
            this.tracker = tracker;
        }

        Status status() {
            if (order.expired) return Status.EXPIRED;
            if (remaining <= 0) return Status.FILLED;
            return result == null ? Status.UNKNOWN : result.status();
        }

        Advice advice() { return result == null ? Advice.NONE : result.advice(); }
    }

    static OrderOverview orderOverview() {
        int relist = 0, hold = 0, done = 0;
        for (TrackedOrder t : orders.values()) {
            Status s = t.status();
            if (s == Status.FILLED || s == Status.EXPIRED) done++;
            else if (t.advice() == Advice.RELIST || t.advice() == Advice.CANCEL) relist++;
            else if (t.advice() == Advice.HOLD) hold++;
        }
        int total = orders.size();
        return new OrderOverview(total, Math.max(0, total - hold - relist - done), hold, relist, done);
    }

    static int version() { return version; }

    private static void changed() {
        dirty = true;
        version++;
    }

    private static int displayVersion = -1;
    private static String displayQuery = "";
    private static List<OrderListEntry> displayCache = List.of();

    static List<OrderListEntry> ordersForDisplay(String searchQuery) {
        String query = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        if (displayVersion == version && displayQuery.equals(query)) return displayCache;
        List<OrderListEntry> result = new ArrayList<>();
        for (TrackedOrder t : orders.values()) {
            if (!query.isEmpty() && !t.order.item.toLowerCase(Locale.ROOT).contains(query)) continue;
            if (!HudConfig.get().showClaims && claimable(t)) continue;
            String reason = t.result == null ? "" : t.result.reason();
            long ahead = t.result == null ? 0 : t.result.ahead();
            result.add(new OrderListEntry(t.order.item, t.order.side, t.order.amount, estimatedRemaining(t), t.order.price,
                t.status(), t.advice(), ahead, reason, t.order.icon, detail(t), t.order.key,
                dev.bazaarscout.hud.logic.ProductIds.isUnknown(t.order.productId)));
        }
        result.sort(Comparator.comparingInt((OrderListEntry e) -> displayPriority(e.status(), e.advice(), e.claimable()))
            .thenComparing(Comparator.comparingDouble((OrderListEntry e) -> e.price() * e.remaining()).reversed())
            .thenComparing(OrderListEntry::item));
        displayVersion = version;
        displayQuery = query;
        displayCache = List.copyOf(result);
        return displayCache;
    }

    private static boolean claimable(TrackedOrder t) {
        return OrderAnalysis.claimable(t.status(), t.remaining, t.order.amount);
    }

    private static int displayPriority(Status status, Advice advice, boolean claimable) {
        if (claimable) return 0;
        if (advice == Advice.RELIST || advice == Advice.CANCEL) return 1;
        if (status == Status.EXPIRED) return 2;
        if (advice == Advice.HOLD) return 3;
        return 4;
    }

    static boolean needsAction(TrackedOrder t) {
        Status s = t.status();
        return s == Status.FILLED || s == Status.EXPIRED || t.advice() == Advice.RELIST || t.advice() == Advice.CANCEL;
    }

    @Override
    public void onInitializeClient() {
        registerCommands();
        KeyMappingHelper.registerKeyMapping(TOGGLE_KEY);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (TOGGLE_KEY.consumeClick()) toggleEnabled(client);
            AuthClient.tick();
            updateBazaarSession(client);
            boolean wasOnSkyBlock = onSkyBlockNow;
            boolean here = HudConfig.get().enabled && onSkyBlock();
            if (here) BetaClient.tick();
            onSkyBlockNow = here && HudConfig.get().active();
            if (wasOnSkyBlock && !onSkyBlockNow) OrdersShareClient.flush(orders.values(), earnings);
            if (onSkyBlockNow && !wasOnSkyBlock) LeaderboardClient.skyblockJoined();
            if (!onSkyBlockNow) return;
            DipsClient.tick(client);
            PriceGuard.tick(client);
            ensureNames();
            ensureLoaded();
            ticks++;
            boolean housekeeping = ticks % HOUSEKEEPING_TICKS == 0L;
            if (screenChanged() || ticks % FULL_SCAN_TICKS == 0L
                || (housekeeping && !recentlyMissing.isEmpty() && watchedScreen instanceof AbstractContainerScreen<?> open && isOrdersScreen(open))) {
                scanOpenScreen();
            }
            if (housekeeping) {
                LeaderboardClient.maybeSubmit(earnings);
                OrdersShareClient.maybeSubmit(orders.values(), earnings);
                PurseClient.maybeSubmit();
                countOrderTime();
                countOnlineTime();
                saveIfDirty(false);
            }
            pollTriggers();
            if (!orders.isEmpty() && !polling && System.currentTimeMillis() >= nextPollAt) pollMarket();
        });

        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
            client.execute(() -> {
                if (onSkyBlockNow) { onSkyBlockNow = false; OrdersShareClient.flush(orders.values(), earnings); }
                saveIfDirty(true);
            }));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            if (onSkyBlockNow) {
                onSkyBlockNow = false;
                try {
                    OrdersShareClient.flush(orders.values(), earnings).get(3, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception ignored) {
                }
            }
            saveIfDirty(true);
            IO.shutdown();
            try {
                IO.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) onChat(message.getString());
        });
        ClientReceiveMessageEvents.GAME_CANCELED.register((message, overlay) -> {
            if (!overlay) onChat(message.getString());
        });

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, HUD_ID, (graphics, delta) -> renderHud(graphics));

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
        {
            ScreenEvents.afterBackground(screen).register((current, graphics, mouseX, mouseY, tickDelta) -> {
                if (current instanceof AbstractContainerScreen<?> container) { renderSlotOverlays(container, graphics); PriceGuard.renderButton(container, graphics); }
            });
            ScreenEvents.afterExtract(screen).register((current, graphics, mouseX, mouseY, tickDelta) -> {
                if (!(current instanceof AbstractContainerScreen<?> container)) return;
                renderSpotlight(container, graphics);
                OrdersSidePanel.render(container, graphics, mouseX, mouseY);
                PriceGuard.renderMessage(container, graphics);
            });
            net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen).register((current, click) ->
                !(current instanceof AbstractContainerScreen<?> container && (OrdersSidePanel.click(container, click.x(), click.y())
                    || PriceGuard.click(container, click.x(), click.y(), click.hasControlDown()))));
            net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseScroll(screen).register((current, mouseX, mouseY, h, v) ->
                !(current instanceof AbstractContainerScreen<?> container && OrdersSidePanel.scroll(container, mouseX, mouseY, v)));
        });
    }

    private static void toggleEnabled(Minecraft client) {
        HudConfig cfg = HudConfig.get();
        cfg.enabled = !cfg.enabled;
        cfg.save();
        client.gui.hud.setOverlayMessage(Component.literal(cfg.enabled ? "Minos on" : "Minos off"), false);
    }

    private static void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            for (String name : new String[] {"mn", "minos"}) dispatcher.register(commandTree(name));
            dispatcher.register(ClientCommands.literal("flips").executes(context -> {
                Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.setScreen(BazaarScoutScreen.onFlips()));
                return 1;
            }));
        });
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> commandTree(String name) {
        return ClientCommands.literal(name)
                .executes(context -> {
                    Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.setScreen(new BazaarScoutScreen()));
                    return 1;
                })
                .then(ClientCommands.literal("clear").executes(context -> {
                    orders.clear();
                    changed();
                    context.getSource().sendFeedback(Component.literal("Minos forgot all orders. Open Manage Orders to rescan."));
                    return 1;
                }))
                .then(ClientCommands.literal("link")
                    .executes(context -> {
                        context.getSource().sendFeedback(Component.literal(LinkCode.HINT));
                        return 1;
                    })
                    .then(ClientCommands.argument("code", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(context -> {
                        AuthClient.link(com.mojang.brigadier.arguments.StringArgumentType.getString(context, "code"));
                        return 1;
                    })))
                .then(ClientCommands.literal("debug").executes(context -> {
                    String diagnostic = lastScanInfo + "\n" + lastPollInfo + "\n" + lastChatInfo + "\n" + earningsInfo() + unknownInfo();
                    context.getSource().sendFeedback(Component.literal(diagnostic).withStyle(style -> style
                        .withClickEvent(new CopyToClipboard(diagnostic))
                        .withHoverEvent(new ShowText(Component.literal("Click to copy diagnostic")))));
                    return 1;
                }));
    }

    static boolean onSkyBlock() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return false;
        Objective sidebar = mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) return false;
        Component name = sidebar.getDisplayName();
        if (name != sidebarName) {
            sidebarName = name;
            String title = Names.stripFormatting(name.getString()).toUpperCase(Locale.ROOT);
            sidebarIsSkyBlock = title.contains("SKYBLOCK") || title.contains("SKIBLOCK");
        }
        return sidebarIsSkyBlock;
    }

    private static Component sidebarName;
    private static boolean sidebarIsSkyBlock;

    private static Object watchedScreen;
    private static int watchedSignature;

    private static boolean screenChanged() {
        Minecraft client = Minecraft.getInstance();
        if (!(client.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            watchedScreen = null;
            return false;
        }
        List<Slot> slots = screen.getMenu().slots;
        int signature = 1;
        for (int i = 0, n = Math.max(0, slots.size() - 36); i < n; i++) {
            signature = 31 * signature + System.identityHashCode(slots.get(i).getItem());
        }
        boolean changed = screen != watchedScreen || signature != watchedSignature;
        watchedScreen = screen;
        watchedSignature = signature;
        return changed;
    }

    private static void scanOpenScreen() {
        Minecraft client = Minecraft.getInstance();
        if (!(client.gui.screen() instanceof AbstractContainerScreen<?> screen)) return;
        List<Slot> slots = screen.getMenu().slots;
        List<Slot> top = slots.subList(0, Math.max(0, slots.size() - 36));
        if (inBazaar(screen)) rememberIcons(top);
        if (!isOrdersScreen(screen)) return;

        List<BazaarOrder> found = new ArrayList<>();
        Map<String, Integer> occurrences = new HashMap<>();
        Map<Integer, String> keys = new HashMap<>();
        for (int i = 0; i < top.size(); i++) {
            Optional<BazaarOrder> parsed = parseOrder(top.get(i).getItem());
            if (parsed.isEmpty()) continue;
            String base = parsed.get().baseKey();
            int n = occurrences.merge(base, 1, Integer::sum);
            found.add(parsed.get().withKey(base + "#" + n));
            keys.put(i, base + "#" + n);
        }
        slotKeys.clear();
        slotKeys.putAll(keys);
        slotKeysScreen = screen;
        lastScanInfo = "Minos last scan: slots=" + top.size() + ", orders=" + found.size()
            + (found.isEmpty() ? "" : ", e.g. " + found.get(0).item + " -> " + found.get(0).productId);
        if (found.isEmpty() && top.stream().allMatch(slot -> slot.getItem().isEmpty())) return;

        Map<String, TrackedOrder> next = new LinkedHashMap<>();
        long now = System.currentTimeMillis();
        recentlyMissing.values().removeIf(m -> now - m.since() > MISSING_GRACE_MS);
        boolean differs = false;
        for (BazaarOrder order : found) {
            TrackedOrder existing = orders.get(order.key);
            if (existing == null) {
                Missing m = recentlyMissing.remove(order.key);
                if (m != null) {
                    existing = m.order();
                    OrdersShareClient.revived(order.key);
                }
            }
            long fromLore = order.filled >= 0 ? Math.max(0, order.amount - order.filled) : -1;
            if (existing == null) {
                TrackedOrder fresh = new TrackedOrder(order, fromLore >= 0 ? fromLore : order.amount);
                if (fromLore > 0) fresh.tracker.menuOpenMs = now;
                fresh.claimed = claimedFromMenu(order);
                next.put(order.key, fresh);
                differs = true;
            } else {
                if (existing.order.expired != order.expired || !existing.order.productId.equals(order.productId)
                    || (fromLore >= 0 && existing.remaining != fromLore)) differs = true;
                existing.order = order;
                if (fromLore >= 0) existing.remaining = fromLore;
                if (fromLore > 0) existing.tracker.menuOpenMs = now;
                long claimed = claimedFromMenu(order);
                if (claimed != existing.claimed) differs = true;
                existing.claimed = claimed;
                next.put(order.key, existing);
            }
        }
        for (Map.Entry<String, TrackedOrder> e : orders.entrySet()) {
            if (next.containsKey(e.getKey())) continue;
            Missing m = recentlyMissing.computeIfAbsent(e.getKey(), k -> new Missing(e.getValue(), now));
            if (now - m.since() < CONFIRM_GONE_MS) next.put(e.getKey(), e.getValue());
        }
        if (!differs && !new ArrayList<>(orders.keySet()).equals(new ArrayList<>(next.keySet()))) differs = true;
        for (Map.Entry<String, TrackedOrder> e : orders.entrySet()) {
            if (!next.containsKey(e.getKey())) OrdersShareClient.vanished(e.getValue(), now);
        }
        orders.clear();
        orders.putAll(next);
        if (differs) changed();
    }

    private static boolean inBazaar;

    private static final long MISSING_GRACE_MS = 30_000L;
    private static final long CONFIRM_GONE_MS = 1_000L;
    private record Missing(TrackedOrder order, long since) {}
    private static final Map<String, Missing> recentlyMissing = new HashMap<>();

    private static void updateBazaarSession(Minecraft client) {
        if (!(client.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            inBazaar = false;
            sessionCheckedScreen = null;
            return;
        }
        if (screen == sessionCheckedScreen) return;
        sessionCheckedScreen = screen;
        if (Names.normalize(screen.getTitle().getString()).contains("bazaar")) inBazaar = true;
    }

    private static Object sessionCheckedScreen;

    static boolean inBazaar(AbstractContainerScreen<?> screen) {
        return inBazaar || isOrdersScreen(screen);
    }

    static boolean isOrdersScreen(AbstractContainerScreen<?> screen) {
        if (screen != titleCheckedScreen) {
            titleCheckedScreen = screen;
            titleIsOrders = Names.normalize(screen.getTitle().getString()).contains("bazaar orders");
        }
        return titleIsOrders;
    }

    private static Object titleCheckedScreen;
    private static boolean titleIsOrders;

    private static void rememberIcons(List<Slot> slots) {
        boolean added = false;
        for (Slot slot : slots) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) continue;
            String name = stack.getHoverName().getString().trim();
            if (name.regionMatches(true, 0, "Buy ", 0, 4)) name = name.substring(4);
            else if (name.regionMatches(true, 0, "Sell ", 0, 5)) name = name.substring(5);
            String key = MarketClient.normalize(name);
            if (key.isEmpty()) continue;
            boolean product = name.endsWith(" Shard") || productIdsByName.containsKey(key);
            if (product && captureReady() && !captured.containsKey(name)) captureIcon(name, stack);
            if (iconsByName.containsKey(key)) continue;
            ItemStack icon = stack.copy();
            icon.setCount(1);
            iconsByName.put(key, icon);
            added = true;
        }
        if (added) fillMissingIcons();
    }

    private static final Map<String, String> captured = new java.util.TreeMap<>();
    private static boolean captureLoading;
    private static boolean captureLoaded;
    private static boolean captureDirty;

    private static Path captureFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-captured-icons.json");
    }

    private static boolean captureReady() {
        if (captureLoaded || captureLoading) return captureLoaded;
        captureLoading = true;
        Path file = captureFile();
        writeAsync(() -> {
            Map<String, String> saved = new HashMap<>();
            try {
                if (Files.exists(file)) {
                    JsonParser.parseString(Files.readString(file)).getAsJsonObject().entrySet()
                        .forEach(e -> saved.put(e.getKey(), e.getValue().getAsString()));
                }
            } catch (Exception e) {
                System.out.println("[bazaarhud] could not read captured icons: " + e.getMessage());
                return;
            }
            Minecraft.getInstance().execute(() -> {
                captured.putAll(saved);
                captureLoaded = true;
            });
        });
        return false;
    }

    private static void captureIcon(String name, ItemStack icon) {
        String hash = null;
        var profile = icon.get(DataComponents.PROFILE);
        if (profile != null) {
            hash = net.minecraft.world.item.component.ResolvableProfile.CODEC.encodeStart(JsonOps.INSTANCE, profile).result()
                .map(BazaarHudClient::skinHash).orElse(null);
        }
        var model = icon.get(DataComponents.ITEM_MODEL);
        String value = dev.bazaarscout.hud.logic.IconSpec.of(hash, model == null ? null : model.toString(),
            net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(icon.getItem()).toString(), true);
        if (value != null && !value.equals(captured.put(name, value))) captureDirty = true;
    }

    private static String skinHash(JsonElement profileJson) {
        try {
            JsonElement props = profileJson.getAsJsonObject().get("properties");
            if (props == null) return null;
            for (JsonElement p : props.getAsJsonArray()) {
                JsonObject o = p.getAsJsonObject();
                if (!o.has("value")) continue;
                String decoded = new String(java.util.Base64.getDecoder().decode(o.get("value").getAsString()), java.nio.charset.StandardCharsets.UTF_8);
                String url = JsonParser.parseString(decoded).getAsJsonObject().getAsJsonObject("textures")
                    .getAsJsonObject("SKIN").get("url").getAsString();
                return url.substring(url.lastIndexOf('/') + 1);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static final Gson PRETTY = new com.google.gson.GsonBuilder().setPrettyPrinting().create();

    private static void saveCapturedIcons() {
        captureDirty = false;
        Map<String, String> copy = new LinkedHashMap<>(captured);
        Path file = captureFile();
        writeAsync(() -> {
            JsonObject root = new JsonObject();
            copy.forEach(root::addProperty);
            writeFile(file, PRETTY.toJson(root));
        });
    }

    private static Path iconsFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-icons.json");
    }

    private static com.mojang.serialization.DynamicOps<JsonElement> iconOps() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null : mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
    }

    private static void loadIcons() {
        if (iconsLoaded) return;
        var ops = iconOps();
        if (ops == null) return;
        iconsLoaded = true;
        try {
            Path file = iconsFile();
            if (!Files.exists(file)) return;
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                savedIcons.put(e.getKey(), e.getValue());
                ItemStack.CODEC.parse(ops, e.getValue()).result()
                    .ifPresent(stack -> iconsByName.putIfAbsent(e.getKey(), stack));
            }
        } catch (Exception e) {
            lastScanInfo = "Minos could not read saved icons: " + e.getMessage();
        }
    }

    private static String iconsToSave() {
        var ops = iconOps();
        if (ops == null) return null;
        for (TrackedOrder t : orders.values()) {
            if (t.order.icon.isEmpty() || savedIcons.size() >= MAX_SAVED_ICONS) continue;
            String key = MarketClient.normalize(t.order.item);
            if (savedIcons.containsKey(key)) continue;
            ItemStack icon = t.order.icon.copy();
            icon.setCount(1);
            ItemStack.CODEC.encodeStart(ops, icon).result().ifPresent(json -> {
                savedIcons.put(key, json);
                iconsDirty = true;
            });
        }
        if (!iconsDirty) return null;
        iconsDirty = false;
        JsonObject root = new JsonObject();
        savedIcons.forEach(root::add);
        return GSON.toJson(root);
    }

    private static void fillMissingIcons() {
        for (TrackedOrder t : orders.values()) {
            if (!t.order.icon.isEmpty()) continue;
            ItemStack icon = iconFor(t.order.item, t.order.productId);
            if (!icon.isEmpty()) { t.order = t.order.withIcon(icon); version++; }
        }
    }

    static ItemStack seenIcon(String item) {
        ItemStack seen = iconsByName.get(MarketClient.normalize(item));
        return seen == null ? ItemStack.EMPTY : seen.copy();
    }

    static ItemStack iconFor(String item, String productId) {
        ItemStack seen = iconsByName.get(MarketClient.normalize(item));
        if (seen != null) return seen.copy();
        Identifier id = Identifier.tryParse("minecraft:" + productId.toLowerCase(Locale.ROOT));
        ItemStack vanilla = id == null ? ItemStack.EMPTY
            : BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
        return vanilla.isEmpty() ? FlipIcons.known(item, productId) : vanilla;
    }

    static void onChat(String raw) {
        if (raw == null || !raw.contains("Bazaar") || !HudConfig.get().active() || !BazaarChat.isBazaarLine(raw)) return;
        Optional<BazaarChat.Event> parsed = BazaarChat.parse(raw);
        if (parsed.isEmpty()) {
            lastChatInfo = "Minos unmatched chat: " + Names.stripFormatting(raw);
            return;
        }
        BazaarChat.Event e = parsed.get();
        lastChatInfo = "Minos chat: " + e;
        changed();
        if (e.type() != BazaarChat.Type.FILLED) earnings.onBazaarAction(System.currentTimeMillis());
        switch (e.type()) {
            case SETUP -> {
                double price = e.unitPrice();
                if (price <= 0) return;
                String id = listedId(e.item());
                if (id == null) id = guessProductId(e.item());
                BazaarOrder order = new BazaarOrder(e.item(), id, e.side(), price, e.units(), 0, false, iconFor(e.item(), id), "");
                String base = order.baseKey();
                int n = 1;
                while (orders.containsKey(base + "#" + n)) n++;
                order = order.withKey(base + "#" + n);
                TrackedOrder placed = new TrackedOrder(order, e.units());
                placed.claimed = 0;
                orders.put(order.key, placed);
            }
            case FILLED -> {
                String id = listedId(e.item());
                if (id == null) id = guessProductId(e.item());
                String key = dev.bazaarscout.hud.logic.FillMatch.pick(e.side(), e.item(), id, e.units(), orders.values().stream()
                    .map(x -> new dev.bazaarscout.hud.logic.FillMatch.Candidate(x.order.key, x.order.side, x.order.item,
                        x.order.productId, x.order.amount, x.remaining, x.order.price)).toList());
                TrackedOrder t = key == null ? null : orders.get(key);
                if (t == null) {
                    lastChatInfo += " -> no tracked " + e.side() + " order named '" + e.item() + "' with units left. Tracking: "
                        + orders.values().stream().map(x -> x.order.side + " " + x.order.item + " (" + x.remaining + " left)").toList();
                    return;
                }
                lastChatInfo += " -> marked " + t.order.key + " filled";
                t.remaining = 0;
                OrdersShareClient.chatFilled(t, System.currentTimeMillis());
                t.result = null;
                showToast(t);
            }
            case CANCELLED -> {
                TrackedOrder t;
                if (e.side() == Side.BUY) {
                    t = orders.values().stream().filter(x -> x.order.side == Side.BUY && x.remaining > 0)
                        .min(Comparator.comparingDouble(x -> Math.abs(x.remaining * x.order.price - e.coins()))).orElse(null);
                } else {
                    t = match(e, x -> x.remaining == e.units());
                    if (t == null) t = match(e, x -> x.remaining > 0);
                }
                if (t != null) {
                    OrdersShareClient.cancelled(t, System.currentTimeMillis());
                    orders.remove(t.order.key);
                }
            }
            case FLIPPED -> {
                TrackedOrder t = match(e, x -> x.remaining == 0);
                if (t == null) t = match(e, x -> true);
                if (t == null || !(t.order.price > 0)) {
                    lastChatInfo += " -> no tracked buy order to price the flipped units";
                    return;
                }
                long now = System.currentTimeMillis();
                earnings.onBuyClaim(e.item(), e.units(), e.units() * t.order.price, now);
                lastChatInfo += String.format(Locale.ROOT, " -> bought at %s each", OrderAnalysis.compact(t.order.price));
                OrdersShareClient.vanished(t, now);
                orders.remove(t.order.key);
            }
            case CLAIMED -> {
                long now = System.currentTimeMillis();
                if (e.side() == Side.BUY) {
                    earnings.onBuyClaim(e.item(), e.units(), e.coins(), now);
                } else {
                    double profit = earnings.onSellClaim(e.item(), e.units(), e.coins(), now,
                        dev.bazaarscout.hud.logic.Recipes.bundled(), BazaarHudClient::productIdOf);
                    if (!Double.isNaN(profit)) lastChatInfo += String.format(Locale.ROOT, " -> profit %s", OrderAnalysis.compact(profit));
                }
                String claimedKey = dev.bazaarscout.hud.logic.OrderClaims.pick(orders.values().stream()
                    .filter(x -> x.order.side == e.side() && MarketClient.normalize(x.order.item).equals(MarketClient.normalize(e.item())))
                    .map(x -> new dev.bazaarscout.hud.logic.OrderClaims.Candidate(x.order.key, x.order.price, x.order.amount - x.remaining, x.claimed))
                    .toList(), e.side() == Side.SELL, e.units(), e.coins());
                TrackedOrder claimedOrder = claimedKey == null ? null : orders.get(claimedKey);
                if (claimedOrder != null) claimedOrder.claimed += e.units();
                TrackedOrder t = match(e, x -> x.remaining == 0);
                if (t != null) {
                    OrdersShareClient.vanished(t, now);
                    orders.remove(t.order.key);
                }
            }
        }
    }

    private static TrackedOrder match(BazaarChat.Event e, java.util.function.Predicate<TrackedOrder> extra) {
        String name = MarketClient.normalize(e.item());
        for (TrackedOrder t : orders.values()) {
            if (t.order.side == e.side() && MarketClient.normalize(t.order.item).equals(name) && extra.test(t)) return t;
        }
        return null;
    }

    private static long claimedFromMenu(BazaarOrder order) {
        List<String> lines = new ArrayList<>();
        for (Component line : order.icon.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) lines.add(line.getString().trim());
        return dev.bazaarscout.hud.logic.OrderClaims.fromLore(lines, order.side == Side.SELL, order.price, order.filled, order.amount);
    }

    private static Optional<BazaarOrder> parseOrder(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Optional.empty();
        String title = stack.getHoverName().getString().trim();
        Side side;
        String item;
        if (title.regionMatches(true, 0, "Buy ", 0, 4)) {
            side = Side.BUY;
            item = Names.itemName(title.substring(4));
        } else if (title.regionMatches(true, 0, "Sell ", 0, 5)) {
            side = Side.SELL;
            item = Names.itemName(title.substring(5));
        } else {
            return Optional.empty();
        }

        double price = 0;
        long amount = 0;
        long filled = -1;
        boolean expired = false;
        for (Component line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
            String text = line.getString().trim();
            if (text.equalsIgnoreCase("Expired!")) expired = true;
            if (text.startsWith("Price per unit:")) price = numberAfter(text, "Price per unit:");
            if (text.startsWith("Order amount:") || text.startsWith("Offer amount:")) amount = (long) numberAfter(text, text.substring(0, text.indexOf(':') + 1));
            Matcher m = FILLED.matcher(text);
            if (m.find()) filled = Long.parseLong(m.group(1).replace(",", ""));
            else if (text.startsWith("Filled:") && text.contains("100%")) filled = Long.MAX_VALUE;
        }
        if (price <= 0 || amount <= 0) return Optional.empty();
        if (filled == Long.MAX_VALUE) filled = amount;
        if (filled < 0) filled = 0;

        String productId = listedId(item);
        if (productId == null) {
            String sb = skyBlockProductId(stack);
            productId = sb.equals("ENCHANTED_BOOK") ? "" : shardProductId(sb);
        }
        if (productId.isBlank()) productId = guessProductId(item);
        return Optional.of(new BazaarOrder(item, productId, side, price, amount, Math.min(filled, amount), expired, stack.copy(), ""));
    }

    static String guessProductId(String item) {
        item = Names.itemName(item);
        String book = dev.bazaarscout.hud.logic.ProductIds.bookFromName(item);
        if (book != null) return book;
        String shard = dev.bazaarscout.hud.logic.ProductIds.shardFromName(item);
        if (shard != null) return shard;
        return shardProductId(item.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", ""));
    }

    static String listedId(String item) {
        return dev.bazaarscout.hud.logic.ProductIds.fromNamesList(item, productIdsByName.get(MarketClient.normalize(Names.itemName(item))));
    }

    static String shardProductId(String id) {
        return dev.bazaarscout.hud.logic.ProductIds.shard(id);
    }

    private static String skyBlockProductId(ItemStack stack) {
        CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        return data.copyTag().getCompound("ExtraAttributes").flatMap(attributes -> attributes.getString("id")).orElse("");
    }

    private static double numberAfter(String text, String prefix) {
        String numeric = text.substring(prefix.length()).replaceAll("[^0-9.]", "");
        try {
            return Double.parseDouble(numeric);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void ensureNames() {
        if (namesLoading || !productIdsByName.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - lastNamesAttempt < 60_000L) return;
        lastNamesAttempt = now;
        namesLoading = true;
        MarketClient.loadNames().whenComplete((names, error) -> Minecraft.getInstance().execute(() -> {
            namesLoading = false;
            if (names == null) return;
            productIdsByName.putAll(names);
            if (!orders.isEmpty()) {
                for (TrackedOrder t : orders.values()) {
                    String id = listedId(t.order.item);
                    if (id != null && !id.equals(t.order.productId)) { t.order = t.order.withProduct(id); changed(); }
                }
            }
        }));
    }

    private static void pollMarket() {
        polling = true;
        List<String> products = orders.values().stream()
            .filter(t -> t.status() != Status.FILLED && t.status() != Status.EXPIRED)
            .map(t -> t.order.productId).distinct().sorted().toList();
        if (products.isEmpty()) {
            polling = false;
            nextPollAt = System.currentTimeMillis() + dev.bazaarscout.hud.logic.PollCadence.IDLE_MS;
            return;
        }
        boolean sameProducts = products.equals(lastPolledProducts);
        boolean fullDue = System.currentTimeMillis() - lastFullFetchAt >= FULL_FETCH_MAX_MS;
        long known = sameProducts && !fullDue ? lastObservedAt : 0;
        boolean viaSite = System.currentTimeMillis() < siteFallbackUntil;
        if (!viaSite) known = sameProducts ? lastObservedAt : 0;
        String source = viaSite ? HudConfig.get().apiBase : "Hypixel";
        java.util.concurrent.CompletableFuture<MarketClient.Poll> fetch = viaSite ? MarketClient.fetchMarket(products, known) : MarketClient.fetchHypixel(products, known);
        fetch.whenComplete((poll, error) -> Minecraft.getInstance().execute(() -> {
            polling = false;
            long now = System.currentTimeMillis();
            if (poll == null) {
                pollFailures++;
                if (!viaSite) {
                    hypixelFailures++;
                    if (hypixelFailures >= HYPIXEL_FAILS_BEFORE_SITE) {
                        siteFallbackUntil = now + SITE_FALLBACK_MS;
                        hypixelFailures = 0;
                        nextPollAt = now;
                        lastPollInfo = "Minos poll: Hypixel failed repeatedly, using the site for a while: " + (error == null ? "unknown" : error.getMessage());
                        return;
                    }
                }
                nextPollAt = now + Math.min(POLL_MAX_BACKOFF_MS, POLL_INTERVAL_MS << Math.min(pollFailures - 1, 4));
                lastPollInfo = "Minos poll failed via " + source + " (" + pollFailures + "x): " + (error == null ? "unknown" : error.getMessage());
                return;
            }
            pollFailures = 0;
            if (!viaSite) hypixelFailures = 0;
            if (!poll.unchanged()) lastFullFetchAt = now;
            if (poll.unchanged()) {
                lastPollInfo = "Minos poll: snapshot unchanged (" + products.size() + " products) from " + source;
                nextPollAt = now + Math.min(POLL_SAME_SNAPSHOT_MS, cadenceMs(now));
                return;
            }
            lastPollInfo = "Minos poll: " + poll.markets().size() + "/" + products.size() + " products from " + source
                + (poll.consistent() ? "" : " (mixed snapshots)");
            boolean sameSnapshot = poll.observedAt() > 0 && poll.observedAt() == lastObservedAt && sameProducts;
            lastObservedAt = Math.max(poll.observedAt(), sameProducts ? lastObservedAt : 0);
            lastPolledProducts = products;
            applyMarket(poll.markets());
            nextPollAt = now + (sameSnapshot ? Math.min(POLL_SAME_SNAPSHOT_MS, cadenceMs(now)) : cadenceMs(now));
        }));
    }

    private static final int HYPIXEL_FAILS_BEFORE_SITE = 3;
    private static final long SITE_FALLBACK_MS = 10 * 60_000L;
    private static int hypixelFailures;
    private static long siteFallbackUntil;
    private static long lastOrderChangeMs;
    private static boolean wasFocused = true, wasBazaarOpen;

    private static long cadenceMs(long now) {
        long since = lastOrderChangeMs == 0 ? Long.MAX_VALUE : now - lastOrderChangeMs;
        List<Result> results = orders.values().stream().map(t -> t.result).filter(java.util.Objects::nonNull).toList();
        return dev.bazaarscout.hud.logic.PollCadence.intervalMs(Minecraft.getInstance().isWindowActive(), bazaarOpenNow(), since, results);
    }

    private static boolean bazaarOpenNow() {
        return Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen && inBazaar(screen);
    }

    private static void pollTriggers() {
        boolean focused = Minecraft.getInstance().isWindowActive();
        boolean bazaar = bazaarOpenNow();
        if ((focused && !wasFocused) || (bazaar && !wasBazaarOpen)) {
            if (pollFailures == 0) nextPollAt = Math.min(nextPollAt, System.currentTimeMillis());
        }
        wasFocused = focused;
        wasBazaarOpen = bazaar;
    }

    private static Own own(TrackedOrder t) {
        double cost = t.order.side == Side.SELL ? earnings.costBasis(t.order.item) : Double.NaN;
        return new Own(t.order.side, t.order.price, t.remaining, cost);
    }

    private static void countOrderTime() {
        long now = System.currentTimeMillis();
        if (lastOrderTimeMs > 0) {
            int open = 0;
            for (TrackedOrder t : orders.values()) if (t.remaining > 0 && !t.order.expired) open++;
            earnings.addOrderTime(open, Math.min(now - lastOrderTimeMs, MAX_OFFLINE_GAP_MS), now);
            if (open > 0) earningsDirty = true;
        }
        lastOrderTimeMs = now;
    }

    private static final long MAX_OFFLINE_GAP_MS = 24 * 3_600_000L;

    private static void countOnlineTime() {
        long now = System.currentTimeMillis();
        long gap = now - lastOnlineMs;
        if (lastOnlineMs > 0 && gap > 0 && gap <= MAX_ONLINE_GAP_MS) {
            earnings.addOnlineTime(gap, now);
            onlineDirty = true;
        }
        lastOnlineMs = now;
    }

    private static final long MAX_ONLINE_GAP_MS = 30_000L;
    private static boolean onlineLoaded;
    private static boolean onlineDirty;

    private static Path onlineFile(String account) {
        return FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-online-" + account + ".json");
    }

    private static void loadOnlineTime(String account) {
        onlineLoaded = false;
        onlineDirty = false;
        List<double[]> saved = null;
        try {
            Path file = onlineFile(account);
            if (Files.exists(file)) saved = GSON.fromJson(Files.readString(file), new TypeToken<List<double[]>>() {}.getType());
            onlineLoaded = true;
        } catch (Exception e) {
            lastScanInfo = "Minos could not read saved online time: " + e.getMessage();
        }
        earnings.restoreOnlineTime(saved);
    }

    private static void applyMarket(Map<String, Market> markets) {
        HudConfig cfg = HudConfig.get();
        OrderAnalysis.Params params = new OrderAnalysis.Params(
            OrderAnalysis.Params.DEFAULT.tax(), OrderAnalysis.Params.DEFAULT.tick(), cfg.riskK, cfg.opportunityPerHour,
            cfg.relistMinutes / 60.0, OrderAnalysis.Params.DEFAULT.defaultSigma(), OrderAnalysis.Params.DEFAULT.bookDepth(),
            Double.NaN, cfg.minSavedMinutes / 60.0);
        long now = System.currentTimeMillis();
        params = params.withSlotValue(earnings.slotValuePerHour(now));

        Map<String, List<TrackedOrder>> books = new HashMap<>();
        for (TrackedOrder t : orders.values()) books.computeIfAbsent(t.order.side + ":" + t.order.productId, k -> new ArrayList<>()).add(t);

        for (List<TrackedOrder> group : books.values()) {
            List<Own> own = group.stream().map(BazaarHudClient::own).toList();
            for (TrackedOrder t : group) {
                Market market = markets.get(t.order.productId);
                if (market == null && t.status() != Status.FILLED && t.status() != Status.EXPIRED) continue;
                Status before = t.status();
                Advice adviceBefore = t.advice();
                Result result = OrderAnalysis.analyze(own(t), own, market,
                    t.tracker, t.order.expired, now, params);
                t.result = result;
                if (result.status() != before || result.advice() != adviceBefore) lastOrderChangeMs = now;
                if (!firstMarketPass && needsAction(t) && (t.status() != before || t.advice() != adviceBefore)) showToast(t);
            }
        }
        firstMarketPass = false;
        changed();
    }

    private static void renderHud(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (!visible || mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() instanceof BazaarScoutScreen) return;
        if (orders.isEmpty() || !onSkyBlockNow || !HudConfig.get().overlay || mc.gui.screen() != null) return;
        OrdersSidePanel.renderHud(graphics);
    }

    private static String unknownInfo() {
        List<String> bad = orders.values().stream()
            .filter(t -> dev.bazaarscout.hud.logic.ProductIds.isUnknown(t.order.productId))
            .map(t -> "\"" + t.order.item + "\" -> " + t.order.productId).distinct().sorted().toList();
        return bad.isEmpty() ? "" : "\nUnknown items (no Bazaar product): " + String.join(", ", bad);
    }

    static String actionLabel(Status status, Advice advice, boolean claimable) {
        if (claimable) return "Claim";
        if (status == Status.EXPIRED) return "Expired";
        return switch (advice) {
            case RELIST -> status == Status.TIED ? "Bump" : "Relist";
            case CANCEL -> "Cancel";
            case HOLD -> "Hold";
            default -> status == Status.TIED ? "Tied" : "";
        };
    }

    static long estimatedRemaining(TrackedOrder t) {
        if (t.remaining <= 0 || t.result == null || t.result.remaining() <= 0) return t.remaining;
        return Math.min(t.remaining, t.result.remaining());
    }

    static String detail(TrackedOrder t) {
        Result r = t.result;
        Status s = t.status();
        if (r == null || s == Status.FILLED || s == Status.EXPIRED || s == Status.UNKNOWN) return "";
        if (estimatedRemaining(t) < t.remaining) {
            String est = "~" + OrderAnalysis.compact(estimatedRemaining(t)) + " left (est.)";
            String rest = detailCore(r);
            return rest.isEmpty() ? est : est + " · " + rest;
        }
        return detailCore(r);
    }

    private static String detailCore(Result r) {
        String ahead = r.ahead() > 0 ? OrderAnalysis.compact(r.ahead()) + " units ahead" : "";
        String eta = Double.isInfinite(r.holdHours()) || r.holdHours() <= 0 ? "" : "~" + OrderAnalysis.hours(r.holdHours());
        return ahead.isEmpty() || eta.isEmpty() ? ahead + eta : ahead + " · " + eta;
    }

    private static final long SPOTLIGHT_MS = 1_000L;
    private static String spotlightKey;
    private static long spotlightAt;

    static void spotlight(String orderKey) {
        spotlightKey = orderKey;
        spotlightAt = System.currentTimeMillis();
    }

    private static void renderSpotlight(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
        if (spotlightKey == null) return;
        long age = System.currentTimeMillis() - spotlightAt;
        if (age >= SPOTLIGHT_MS) { spotlightKey = null; return; }
        if (screen != slotKeysScreen) return;
        Integer target = null;
        for (Map.Entry<Integer, String> e : slotKeys.entrySet()) if (e.getValue().equals(spotlightKey)) target = e.getKey();
        if (target == null) return;
        float fade = Math.min(1F, (SPOTLIGHT_MS - age) / (SPOTLIGHT_MS * 0.25F));
        int dim = Math.round(0xB0 * fade) << 24;
        int edge = (Math.round(0xFF * fade) << 24) | 0xFFFFFF;
        List<Slot> slots = screen.getMenu().slots;
        AbstractContainerScreenAccessor position = (AbstractContainerScreenAccessor) screen;
        int left = position.bazaarhud$getLeftPos(), top = position.bazaarhud$getTopPos();
        for (int i = 0; i < slots.size(); i++) {
            if (i == target) continue;
            Slot s = slots.get(i);
            graphics.fill(left + s.x - 1, top + s.y - 1, left + s.x + 17, top + s.y + 17, dim);
        }
        if (target >= slots.size()) return;
        Slot s = slots.get(target);
        int x = left + s.x - 1, y = top + s.y - 1;
        graphics.fill(x, y, x + 18, y + 1, edge);
        graphics.fill(x, y + 17, x + 18, y + 18, edge);
        graphics.fill(x, y, x + 1, y + 18, edge);
        graphics.fill(x + 17, y, x + 18, y + 18, edge);
    }

    private static void renderSlotOverlays(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
        if (!HudConfig.get().active() || orders.isEmpty() || screen != slotKeysScreen || slotKeys.isEmpty()) return;
        List<Slot> slots = screen.getMenu().slots;
        AbstractContainerScreenAccessor position = (AbstractContainerScreenAccessor) screen;
        int left = position.bazaarhud$getLeftPos();
        int top = position.bazaarhud$getTopPos();
        for (Map.Entry<Integer, String> entry : slotKeys.entrySet()) {
            if (entry.getKey() >= slots.size()) continue;
            TrackedOrder t = orders.get(entry.getValue());
            if (t == null) continue;
            int color;
            if (t.advice() == Advice.RELIST || t.advice() == Advice.CANCEL) color = 0xFFFF4040;
            else if (t.status() == Status.FILLED) color = 0xFF2EE66B;
            else continue;
            Slot slot = slots.get(entry.getKey());
            int x = left + slot.x;
            int y = top + slot.y;
            graphics.fill(x, y, x + 16, y + 16, (color & 0x00FFFFFF) | 0x80000000);
            graphics.fill(x, y, x + 16, y + 1, color);
            graphics.fill(x, y + 15, x + 16, y + 16, color);
            graphics.fill(x, y, x + 1, y + 16, color);
            graphics.fill(x + 15, y, x + 16, y + 16, color);
        }
    }

    private static void showToast(TrackedOrder t) {
        HudConfig cfg = HudConfig.get();
        if (!cfg.active() || !cfg.toasts) return;
        long now = System.currentTimeMillis();
        boolean urgent = t.status() == Status.FILLED || t.status() == Status.EXPIRED;
        if (!urgent && now - t.lastToastMs < TOAST_COOLDOWN_MS) return;
        t.lastToastMs = now;
        String dedupeKey = t.order.key;
        Alert alert = new Alert(dedupeKey, t.order.icon.copy(), t.order.item, actionLabel(t.status(), t.advice(), claimable(t)), toastDetail(t));
        if (activeToast != null && activeToast.dedupeKey().equals(dedupeKey)) {
            activeToast.replace(alert.icon, alert.item, alert.label, alert.detail);
            return;
        }
        toastQueue.removeIf(queued -> queued.dedupeKey.equals(dedupeKey));
        toastQueue.addLast(alert);
        if (cfg.sound) {
            Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_PLING, 1.0F));
        }
        showNextToast();
    }

    static void showDipToast(String productId, ItemStack icon, String item, String detail) {
        HudConfig cfg = HudConfig.get();
        if (!cfg.active() || !cfg.toasts) return;
        String dedupeKey = "dip:" + productId;
        Alert alert = new Alert(dedupeKey, icon, item, "Dip", detail);
        if (activeToast != null && activeToast.dedupeKey().equals(dedupeKey)) {
            activeToast.replace(alert.icon, alert.item, alert.label, alert.detail);
            return;
        }
        toastQueue.removeIf(queued -> queued.dedupeKey.equals(dedupeKey));
        toastQueue.addLast(alert);
        if (cfg.sound) {
            Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME, 1.5F));
        }
        showNextToast();
    }

    private static void showNextToast() {
        if (activeToast != null || toastQueue.isEmpty()) return;
        Alert alert = toastQueue.removeFirst();
        activeToast = new BazaarAlertToast(alert.dedupeKey, alert.icon, alert.item, alert.label, alert.detail, () -> {
            activeToast = null;
            showNextToast();
        });
        Minecraft.getInstance().gui.toastManager().addToast(activeToast);
    }

    private record Alert(String dedupeKey, ItemStack icon, String item, String label, String detail) {}

    static String unitCount(long amount) {
        String c = OrderAnalysis.compact(amount);
        return amount >= 1000 ? c : c + "x";
    }

    private static String toastDetail(TrackedOrder t) {
        long filled = t.order.amount - Math.max(0, t.remaining);
        String units = unitCount(filled);
        if (claimable(t)) {
            if (t.order.side == Side.BUY) return units + " Filled";
            double coins = t.order.price * filled * (1 - OrderAnalysis.Params.DEFAULT.tax());
            return units + " Sold · Claim " + OrderAnalysis.compact(coins);
        }
        if (t.result != null && t.result.ahead() > 0) return OrderAnalysis.compact(t.result.ahead()) + " units ahead";
        return t.result == null ? "" : t.result.reason();
    }

    private record SavedOrder(String key, String item, String productId, Side side, double price, long amount,
                              boolean expired, long remaining, Tracker.State tracker, Long claimed) {}

    private record SavedEarnings(long savedAt, Earnings earnings) {}

    private static long savedAt;

    private static Path earningsFile(String account) {
        return FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-earnings-" + account + ".json");
    }

    private static int loadedHistoryRows;

    private static int rawHistoryRows(String json) {
        try {
            com.google.gson.JsonObject e = com.google.gson.JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("earnings");
            int rows = 0;
            for (String key : new String[] {"saleHistory", "tradeHistory"}) {
                if (e != null && e.has(key) && e.get(key).isJsonArray()) rows += e.getAsJsonArray(key).size();
            }
            return rows;
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    private static void loadEarnings(String account) {
        savedAt = 0;
        loadedHistoryRows = 0;
        try {
            Path file = earningsFile(account);
            if (!Files.exists(file)) return;
            String json = Files.readString(file);
            loadedHistoryRows = rawHistoryRows(json);
            SavedEarnings saved = GSON.fromJson(json, SavedEarnings.class);
            if (saved == null || saved.earnings() == null) return;
            earnings = saved.earnings();
            savedAt = saved.savedAt();
            Files.copy(file, file.resolveSibling(file.getFileName() + ".prev"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            lastScanInfo = "Minos could not read saved earnings: " + e.getMessage();
        }
    }

    static boolean onSkyBlockNow() { return onSkyBlockNow; }

    static Earnings earnings() {
        return earnings;
    }

    static String productIdOf(String item) {
        String id = listedId(item);
        return id != null ? id : guessProductId(item);
    }

    static String earningsInfo() {
        long now = System.currentTimeMillis();
        double value = earnings.slotValuePerHour(now);
        return String.format(Locale.ROOT, "Minos earnings (24h): %d sales, %.1f slot-hours, %s",
            earnings.salesInWindow(), earnings.orderHoursInWindow(),
            Double.isNaN(value) ? "not enough data yet (using the fixed rate)" : OrderAnalysis.compact(value) + " coins per slot-hour")
            + String.format(Locale.ROOT, "\nUntracked sales (no matching buy or craft): %s coins, %s units",
                OrderAnalysis.compact(earnings.untrackedCoins()), OrderAnalysis.compact(earnings.untrackedUnits()));
    }

    private static Path ordersFile(String account) {
        return FabricLoader.getInstance().getConfigDir().resolve("bazaarhud-orders-" + account + ".json");
    }

    static boolean dataIsCurrentAccounts() {
        java.util.UUID id = Minecraft.getInstance().getUser().getProfileId();
        return id != null && id.toString().equals(loadedFor);
    }

    private static void ensureLoaded() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        java.util.UUID uuid = mc.player.getUUID();
        if (uuid.equals(loadedUuid)) return;
        loadedUuid = uuid;
        String account = uuid.toString();
        if (account.equals(loadedFor)) return;
        saveIfDirty(true);
        loadedFor = account;
        OrdersShareClient.accountChanged();
        LeaderboardClient.accountChanged();
        lastOrdersJson = null;
        orders.clear();
        version++;
        slotKeys.clear();
        firstMarketPass = true;
        earnings = new Earnings();
        lastOrderTimeMs = 0;
        lastOnlineMs = 0;
        loadEarnings(account);
        loadOnlineTime(account);
        loadIcons();
        try {
            Path file = ordersFile(account);
            if (!Files.exists(file)) return;
            List<SavedOrder> saved = GSON.fromJson(Files.readString(file), new TypeToken<List<SavedOrder>>() {}.getType());
            if (saved == null) return;
            for (SavedOrder o : saved) {
                BazaarOrder order = new BazaarOrder(o.item(), shardProductId(o.productId()), o.side(), o.price(), o.amount(), -1, o.expired(), iconFor(o.item(), o.productId()), o.key());
                TrackedOrder restored = new TrackedOrder(order, o.remaining(), Tracker.of(o.tracker()));
                if (o.claimed() != null) restored.claimed = o.claimed();
                orders.put(o.key(), restored);
            }
            if (savedAt > 0) {
                int open = (int) orders.values().stream().filter(t -> t.remaining > 0 && !t.order.expired).count();
                long now = System.currentTimeMillis();
                earnings.addOrderTime(open, Math.min(now - savedAt, MAX_OFFLINE_GAP_MS), now);
            }
        } catch (Exception e) {
            lastScanInfo = "Minos could not read saved orders: " + e.getMessage();
        }
    }

    private static void saveIfDirty(boolean force) {
        if (captureDirty) saveCapturedIcons();
        if (loadedFor == null || !(dirty || earningsDirty || onlineDirty)) return;
        long now = System.currentTimeMillis();
        if (!force && now - lastSaveMs < SAVE_INTERVAL_MS) return;
        lastSaveMs = now;
        if (onlineDirty && onlineLoaded) {
            Path onlinePath = onlineFile(loadedFor);
            List<double[]> online = earnings.onlineTime();
            writeAsync(() -> writeFile(onlinePath, GSON.toJson(online)));
        }
        onlineDirty = false;
        if (!(dirty || earningsDirty)) return;
        dirty = false;
        earningsDirty = false;
        List<SavedOrder> saved = new ArrayList<>();
        for (TrackedOrder t : orders.values()) {
            saved.add(new SavedOrder(t.order.key, t.order.item, t.order.productId, t.order.side, t.order.price, t.order.amount,
                t.order.expired, t.remaining, t.tracker.state(), t.claimed));
        }
        String ordersJson = GSON.toJson(saved);
        String ordersOut = ordersJson.equals(lastOrdersJson) ? null : ordersJson;
        lastOrdersJson = ordersJson;
        Earnings earningsCopy = earnings.snapshot();
        boolean earningsSafe = earningsCopy.historyRows() >= loadedHistoryRows;
        if (!earningsSafe) lastScanInfo = "Minos kept your saved earnings: history shrank from " + loadedHistoryRows + " to " + earningsCopy.historyRows() + " rows";
        Path ordersPath = ordersFile(loadedFor);
        Path earningsPath = earningsFile(loadedFor);
        String iconsJson = iconsToSave();
        writeAsync(() -> {
            if (ordersOut != null) writeFile(ordersPath, ordersOut);
            if (earningsSafe) writeFile(earningsPath, GSON.toJson(new SavedEarnings(now, earningsCopy)));
            if (iconsJson != null) writeFile(iconsFile(), iconsJson);
        });
    }

    private static boolean earningsDirty;

    static void writeAsync(Runnable task) {
        if (IO.isShutdown()) {
            task.run();
            return;
        }
        try {
            IO.execute(task);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            task.run();
        }
    }

    static void writeFile(Path file, String content) {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, content);
            try {
                Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ignored) {
        }
    }

    record BazaarOrder(String item, String productId, Side side, double price, long amount, long filled, boolean expired, ItemStack icon, String key) {
        String baseKey() { return side + ":" + item + ":" + price + ":" + amount; }
        BazaarOrder withKey(String k) { return new BazaarOrder(item, productId, side, price, amount, filled, expired, icon, k); }
        BazaarOrder withProduct(String id) { return new BazaarOrder(item, id, side, price, amount, filled, expired, icon, key); }
        BazaarOrder withIcon(ItemStack i) { return new BazaarOrder(item, productId, side, price, amount, filled, expired, i, key); }
    }

    record OrderListEntry(String item, Side side, long amount, long remaining, double price, Status status, Advice advice,
                          long unitsAhead, String reason, ItemStack icon, String detail, String key, boolean unknownItem) {
        String label() {
            return unknownItem ? UNKNOWN_LABEL : actionLabel(status, advice, claimable());
        }

        boolean claimable() {
            return OrderAnalysis.claimable(status, remaining, amount);
        }

        long filledUnits() {
            return amount - Math.max(0, remaining);
        }
    }

    static final String UNKNOWN_LABEL = "Unknown";
    static final String UNKNOWN_HINT = "Unknown item: report it with /minos debug";

    record OrderOverview(int total, int healthy, int hold, int relist, int done) {}
}
