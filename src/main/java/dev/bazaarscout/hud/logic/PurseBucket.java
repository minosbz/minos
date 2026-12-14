package dev.bazaarscout.hud.logic;

public final class PurseBucket {
    private PurseBucket() {}

    public static long of(long value) {
        long v = Math.max(1_000L, value);
        long magnitude = (long) Math.pow(10, Math.max(0, (int) Math.floor(Math.log10(v)) - 1));
        return Math.round(v / (double) magnitude) * magnitude;
    }
}
