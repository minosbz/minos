package dev.bazaarscout.hud.logic;

import java.util.Map;
import java.util.UUID;

public final class Sharing {
    public boolean leaderboard;
    public long leaderboardChangedAt;
    public boolean orders;

    public static Sharing of(Map<String, Sharing> byAccount, UUID account) {
        return account == null ? new Sharing() : byAccount.computeIfAbsent(account.toString(), k -> new Sharing());
    }
}
