package dev.bazaarscout.hud.logic;

public final class BetaAccess {
    public static final long GRACE_MS = 24 * 3_600_000L;
    private static final long CLOCK_SLACK_MS = 5 * 60_000L;

    public boolean known;
    public boolean closed;
    public long endsAt;
    public String account = "";
    public boolean allowed;
    public String why = "";
    public long checkedAt;

    public void open() {
        known = true;
        closed = false;
        endsAt = 0;
        account = "";
        allowed = false;
        why = "";
        checkedAt = 0;
    }

    public void answered(String account, boolean allowed, long endsAt, long now) {
        answered(account, allowed, endsAt, now, "");
    }

    public void answered(String account, boolean allowed, long endsAt, long now, String why) {
        known = true;
        this.why = allowed || why == null ? "" : why;
        closed = true;
        this.endsAt = endsAt;
        this.account = account;
        this.allowed = allowed;
        checkedAt = now;
    }

    public boolean closedNow(long now) {
        return known && closed && (endsAt <= 0 || now < endsAt);
    }

    public boolean allows(String player, long now) {
        if (!known) return false;
        if (!closedNow(now)) return true;
        return answeredFor(player) && allowed && now - checkedAt < GRACE_MS && checkedAt - now < CLOCK_SLACK_MS;
    }

    public boolean refuses(String player, long now) {
        return closedNow(now) && answeredFor(player) && !allowed;
    }

    private boolean answeredFor(String player) {
        return !account.isEmpty() && account.equals(player);
    }
}
