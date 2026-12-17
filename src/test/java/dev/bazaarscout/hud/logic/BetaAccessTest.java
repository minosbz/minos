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
        b.answered("me", false, 0, now, BetaNotice.WAITLISTED);
        check("beta: the reason is kept while refused", BetaNotice.WAITLISTED.equals(b.why) && b.refuses("me", now), "");
        b.answered("me", true, 0, now, BetaNotice.WAITLISTED);
        check("beta: no reason once let in", b.why.isEmpty(), "");
        check("beta: waitlist wording", BetaNotice.menu("waitlisted")[0].equals("You're on the waitlist.") && BetaNotice.chat("waitlisted").startsWith("You're on the waitlist."), "");
        check("beta: not linked wording names the site", BetaNotice.menu("not-linked")[1].contains("minos.bz") && BetaNotice.chat("not-linked").contains("link this account"), "");
        check("beta: private testing wording says spots open soon and names the site", BetaNotice.menu("private")[0].equals("Minos is in private testing.") && BetaNotice.menu("private")[1].contains("open soon") && BetaNotice.chat("private").contains("minos.bz"), "");
        check("beta: private testing does not send anyone to take a spot", !String.join(" ", BetaNotice.menu("private")).contains("take") && !BetaNotice.chat("private").contains("link"), "");
        check("beta: no spot, and anything unknown, reads as no spot", BetaNotice.menu("")[1].equals("You don't have a beta spot yet.") && BetaNotice.chat("whatever").contains("take one"), "");
        check("beta: no wording mentions the tester list or the Flips page", !String.join(" ", BetaNotice.menu("")).contains("tester") && !BetaNotice.chat("").contains("Flips"), "");
        b.open();
        check("beta: switched off means everyone, also much later", b.allows("alt", now + 9999 * hour) && !b.closedNow(now), "");
    }
}
