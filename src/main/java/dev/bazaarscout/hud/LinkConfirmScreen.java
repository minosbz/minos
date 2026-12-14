package dev.bazaarscout.hud;

import dev.bazaarscout.hud.logic.LinkClick;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class LinkConfirmScreen extends Screen {
    private static final BazaarScoutScreen.Palette COLORS = BazaarScoutScreen.Palette.DARK;
    private static final int MAX_W = 240;
    private static final int PAD = 20;
    private static final int TITLE_H = 9;
    private static final int SECTION_GAP = 14;
    private static final int CARD_PAD = 9;
    private static final int NOTE_GAP = 6;
    private static final int BUTTON_H = 20;
    private static final int BUTTON_GAP = 8;
    private static final float TITLE = 1.05F;
    private static final float BODY = 0.85F;
    private static final float SMALL = 0.72F;
    private static final int SMALL_LINE = 11;
    private static final float EMAIL_MIN = 0.6F;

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

    private record Layout(int x, int y, int w, int h, float emailScale, List<FormattedCharSequence> email, int emailLine,
                          List<FormattedCharSequence> warning, List<FormattedCharSequence> note) {
        int left() { return x + PAD; }
        int inner() { return w - 2 * PAD; }
        int cardH() { return 2 * CARD_PAD + email.size() * emailLine; }
        int buttonY() { return y + h - PAD - BUTTON_H; }
        int buttonW() { return (inner() - BUTTON_GAP) / 2; }
        int cancelX() { return left(); }
        int confirmX() { return left() + inner() - buttonW(); }

        boolean over(double mx, double my, int buttonX) {
            return mx >= buttonX && mx < buttonX + buttonW() && my >= buttonY() && my < buttonY() + BUTTON_H;
        }
    }

    private Layout layout() {
        int w = Math.min(MAX_W, this.width - 20);
        int inner = w - 2 * PAD;
        int emailW = inner - 2 * CARD_PAD;
        float emailScale = Math.max(EMAIL_MIN, Math.min(BODY, emailW / (float) Math.max(1, this.font.width(account))));
        List<FormattedCharSequence> email = this.font.split(Component.literal(account), (int) Math.ceil(emailW / emailScale));
        int emailLine = email.size() == 1 ? 8 : 9;
        List<FormattedCharSequence> warning = replaces == null ? List.of()
            : wrap(replaces + " is linked there now. You'll replace it.", inner);
        List<FormattedCharSequence> note = wrap("Only confirm if this is your email. Linking shares your orders and makes your profile public.", inner);
        int notesH = (warning.size() + note.size()) * SMALL_LINE + (warning.isEmpty() ? 0 : NOTE_GAP);
        int h = PAD + TITLE_H + SECTION_GAP + 2 * CARD_PAD + email.size() * emailLine + SECTION_GAP + notesH + SECTION_GAP + BUTTON_H + PAD;
        return new Layout((this.width - w) / 2, (this.height - h) / 2, w, h, emailScale, email, emailLine, warning, note);
    }

    private List<FormattedCharSequence> wrap(String value, int width) {
        return this.font.split(Component.literal(value), (int) (width / SMALL));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, this.width, this.height, BazaarScoutScreen.BACKDROP);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        Layout at = layout();
        BazaarScoutScreen.smallPanel(graphics, at.x(), at.y(), at.w(), at.h());
        int x = at.left(), y = at.y() + PAD;
        text(graphics, line("Link to this account?"), x, y, COLORS.text(), TITLE);
        y += TITLE_H + SECTION_GAP;

        BazaarScoutScreen.roundedBox(graphics, x, y, at.inner(), at.cardH(), COLORS.divider(), COLORS.panel());
        int emailY = y + CARD_PAD + Math.round((8 - 7 * at.emailScale()) / 2);
        for (FormattedCharSequence part : at.email()) {
            text(graphics, part, x + CARD_PAD, emailY, COLORS.text(), at.emailScale());
            emailY += at.emailLine();
        }
        y += at.cardH() + SECTION_GAP;

        for (FormattedCharSequence part : at.warning()) {
            text(graphics, part, x, y, BazaarScoutScreen.LINK_GOLD, SMALL);
            y += SMALL_LINE;
        }
        if (!at.warning().isEmpty()) y += NOTE_GAP;
        for (FormattedCharSequence part : at.note()) {
            text(graphics, part, x, y, COLORS.muted(), SMALL);
            y += SMALL_LINE;
        }

        boolean cancel = at.over(mouseX, mouseY, at.cancelX()), confirm = at.over(mouseX, mouseY, at.confirmX());
        button(graphics, at, at.cancelX(), "Cancel", COLORS.divider(), cancel ? COLORS.selected() : COLORS.card(), cancel ? COLORS.text() : COLORS.muted());
        button(graphics, at, at.confirmX(), "Confirm", confirm ? COLORS.text() : COLORS.border(), confirm ? COLORS.selected() : COLORS.card(), COLORS.text());
    }

    private void button(GuiGraphicsExtractor graphics, Layout at, int x, String label, int border, int fill, int color) {
        BazaarScoutScreen.roundedBox(graphics, x, at.buttonY(), at.buttonW(), BUTTON_H, border, fill);
        text(graphics, line(label), x + (at.buttonW() - Math.round(this.font.width(label) * BODY)) / 2, at.buttonY() + 7, color, BODY);
    }

    private static FormattedCharSequence line(String value) {
        return Component.literal(value).getVisualOrderText();
    }

    private void text(GuiGraphicsExtractor graphics, FormattedCharSequence value, int x, int y, int color, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale);
        graphics.text(this.font, value, 0, 0, color, false);
        graphics.pose().popMatrix();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        Layout at = layout();
        switch (LinkClick.of(event.button(), System.currentTimeMillis() - openedAt,
            at.over(event.x(), event.y(), at.confirmX()), at.over(event.x(), event.y(), at.cancelX()))) {
            case CONFIRM -> {
                AuthClient.confirmLink();
                back();
            }
            case CANCEL -> onClose();
            case NOTHING -> {}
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
