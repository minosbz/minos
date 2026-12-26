package dev.bazaarscout.hud;

import dev.bazaarscout.hud.logic.Earnings;
import dev.bazaarscout.hud.logic.OrderAnalysis;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

final class ProfilePage {
    enum Period {
        TODAY("Today"), WEEK("7 days"), ALL("All time");
        final String label;
        Period(String label) { this.label = label; }
    }

    static final int GREEN = 0xFF7FD69A;
    private static final int GRAPH_FILL = 0x2E7FD69A;
    private static final int GRID = 0x2E6C788C;
    static final Identifier DROPDOWN = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/dropdown.png");
    static final Identifier DROPDOWN_MENU = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/dropdown_menu.png");
    static final int DROP_W = 56;
    static final int DROP_H = 13;
    static final int OPTION_H = 12;

    private static Period period = Period.ALL;
    private static boolean menuOpen;
    private static final long STATS_REFRESH_MS = 60_000L;
    private static final double MIN_RATE_HOURS = 1.0;
    private static Earnings.Stats cachedStats;
    private static double cachedToday;
    private static int cachedSales = -1;
    private static Period cachedPeriod;
    private static long cachedAt;
    private static long cachedFrom;
    private static Earnings cachedEarnings;
    private static String cachedWhole = "0", cachedDecimal = ".0", cachedTodayLine;

    private ProfilePage() {}

    record Area(int left, int right, int top, int bottom) {
        int dropX() { return right - DROP_W; }
        int dropY() { return top - 3; }
    }

    static void render(GuiGraphicsExtractor g, Font font, Area a, int text, int muted, int divider, int mouseX, int mouseY) {
        long now = System.currentTimeMillis();
        Earnings earnings = BazaarHudClient.earnings();
        int salesNow = earnings.claimsRecorded();
        if (cachedStats == null || cachedPeriod != period || cachedEarnings != earnings || cachedSales != salesNow
            || now - cachedAt > STATS_REFRESH_MS) {
            cachedFrom = periodStart(earnings, now);
            cachedStats = earnings.stats(cachedFrom);
            cachedToday = earnings.stats(midnight()).profit();
            cachedEarnings = earnings;
            cachedSales = salesNow;
            cachedPeriod = period;
            cachedAt = now;
            String[] parts = String.format(Locale.US, "%,.1f", cachedStats.profit()).split("[.]");
            cachedWhole = parts[0];
            cachedDecimal = "." + parts[1];
            cachedTodayLine = period != Period.TODAY && Math.round(cachedToday) != Math.round(cachedStats.profit())
                ? (cachedToday >= 0 ? "+" : "") + String.format(Locale.US, "%,.1f", cachedToday) + " today" : null;
        }
        Earnings.Stats stats = cachedStats;
        int center = (a.left + a.right) / 2;

        textCentered(g, font, "Profit", center, a.top + 18, muted, 0.72F);
        String whole = cachedWhole, decimal = cachedDecimal;
        int wholeW = Math.round(font.width(whole) * 2.0F);
        int decW = Math.round(font.width(decimal) * 1.0F);
        int bigX = center - (wholeW + decW) / 2;
        text(g, font, whole, bigX, a.top + 27, text, 2.0F);
        text(g, font, decimal, bigX + wholeW, a.top + 27 + Math.round(7 * 2.0F - 7 * 1.0F), 0xFF8F98AA, 1.0F);
        if (cachedTodayLine != null) textCentered(g, font, cachedTodayLine, center, a.top + 50, GREEN, 0.72F);

        int kpiY = a.bottom - 36;
        int top = a.top + 62;
        int bottom = kpiY - 16;
        int graphRight = a.right;
        drawGraph(g, font, earnings, a.left, top, graphRight, bottom, muted, divider, text, mouseX, mouseY);

        g.fill(a.left, kpiY, a.right, kpiY + 1, divider);
        String[][] kpis = {
            {"Profit / hour", stats.flippingHours() < MIN_RATE_HOURS ? "–" : coins(stats.profitPerHour())},
            {"Coins traded", coins(stats.traded())},
            {"Avg margin", Double.isNaN(stats.margin()) ? "–" : String.format(Locale.ROOT, "%.2fx", 1 + stats.margin())},
            {"Total flips", String.format(Locale.US, "%,d", stats.flips())},
        };
        int[] widths = new int[kpis.length];
        int used = 0;
        for (int i = 0; i < kpis.length; i++) {
            widths[i] = Math.max(Math.round(font.width(kpis[i][0]) * 0.62F), Math.round(font.width(kpis[i][1]) * 0.85F));
            used += widths[i];
        }
        float gap = Math.max(8, (a.right - a.left - used) / (float) (kpis.length - 1));
        float kx = a.left;
        for (int i = 0; i < kpis.length; i++) {
            int x = Math.round(kx);
            kx += widths[i] + gap;
            text(g, font, kpis[i][0], x, kpiY + 6, muted, 0.62F);
            text(g, font, kpis[i][1], x, kpiY + 14, text, 0.85F);
        }

        drawDropdown(g, font, a, text, muted, mouseX, mouseY);
    }

