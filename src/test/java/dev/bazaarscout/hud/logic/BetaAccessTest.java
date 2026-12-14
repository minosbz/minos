package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

final class BetaAccessTest {
    private BetaAccessTest() {}

    static void run() {
        long now = 1_800_000_000_000L, hour = 3_600_000L;
        BetaAccess b = new BetaAccess();
        check("beta: locked until the site has answered", !b.allows("me", now) && !b.refuses("me", now) && !b.closedNow(now), "");
        b.answered("me", true, 0, now);
        check("beta: a tester gets in", b.allows("me", now) && b.closedNow(now), "");
        check("beta: another account on the same PC doesn't", !b.allows("alt", now) && !b.refuses("alt", now), "");
        check("beta: a tester survives a short outage", b.allows("me", now + 23 * hour), "");
        check("beta: but not a day without an answer", !b.allows("me", now + 24 * hour), "");
        check("beta: turning the clock back doesn't help", !b.allows("me", now - hour), "");
        b.answered("me", false, now + 5 * hour, now);
        check("beta: taken off the list", !b.allows("me", now) && b.refuses("me", now), "");
        check("beta: opens by itself at the end date", b.allows("me", now + 5 * hour) && b.allows("alt", now + 5 * hour) && !b.closedNow(now + 5 * hour), "");
        b.open();
        check("beta: switched off means everyone, also much later", b.allows("alt", now + 9999 * hour) && !b.closedNow(now), "");
    }
}
