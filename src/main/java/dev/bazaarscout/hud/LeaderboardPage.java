package dev.bazaarscout.hud;

import dev.bazaarscout.hud.logic.LeaderboardNote;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class LeaderboardPage {
    static final int TOP = 10;
    private static int visible = 5;
    private static final int ROW_TALL = 26;
    private static int ROW_H = ROW_TALL;
    private static int scroll;
    private static int HEAD = 16;
    private static final int HEAD_X = 22;
    private static final java.util.Map<java.util.UUID, net.minecraft.world.item.component.ResolvableProfile> PROFILES = new java.util.HashMap<>();
    private static final int[] PODIUM = {0xFFFFD479, 0xFFC9D3E0, 0xFFD9A066};

    private static ProfilePage.Period period = ProfilePage.Period.WEEK;
    private static boolean menuOpen;

    private LeaderboardPage() {}

    static void render(GuiGraphicsExtractor g, Font font, ProfilePage.Area a, int text, int muted, int divider,
                       int highlight, int mouseX, int mouseY) {
        LeaderboardClient.tick(period);
        boolean sharing = HudConfig.get().sharing().leaderboard;
        LeaderboardClient.Entry you = sharing ? LeaderboardClient.you() : null;
        var top = LeaderboardClient.top();
        int y = a.top() + 22;
        int faint = (divider & 0x00FFFFFF) | 0x38000000;

        if (top.isEmpty()) {
            String msg = LeaderboardClient.loading() || (LeaderboardClient.receivedAt() == 0 && LeaderboardClient.error().isEmpty())
                ? "Loading…"
                : !LeaderboardClient.error().isEmpty() ? LeaderboardClient.error() : "No one's on the board " + when() + " yet.";
            ProfilePage.text(g, font, msg, a.left(), y + 4, muted, 0.8F);
        }
        if (top.isEmpty()) {
            drawDropdown(g, font, a, text, muted, mouseX, mouseY);
            return;
        }
        boolean youBelow = you != null && you.rank() > top.size();

        int noteY = a.bottom() - 24;
        int listTop = y;
        int dividerY, youRowY;
        int shown;
        int fullRegion = noteY - 8 - 6 - listTop;
        int slots = Math.max(1, fullRegion / ROW_TALL);
        ROW_H = Math.max(ROW_TALL, fullRegion / slots);
        int room = youBelow ? Math.max(1, slots - 1) : slots;
        shown = Math.min(top.size(), room);
        dividerY = listTop + room * ROW_H + 5;
        youRowY = dividerY + 4;
        HEAD = ROW_H >= 22 ? 16 : 12;
        visible = shown;
        scroll = Math.max(0, Math.min(scroll, top.size() - shown));
        for (int k = 0; k < shown; k++) {
            int i = k + scroll;
            LeaderboardClient.Entry e = top.get(i);
            if (k > 0) g.fill(a.left(), y - 1, a.right(), y, faint);
            row(g, font, a, y, e, you != null && you.rank() == e.rank(), text, muted, highlight);
            y += ROW_H;
        }
        if (top.size() > shown) {
            int trackH = shown * ROW_H - 2;
            int thumbH = Math.max(8, trackH * shown / top.size());
            int thumbY = listTop + (trackH - thumbH) * scroll / (top.size() - shown);
            g.fill(a.right() + 6, listTop, a.right() + 8, listTop + trackH, faint);
            g.fill(a.right() + 6, thumbY, a.right() + 8, thumbY + thumbH, divider);
        }

        g.fill(a.left(), dividerY, a.right(), dividerY + 1, divider);
        String note;
        if (!sharing && AuthClient.notLinked()) {
            int flips = yourStats().flips();
            double[] listed = top.stream().mapToDouble(LeaderboardClient.Entry::profit).toArray();
            int rank = LeaderboardNote.wouldRank(listed, yourStats().profit(), TOP);
            note = LeaderboardNote.unlinked(flips, rank, when());
        } else if (!sharing) {
            note = "Turn on \"Share stats to leaderboard\" in Settings to appear.";
        } else if (you == null) {
            note = LeaderboardNote.missing(yourStats().flips(), when(), LeaderboardClient.uploadError(), LeaderboardClient.underReview());
        } else if (youBelow) {
            int rowH = ROW_H;
            row(g, font, a, youRowY, you, true, text, muted, highlight);
            ROW_H = rowH;
            note = "Good flipping. Thanks for being here.";
        } else if (you.rank() == 1) {
            note = "You're the top flipper " + when() + ". Nice work.";
        } else if (you.rank() <= 3) {
            note = "On the podium at #" + you.rank() + ". Keep it up.";
        } else {
            note = "You made the top " + TOP + ". Great flipping.";
        }
        ProfilePage.textCentered(g, font, note, (a.left() + a.right()) / 2, noteY, muted, 0.8F);

        drawDropdown(g, font, a, text, muted, mouseX, mouseY);
    }

    private static void head(GuiGraphicsExtractor g, net.minecraft.world.item.component.ResolvableProfile profile, int x, int y) {
        var skin = Minecraft.getInstance().playerSkinRenderCache().getOrDefault(profile).playerSkin().body().texturePath();
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, skin, x, y, 8.0F, 8.0F, HEAD, HEAD, 8, 8, 64, 64);
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, skin, x - 1, y - 1, 40.0F, 8.0F, HEAD + 2, HEAD + 2, 8, 8, 64, 64);
    }

    private static void row(GuiGraphicsExtractor g, Font font, ProfilePage.Area a, int y, LeaderboardClient.Entry e,
                            boolean mine, int text, int muted, int highlight) {
        if (mine) g.fill(a.left() - 4, y, a.right() + 4, y + ROW_H - 1, highlight);
        int ty = y + (ROW_H - 1 - 7) / 2;
        int rankColor = e.rank() <= 3 ? PODIUM[e.rank() - 1] : muted;
        ProfilePage.text(g, font, "#" + e.rank(), a.left() + 2, ty, rankColor, 0.85F);
        String name = mine && Minecraft.getInstance().getUser().getName().equals(e.name()) ? e.name() + " (you)" : e.name();
        if (e.uuid() != null) {
            var profile = PROFILES.computeIfAbsent(e.uuid(), net.minecraft.world.item.component.ResolvableProfile::createUnresolved);
            head(g, profile, a.left() + HEAD_X, y + (ROW_H - 1 - HEAD) / 2);
        }
        int flipsRight = a.right() - Math.round(font.width("+99,999,999,999") * 0.85F) - 28;
        int nameX = a.left() + HEAD_X + HEAD + 6;
        int maxW = flipsRight - Math.round(font.width("9.9k flips") * 0.72F) - 8 - nameX;
        if (font.width(name) * 0.85F > maxW) {
            while (name.length() > 1 && font.width(name + "…") * 0.85F > maxW) name = name.substring(0, name.length() - 1);
            name = name + "…";
        }
        ProfilePage.text(g, font, name, nameX, ty, text, 0.85F);
        String profit = ProfilePage.signed(e.profit());
        int profitW = Math.round(font.width(profit) * 0.85F);
        ProfilePage.text(g, font, profit, a.right() - profitW, ty, ProfilePage.GREEN, 0.85F);
        String flips = compactFlips(e.flips()) + " flips";
        int flipsW = Math.round(font.width(flips) * 0.72F);
        ProfilePage.text(g, font, flips, flipsRight - flipsW, ty + 1, muted, 0.72F);
    }

    static String compactFlips(int n) {
        if (n < 1000) return Integer.toString(n);
        if (n < 10_000) return String.format(java.util.Locale.ROOT, "%.1fk", Math.floor(n / 100.0) / 10.0);
        return (n / 1000) + "k";
    }

    private static ProfilePage.Period countedPeriod;
    private static long countedAt;
    private static dev.bazaarscout.hud.logic.Earnings.Stats counted;

    private static dev.bazaarscout.hud.logic.Earnings.Stats yourStats() {
        long now = System.currentTimeMillis();
        if (counted == null || period != countedPeriod || now - countedAt >= 2_000) {
            long from = switch (period) {
                case TODAY -> ProfilePage.midnight();
                case WEEK -> now - 7 * 24 * 3_600_000L;
                case ALL -> 0;
            };
            counted = BazaarHudClient.earnings().stats(from);
            countedPeriod = period;
            countedAt = now;
        }
        return counted;
    }

    private static String when() {
        return switch (period) {
            case TODAY -> "today";
            case WEEK -> "this week";
            case ALL -> "of all time";
        };
    }

    static boolean click(ProfilePage.Area a, double mx, double my) {
        int x = a.dropX(), y = a.dropY();
        if (mx >= x && mx < x + ProfilePage.DROP_W && my >= y && my < y + ProfilePage.DROP_H) {
            menuOpen = !menuOpen;
            return true;
        }
        if (menuOpen) {
            menuOpen = false;
            int listY = y + ProfilePage.DROP_H + 1;
            ProfilePage.Period[] options = ProfilePage.Period.values();
            if (mx >= x && mx < x + ProfilePage.DROP_W && my >= listY && my < listY + options.length * ProfilePage.OPTION_H) {
                period = options[(int) ((my - listY) / ProfilePage.OPTION_H)];
                scroll = 0;
            }
            return true;
        }
        return false;
    }

    static boolean scroll(double amount) {
        if (amount == 0) return false;
        scroll = Math.max(0, Math.min(Math.max(0, LeaderboardClient.top().size() - visible), scroll + (amount > 0 ? -1 : 1)));
        return true;
    }

    static void closeMenu() {
        menuOpen = false;
    }

    private static void drawDropdown(GuiGraphicsExtractor g, Font font, ProfilePage.Area a, int text, int muted, int mouseX, int mouseY) {
        int x = a.dropX(), y = a.dropY();
        ProfilePage.blit4x(g, ProfilePage.DROPDOWN, x, y, ProfilePage.DROP_W, ProfilePage.DROP_H);
        ProfilePage.text(g, font, period.label, x + 6, y + 4, text, 0.72F);
        if (!menuOpen) return;
        int listY = y + ProfilePage.DROP_H + 1;
        ProfilePage.Period[] options = ProfilePage.Period.values();
        ProfilePage.blit4x(g, ProfilePage.DROPDOWN_MENU, x, listY, ProfilePage.DROP_W, options.length * ProfilePage.OPTION_H + 2);
        for (int i = 0; i < options.length; i++) {
            int oy = listY + 1 + i * ProfilePage.OPTION_H;
            boolean hover = mouseX >= x && mouseX < x + ProfilePage.DROP_W && mouseY >= oy && mouseY < oy + ProfilePage.OPTION_H;
            if (hover) g.fill(x + 2, oy, x + ProfilePage.DROP_W - 2, oy + ProfilePage.OPTION_H, 0x22FFFFFF);
            ProfilePage.text(g, font, options[i].label, x + 6, oy + 3, options[i] == period ? text : muted, 0.72F);
        }
    }
}
