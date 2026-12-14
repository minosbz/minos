package dev.bazaarscout.hud.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ProfileSync {
    public static Boolean adoptShare(boolean localOn, long localChangedAt, boolean siteOn, long siteChangedAt) {
        if (siteChangedAt <= localChangedAt || siteOn == localOn || siteOn && localChangedAt <= 0) return null;
        return siteOn;
    }

    private ProfileSync() {}

    public static String signature(double[] h) {
        return String.format(Locale.ROOT, "%d|%d|%d|%d|%.2f", Math.round(h[1]), Math.round(h[2]), Math.round(h[3]), Math.round(h[4]), h[5]);
    }

    public static List<double[]> changed(List<double[]> hourly, Map<Long, String> sent, int max, long nowMs) {
        List<double[]> out = new ArrayList<>();
        for (int i = hourly.size() - 1; i >= 0 && out.size() < max; i--) {
            double[] h = hourly.get(i);
            String sig = signature(h), old = sent.get((long) h[0]);
            if (sig.equals(old)) continue;
            if (nowMs < h[0] + Earnings.SLOT_MS && sales(sig).equals(old == null ? "0|0|0|0" : sales(old))) continue;
            out.add(h);
        }
        return out;
    }

    private static String sales(String signature) {
        return signature.substring(0, Math.max(0, signature.lastIndexOf('|')));
    }
}