    static boolean click(Area a, double mx, double my) {
        boolean onButton = mx >= a.dropX() && mx < a.dropX() + DROP_W && my >= a.dropY() && my < a.dropY() + DROP_H;
        if (onButton) {
            menuOpen = !menuOpen;
            return true;
        }
        if (menuOpen) {
            menuOpen = false;
            int listY = a.dropY() + DROP_H + 1;
            if (mx >= a.dropX() && mx < a.dropX() + DROP_W && my >= listY && my < listY + Period.values().length * OPTION_H) {
                period = Period.values()[(int) ((my - listY) / OPTION_H)];
            }
            return true;
        }
        return false;
    }

    static void closeMenu() {
        menuOpen = false;
    }

    private static void drawDropdown(GuiGraphicsExtractor g, Font font, Area a, int text, int muted, int mouseX, int mouseY) {
        int x = a.dropX(), y = a.dropY();
        blit4x(g, DROPDOWN, x, y, DROP_W, DROP_H);
        text(g, font, period.label, x + 6, y + 4, text, 0.72F);
        if (!menuOpen) return;
        int listY = y + DROP_H + 1;
        Period[] options = Period.values();
        blit4x(g, DROPDOWN_MENU, x, listY, DROP_W, options.length * OPTION_H + 2);
        for (int i = 0; i < options.length; i++) {
            int oy = listY + 1 + i * OPTION_H;
            boolean hover = mouseX >= x && mouseX < x + DROP_W && mouseY >= oy && mouseY < oy + OPTION_H;
            if (hover) g.fill(x + 2, oy, x + DROP_W - 2, oy + OPTION_H, 0x22FFFFFF);
            text(g, font, options[i].label, x + 6, oy + 3, options[i] == period ? text : muted, 0.72F);
        }
    }

    private static final long MIN = 60_000L, HOUR = 60 * MIN, DAY = 24 * HOUR;
    private static final long[] BUCKETS = {15 * MIN, 30 * MIN, HOUR, 2 * HOUR, 3 * HOUR, 6 * HOUR, 12 * HOUR, DAY, 2 * DAY, 7 * DAY, 30 * DAY};
    private static final int MAX_POINTS = 28;
    private static final int Y_LABEL_W = 0;
    private static final int INSET = 4;
    private static final int FILL_ALPHA = 0x48;
    private static final int NOW_HOLE = 0xFF262E3C;

    private static final class Graph {
        boolean empty;
        long bucket;
        long[][] times;
        double[] totals, gains;
        double[] px, py;
        int w, h, scale;
        int[] gridY;
        boolean[] gridBase;
        String[] gridLabel;
        int[] timeX;
        String[] timeLabel;
    }

    private static final Identifier GRAPH_TEX = Identifier.fromNamespaceAndPath("bazaarhud", "dynamic/profile_graph");
    private static net.minecraft.client.renderer.texture.DynamicTexture graphTexture;
    private static Graph graph;
    private static long graphStamp = -1;

