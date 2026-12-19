package dev.bazaarscout.hud;

import dev.bazaarscout.hud.logic.OrderAnalysis;
import dev.bazaarscout.hud.logic.OrderAnalysis.Side;
import dev.bazaarscout.hud.mixin.AbstractContainerScreenAccessor;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class OrdersSidePanel {
    private static final int WIDTH = 145;
    private static final int GAP = 10;
    private static final int BOTTOM_PAD = 4;
    private static final int HEADER = 20;
    private static final int ROW = 24;
    private static final int CARD = 0xD6232B38;
    private static final int FOOTER = 14;
    private static final int BUY = 0xFFFFB866;
    private static final int SELL = 0xFF6FE89A;
    private static final int RADIUS = 6;
    private static final int DIVIDER = 0x6C6C788C;
    private static final int TEXT = 0xFFF1F4F9;
    private static final int MUTED = 0xFFB6C0D1;

    private static int scroll;
    private static Object scrollScreen;

    private OrdersSidePanel() {}

    private record Box(int x, int y, int h) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + WIDTH && my >= y && my < y + h; }
    }

    private static Box box(AbstractContainerScreen<?> screen) {
        AbstractContainerScreenAccessor a = (AbstractContainerScreenAccessor) screen;
        int x = a.bazaarhud$getLeftPos() - GAP - WIDTH;
        if (x < 2) return null;
        int fitted = HEADER + entries().size() * ROW + FOOTER + BOTTOM_PAD;
        return new Box(x, a.bazaarhud$getTopPos(), Math.min(a.bazaarhud$getImageHeight(), fitted));
    }

    private static boolean active(AbstractContainerScreen<?> screen) {
        HudConfig cfg = HudConfig.get();
        return cfg.active() && BazaarHudClient.inBazaar(screen);
    }

    private static int entriesVersion = -1;
    private static List<BazaarHudClient.OrderListEntry> entries = List.of();

    private static List<BazaarHudClient.OrderListEntry> entries() {
        int version = BazaarHudClient.version();
        if (version == entriesVersion) return entries;
        entriesVersion = version;
        entries = BazaarHudClient.ordersForDisplay("").stream().filter(e -> {
            String label = e.label();
            if (label.equals("Hold")) return e.unitsAhead() > 0;
            return !label.isEmpty() && !label.equals("Tied");
        }).toList();
        return entries;
    }

    private static List<BazaarHudClient.OrderListEntry> hudSource;
    private static List<BazaarHudClient.OrderListEntry> hudEntries = List.of();

    private static List<BazaarHudClient.OrderListEntry> hudEntries() {
        List<BazaarHudClient.OrderListEntry> source = entries();
        if (source != hudSource) {
            hudSource = source;
            hudEntries = source.stream().sorted(java.util.Comparator.comparingInt(e -> hudRank(e.label()))).toList();
        }
        return hudEntries;
    }

    private static int hudRank(String label) {
        return switch (label) {
            case "Hold" -> 1;
            case "Claim" -> 2;
            case BazaarHudClient.UNKNOWN_LABEL -> 3;
            default -> 0;
        };
    }

    static void render(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!active(screen)) return;
        Box b = box(screen);
        if (b == null) return;
        if (scrollScreen != screen) { scrollScreen = screen; scroll = 0; }
        draw(g, b, mouseX, mouseY, true);
    }

    static void renderHud(GuiGraphicsExtractor g) {
        int maxH = Math.max(HEADER + ROW + FOOTER + BOTTOM_PAD, Minecraft.getInstance().getWindow().getGuiScaledHeight() / 2 - 8);
        int fitted = HEADER + entries().size() * ROW + FOOTER + BOTTOM_PAD;
        int saved = scroll;
        scroll = 0;
        draw(g, new Box(8, 8, Math.min(maxH, fitted)), -1, -1, false);
        scroll = saved;
    }

    private static void draw(GuiGraphicsExtractor g, Box b, int mouseX, int mouseY, boolean interactive) {
        Font font = Minecraft.getInstance().font;
        List<BazaarHudClient.OrderListEntry> list = interactive ? entries() : hudEntries();

        int r = RADIUS;
        for (int i = 0; i < r; i++) {
            double d = r - i - 0.5;
            int inset = (int) Math.round(r - Math.sqrt(r * r - d * d));
            g.fill(b.x + inset, b.y + i, b.x + WIDTH - inset, b.y + i + 1, CARD);
            g.fill(b.x + inset, b.y + b.h - 1 - i, b.x + WIDTH - inset, b.y + b.h - i, CARD);
        }
        g.fill(b.x, b.y + r, b.x + WIDTH, b.y + b.h - r, CARD);

        text(g, font, "Orders", b.x + 7, b.y + 6, TEXT, 1.05F);
        int pillX = b.x + 7 + Math.round(font.width("Orders") * 1.05F) + 4;
        String count = Integer.toString(BazaarHudClient.orderOverview().total());
        int countW = Math.round(font.width(count) * 0.68F);
        int pillW = CountPill.width(countW);
        CountPill.draw(g, pillX, b.y + 7, pillW);
        text(g, font, count, pillX + (pillW - countW + 1) / 2, b.y + 8, TEXT, 0.68F);

        int top = b.y + HEADER;
        int visible = Math.max(1, (b.h - HEADER - FOOTER - BOTTOM_PAD) / ROW);
        int maxScroll = Math.max(0, list.size() - visible);
        scroll = Math.min(scroll, maxScroll);
        int footerY = top + Math.min(visible, list.size()) * ROW;
        g.fill(b.x + 6, footerY, b.x + WIDTH - 6, footerY + 1, DIVIDER);
        int hidden = interactive ? 0 : list.size() - Math.min(visible, list.size());
        String footer = hidden > 0 ? "+" + hidden + " more need" + (hidden == 1 ? "s" : "") + " attention"
            : list.isEmpty() ? "Nothing needs attention" : "Nothing else needs attention";
        text(g, font, footer, b.x + 7, footerY + 4, MUTED, 0.7F);
        for (int i = 0; i < Math.min(visible, list.size() - scroll); i++) {
            BazaarHudClient.OrderListEntry e = list.get(i + scroll);
            int y = top + i * ROW;
            g.fill(b.x + 6, y, b.x + WIDTH - 6, y + 1, DIVIDER);
            boolean hovered = mouseX >= b.x && mouseX < b.x + WIDTH && mouseY >= y && mouseY < y + ROW;
            if (hovered) {
                g.fill(b.x + 4, y + 1, b.x + WIDTH - 4, y + ROW, 0x82343B4B);
                if (!e.detail().isEmpty()) {
                    g.setComponentTooltipForNextFrame(font, List.of(Component.literal(e.item()), Component.empty(), Component.literal(e.detail())), mouseX, mouseY);
                }
            }
            g.item(e.icon(), b.x + 6, y + 4);

            String label = e.label();
            int tagW = Math.round(font.width(label) * 0.6F) + 6;
            int tagX = b.x + WIDTH - 8 - tagW;
            int[] c = tagColors(label);
            g.fill(tagX + 1, y + 7, tagX + tagW - 1, y + 16, c[0]);
            g.fill(tagX, y + 8, tagX + tagW, y + 15, c[0]);
            text(g, font, label, tagX + 3, y + 9, c[1], 0.6F);

            int textX = b.x + 26;
            int nameMax = tagX - 3 - textX;
            text(g, font, fit(font, shortName(e.item()), nameMax, 0.85F), textX, y + 4, TEXT, 0.85F);
            String side = e.side() == Side.BUY ? "Buy" : "Sell";
            String detail = detail(e, label);
            text(g, font, side, textX, y + 14, e.side() == Side.BUY ? BUY : SELL, 0.7F);
            int sideW = Math.round(font.width(side) * 0.7F);
            if (!detail.isEmpty()) text(g, font, fit(font, " · " + detail, nameMax - sideW, 0.7F), textX + sideW, y + 14, MUTED, 0.7F);
        }
        if (maxScroll > 0 && interactive) {
            int track = visible * ROW - 2;
            int thumb = Math.max(10, track * visible / list.size());
            int thumbY = top + 1 + (track - thumb) * scroll / maxScroll;
            int sx = b.x + WIDTH - 4;
            g.fill(sx, top + 1, sx + 1, top + 1 + track, 0x14FFFFFF);
            g.fill(sx, thumbY, sx + 1, thumbY + thumb, MUTED);
        }
    }

    static boolean click(AbstractContainerScreen<?> screen, double mouseX, double mouseY) {
        if (!active(screen)) return false;
        Box b = box(screen);
        if (b == null || !b.contains(mouseX, mouseY)) return false;
        List<BazaarHudClient.OrderListEntry> list = entries();
        int top = b.y + HEADER;
        int visible = Math.max(1, (b.h - HEADER - FOOTER - BOTTOM_PAD) / ROW);
        int row = (int) Math.floor((mouseY - top) / ROW);
        if (mouseY >= top && row < visible && row + scroll < list.size()) BazaarHudClient.spotlight(list.get(row + scroll).key());
        return true;
    }

    static boolean scroll(AbstractContainerScreen<?> screen, double mouseX, double mouseY, double amount) {
        if (!active(screen) || amount == 0) return false;
        Box b = box(screen);
        if (b == null || !b.contains(mouseX, mouseY)) return false;
        scroll = Math.max(0, scroll - (amount > 0 ? 1 : -1));
        return true;
    }

    private static String detail(BazaarHudClient.OrderListEntry e, String label) {
        if (label.equals("Claim")) {
            if (e.side() == Side.BUY) return BazaarHudClient.unitCount(e.filledUnits()) + " Filled";
            return "Claim " + OrderAnalysis.compact(e.price() * e.filledUnits() * (1 - OrderAnalysis.Params.DEFAULT.tax()));
        }
        if (label.equals("Expired")) return "Expired";
        if (e.unknownItem()) return "Report: /minos debug";
        return e.unitsAhead() > 0 ? OrderAnalysis.compact(e.unitsAhead()) + " ahead" : "";
    }

    private static int[] tagColors(String label) {
        return switch (label) {
            case "Claim" -> new int[] {0xFF1F7A43, 0xFFC8FFD9};
            case "Hold" -> new int[] {0xFF3A4253, 0xFFC9D1DE};
            case BazaarHudClient.UNKNOWN_LABEL -> new int[] {0xFF6B5A1F, 0xFFFFE9A8};
            default -> new int[] {0xFFA12C2C, 0xFFFFD6D6};
        };
    }

    static String shortName(String name) {
        return name.startsWith("Enchanted ") ? "Ench. " + name.substring(10) : name;
    }

    private static String fit(Font font, String value, int maxWidth, float scale) {
        int max = (int) (maxWidth / scale);
        if (font.width(value) <= max) return value;
        String cut = value;
        while (!cut.isEmpty() && font.width(cut + "…") > max) cut = cut.substring(0, cut.length() - 1);
        return cut + "…";
    }

    private static void text(GuiGraphicsExtractor g, Font font, String value, int x, int y, int color, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        g.text(font, value, 0, 0, color, false);
        g.pose().popMatrix();
    }
}
