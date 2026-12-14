package dev.bazaarscout.hud.logic;

import dev.bazaarscout.hud.logic.OrderAnalysis.Result;
import dev.bazaarscout.hud.logic.OrderAnalysis.Status;
import java.util.Collection;

public final class PollCadence {
    private PollCadence() {}

    public static final long FAST_MS = 20_000L;
    public static final long IDLE_MS = 3 * 60_000L;
    public static final long UNFOCUSED_MS = 10 * 60_000L;
    static final double NEAR_HOURS = 0.5;

    public static final long JUST_CHANGED_MS = 2 * 60_000L;

    public static long intervalMs(boolean focused, boolean bazaarOpen, long sinceChangeMs, Collection<Result> results) {
        if (!focused) return UNFOCUSED_MS;
        if (bazaarOpen || sinceChangeMs < JUST_CHANGED_MS || anyNear(results)) return FAST_MS;
        return IDLE_MS;
    }

    public static boolean near(Result r) {
        if (r == null || r.status() == Status.FILLED || r.status() == Status.EXPIRED) return false;
        return r.holdHours() > 0 && r.holdHours() < NEAR_HOURS;
    }

    static boolean anyNear(Collection<Result> results) {
        for (Result r : results) if (near(r)) return true;
        return false;
    }
}