    private static void drawGraph(GuiGraphicsExtractor g, Font font, Earnings earnings,
                                  int left, int top, int right, int bottom, int muted, int divider, int text,
                                  int mouseX, int mouseY) {
        int plotL = left + Y_LABEL_W;
        int w = right - plotL, h = bottom - top;
        if (w <= 0 || h <= 0) return;
        int scale = Math.max(1, Math.min(6, Minecraft.getInstance().getWindow().getGuiScale()));
        if (graph == null || graphStamp != cachedAt || graph.w != w || graph.h != h || graph.scale != scale) {
            graph = buildGraph(font, earnings, cachedFrom, cachedAt, w, h, scale);
            graphStamp = cachedAt;
        }
        Graph gr = graph;
        if (gr.empty) {
            g.fill(left, bottom, right, bottom + 1, divider);
            textCentered(g, font, "No sales recorded yet", (left + right) / 2, (top + bottom) / 2 - 4, muted, 0.72F);
            drawTimeLabels(g, font, gr, plotL, bottom + 3, muted);
            return;
        }
        for (int i = 0; i < gr.gridY.length; i++) {
            int y = top + gr.gridY[i];
            g.fill(plotL, y, right, y + 1, gr.gridBase[i] ? divider : GRID);
            if (gr.gridLabel[i] != null) text(g, font, gr.gridLabel[i], plotL + 2, y - 6, muted, 0.62F);
        }
        int texW = w * scale, texH = h * scale;
        g.blit(RenderPipelines.GUI_TEXTURED, GRAPH_TEX, plotL, top, 0.0F, 0.0F, w, h, texW, texH, texW, texH);

        int n = gr.totals.length;
        int hover = -1;
        if (mouseX >= plotL && mouseX < right && mouseY >= top - 4 && mouseY < bottom + 4) {
            double mx = mouseX - plotL;
            double best = Double.MAX_VALUE;
            for (int k = 1; k < n; k++) if (gr.gains[k] != 0 && Math.abs(gr.px[k] - mx) < best) { best = Math.abs(gr.px[k] - mx); hover = k; }
        }
        if (hover > 0) {
            final int S = 4;
            g.pose().pushMatrix();
            g.pose().translate(plotL, top);
            g.pose().scale(1.0F / S);
            int hx = (int) Math.round(gr.px[hover] * S);
            g.fill(hx, 0, hx + 2, h * S, 0x40B6C0D1);
            dot(g, gr.px[hover] * S, gr.py[hover] * S, 2.6 * S, GREEN);
            g.pose().popMatrix();
        }
        drawTimeLabels(g, font, gr, plotL, bottom + 3, muted);
        if (hover > 0) {
            long[] t = gr.times[hover];
            hoverCard(g, font, plotL + (int) Math.round(gr.px[hover]), top + (int) Math.round(gr.py[hover]), plotL, right, top,
                bucketLabel(t[0], t[1], gr.bucket), gr.gains[hover], gr.totals[hover], text, muted);
        }
    }

