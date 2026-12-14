package dev.bazaarscout.hud;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

final class BazaarAlertToast implements Toast {
    private static final int WIDTH = 160;
    private static final int HEIGHT = 32;
    private static final Identifier CARD_TEX = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/toast_card.png");
    private static final Identifier NOTCH_CLAIM = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/toast_notch_claim.png");
    private static final Identifier NOTCH_RELIST = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/toast_notch_relist.png");
    private static final Identifier CARD_DIP = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/toast_card_dip.png");
    private static final Identifier NOTCH_DIP = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/toast_notch_dip.png");
    private static final int NOTCH_W = 28;
    private static final int NOTCH_H = 10;
    private static final float NOTCH_SCALE = 0.68F;
    private static final float DETAIL_SCALE = 0.8F;
    private static final long VISIBLE_MS = 7000L;
    private static final long DIP_VISIBLE_MS = 8000L;

    private final String dedupeKey;
    private final Runnable onFinished;
    private ItemStack icon;
    private String item;
    private String label;
    private String detail;
    private boolean finished;

    BazaarAlertToast(String dedupeKey, ItemStack icon, String item, String label, String detail, Runnable onFinished) {
        this.dedupeKey = dedupeKey;
        this.onFinished = onFinished;
        replace(icon, item, label, detail);
    }

    String dedupeKey() { return dedupeKey; }

    void replace(ItemStack icon, String item, String label, String detail) {
        this.icon = icon;
        this.item = item;
        this.label = label;
        this.detail = detail;
    }

    @Override
    public Visibility getWantedVisibility() { return finished ? Visibility.HIDE : Visibility.SHOW; }

    @Override
    public void update(ToastManager manager, long fullyVisibleForMs) {
        if (fullyVisibleForMs >= visibleMs()) finished = true;
    }

    @Override
    public void onFinishedRendering() { onFinished.run(); }

    @Override
    public float yPos(int firstSlotIndex) { return firstSlotIndex * HEIGHT; }

    @Override
    public int width() { return WIDTH; }

    @Override
    public int height() { return HEIGHT; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long fullyVisibleForMs) {
        boolean dip = label.equals("Dip");
        graphics.blit(RenderPipelines.GUI_TEXTURED, dip ? CARD_DIP : CARD_TEX, 0, 0, 0.0F, 0.0F, WIDTH, HEIGHT, WIDTH * 4, HEIGHT * 4, WIDTH * 4, HEIGHT * 4);

        boolean claim = label.equals("Claim");
        int notchX = WIDTH - 1 - NOTCH_W;
        graphics.blit(RenderPipelines.GUI_TEXTURED, dip ? NOTCH_DIP : claim ? NOTCH_CLAIM : NOTCH_RELIST, notchX, 1, 0.0F, 0.0F,
            NOTCH_W, NOTCH_H, NOTCH_W * 4, NOTCH_H * 4, NOTCH_W * 4, NOTCH_H * 4);
        textScaled(graphics, font, label, notchX + (NOTCH_W - scaledWidth(font, label, NOTCH_SCALE)) / 2 + 1, 3,
            dip ? 0xFFFFE7A8 : claim ? 0xFFC8FFD9 : 0xFFFFD6D6, NOTCH_SCALE);

        graphics.fakeItem(icon, 8, 7);
        graphics.text(font, Component.literal(truncate(font, item, notchX - 4 - 30)), 30, 7, 0xFFE8ECF2, false);
        textScaled(graphics, font, truncate(font, detail, (int) ((WIDTH - 8 - 30) / DETAIL_SCALE)), 30, 19, 0xFF8F98AA, DETAIL_SCALE);

        float remaining = Math.max(0.0F, 1.0F - (float) fullyVisibleForMs / visibleMs());
        int left = 5, right = WIDTH - 5;
        graphics.fill(left, HEIGHT - 3, right, HEIGHT - 2, 0x22FFFFFF);
        graphics.fill(left, HEIGHT - 3, left + (int) ((right - left) * remaining), HEIGHT - 2, 0xEEFFFFFF);
    }

    private long visibleMs() { return label.equals("Dip") ? DIP_VISIBLE_MS : VISIBLE_MS; }

    private static String truncate(Font font, String value, int maxWidth) {
        if (font.width(value) <= maxWidth) return value;
        String cut = value;
        while (!cut.isEmpty() && font.width(cut + "…") > maxWidth) cut = cut.substring(0, cut.length() - 1);
        return cut + "…";
    }

    private static void textScaled(GuiGraphicsExtractor graphics, Font font, String value, int x, int y, int color, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale);
        graphics.text(font, value, 0, 0, color, false);
        graphics.pose().popMatrix();
    }

    private static int scaledWidth(Font font, String value, float scale) {
        return Math.round(font.width(value) * scale);
    }
}
