package dev.bazaarscout.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class LinkConfirmScreen extends Screen {
    private static final int W = 200;
    private static final int PAD = 14;
    private static final int BUTTON_H = 18;
    private static final int GAP = 6;
    private static final int BUTTON_W = (W - 2 * PAD - GAP) / 2;
    private static final long IGNORE_CLICKS_MS = 400L;

    private static final int PANEL = 0xF5182127;
    private static final int CARD = 0xFF232C38;
    private static final int CARD_HOVER = 0xFF303B4A;
    private static final int BORDER = 0xFF4A5566;
    private static final int TEXT = 0xFFF1F4F9;
    private static final int TEXT_HOVER = 0xFFD5DBE5;
    private static final int MUTED = 0xFFB6C0D1;
    private static final int DARK = 0xFF182127;
    private static final int GOLD = 0xFFFFD479;

    private final Screen parent;
    private final String account;
    private final String replaces;
    private final long openedAt = System.currentTimeMillis();

    LinkConfirmScreen(Screen parent, String account, String replaces) {
        super(Component.literal("Link to this account?"));
        this.parent = parent;
        this.account = account;
        this.replaces = replaces;
    }

    private int panelHeight() { return replaces == null ? 118 : 130; }
    private int left() { return (this.width - W) / 2; }
    private int top() { return (this.height - panelHeight()) / 2; }
    private int buttonY() { return top() + panelHeight() - PAD - BUTTON_H; }
    private int cancelX() { return left() + PAD; }
    private int confirmX() { return cancelX() + BUTTON_W + GAP; }

    private boolean over(double mx, double my, int x) {
        return mx >= x && mx < x + BUTTON_W && my >= buttonY() && my < buttonY() + BUTTON_H;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, this.width, this.height, 0x66000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        int x = left() + PAD, y = top() + PAD, inner = W - 2 * PAD;
        BazaarScoutScreen.roundedBox(graphics, left(), top(), W, panelHeight(), BORDER, PANEL);
        text(graphics, "Link to this account?", x, y, TEXT, 1.0F);

        BazaarScoutScreen.roundedBox(graphics, x, y + 15, inner, 20, CARD, CARD);
        float scale = Math.min(0.9F, (inner - 14) / (float) Math.max(1, this.font.width(account)));
        text(graphics, account, x + 7, y + 25 - Math.round(4 * scale), TEXT, scale);

        int lineY = y + 43;
        if (replaces != null) {
            text(graphics, replaces + " is linked there now. You'll replace it.", x, lineY, GOLD, 0.72F);
            lineY += 12;
        }
        text(graphics, "Only confirm if this is your email. Linking", x, lineY, MUTED, 0.72F);
        text(graphics, "shares your orders and makes your profile public.", x, lineY + 9, MUTED, 0.72F);

        boolean cancel = over(mouseX, mouseY, cancelX()), confirm = over(mouseX, mouseY, confirmX());
        button(graphics, cancelX(), "Cancel", BORDER, cancel ? CARD_HOVER : CARD, TEXT);
        int fill = confirm ? TEXT_HOVER : TEXT;
        button(graphics, confirmX(), "Confirm", fill, fill, DARK);
    }

    private void button(GuiGraphicsExtractor graphics, int x, String label, int border, int fill, int color) {
        BazaarScoutScreen.roundedBox(graphics, x, buttonY(), BUTTON_W, BUTTON_H, border, fill);
        text(graphics, label, x + (BUTTON_W - Math.round(this.font.width(label) * 0.85F)) / 2, buttonY() + 6, color, 0.85F);
    }

    private void text(GuiGraphicsExtractor graphics, String value, int x, int y, int color, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale);
        graphics.text(this.font, value, 0, 0, color, false);
        graphics.pose().popMatrix();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0 || System.currentTimeMillis() - openedAt < IGNORE_CLICKS_MS) return true;
        if (over(event.x(), event.y(), confirmX())) {
            AuthClient.confirmLink();
            back();
        } else if (over(event.x(), event.y(), cancelX())) {
            onClose();
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent key) {
        if (key.isEscape()) onClose();
        return true;
    }

    @Override
    public void onClose() {
        AuthClient.cancelLink();
        back();
    }

    private void back() {
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