    private static Graph buildGraph(Font font, Earnings earnings, long from, long now, int w, int h, int scale) {
        Graph gr = new Graph();
        gr.w = w;
        gr.h = h;
        gr.scale = scale;
        List<double[]> sales = earnings.salesSince(from);
        if (sales.isEmpty()) {
            gr.empty = true;
            timeLabels(font, gr, from, now, w);
            return gr;
        }
        long first = (long) sales.get(0)[0];
        from = Math.max(from, first - Math.max(10 * 60_000L, (now - first) / 10));

        long span = Math.max(1, now - from);
        long bucket = BUCKETS[BUCKETS.length - 1];
        for (long b : BUCKETS) if (span / b + 1 <= MAX_POINTS) { bucket = b; break; }
        long zoneOffset = ZoneId.systemDefault().getRules().getOffset(Instant.ofEpochMilli(now)).getTotalSeconds() * 1000L;
        long start = Math.floorDiv(first + zoneOffset, bucket) * bucket - zoneOffset;
        java.util.ArrayList<long[]> times = new java.util.ArrayList<>();
        java.util.ArrayList<Double> totals = new java.util.ArrayList<>();
        java.util.ArrayList<Double> gains = new java.util.ArrayList<>();
        times.add(new long[] {start, start});
        totals.add(0.0);
        gains.add(0.0);
        double cum = 0;
        int next = 0;
        for (long t = start; t < now; t += bucket) {
            long end = Math.min(t + bucket, now);
            double gain = 0;
            while (next < sales.size() && sales.get(next)[0] < end) gain += sales.get(next++)[1];
            cum += gain;
            times.add(new long[] {t, end});
            totals.add(cum);
            gains.add(gain);
        }
        int n = totals.size();
        gr.bucket = bucket;
        gr.times = times.toArray(new long[0][]);
        gr.totals = new double[n];
        gr.gains = new double[n];
        for (int k = 0; k < n; k++) { gr.totals[k] = totals.get(k); gr.gains[k] = gains.get(k); }
        double max = 0, min = 0;
        for (double v : gr.totals) { max = Math.max(max, v); min = Math.min(min, v); }

        double step = niceStep(Math.max(1, max - min) / 4);
        double yMin = Math.floor(min / step) * step;
        double yMax = Math.max(yMin + step, Math.ceil(max * 1.05 / step) * step);
        java.util.ArrayList<Integer> gy = new java.util.ArrayList<>();
        java.util.ArrayList<String> gl = new java.util.ArrayList<>();
        for (double v = yMin; v <= yMax + step / 2; v += step) {
            gy.add(h - (int) Math.round((v - yMin) / (yMax - yMin) * h));
            gl.add(v == yMin ? null : axisLabel(v));
        }
        gr.gridY = new int[gy.size()];
        gr.gridBase = new boolean[gy.size()];
        gr.gridLabel = gl.toArray(new String[0]);
        for (int i = 0; i < gy.size(); i++) { gr.gridY[i] = gy.get(i); gr.gridBase[i] = i == 0; }

        long xFrom = start, xTo = gr.times[n - 1][1];
        double xSpan = Math.max(1, xTo - xFrom);
        gr.px = new double[n];
        gr.py = new double[n];
        for (int k = 0; k < n; k++) {
            gr.px[k] = INSET + (gr.times[k][1] - xFrom) / xSpan * (w - INSET);
            gr.py[k] = h - (gr.totals[k] - yMin) / (yMax - yMin) * h;
        }
        timeLabels(font, gr, xFrom, xTo, w);
        rasterize(gr, yMin, yMax);
        return gr;
    }

    private static void rasterize(Graph gr, double yMin, double yMax) {
        int P = gr.scale, W = gr.w * P, H = gr.h * P, n = gr.totals.length;
        Raster r = new Raster(W, H);
        double[] px = new double[n], pyPt = new double[n];
        for (int k = 0; k < n; k++) { px[k] = gr.px[k] * P; pyPt[k] = gr.py[k] * P; }
        double[] py = new double[W];
        int seg = 0;
        for (int c = 0; c < W; c++) {
            double x = c + 0.5;
            while (seg < n - 2 && x > px[seg + 1]) seg++;
            double x0 = px[seg], x1 = px[seg + 1];
            double u = x1 > x0 ? Math.max(0, Math.min(1, (x - x0) / (x1 - x0))) : 1;
            py[c] = pyPt[seg] + (pyPt[seg + 1] - pyPt[seg]) * u;
        }
        double zero = H - (0 - yMin) / (yMax - yMin) * H;
        double half = 0.75 * P;
        int reach = (int) Math.ceil(half);
        for (int c = 0; c < W; c++) {
            double y = py[c];
            if (y < zero) {
                int alpha = (int) Math.round(FILL_ALPHA * Math.min(1, (zero - y) / Math.max(1, zero)));
                r.gradient(c, (int) Math.ceil(y), (int) Math.round(zero), (alpha << 24) | (GREEN & 0xFFFFFF), GREEN & 0xFFFFFF);
            }
            double lo = y - half, hi = y + half;
            for (int k = Math.max(0, c - reach); k <= Math.min(W - 1, c + reach); k++) {
                double r2 = half * half - (double) (k - c) * (k - c);
                if (r2 < 0) continue;
                double dy = Math.sqrt(r2);
                lo = Math.min(lo, py[k] - dy);
                hi = Math.max(hi, py[k] + dy);
            }
            if (c > 0) { lo = Math.min(lo, Math.min(py[c - 1], y)); hi = Math.max(hi, Math.max(py[c - 1], y)); }
            r.span(c, lo, hi, GREEN);
        }
        for (int k = 1; k < n; k++) if (gr.gains[k] != 0) r.dot(px[k], pyPt[k], 1.6 * P, GREEN);
        r.dot(px[n - 1], pyPt[n - 1], 2.6 * P, GREEN);
        r.dot(px[n - 1], pyPt[n - 1], 1.5 * P, NOW_HOLE);
        upload(r);
    }

