package dev.bazaarscout.hud;

import dev.bazaarscout.hud.logic.OrderAnalysis.Side;
import dev.bazaarscout.hud.logic.PriceCheck;
import dev.bazaarscout.hud.mixin.AbstractContainerScreenAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.component.ItemLore;

final class PriceGuard {
    private static final int CONFIRM_SLOT = 13;
    private static final long REFRESH_MS = 20_000L, RETRY_MS = 10_000L, MAX_AGE_MS = 60_000L;
    private static final int RED = 0xFFD62424;
    private static final int MINOS = 0xE0E3E7;

    private static Map<String, PriceCheck.Quote> quotes = Map.of();
    private static long quotesAt, lastTryAt;
    private static boolean loading;

    private static Object titleScreen;
    private static Side side;
    private static boolean settingUp;

    private static Object stoppedScreen;
    private static Component why = Component.empty(), anyway = Component.empty();

    private PriceGuard() {}

    private static boolean on() {
        HudConfig cfg = HudConfig.get();
        return cfg.active() && cfg.priceGuard;
    }

    private static void readTitle(AbstractContainerScreen<?> screen) {
        if (screen == titleScreen) return;
        titleScreen = screen;
        String title = screen.getTitle().getString();
        side = PriceCheck.confirmSide(title);
        settingUp = PriceCheck.settingUp(title);
    }

    static void tick(Minecraft client) {
        if (!(client.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            stoppedScreen = null;
            return;
        }
        readTitle(screen);
        if (!settingUp && side == null || loading || !on()) return;
        long now = System.currentTimeMillis();
        if (now - quotesAt < REFRESH_MS || now - lastTryAt < RETRY_MS) return;
        lastTryAt = now;
        loading = true;
        MarketClient.fetchQuotes().whenComplete((loaded, error) -> client.execute(() -> {
            loading = false;
            if (loaded == null) return;
            quotes = loaded;
            quotesAt = System.currentTimeMillis();
        }));
    }

    static boolean click(AbstractContainerScreen<?> screen, double mouseX, double mouseY, boolean ctrl) {
        readTitle(screen);
        if (side == null || ctrl || !on() || !BazaarHudClient.onSkyBlockNow()) return false;
        Slot slot = confirmSlot(screen);
        if (slot == null || !over(screen, slot, mouseX, mouseY)) return false;
        if (System.currentTimeMillis() - quotesAt > MAX_AGE_MS) return false;

        List<String> lore = new ArrayList<>();
        for (Component line : slot.getItem().getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) lore.add(line.getString());
        PriceCheck.Order order = PriceCheck.parse(side, lore);
        if (order == null) return false;
        double instant = PriceCheck.mistyped(order, quotes.get(BazaarHudClient.productIdOf(order.item())));
        if (instant <= 0) return false;

        Minecraft client = Minecraft.getInstance();
        client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.0F, 1.0F));
        if (stoppedScreen != screen && client.player != null) {
            client.player.sendSystemMessage(minos("[Minos] ").append(Component.literal("Order stopped. No coins spent.").withStyle(ChatFormatting.RED)));
        }
        stoppedScreen = screen;
        why = Component.literal(PriceCheck.coins(order.price()) + " each? ").withStyle(ChatFormatting.RED)
            .append(Component.literal((side == Side.BUY ? "Buy it now for " : "Sell it now for ") + PriceCheck.coins(instant)).withStyle(ChatFormatting.WHITE));
        anyway = Component.literal("Ctrl-click to order").withStyle(ChatFormatting.GRAY);
        return true;
    }

    private static MutableComponent minos(String text) {
        return Component.literal(text).withStyle(style -> style.withColor(MINOS));
    }

    static void renderButton(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
        Slot slot = screen == stoppedScreen ? confirmSlot(screen) : null;
        if (slot == null) return;
        AbstractContainerScreenAccessor position = (AbstractContainerScreenAccessor) screen;
        int x = position.bazaarhud$getLeftPos() + slot.x, y = position.bazaarhud$getTopPos() + slot.y;
        graphics.fill(x, y, x + 16, y + 16, RED);
    }

    static void renderMessage(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
        if (screen != stoppedScreen) return;
        Font font = Minecraft.getInstance().font;
        int y = Math.max(1, ((AbstractContainerScreenAccessor) screen).bazaarhud$getTopPos() - 23);
        graphics.text(font, why, (graphics.guiWidth() - font.width(why)) / 2, y, 0xFFFFFFFF, true);
        graphics.text(font, anyway, (graphics.guiWidth() - font.width(anyway)) / 2, y + 10, 0xFFFFFFFF, true);
    }

    private static Slot confirmSlot(AbstractContainerScreen<?> screen) {
        List<Slot> slots = screen.getMenu().slots;
        return slots.size() - 36 > CONFIRM_SLOT && !slots.get(CONFIRM_SLOT).getItem().isEmpty() ? slots.get(CONFIRM_SLOT) : null;
    }

    private static boolean over(AbstractContainerScreen<?> screen, Slot slot, double mouseX, double mouseY) {
        AbstractContainerScreenAccessor position = (AbstractContainerScreenAccessor) screen;
        double x = mouseX - position.bazaarhud$getLeftPos() - slot.x, y = mouseY - position.bazaarhud$getTopPos() - slot.y;
        return x >= -1 && x < 17 && y >= -1 && y < 17;
    }
}
