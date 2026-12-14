package dev.bazaarscout.hud.logic;

public final class LeaderboardNote {
    private LeaderboardNote() {}

    public static int wouldRank(double[] listed, double mine, int limit) {
        int rank = 1;
        for (double profit : listed) if (profit > mine) rank++;
        return rank <= limit ? rank : 0;
    }

    public static String unlinked(int flips, int rank, String when) {
        if (flips > 0 && rank > 0) return "You'd be #" + rank + " " + when + ". Link to claim it.";
        return "Link your account to join the board.";
    }

    public static String missing(int flips, String when, String uploadError, boolean underReview) {
        if (!uploadError.isEmpty()) return "Couldn't upload your stats: " + uploadError;
        if (underReview) return "Your numbers are being checked before they show here.";
        if (flips > 0) return "Your flips show here after the next upload.";
        String period = when.equals("of all time") ? "recorded" : when;
        return "No flips " + period + " yet. Sell one to get on the board.";
    }
}