    private static void upload(Raster r) {
        Minecraft mc = Minecraft.getInstance();
        com.mojang.blaze3d.platform.NativeImage image = graphTexture == null ? null : graphTexture.getPixels();
        boolean reuse = image != null && image.getWidth() == r.w && image.getHeight() == r.h;
        if (!reuse) image = new com.mojang.blaze3d.platform.NativeImage(r.w, r.h, false);
        for (int y = 0; y < r.h; y++) for (int x = 0; x < r.w; x++) image.setPixel(x, y, r.px[y * r.w + x]);
        if (reuse) {
            graphTexture.upload();
        } else {
            graphTexture = new net.minecraft.client.renderer.texture.DynamicTexture(() -> "bazaarhud profile graph", image);
            mc.getTextureManager().register(GRAPH_TEX, graphTexture);
        }
    }

    private static final class Raster {
        final int w, h;
        final int[] px;

        Raster(int w, int h) {
            this.w = w;
            this.h = h;
            this.px = new int[w * h];
        }

        void blend(int x, int y, int argb) {
            if (x < 0 || y < 0 || x >= w || y >= h) return;
            int sa = argb >>> 24;
            if (sa == 0) return;
            int i = y * w + x, d = px[i], da = d >>> 24;
            if (sa == 255 || da == 0) { px[i] = argb; return; }
            float s = sa / 255f, t = da / 255f * (1 - s), out = s + t;
            int rr = Math.round((((argb >> 16) & 255) * s + ((d >> 16) & 255) * t) / out);
            int gg = Math.round((((argb >> 8) & 255) * s + ((d >> 8) & 255) * t) / out);
            int bb = Math.round(((argb & 255) * s + (d & 255) * t) / out);
            px[i] = (Math.round(out * 255) << 24) | (rr << 16) | (gg << 8) | bb;
        }

        void span(int c, double y0, double y1, int color) {
            int a = color >>> 24, rgb = color & 0xFFFFFF;
            int top = (int) Math.floor(y0), bot = (int) Math.floor(y1);
            if (top == bot) {
                blend(c, top, ((int) (a * (y1 - y0)) << 24) | rgb);
                return;
            }
            blend(c, top, ((int) (a * (top + 1 - y0)) << 24) | rgb);
            for (int y = Math.max(0, top + 1); y < Math.min(h, bot); y++) blend(c, y, color);
            blend(c, bot, ((int) (a * (y1 - bot)) << 24) | rgb);
        }

        void gradient(int c, int y0, int y1, int from, int to) {
            if (y1 <= y0) return;
            int fa = from >>> 24, ta = to >>> 24;
            for (int y = Math.max(0, y0); y < Math.min(h, y1); y++) {
                double t = (y + 0.5 - y0) / (y1 - y0);
                int a = (int) Math.round(fa + (ta - fa) * t);
                blend(c, y, (a << 24) | (from & 0xFFFFFF));
            }
        }

