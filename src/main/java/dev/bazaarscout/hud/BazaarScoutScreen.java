package dev.bazaarscout.hud;

import com.mojang.blaze3d.platform.InputConstants;
import dev.bazaarscout.hud.logic.OrderAnalysis;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class BazaarScoutScreen extends Screen {
   private static final Identifier DARK_PANEL = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/panel_shell.png");
   private static final Identifier LEGACY_PANEL = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/panel_legacy.png");
   private static final Identifier SIDEBAR_SELECTED = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/sidebar_selected.png");
   private static final Identifier SIDEBAR_SELECTED_LEGACY = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/sidebar_selected_legacy.png");
   private static final Identifier SIDEBAR_SELECTED_HOVER = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/sidebar_selected_hover.png");
   private static final Identifier SIDEBAR_HOVER = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/sidebar_hover.png");
   private static final Identifier SEARCH_FIELD = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/search_field.png");
   private static final Identifier SEARCH_BAR = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/search_bar.png");
   private static final Identifier SEARCH_BAR_FOCUS = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/search_bar_focus.png");
   private static final Identifier ALERT_BADGE = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/alert_badge.png");
   private static final Identifier TOGGLE_ON = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/toggle_on.png");
   private static final Identifier TOGGLE_OFF = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/toggle_off.png");
   private static final int TOGGLE_W = 22;
   private static final int TOGGLE_H = 12;
   private static final int KEY_W = 72;
   private static final Identifier CLAIM_BADGE = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/claim_badge.png");
   private static final Identifier HOLD_BADGE = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/hold_badge.png");
   static final int BACKDROP = 0x26000000;
   private static final int SIDEBAR_BUTTON_WIDTH = 78;
   private static final int SIDEBAR_BUTTON_HEIGHT = 20;
   private static final int CLOSE_BUTTON_SIZE = 14;
   private static final int SEARCH_W = 150;
   private static final int SEARCH_H = 13;
   private static final int ALERT_BADGE_WIDTH = 43;
   private static final int VISIBLE_ORDER_ROWS = 6;
   private final BazaarScoutScreen.LayoutStyle layoutStyle;
   private static final int SIDEBAR_TOP = 44;
   private static final Identifier LOGO_CUBE = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/logo_cube.png");
   private static final float LOGO_CORNER = 0.7375F;
   private static final int LOGO_SIZE = 14;
   private static final float LOGO_TEXT_SCALE = 1.4F;
   private BazaarScoutScreen.Page page = BazaarScoutScreen.Page.PROFILE;
   private String searchQuery = "";
   private boolean searchFocused;
   private int listScrollOffset;
   private String linkCode = "";
   private boolean codeFocused;
   private boolean bindingKey;

   BazaarScoutScreen() {
      this(BazaarScoutScreen.LayoutStyle.CONNECTED);
   }

   static BazaarScoutScreen onFlips() {
      BazaarScoutScreen screen = new BazaarScoutScreen();
      screen.page = BazaarScoutScreen.Page.FLIPS;
      return screen;
   }

   BazaarScoutScreen(BazaarScoutScreen.LayoutStyle layoutStyle) {
      super(Component.literal("Minos"));
      this.layoutStyle = layoutStyle;
      FlipsClient.screenOpened();
      LeaderboardClient.screenOpened();
      AuthClient.checkLink();
   }

   public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
      graphics.fill(0, 0, this.width, this.height, BACKDROP);
   }

   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
      super.extractRenderState(graphics, mouseX, mouseY, delta);
      BazaarScoutScreen.Layout layout = this.layout();
      BazaarScoutScreen.Palette colors = BazaarScoutScreen.Palette.DARK;
      if (this.layoutStyle == BazaarScoutScreen.LayoutStyle.CONNECTED) {
         roundedPanel(graphics, layout.x, layout.y, layout.width, layout.height);
         graphics.fill(layout.sidebarRight() - 1, layout.y + 12, layout.sidebarRight(), layout.y + layout.height - 12, colors.divider);
      } else {
         drawLegacyPanel(graphics, layout.x, layout.y, layout.width, layout.height);
         graphics.fill(layout.sidebarRight() - 1, layout.y + 12, layout.sidebarRight(), layout.y + layout.height - 12, colors.divider);
      }

      this.drawLogo(graphics, layout, colors);
      this.drawSidebarItem(graphics, layout, layout.y + SIDEBAR_TOP, "Profile", this.page == BazaarScoutScreen.Page.PROFILE, colors, mouseX, mouseY);
      this.drawSidebarItem(graphics, layout, layout.y + SIDEBAR_TOP + 26, "Orders", this.page == BazaarScoutScreen.Page.ORDERS, colors, mouseX, mouseY);
      this.drawSidebarItem(graphics, layout, layout.y + SIDEBAR_TOP + 52, "Flips", this.page == BazaarScoutScreen.Page.FLIPS, colors, mouseX, mouseY);
      this.drawSidebarItem(graphics, layout, layout.y + SIDEBAR_TOP + 78, "Leaderboard", this.page == BazaarScoutScreen.Page.LEADERBOARD, colors, mouseX, mouseY);
      if (AuthClient.notLinked()) {
         boolean hovered = onNotLinked(layout, mouseX, mouseY);
         this.textScaled(graphics, "Not linked", layout.x + (layout.sidebarWidth - 78) / 2 + 8, layout.y + layout.height - 43,
            hovered || this.page == BazaarScoutScreen.Page.LINK ? colors.text : LINK_GOLD, 0.72F);
      }
      this.drawSidebarItem(graphics, layout, layout.y + layout.height - 32, "Settings", this.page == BazaarScoutScreen.Page.SETTINGS, colors, mouseX, mouseY);
      int contentX = layout.sidebarRight() + 20;
      int contentY = layout.y + 24;
      this.textScaled(graphics, this.page.title, contentX, contentY, colors.text, 1.05F);
      if (this.page == BazaarScoutScreen.Page.ORDERS && !this.locked()) {
         this.drawOrderCount(graphics, contentX, contentY, colors);
      }

      if (this.page == BazaarScoutScreen.Page.ORDERS && !this.locked()) {
         this.drawSearchField(graphics, layout, contentX, contentY, colors);
      }

      this.drawCloseButton(graphics, layout, colors, mouseX, mouseY);
      if (this.locked()) {
         this.drawBetaNotice(graphics, contentX, contentY + 34, colors, mouseX, mouseY);
         return;
      }
      if (this.page == BazaarScoutScreen.Page.ORDERS) {
         if (HudConfig.get().enabled) {
            this.drawOrderList(graphics, layout, contentX, contentY + 30, colors, mouseX, mouseY);
         } else {
            this.text(graphics, "Minos is off. Turn it on in Settings.", contentX, contentY + 34, colors.muted);
         }
      }

      if (this.page == BazaarScoutScreen.Page.FLIPS) {
         FlipsClient.tick();
         this.drawCountBubble(graphics, "Flips", FlipsClient.flips().size(), contentX, contentY, colors);
         this.drawFlipsStatus(graphics, layout, contentY, colors);
         this.drawFlipList(graphics, layout, contentX, contentY + 30, colors, mouseX, mouseY);
      }

      if (this.page == BazaarScoutScreen.Page.SETTINGS) {
         graphics.enableScissor(layout.sidebarRight() + 1, settingsTop(layout), layout.x + layout.width, settingsBottom(layout));
         this.drawSettings(graphics, layout, colors);
         graphics.disableScissor();
         this.drawSettingsScrollbar(graphics, layout, colors);
      }

      if (this.page == BazaarScoutScreen.Page.LINK) {
         this.drawLink(graphics, layout, colors, mouseX, mouseY);
      }

      if (this.page == BazaarScoutScreen.Page.LEADERBOARD) {
         LeaderboardPage.render(graphics, this.font, profileArea(layout), colors.text, colors.muted, colors.divider, 0x24AABAD6, mouseX, mouseY);
      }

      if (this.page == BazaarScoutScreen.Page.PROFILE) {
         ProfilePage.render(graphics, this.font, profileArea(layout), colors.text, colors.muted, colors.divider, mouseX, mouseY);
      }
   }

   private static ProfilePage.Area profileArea(BazaarScoutScreen.Layout layout) {
      return new ProfilePage.Area(layout.sidebarRight() + 20, controlRight(layout), layout.y + 24, layout.y + layout.height);
   }

   private boolean locked() {
      return this.page != BazaarScoutScreen.Page.SETTINGS && this.page != BazaarScoutScreen.Page.LINK && !BetaClient.allowed();
   }

   private static final int SITE_W = 72;
   private int betaButtonY = -1;

   private void drawBetaNotice(GuiGraphicsExtractor graphics, int x, int y, BazaarScoutScreen.Palette colors, int mouseX, int mouseY) {
      BetaClient.menuOpen();
      String[] lines = BetaClient.notice();
      for (int i = 0; i < lines.length; i++) this.text(graphics, lines[i], x, y + i * 13, i == 0 ? colors.text : colors.muted);
      this.betaButtonY = y + lines.length * 13 + 6;
      this.drawButton(graphics, x, this.betaButtonY, SITE_W, "Open website", colors, mouseX, mouseY);
   }

   static final int LINK_GOLD = 0xFFFFD479;
   private static final int CODE_W = 130;
   private static final int BUTTON_H = 16;
   private static final int LINK_W = 44;

   private static boolean onNotLinked(BazaarScoutScreen.Layout layout, double mouseX, double mouseY) {
      int x = layout.x + (layout.sidebarWidth - 78) / 2;
      int y = layout.y + layout.height - 46;
      return mouseX >= x && mouseX <= x + 78 && mouseY >= y && mouseY < y + 12;
   }

   private static boolean inside(double mx, double my, int x, int y, int w) {
      return mx >= x && mx <= x + w && my >= y && my <= y + BUTTON_H;
   }

   private void drawLink(GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, BazaarScoutScreen.Palette colors, int mouseX, int mouseY) {
      int x = layout.sidebarRight() + 20;
      int y = layout.y + 48;
      if (AuthClient.isLinked()) {
         this.text(graphics, "Linked. You're all set.", x, y, colors.text);
         return;
      }
      this.text(graphics, "1. Get a code on the website, on your Profile page.", x, y, colors.text);
      this.drawButton(graphics, x, y + 13, 72, "Open website", colors, mouseX, mouseY);
      this.text(graphics, "2. Enter your code.", x, y + 42, colors.text);
      int fieldY = y + 55;
      roundedBox(graphics, x, fieldY, CODE_W, BUTTON_H, this.codeFocused ? colors.text : colors.border, colors.panel);
      boolean placeholder = this.linkCode.isEmpty() && !this.codeFocused;
      this.text(graphics, placeholder ? "ABC-123" : this.linkCode, x + 6, fieldY + 5, placeholder ? colors.muted : colors.text);
      if (this.codeFocused && (System.currentTimeMillis() / 500) % 2 == 0) {
         surface(graphics, x + 6 + this.scaledTextWidth(this.linkCode), fieldY + 3, 1, BUTTON_H - 6, colors.text);
      }
      this.drawButton(graphics, x + CODE_W + 6, fieldY, LINK_W, "Link", colors, mouseX, mouseY);
      this.textScaled(graphics, "Or type /minos link <code> in chat.", x, fieldY + 21, colors.muted, 0.72F);
      int lineY = fieldY + 34;
      String line = "";
      for (String word : AuthClient.linkMessage().split(" ")) {
         String next = line.isEmpty() ? word : line + " " + word;
         if (!line.isEmpty() && this.scaledTextWidth(next, 0.72F) > controlRight(layout) - x) {
            this.textScaled(graphics, line, x, lineY, LINK_GOLD, 0.72F);
            lineY += 9;
            next = word;
         }
         line = next;
      }
      this.textScaled(graphics, line, x, lineY, LINK_GOLD, 0.72F);
      int footY = layout.y + layout.height - 34;
      surface(graphics, x, footY - 7, controlRight(layout) - x, 1, colors.divider);
      this.textScaled(graphics, "We never see your Microsoft password.", x, footY, colors.muted, 0.72F);
      this.textScaled(graphics, "Linking turns on sharing and makes your profile public.", x, footY + 10, colors.muted, 0.72F);
   }

   private void drawButton(GuiGraphicsExtractor graphics, int x, int y, int w, String label, BazaarScoutScreen.Palette colors, int mouseX, int mouseY) {
      roundedBox(graphics, x, y, w, BUTTON_H, colors.border, inside(mouseX, mouseY, x, y, w) ? colors.selected : colors.card);
      this.textScaled(graphics, label, x + (w - this.scaledTextWidth(label, 0.72F)) / 2, y + 5, colors.text, 0.72F);
   }

   static void roundedBox(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int border, int fill) {
      int w = width * 4, h = height * 4, r = 16, edge = 4;
      graphics.pose().pushMatrix();
      graphics.pose().translate(x, y);
      graphics.pose().scale(0.25F);
      for (int row = 0; row < h; row++) {
         int outer = cornerInset(row, h, r);
         if (row < edge || row >= h - edge) {
            graphics.fill(outer, row, w - outer, row + 1, border);
            continue;
         }
         int inner = edge + cornerInset(row - edge, h - 2 * edge, r - edge);
         graphics.fill(outer, row, inner, row + 1, border);
         graphics.fill(inner, row, w - inner, row + 1, fill);
         graphics.fill(w - inner, row, w - outer, row + 1, border);
      }
      graphics.pose().popMatrix();
   }

   private static int cornerInset(int row, int height, int radius) {
      int fromEnd = Math.min(row, height - 1 - row);
      if (fromEnd >= radius) return 0;
      double dy = radius - fromEnd - 0.5;
      return (int) Math.round(radius - Math.sqrt(radius * radius - dy * dy));
   }

   private void clickLink(BazaarScoutScreen.Layout layout, double mouseX, double mouseY) {
      int x = layout.sidebarRight() + 20;
      int y = layout.y + 48;
      boolean form = !AuthClient.isLinked();
      this.setCodeFocused(form && inside(mouseX, mouseY, x, y + 55, CODE_W));
      if (!form) return;
      if (inside(mouseX, mouseY, x, y + 13, 72)) {
         net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(HudConfig.get().api("/")));
      } else if (inside(mouseX, mouseY, x + CODE_W + 6, y + 55, LINK_W)) {
         AuthClient.link(this.linkCode);
      }
   }

   private void setCodeFocused(boolean focused) {
      if (this.codeFocused == focused) return;
      this.codeFocused = focused;
      Minecraft.getInstance().onTextInputFocusChange(this, focused);
   }

   private void addToCode(String text) {
      String kept = (this.linkCode + text.replaceAll("[^A-Za-z0-9-]", "")).toUpperCase(Locale.ROOT);
      this.linkCode = kept.substring(0, Math.min(kept.length(), 12));
   }

   private enum SettingKind { SECTION, ENABLED, TOGGLE_KEY, TOASTS, DIPS, OVERLAY, SOUND, PRICE_GUARD, SHOW_CLAIMS, SHARE, SHARE_ORDERS, MIN_SAVED }

   private record SettingRow(SettingKind kind, String label, int y) {}

   private static final int[] MIN_SAVED_STEPS = {0, 5, 10, 15, 20, 30, 45, 60};

   private int settingsScroll;

   private static int settingsTop(BazaarScoutScreen.Layout layout) { return layout.y + 44; }
   private static int settingsBottom(BazaarScoutScreen.Layout layout) { return layout.y + layout.height - 8; }

   private int settingsMaxScroll(BazaarScoutScreen.Layout layout) {
      List<SettingRow> rows = this.settingRows(layout);
      int contentBottom = rows.get(rows.size() - 1).y() + 16 + this.settingsScroll;
      return Math.max(0, contentBottom - settingsBottom(layout));
   }

   private void drawSettingsScrollbar(GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, BazaarScoutScreen.Palette colors) {
      int max = this.settingsMaxScroll(layout);
      this.settingsScroll = Math.max(0, Math.min(max, this.settingsScroll));
      if (max == 0) return;
      int top = settingsTop(layout), trackH = settingsBottom(layout) - top;
      int thumbH = Math.max(12, trackH * trackH / (trackH + max));
      int thumbY = top + (trackH - thumbH) * this.settingsScroll / max;
      int x = layout.x + layout.width - 12;
      int faint = (colors.divider & 0x00FFFFFF) | 0x38000000;
      surface(graphics, x, top, 2, trackH, faint);
      surface(graphics, x, thumbY, 2, thumbH, colors.divider);
   }

   private List<SettingRow> settingRows(BazaarScoutScreen.Layout layout) {
      List<SettingRow> rows = new java.util.ArrayList<>();
      int y = layout.y + 50 - this.settingsScroll;
      rows.add(new SettingRow(SettingKind.ENABLED, "Enable Mod", y));
      y += 20;
      rows.add(new SettingRow(SettingKind.TOGGLE_KEY, "Toggle key", y));
      y += 26;
      rows.add(new SettingRow(SettingKind.SECTION, "Appearance", y));
      y += 12;
      rows.add(new SettingRow(SettingKind.SHOW_CLAIMS, "Show claim orders", y));
      y += 24;
      rows.add(new SettingRow(SettingKind.SECTION, "Alerts", y));
      y += 12;
      rows.add(new SettingRow(SettingKind.TOASTS, "Toasts", y));
      y += 20;
      rows.add(new SettingRow(SettingKind.DIPS, "Dip alerts", y));
      y += 20;
      rows.add(new SettingRow(SettingKind.OVERLAY, "Orders panel in game", y));
      y += 20;
      rows.add(new SettingRow(SettingKind.SOUND, "Sound", y));
      y += 20;
      rows.add(new SettingRow(SettingKind.PRICE_GUARD, "Stop mistyped prices", y));
      y += 24;
      rows.add(new SettingRow(SettingKind.SECTION, "Sharing", y));
      y += 12;
      rows.add(new SettingRow(SettingKind.SHARE, "Share stats to leaderboard", y));
      y += 20;
      rows.add(new SettingRow(SettingKind.SHARE_ORDERS, "Share orders online", y));
      y += 24;
      rows.add(new SettingRow(SettingKind.SECTION, "Relist advice", y));
      y += 12;
      rows.add(new SettingRow(SettingKind.MIN_SAVED, "Minimum time saved", y));
      return rows;
   }

   private static int controlRight(BazaarScoutScreen.Layout layout) {
      return layout.x + layout.width - 24;
   }

   private void drawSettings(GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, BazaarScoutScreen.Palette colors) {
      HudConfig cfg = HudConfig.get();
      int x = layout.sidebarRight() + 20;
      int right = controlRight(layout);
      List<SettingRow> rows = this.settingRows(layout);
      int faint = (colors.divider & 0x00FFFFFF) | 0x38000000;
      for (int i = 1; i < rows.size(); i++) {
         if (rows.get(i).kind() != SettingKind.SECTION) continue;
         int lineY = rows.get(i).y() - 5;
         surface(graphics, x, lineY, right - x, 1, faint);
      }
      for (SettingRow row : rows) {
         if (row.kind() == SettingKind.SECTION) {
            this.textScaled(graphics, row.label(), x, row.y(), colors.muted, 0.72F);
            continue;
         }
         boolean dimmed = row.kind() != SettingKind.ENABLED && row.kind() != SettingKind.TOGGLE_KEY && !cfg.enabled;
         this.text(graphics, row.label(), x, row.y() + 3, dimmed ? colors.muted : colors.text);
         switch (row.kind()) {
            case ENABLED -> this.drawToggle(graphics, right, row.y(), cfg.enabled, colors);
            case TOGGLE_KEY -> {
               String key = this.bindingKey ? "Press a key"
                  : BazaarHudClient.TOGGLE_KEY.isUnbound() ? "Not set"
                  : BazaarHudClient.TOGGLE_KEY.getTranslatedKeyMessage().getString();
               this.drawButton(graphics, right - KEY_W, row.y(), KEY_W, key, colors, -1, -1);
            }
            case TOASTS -> this.drawToggle(graphics, right, row.y(), cfg.toasts, colors);
            case DIPS -> this.drawToggle(graphics, right, row.y(), cfg.dipAlerts, colors);
            case OVERLAY -> this.drawToggle(graphics, right, row.y(), cfg.overlay, colors);
            case SOUND -> this.drawToggle(graphics, right, row.y(), cfg.sound, colors);
            case PRICE_GUARD -> this.drawToggle(graphics, right, row.y(), cfg.priceGuard, colors);
            case SHOW_CLAIMS -> this.drawToggle(graphics, right, row.y(), cfg.showClaims, colors);
            case SHARE -> this.drawToggle(graphics, right, row.y(), cfg.sharing().leaderboard, colors);
            case SHARE_ORDERS -> this.drawToggle(graphics, right, row.y(), cfg.sharing().orders, colors);
            case MIN_SAVED -> {
               this.drawStepButton(graphics, right - 56, row.y() + 1, "-", colors);
               String value = cfg.minSavedMinutes == 0 ? "Off" : cfg.minSavedMinutes + "m";
               this.text(graphics, value, right - 28 - this.scaledTextWidth(value) / 2, row.y() + 3, colors.text);
               this.drawStepButton(graphics, right - 11, row.y() + 1, "+", colors);
            }
            default -> {}
         }
      }
   }

   private void drawToggle(GuiGraphicsExtractor graphics, int right, int y, boolean on, BazaarScoutScreen.Palette colors) {
      graphics.blit(RenderPipelines.GUI_TEXTURED, on ? TOGGLE_ON : TOGGLE_OFF, right - TOGGLE_W, y + 1, 0.0F, 0.0F,
         TOGGLE_W, TOGGLE_H, 88, 48, 88, 48);
   }

   private void drawStepButton(GuiGraphicsExtractor graphics, int x, int y, String label, BazaarScoutScreen.Palette colors) {
      int edge = (colors.divider & 0x00FFFFFF) | 0x80000000;
      surface(graphics, x + 1, y, 9, 1, edge);
      surface(graphics, x + 1, y + 10, 9, 1, edge);
      surface(graphics, x, y + 1, 1, 9, edge);
      surface(graphics, x + 10, y + 1, 1, 9, edge);
      surface(graphics, x + 1, y + 1, 9, 9, 0x14FFFFFF);
      this.text(graphics, label, x + (11 - this.scaledTextWidth(label)) / 2 + 1, y + 2, colors.muted);
   }

   private boolean clickSettings(BazaarScoutScreen.Layout layout, double mouseX, double mouseY) {
      HudConfig cfg = HudConfig.get();
      int right = controlRight(layout);
      for (SettingRow row : this.settingRows(layout)) {
         if (mouseY < row.y() || mouseY > row.y() + 14) continue;
         if (mouseY < settingsTop(layout) || mouseY > settingsBottom(layout)) continue;
         boolean onToggle = mouseX >= right - TOGGLE_W && mouseX <= right;
         switch (row.kind()) {
            case ENABLED -> { if (onToggle) cfg.enabled = !cfg.enabled; else continue; }
            case TOGGLE_KEY -> { if (mouseX >= right - KEY_W && mouseX <= right) this.bindingKey = true; else continue; }
            case TOASTS -> { if (onToggle) cfg.toasts = !cfg.toasts; else continue; }
            case DIPS -> { if (onToggle) cfg.dipAlerts = !cfg.dipAlerts; else continue; }
            case OVERLAY -> { if (onToggle) cfg.overlay = !cfg.overlay; else continue; }
            case SOUND -> { if (onToggle) cfg.sound = !cfg.sound; else continue; }
            case PRICE_GUARD -> { if (onToggle) cfg.priceGuard = !cfg.priceGuard; else continue; }
            case SHOW_CLAIMS -> { if (onToggle) cfg.showClaims = !cfg.showClaims; else continue; }
            case SHARE -> {
               if (!onToggle) continue;
               var share = cfg.sharing();
               share.leaderboard = !share.leaderboard;
               share.leaderboardChangedAt = System.currentTimeMillis();
               LeaderboardClient.sharingChanged(share.leaderboard);
            }
            case SHARE_ORDERS -> {
               if (!onToggle) continue;
               var share = cfg.sharing();
               share.orders = !share.orders;
               OrdersShareClient.sharingChanged(share.orders);
            }
            case MIN_SAVED -> {
               int step = 0;
               if (mouseX >= right - 56 && mouseX <= right - 45) step = -1;
               else if (mouseX >= right - 11 && mouseX <= right) step = 1;
               else continue;
               int index = 0;
               for (int i = 0; i < MIN_SAVED_STEPS.length; i++) if (MIN_SAVED_STEPS[i] <= cfg.minSavedMinutes) index = i;
               index = Math.max(0, Math.min(MIN_SAVED_STEPS.length - 1, index + step));
               cfg.minSavedMinutes = MIN_SAVED_STEPS[index];
            }
            default -> { continue; }
         }
         cfg.save();
         return true;
      }
      return false;
   }

   private void drawOrderCount(GuiGraphicsExtractor graphics, int headingX, int headingY, BazaarScoutScreen.Palette colors) {
      this.drawCountBubble(graphics, "Orders", BazaarHudClient.orderOverview().total(), headingX, headingY, colors);
   }

   private void drawCountBubble(GuiGraphicsExtractor graphics, String heading, int total, int headingX, int headingY, BazaarScoutScreen.Palette colors) {
      String count = Integer.toString(total);
      int x = headingX + this.scaledTextWidth(heading, 1.05F) + 6;
      int y = headingY;
      int countW = this.scaledTextWidth(count, 0.68F);
      int w = CountPill.width(countW);
      CountPill.draw(graphics, x, y + 1, w);
      this.textScaled(graphics, count, x + (w - countW + 1) / 2, y + 1 + (CountPill.H - this.scaledTextHeight(0.68F)) / 2 + 1, colors.text, 0.68F);
   }

   private void drawLegacyOrderSummary(
      GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, int x, int y, BazaarScoutScreen.Palette colors, int mouseX, int mouseY
   ) {
      int width = layout.x + layout.width - 34 - x;
      BazaarHudClient.OrderOverview overview = BazaarHudClient.orderOverview();
      this.textScaled(graphics, overview.total() + " active", x, y + 12, colors.text, 1.0F);
      int barX = x + 64;
      int barY = y + 15;
      int barWidth = Math.max(1, width - 64);
      int total = Math.max(1, overview.total());
      int healthyWidth = Math.round((float)(barWidth * overview.healthy()) / total);
      int holdWidth = Math.round((float)(barWidth * overview.hold()) / total);
      int relistWidth = Math.max(0, barWidth - healthyWidth - holdWidth);
      drawRoundedBarSegment(graphics, barX, barY, barWidth, 7, true, true, 1717463933);
      drawRoundedBarSegment(graphics, barX, barY, healthyWidth, 7, true, healthyWidth == barWidth, -10107248);
      drawRoundedBarSegment(graphics, barX + healthyWidth, barY, holdWidth, 7, healthyWidth == 0, relistWidth == 0, -996991);
      drawRoundedBarSegment(graphics, barX + healthyWidth + holdWidth, barY, relistWidth, 7, healthyWidth + holdWidth == 0, true, -23175);
      if (mouseY >= barY && mouseY <= barY + 7) {
         if (mouseX >= barX && mouseX < barX + healthyWidth) {
            graphics.setTooltipForNextFrame(Component.literal(overview.healthy() + " Healthy"), mouseX, mouseY);
         } else if (mouseX >= barX + healthyWidth && mouseX < barX + healthyWidth + holdWidth) {
            graphics.setTooltipForNextFrame(Component.literal(overview.hold() + " Held"), mouseX, mouseY);
         } else if (mouseX >= barX + healthyWidth + holdWidth && mouseX <= barX + barWidth) {
            graphics.setTooltipForNextFrame(Component.literal(overview.relist() + " Relist"), mouseX, mouseY);
         }
      }
   }

   private void drawSearchField(GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, int contentX, int contentY, BazaarScoutScreen.Palette colors) {
      int x = searchX(layout);
      int y = contentY - 2;
      graphics.blit(RenderPipelines.GUI_TEXTURED, this.searchFocused ? SEARCH_BAR_FOCUS : SEARCH_BAR, x, y, 0.0F, 0.0F,
         SEARCH_W, SEARCH_H, SEARCH_W * 4, SEARCH_H * 4, SEARCH_W * 4, SEARCH_H * 4);
      int textX = x + 14;
      int textY = y + (SEARCH_H - this.scaledTextHeight(0.72F)) / 2 + 1;
      String visible = this.searchQuery.isEmpty() && !this.searchFocused ? "Search" : this.searchQuery;
      this.textScaled(graphics, visible, textX, textY, this.searchQuery.isEmpty() ? colors.muted : colors.text, 0.72F);
      if (this.searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) {
         surface(graphics, textX + this.scaledTextWidth(this.searchQuery, 0.72F), y + 3, 1, SEARCH_H - 6, colors.text);
      }
   }

   private void drawOrderList(
      GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, int x, int y, BazaarScoutScreen.Palette colors, int mouseX, int mouseY
   ) {
      int listX = x;
      int listRight = layout.x + layout.width - 20;
      int scrollbarX = listRight + 8;
      int sideX = x + 128;
      int priceX = sideX + 39;
      int quantityX = priceX + 42;
      this.text(graphics, "Item", x, y, colors.muted);
      this.text(graphics, "Side", sideX, y, colors.muted);
      this.text(graphics, "Price", priceX, y, colors.muted);
      this.text(graphics, "Qty", quantityX, y, colors.muted);
      int rowY = y + 12;
      List<BazaarHudClient.OrderListEntry> entries = BazaarHudClient.ordersForDisplay(this.searchQuery);
      int maxOffset = Math.max(0, entries.size() - 6);
      this.listScrollOffset = Math.min(this.listScrollOffset, maxOffset);

      for (int index = 0; index < Math.min(6, entries.size() - this.listScrollOffset); index++) {
         BazaarHudClient.OrderListEntry entry = entries.get(index + this.listScrollOffset);
         boolean hovered = mouseX >= listX && mouseX <= listRight && mouseY >= rowY - 4 && mouseY <= rowY + 23;
         if (hovered) {
            surface(graphics, listX, rowY - 3, listRight - listX, 26, colors.card);
            List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.literal(coins(entry.price() * shownUnits(entry)) + " coins"));
            if (entry.unknownItem()) {
               lines.add(Component.empty());
               lines.add(Component.literal(BazaarHudClient.UNKNOWN_HINT));
            }
            if (!entry.detail().isEmpty()) {
               lines.add(Component.empty());
               lines.add(Component.literal(entry.detail()));
            }
            graphics.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
         }

         graphics.fill(listX, rowY - 4, listRight, rowY - 3, colors.divider);
         graphics.item(entry.icon(), listX, rowY + 3);
         this.text(graphics, truncate(entry.item(), 21), listX + 19, rowY + 7, colors.text);
         this.text(graphics, entry.side() == OrderAnalysis.Side.BUY ? "Buy" : "Sell", sideX, rowY + 7, colors.muted);
         this.text(graphics, coins(entry.price()), priceX, rowY + 7, colors.text);
         this.text(graphics, units(shownUnits(entry)), quantityX, rowY + 7, colors.muted);
         String label = entry.label();
         if (!label.isEmpty()) {
            int badgeX = listRight - 43;
            int labelColor = switch (label) {
               case "Claim" -> 0xFFC1FFD0;
               case "Hold" -> 0xFFC9D1DE;
               case "Tied" -> colors.muted;
               default -> -15935;
            };
            if (label.equals("Tied")) {
            } else if (label.equals("Hold")) {
               drawTexture(graphics, HOLD_BADGE, badgeX, rowY + 4, 43, 15, 43, 15);
            } else if (label.equals("Claim")) {
               drawTexture(graphics, CLAIM_BADGE, badgeX, rowY + 4, 43, 15, 43, 15);
            } else {
               drawTexture(graphics, ALERT_BADGE, badgeX, rowY + 4, 43, 15, 43, 15);
            }
            this.textScaled(
               graphics, label, badgeX + (43 - this.scaledTextWidth(label, 0.72F)) / 2, rowY + 4 + (15 - this.scaledTextHeight(0.72F)) / 2 + 1, labelColor, 0.72F
            );
         }

         rowY += 29;
      }

      this.drawOrderScrollbar(graphics, entries.size(), maxOffset, y + 12, scrollbarX, colors);
   }

   private void drawFlipList(
      GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, int x, int y, BazaarScoutScreen.Palette colors, int mouseX, int mouseY
   ) {
      int listRight = layout.x + layout.width - 20;
      int profitRight = listRight - 4;
      int qtyX = listRight - 112;
      this.text(graphics, "Item", x, y, colors.muted);
      this.text(graphics, "Qty", qtyX, y, colors.muted);
      this.text(graphics, "Profit", profitRight - this.scaledTextWidth("Profit"), y, colors.muted);
      List<FlipRow> flips = flipRows();
      if (flips.isEmpty()) {
         String message = !FlipsClient.error().isEmpty() ? FlipsClient.error() : "Loading flips…";
         this.text(graphics, message, x, y + 18, colors.muted);
         return;
      }
      int maxOffset = Math.max(0, flips.size() - 6);
      this.listScrollOffset = Math.min(this.listScrollOffset, maxOffset);
      int rowY = y + 12;
      for (int index = 0; index < Math.min(6, flips.size() - this.listScrollOffset); index++) {
         FlipRow row = flips.get(index + this.listScrollOffset);
         boolean hovered = mouseX >= x && mouseX <= listRight && mouseY >= rowY - 4 && mouseY <= rowY + 23;
         if (row.dip() != null) {
            DipsClient.Dip dip = row.dip();
            if (hovered) {
               surface(graphics, x, rowY - 3, listRight - x, 26, colors.card);
               graphics.setComponentTooltipForNextFrame(this.font, dipTooltip(dip), mouseX, mouseY);
            }
            graphics.fill(x, rowY - 4, listRight, rowY - 3, colors.divider);
            graphics.item(dip.icon(), x, rowY + 3);
            this.text(graphics, truncate(dip.name(), 22), x + 19, rowY + 2, colors.text);
            this.textScaled(graphics, DipsClient.detail(dip), x + 19, rowY + 13, DIP_AMBER, 0.72F);
            this.drawDipTag(graphics, profitRight, rowY + 6);
            rowY += 29;
            continue;
         }
         FlipsClient.Flip flip = row.flip();
         if (hovered) {
            surface(graphics, x, rowY - 3, listRight - x, 26, colors.card);
            graphics.setComponentTooltipForNextFrame(this.font, flipTooltip(flip), mouseX, mouseY);
         }
         graphics.fill(x, rowY - 4, listRight, rowY - 3, colors.divider);
         graphics.item(flip.icon(), x, rowY + 3);
         this.text(graphics, truncate(flip.name(), 22), x + 19, rowY + 2, colors.text);
         this.textScaled(graphics, coins(flip.entry()) + " → " + coins(flip.exit()), x + 19, rowY + 13, colors.muted, 0.72F);
         this.text(graphics, units(flip.quantity()), qtyX, rowY + 2, colors.text);
         this.textScaled(graphics, coins(flip.capital()) + " in", qtyX, rowY + 13, colors.muted, 0.72F);
         String profit = "+" + coins(flip.profitPerCycle());
         String time = "in ~" + duration(flip.cycleHours());
         this.text(graphics, profit, profitRight - this.scaledTextWidth(profit), rowY + 2, 0xFF7FD69A);
         this.textScaled(graphics, time, profitRight - this.scaledTextWidth(time, 0.72F), rowY + 13, colors.muted, 0.72F);
         rowY += 29;
      }
      this.drawOrderScrollbar(graphics, flips.size(), maxOffset, y + 12, listRight + 8, colors);
   }

   private boolean clickFlip(BazaarScoutScreen.Layout layout, double mouseX, double mouseY) {
      int x = layout.sidebarRight() + 20;
      int listRight = layout.x + layout.width - 20;
      int firstRowY = layout.y + 24 + 30 + 12;
      if (mouseX < x || mouseX > listRight) return false;
      List<FlipRow> flips = flipRows();
      for (int index = 0; index < Math.min(6, flips.size() - this.listScrollOffset); index++) {
         int rowY = firstRowY + index * 29;
         if (mouseY < rowY - 4 || mouseY > rowY + 23) continue;
         FlipRow row = flips.get(index + this.listScrollOffset);
         Minecraft mc = Minecraft.getInstance();
         if (mc.player == null) return true;
         this.onClose();
         mc.player.connection.sendCommand("bz " + row.name());
         return true;
      }
      return false;
   }

   private void drawFlipsStatus(GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, int headingY, BazaarScoutScreen.Palette colors) {
      String status;
      String age = "";
      if (FlipsClient.receivedAt() > 0) {
         long seconds = Math.max(0, (System.currentTimeMillis() - FlipsClient.receivedAt()) / 1000);
         age = seconds < 5 ? "Updated just now" : seconds < 60 ? "Updated " + seconds + "s ago"
            : seconds < 3600 ? "Updated " + seconds / 60 + "m ago" : "Updated " + seconds / 3600 + "h ago";
      }
      if (FlipsClient.loading()) {
         status = age.isEmpty() ? "Updating…" : age + " · updating…";
      } else if (!FlipsClient.error().isEmpty()) {
         status = age.isEmpty() ? FlipsClient.error() : age + " · retrying";
      } else if (!age.isEmpty()) {
         status = age;
      } else {
         return;
      }
      int right = layout.x + layout.width - 24;
      this.textScaled(graphics, status, right - this.scaledTextWidth(status, 0.68F), headingY + 2, colors.muted, 0.68F);
   }

   private record FlipRow(DipsClient.Dip dip, FlipsClient.Flip flip) {
      String name() { return dip != null ? dip.name() : flip.name(); }
   }

   private static final int DIP_AMBER = 0xFFFFD36B;

   private static List<FlipRow> flipRows() {
      List<FlipRow> rows = new java.util.ArrayList<>();
      for (DipsClient.Dip dip : DipsClient.dips()) rows.add(new FlipRow(dip, null));
      for (FlipsClient.Flip flip : FlipsClient.flips()) rows.add(new FlipRow(null, flip));
      return rows;
   }

   private void drawDipTag(GuiGraphicsExtractor graphics, int right, int y) {
      String label = "Dip";
      int w = this.scaledTextWidth(label) + 8;
      surface(graphics, right - w, y - 2, w, 12, 0xFF5A4413);
      this.text(graphics, label, right - w + 4, y, 0xFFFFE7A8);
   }

   private static List<Component> dipTooltip(DipsClient.Dip dip) {
      List<Component> lines = new java.util.ArrayList<>();
      lines.add(Component.literal(dip.name()));
      lines.add(Component.empty());
      lines.add(Component.literal("Margin " + String.format(Locale.ROOT, "%.2fx", dip.margin())));
      lines.add(Component.empty());
      long minutes = Math.max(0, (System.currentTimeMillis() - dip.since()) / 60_000);
      lines.add(Component.literal("Buy price dropped " + (minutes < 1 ? "just now" : minutes + "m ago")));
      lines.add(Component.empty());
      lines.add(Component.literal("Click to open the Bazaar"));
      return lines;
   }

   private static List<Component> flipTooltip(FlipsClient.Flip flip) {
      List<Component> lines = new java.util.ArrayList<>();
      lines.add(Component.literal(flip.name()));
      lines.add(Component.empty());
      lines.add(Component.literal("Margin " + String.format(Locale.ROOT, "%.2fx", 1 + flip.roi())));
      lines.add(Component.empty());
      lines.add(Component.literal("Buy ~" + duration(flip.buyHours()) + " · Sell ~" + duration(flip.sellHours())));
      if (flip.relists() > 0) lines.add(Component.literal(String.format(Locale.ROOT, "~%.1f relists", flip.relists())));
      String limit = switch (flip.limitedBy()) {
         case "purse" -> "Size capped by your purse";
         case "fill" -> "Size capped by how fast it fills";
         case "orderCap" -> "Size capped at the order limit";
         default -> "";
      };
      if (!limit.isEmpty()) {
         lines.add(Component.empty());
         lines.add(Component.literal(limit));
      }
      return lines;
   }

   private static String duration(double hours) {
      if (!(hours > 0) || Double.isInfinite(hours)) return "?";
      long minutes = Math.max(1, Math.round(hours * 60));
      if (minutes < 60) return minutes + "m";
      long h = minutes / 60, m = minutes % 60;
      return m == 0 || h >= 10 ? h + "h" : h + "h " + m + "m";
   }

   private void drawOrderScrollbar(GuiGraphicsExtractor graphics, int itemCount, int maxOffset, int top, int x, BazaarScoutScreen.Palette colors) {
      if (itemCount > 6) {
         int trackHeight = 166;
         int thumbHeight = Math.max(14, Math.round((float)(trackHeight * 6) / itemCount));
         int travel = trackHeight - thumbHeight;
         int thumbY = top + (maxOffset == 0 ? 0 : Math.round((float)(travel * this.listScrollOffset) / maxOffset));
         surface(graphics, x, top, 2, trackHeight, 1162763118);
         surface(graphics, x, thumbY, 2, thumbHeight, colors.muted);
      }
   }

   private static void drawRoundedBarSegment(
      GuiGraphicsExtractor graphics, int x, int y, int width, int height, boolean roundLeft, boolean roundRight, int color
   ) {
      if (width > 0) {
         for (int row = 0; row < height; row++) {
            int leftInset = !roundLeft || row != 0 && row != height - 1 ? (!roundLeft || row != 1 && row != height - 2 ? 0 : 1) : 2;
            int rightInset = !roundRight || row != 0 && row != height - 1 ? (!roundRight || row != 1 && row != height - 2 ? 0 : 1) : 2;
            if (width > leftInset + rightInset) {
               graphics.fill(x + leftInset, y + row, x + width - rightInset, y + row + 1, color);
            }
         }
      }
   }

   private void drawSidebarItem(
      GuiGraphicsExtractor graphics,
      BazaarScoutScreen.Layout layout,
      int y,
      String label,
      boolean selected,
      BazaarScoutScreen.Palette colors,
      int mouseX,
      int mouseY
   ) {
      int x = layout.x + (layout.sidebarWidth - 78) / 2;
      boolean hovered = mouseX >= x && mouseX <= x + 78 && mouseY >= y && mouseY <= y + 20;
      if (selected) {
         Identifier texture = hovered
            ? SIDEBAR_SELECTED_HOVER
            : (this.layoutStyle == BazaarScoutScreen.LayoutStyle.LEGACY ? SIDEBAR_SELECTED_LEGACY : SIDEBAR_SELECTED);
         drawTexture(graphics, texture, x, y, 78, 20, 78, 20);
      } else if (hovered) {
         drawTexture(graphics, SIDEBAR_HOVER, x, y, 78, 20, 78, 20);
      }

      int groupX = x + 8;
      int textY = y + (20 - this.scaledTextHeight()) / 2;
      this.text(graphics, label, groupX, textY, selected ? colors.text : colors.muted);
   }

   private void drawLogo(GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, BazaarScoutScreen.Palette colors) {
      int x = layout.x + (layout.sidebarWidth - SIDEBAR_BUTTON_WIDTH) / 2 + 8;
      int y = layout.y + (SIDEBAR_TOP - LOGO_SIZE) / 2;
      graphics.blit(RenderPipelines.GUI_TEXTURED, LOGO_CUBE, x, y, 0.0F, 0.0F, LOGO_SIZE, LOGO_SIZE, 64, 64, 64, 64);
      int textY = y + Math.round(LOGO_SIZE * LOGO_CORNER - 7.0F * LOGO_TEXT_SCALE);
      this.textScaled(graphics, "minos.", x + LOGO_SIZE + 3, textY, colors.text, LOGO_TEXT_SCALE);
   }

   private void drawCloseButton(GuiGraphicsExtractor graphics, BazaarScoutScreen.Layout layout, BazaarScoutScreen.Palette colors, int mouseX, int mouseY) {
      int x = layout.x + layout.width - 23;
      int y = layout.y + 9;
      boolean hovered = mouseX >= x && mouseX <= x + 14 && mouseY >= y && mouseY <= y + 14;
      this.textScaled(
         graphics, "x", x + (14 - this.scaledTextWidth("x", 0.9F)) / 2, y + (14 - this.scaledTextHeight(0.9F)) / 2, hovered ? colors.text : colors.muted, 0.9F
      );
   }

   public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
      BazaarScoutScreen.Layout layout = this.layout();
      double mouseX = click.x();
      double mouseY = click.y();
      if (this.bindingKey) {
         if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            this.bindToggleKey(InputConstants.Type.MOUSE.getOrCreate(click.button()));
            return true;
         }
         this.bindingKey = false;
      }
      if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
         return super.mouseClicked(click, doubleClick);
      } else if (!layout.contains(mouseX, mouseY)) {
         this.onClose();
         return true;
      } else if (mouseX >= layout.x + layout.width - 23 && mouseX <= layout.x + layout.width - 9 && mouseY >= layout.y + 9 && mouseY <= layout.y + 23) {
         this.onClose();
         return true;
      } else if (this.locked() && mouseX > layout.sidebarRight()) {
         if (this.betaButtonY >= 0 && inside(mouseX, mouseY, layout.sidebarRight() + 20, this.betaButtonY, SITE_W)) {
            net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(HudConfig.get().api("/flips")));
         }
         return true;
      } else if (this.page == BazaarScoutScreen.Page.ORDERS
         && mouseX >= searchX(layout)
         && mouseX <= searchX(layout) + SEARCH_W
         && mouseY >= layout.y + 22
         && mouseY <= layout.y + 22 + SEARCH_H) {
         this.setSearchFocused(true);
         return true;
      } else if (this.page == BazaarScoutScreen.Page.PROFILE && ProfilePage.click(profileArea(layout), mouseX, mouseY)) {
         return true;
      } else if (this.page == BazaarScoutScreen.Page.LEADERBOARD && LeaderboardPage.click(profileArea(layout), mouseX, mouseY)) {
         return true;
      } else if (this.page == BazaarScoutScreen.Page.FLIPS && this.clickFlip(layout, mouseX, mouseY)) {
         return true;
      } else {
         this.setSearchFocused(false);
         this.setCodeFocused(false);
         BazaarScoutScreen.Page before = this.page;
         int sidebarButtonX = layout.x + (layout.sidebarWidth - 78) / 2;
         if (mouseX >= sidebarButtonX && mouseX <= sidebarButtonX + 78) {
            if (mouseY >= layout.y + SIDEBAR_TOP && mouseY <= layout.y + SIDEBAR_TOP + 20) {
               this.page = BazaarScoutScreen.Page.PROFILE;
            }

            if (mouseY >= layout.y + SIDEBAR_TOP + 26 && mouseY <= layout.y + SIDEBAR_TOP + 26 + 20) {
               this.page = BazaarScoutScreen.Page.ORDERS;
            }

            if (mouseY >= layout.y + SIDEBAR_TOP + 52 && mouseY <= layout.y + SIDEBAR_TOP + 52 + 20) {
               this.page = BazaarScoutScreen.Page.FLIPS;
            }

            if (mouseY >= layout.y + SIDEBAR_TOP + 78 && mouseY <= layout.y + SIDEBAR_TOP + 78 + 20) {
               this.page = BazaarScoutScreen.Page.LEADERBOARD;
            }

            if (mouseY >= layout.y + layout.height - 32 && mouseY <= layout.y + layout.height - 32 + 20) {
               this.page = BazaarScoutScreen.Page.SETTINGS;
            }
         }

         if (AuthClient.notLinked() && onNotLinked(layout, mouseX, mouseY)) {
            this.page = BazaarScoutScreen.Page.LINK;
         }

         if (this.page != before) {
            this.listScrollOffset = 0;
         }

         if (this.page == BazaarScoutScreen.Page.SETTINGS) {
            this.clickSettings(layout, mouseX, mouseY);
         }

         if (this.page == BazaarScoutScreen.Page.LINK) {
            this.clickLink(layout, mouseX, mouseY);
         }

         return true;
      }
   }

   public boolean keyPressed(KeyEvent key) {
      if (this.bindingKey) {
         this.bindToggleKey(key.isEscape() ? InputConstants.UNKNOWN : InputConstants.getKey(key));
         return true;
      }
      if (this.codeFocused) {
         if (key.key() == InputConstants.KEY_BACKSPACE) {
            if (!this.linkCode.isEmpty()) this.linkCode = this.linkCode.substring(0, this.linkCode.length() - 1);
         } else if (key.isPaste()) {
            this.addToCode(Minecraft.getInstance().keyboardHandler.getClipboard());
         } else if (key.isConfirmation()) {
            AuthClient.link(this.linkCode);
         } else if (key.isEscape()) {
            this.setCodeFocused(false);
         }
         return true;
      }
      if (this.searchFocused) {
         if (key.key() == InputConstants.KEY_BACKSPACE) {
            if (!this.searchQuery.isEmpty()) {
               this.searchQuery = this.searchQuery.substring(0, this.searchQuery.offsetByCodePoints(this.searchQuery.length(), -1));
            }
         } else if (key.isEscape() || key.isConfirmation()) {
            this.setSearchFocused(false);
         }
         return true;
      }
      if (key.isEscape()) {
         this.onClose();
         return true;
      }
      return super.keyPressed(key);
   }

   private void setSearchFocused(boolean focused) {
      if (this.searchFocused == focused) return;
      this.searchFocused = focused;
      Minecraft.getInstance().onTextInputFocusChange(this, focused);
   }

   private void bindToggleKey(InputConstants.Key key) {
      this.bindingKey = false;
      BazaarHudClient.TOGGLE_KEY.setKey(key);
      net.minecraft.client.KeyMapping.resetMapping();
      Minecraft.getInstance().options.save();
   }

   public void removed() {
      this.bindingKey = false;
      this.setSearchFocused(false);
      this.setCodeFocused(false);
      super.removed();
   }

   public boolean charTyped(CharacterEvent input) {
      if (this.codeFocused && input.isAllowedChatCharacter()) {
         this.addToCode(input.codepointAsString());
         return true;
      }
      if (this.searchFocused && input.isAllowedChatCharacter() && this.searchQuery.length() < 24) {
         this.searchQuery = this.searchQuery + input.codepointAsString();
         return true;
      } else {
         return super.charTyped(input);
      }
   }

   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      BazaarScoutScreen.Layout layout = this.layout();
      int listTop = layout.y + 61;
      if (this.locked()) return true;
      if (this.page == BazaarScoutScreen.Page.ORDERS
         && mouseX >= layout.sidebarRight() + 24
         && mouseX <= layout.x + layout.width - 8
         && mouseY >= listTop
         && mouseY <= layout.y + layout.height - 18
         && verticalAmount != 0.0) {
         List<BazaarHudClient.OrderListEntry> entries = BazaarHudClient.ordersForDisplay(this.searchQuery);
         int maxOffset = Math.max(0, entries.size() - 6);
         this.listScrollOffset = Math.max(0, Math.min(maxOffset, this.listScrollOffset - (verticalAmount > 0.0 ? 1 : -1)));
         return true;
      } else if (this.page == BazaarScoutScreen.Page.SETTINGS && verticalAmount != 0.0) {
         this.settingsScroll = Math.max(0, Math.min(this.settingsMaxScroll(layout), this.settingsScroll - (int) Math.signum(verticalAmount) * 20));
         return true;
      } else if (this.page == BazaarScoutScreen.Page.LEADERBOARD && LeaderboardPage.scroll(verticalAmount)) {
         return true;
      } else if (this.page == BazaarScoutScreen.Page.FLIPS && mouseY >= listTop && verticalAmount != 0.0) {
         int maxOffset = Math.max(0, flipRows().size() - 6);
         this.listScrollOffset = Math.max(0, Math.min(maxOffset, this.listScrollOffset - (verticalAmount > 0.0 ? 1 : -1)));
         return true;
      } else {
         return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
      }
   }

   public void onClose() {
      Minecraft.getInstance().gui.setScreen(null);
   }

   public boolean isPauseScreen() {
      return false;
   }

   private BazaarScoutScreen.Layout layout() {
      int panelWidth = Math.min(415, this.width - 42);
      int panelHeight = Math.min(250, this.height - 42);
      int x = (this.width - panelWidth) / 2;
      int y = (this.height - panelHeight) / 2;
      return new BazaarScoutScreen.Layout(x, y, panelWidth, panelHeight, Math.min(96, panelWidth / 3));
   }

   private static void surface(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int color) {
      graphics.fill(x, y, x + width, y + height, color);
   }

   private static void roundedPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
      graphics.blit(RenderPipelines.GUI_TEXTURED, DARK_PANEL, x, y, 0.0F, 0.0F, width, height, 415, 250);
   }

   static void smallPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
      int left = width / 2, right = width - left, top = height / 2, bottom = height - top;
      panelPiece(graphics, x, y, 0, 0, left, top);
      panelPiece(graphics, x + left, y, 415 - right, 0, right, top);
      panelPiece(graphics, x, y + top, 0, 250 - bottom, left, bottom);
      panelPiece(graphics, x + left, y + top, 415 - right, 250 - bottom, right, bottom);
   }

   private static void panelPiece(GuiGraphicsExtractor graphics, int x, int y, int u, int v, int width, int height) {
      graphics.blit(RenderPipelines.GUI_TEXTURED, DARK_PANEL, x, y, u, v, width, height, 415, 250);
   }

   private static void drawLegacyPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
      graphics.blit(RenderPipelines.GUI_TEXTURED, LEGACY_PANEL, x, y, 0.0F, 0.0F, width, height, 415, 250);
   }

   private static void drawTexture(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, int width, int height, int sourceWidth, int sourceHeight) {
      graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0.0F, 0.0F, width, height, sourceWidth, sourceHeight);
   }

   private static String truncate(String value, int maxLength) {
      return value.length() <= maxLength ? value : value.substring(0, Math.max(1, maxLength - 1)) + "…";
   }

   private static long shownUnits(BazaarHudClient.OrderListEntry entry) {
      return entry.claimable() ? entry.filledUnits() : entry.remaining();
   }

   private static String coins(double value) {
      if (value >= 1000000.0) {
         return String.format(Locale.ROOT, "%.1fM", value / 1000000.0);
      } else {
         if (value >= 1000.0) return String.format(Locale.ROOT, "%.1fk", value / 1000.0);
         String s = String.format(Locale.ROOT, "%.1f", value);
         return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
      }
   }

   private static String units(long value) {
      if (value >= 1000000L) {
         return String.format(Locale.ROOT, "%.1fM", value / 1000000.0);
      } else {
         return value >= 1000L ? String.format(Locale.ROOT, "%.1fk", value / 1000.0) : Long.toString(value);
      }
   }

   private static int searchX(BazaarScoutScreen.Layout layout) {
      return layout.x + layout.width - 46 - SEARCH_W;
   }

   private void text(GuiGraphicsExtractor graphics, String value, int x, int y, int color) {
      this.textScaled(graphics, value, x, y, color, 0.85F);
   }

   private void textScaled(GuiGraphicsExtractor graphics, String value, int x, int y, int color, float scale) {
      graphics.pose().pushMatrix();
      graphics.pose().translate(x, y);
      graphics.pose().scale(scale);
      graphics.text(this.font, value, 0, 0, color, false);
      graphics.pose().popMatrix();
   }

   private int scaledTextWidth(String value) {
      return this.scaledTextWidth(value, 0.85F);
   }

   private int scaledTextHeight() {
      return this.scaledTextHeight(0.85F);
   }

   private int scaledTextWidth(String value, float scale) {
      return Math.round(this.font.width(value) * scale);
   }

   private int scaledTextHeight(float scale) {
      return Math.round(9.0F * scale);
   }

   private record Layout(int x, int y, int width, int height, int sidebarWidth) {
      int sidebarRight() {
         return this.x + this.sidebarWidth;
      }

      boolean contains(double mouseX, double mouseY) {
         return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + this.height;
      }
   }

   static enum LayoutStyle {
      LEGACY,
      CONNECTED;
   }

   private static enum Page {
      ORDERS("Orders"),
      FLIPS("Flips"),
      PROFILE("Profile"),
      LEADERBOARD("Leaderboard"),
      SETTINGS("Settings"),
      LINK("Link account");

      private final String title;

      private Page(String title) {
         this.title = title;
      }
   }

   record Palette(int panel, int card, int border, int divider, int selected, int text, int muted, int brand) {
      static final BazaarScoutScreen.Palette DARK = new BazaarScoutScreen.Palette(
         -1458037465, -2110506165, -1077226267, 1819048076, -1673705896, -920327, -4800303, -11687816
      );
   }
}
