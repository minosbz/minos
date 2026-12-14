package dev.bazaarscout.hud.logic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class OrderEnds {
    public enum Reason { FILLED, CANCELLED, GONE }

    public record End(String key, Reason reason, long endedAt, long filledAt, long lastOpenAt) {}

    static final double NEARLY_DONE = 0.05;
    private static final int MAX_PENDING = 100;

    private final Map<String, End> pending = new LinkedHashMap<>();

    public static End chatFill(String key, long now) {
        return new End(key, Reason.FILLED, now, now, now);
    }

    public static End cancelled(String key, long now, long lastOpenAt) {
        return new End(key, Reason.CANCELLED, now, 0, lastOpenAt);
    }

    public static End vanished(String key, long remaining, long amount, long seenFilledAt, long lastOpenAt, long now) {
        if (seenFilledAt > 0) return new End(key, Reason.FILLED, seenFilledAt, seenFilledAt, lastOpenAt);
        if (nearlyDone(remaining, amount)) return new End(key, Reason.FILLED, now, now, lastOpenAt);
        return new End(key, Reason.GONE, now, 0, lastOpenAt);
    }

    static boolean nearlyDone(long remaining, long amount) {
        return remaining <= 0 || remaining <= Math.max(1, (long) Math.floor(amount * NEARLY_DONE));
    }

    public void add(End e) {
        End old = pending.get(e.key());
        if (old != null && old.reason() == Reason.FILLED && e.reason() != Reason.FILLED) return;
        if (old != null && old.reason() == Reason.FILLED && old.filledAt() <= e.filledAt()) return;
        pending.put(e.key(), e);
        while (pending.size() > MAX_PENDING) pending.remove(pending.keySet().iterator().next());
    }

    public void revive(String key) {
        End e = pending.get(key);
        if (e != null && e.reason() == Reason.GONE) pending.remove(key);
    }

    public List<End> pending() { return new ArrayList<>(pending.values()); }

    public void ack(List<End> sent) {
        for (End e : sent) pending.remove(e.key(), e);
    }
}