        void dot(double cx, double cy, double r, int color) {
            for (int c = (int) Math.floor(cx - r); c <= (int) Math.ceil(cx + r); c++) {
                double dx = c + 0.5 - cx;
                double r2 = r * r - dx * dx;
                if (r2 <= 0) continue;
                double dy = Math.sqrt(r2);
                span(c, cy - dy, cy + dy, color);
            }
        }
    }

    private static void hoverCard(GuiGraphicsExtractor g, Font font, int x, int y, int minX, int maxX, int minY,
                                  String when, double gain, double total, int text, int muted) {
        String l2 = signed(gain), l3 = "Total " + coins(total);
        int w = Math.round(Math.max(font.width(l2) * 0.8F, font.width(l3) * 0.62F)) + 12;
        int h = 27;
        int cx = x + 6 + w > maxX ? x - 6 - w : x + 6;
        cx = Math.max(minX, cx);
        int cy = Math.max(minY, Math.min(y - h / 2, y - 4));
        roundedBox(g, cx, cy, w, h, 3.5F, 0xF8282F3F, 0x3CFFFFFF);
        text(g, font, l2, cx + 6, cy + 6, gain >= 0 ? GREEN : 0xFFFF8A8A, 0.8F);
        text(g, font, l3, cx + 6, cy + 17, 0xFFD3DAE6, 0.62F);
    }

    private static String bucketLabel(long from, long to, long bucket) {
        ZoneId zone = ZoneId.systemDefault();
        var a = Instant.ofEpochMilli(from).atZone(zone);
        var b = Instant.ofEpochMilli(to).atZone(zone);
        if (bucket >= DAY) return DateTimeFormatter.ofPattern("EEE MMM d", Locale.ENGLISH).format(a);
        DateTimeFormatter hm = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
        String day = a.toLocalDate().equals(LocalDate.now(zone)) ? "" : DateTimeFormatter.ofPattern("EEE ", Locale.ENGLISH).format(a);
        return day + hm.format(a) + "–" + hm.format(b);
    }

