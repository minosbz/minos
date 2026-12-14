package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class SharingTest {
    private SharingTest() {}

    static void run() {
        Map<String, Sharing> saved = new HashMap<>();
        UUID main = new UUID(0, 1), alt = new UUID(0, 2);
        Sharing first = Sharing.of(saved, main);
        first.leaderboard = true;
        first.leaderboardChangedAt = 100;
        first.orders = true;
        Sharing second = Sharing.of(saved, alt);
        check("a second account starts with both off", !second.leaderboard && !second.orders, "");
        check("switching back keeps the first account's choice", Sharing.of(saved, main).leaderboard && Sharing.of(saved, main).orders, "");
        Sharing nobody = Sharing.of(saved, null);
        check("no account: off and not saved", !nobody.leaderboard && !nobody.orders && saved.size() == 2, "");
        check("the site can't switch on an account that never chose", ProfileSync.adoptShare(false, 0, true, 200) == null, "");
    }
}
