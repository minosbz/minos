package dev.bazaarscout.hud.logic;

public final class BetaNotice {
    public static final String NOT_LINKED = "not-linked";
    public static final String WAITLISTED = "waitlisted";
    public static final String PRIVATE = "private";

    private BetaNotice() {}

    public static String[] menu(String why) {
        if (NOT_LINKED.equals(why)) {
            return new String[] {"Minos is in closed beta.", "Sign up at minos.bz, then link this account to join."};
        }
        if (WAITLISTED.equals(why)) {
            return new String[] {"You're on the waitlist.", "You'll get in by yourself when a spot opens."};
        }
        if (PRIVATE.equals(why)) {
            return new String[] {"Minos is in private testing.", "Public spots open soon. Find out first at minos.bz."};
        }
        return new String[] {"Minos is in closed beta.", "You don't have a beta spot yet.", "Log in at minos.bz to take one."};
    }

    public static String chat(String why) {
        if (NOT_LINKED.equals(why)) return "Minos is in closed beta. Sign up at minos.bz, then link this account to join.";
        if (WAITLISTED.equals(why)) return "You're on the waitlist. You'll get in by yourself when a spot opens.";
        if (PRIVATE.equals(why)) return "Minos is in private testing. Public spots open soon. Find out first at minos.bz.";
        return "You don't have a beta spot yet. Log in at minos.bz to take one.";
    }
}