    private static void timeLabels(Font font, Graph gr, long from, long to, int width) {
        long span = Math.max(1, to - from);
        long[] steps = {15 * MIN, 30 * MIN, HOUR, 2 * HOUR, 3 * HOUR, 6 * HOUR, 12 * HOUR, DAY, 2 * DAY, 7 * DAY, 14 * DAY, 30 * DAY, 90 * DAY};
        long step = steps[steps.length - 1];
        for (long s : steps) if (span / s <= 4) { step = s; break; }
        ZoneId zone = ZoneId.systemDefault();
        long off = zone.getRules().getOffset(Instant.ofEpochMilli(from)).getTotalSeconds() * 1000L;
        String pattern = step < DAY ? (span > DAY ? "EEE HH:mm" : "HH:mm") : step < 7 * DAY ? "EEE" : "MMM d";
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH);
        java.util.ArrayList<Integer> xs = new java.util.ArrayList<>();
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        int lastEnd = Integer.MIN_VALUE;
        for (long t = Math.floorDiv(from + off + step - 1, step) * step - off; t <= to; t += step) {
            String label = fmt.format(Instant.ofEpochMilli(t).atZone(zone));
            int lw = Math.round(font.width(label) * 0.62F);
            int x = (int) Math.round((t - from) / (double) span * width) - lw / 2;
            x = Math.max(0, Math.min(width - lw, x));
            if (x < lastEnd + 6) continue;
            xs.add(x);
            labels.add(label);
            lastEnd = x + lw;
        }
        gr.timeX = xs.stream().mapToInt(Integer::intValue).toArray();
        gr.timeLabel = labels.toArray(new String[0]);
    }

    private static void drawTimeLabels(GuiGraphicsExtractor g, Font font, Graph gr, int left, int y, int muted) {
        for (int i = 0; i < gr.timeX.length; i++) text(g, font, gr.timeLabel[i], left + gr.timeX[i], y, muted, 0.62F);
    }

    private static String axisLabel(double v) {
        double a = Math.abs(v);
        String unit = a >= 1e9 ? "B" : a >= 1e6 ? "M" : a >= 1e3 ? "k" : "";
        double scaled = a >= 1e9 ? v / 1e9 : a >= 1e6 ? v / 1e6 : a >= 1e3 ? v / 1e3 : v;
        String num = Math.abs(scaled - Math.rint(scaled)) < 1e-6 ? String.valueOf((long) Math.rint(scaled))
            : String.format(Locale.ROOT, "%.1f", scaled);
        return num + unit;
    }

    private static double niceStep(double raw) {
        double mag = Math.pow(10, Math.floor(Math.log10(raw)));
        double f = raw / mag;
        double nice = f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10;
        return nice * mag;
    }

    private static void roundedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, float r, int fill, int border) {
        final int S = 4;
        int W = w * S, H = h * S;
        double R = r * S, b = S;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(1.0F / S);
        int c0 = (int) Math.ceil(R - 0.5), c1 = (int) Math.floor(W - R - 0.5);
        if (c1 >= c0) {
            g.fill(c0, 0, c1 + 1, H, border);
            g.fill(c0, (int) b, c1 + 1, H - (int) b, fill);
        }
        for (int c = 0; c < W; c++) {
            if (c >= c0 && c <= c1) continue;
            double cx = c + 0.5;
            double outer = inset(cx, W, R);
            softSpan(g, c, outer, H - outer, border);
            if (cx < b || cx > W - b) continue;
            double inner = b + inset(cx - b, W - 2 * b, R - b);
            softSpan(g, c, inner, H - inner, fill);
        }
        g.pose().popMatrix();
    }

    private static double inset(double x, double W, double R) {
        double d = x < R ? R - x : x > W - R ? x - (W - R) : 0;
        return d <= 0 ? 0 : R - Math.sqrt(Math.max(0, R * R - d * d));
    }

    private static void dot(GuiGraphicsExtractor g, double cx, double cy, double r, int color) {
        for (int c = (int) Math.floor(cx - r); c <= (int) Math.ceil(cx + r); c++) {
            double dx = c + 0.5 - cx;
            double r2 = r * r - dx * dx;
            if (r2 <= 0) continue;
            double dy = Math.sqrt(r2);
            softSpan(g, c, cy - dy, cy + dy, color);
        }
    }

    private static void softSpan(GuiGraphicsExtractor g, int c, double y0, double y1, int color) {
        int a = color >>> 24, rgb = color & 0xFFFFFF;
        int top = (int) Math.floor(y0), bot = (int) Math.floor(y1);
        if (top == bot) {
            g.fill(c, top, c + 1, top + 1, ((int) (a * (y1 - y0)) << 24) | rgb);
            return;
        }
        g.fill(c, top, c + 1, top + 1, ((int) (a * (top + 1 - y0)) << 24) | rgb);
        if (bot > top + 1) g.fill(c, top + 1, c + 1, bot, color);
        g.fill(c, bot, c + 1, bot + 1, ((int) (a * (y1 - bot)) << 24) | rgb);
    }

    private static long periodStart(Earnings earnings, long now) {
        return switch (period) {
            case TODAY -> midnight();
            case WEEK -> now - 7 * 24 * 3_600_000L;
            case ALL -> {
                double first = earnings.firstRecordMs();
                yield Double.isNaN(first) ? now - 3_600_000L : (long) first;
            }
        };
    }

    static long midnight() {
        return LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    static String coins(double value) {
        return String.format(Locale.US, "%,d", Math.round(value));
    }

    static String signed(double value) {
        return (value >= 0 ? "+" : "") + coins(value);
    }

    static void blit4x(GuiGraphicsExtractor g, Identifier tex, int x, int y, int w, int h) {
        g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, 0.0F, 0.0F, w, h, w * 4, h * 4, w * 4, h * 4);
    }

    static void textCentered(GuiGraphicsExtractor g, Font font, String value, int centerX, int y, int color, float scale) {
        text(g, font, value, centerX - Math.round(font.width(value) * scale / 2), y, color, scale);
    }

    static void text(GuiGraphicsExtractor g, Font font, String value, int x, int y, int color, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        g.text(font, value, 0, 0, color, false);
        g.pose().popMatrix();
    }
}
