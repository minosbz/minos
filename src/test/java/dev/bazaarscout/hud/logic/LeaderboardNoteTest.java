package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

final class LeaderboardNoteTest {
    private LeaderboardNoteTest() {}

    static void run() {
        String none = LeaderboardNote.missing(0, "this week", "", false);
        check("no flips: nothing is being added", none.equals("No flips this week yet. Sell one to get on the board."), none);
        String all = LeaderboardNote.missing(0, "of all time", "", false);
        check("no flips ever", all.equals("No flips recorded yet. Sell one to get on the board."), all);
        String waiting = LeaderboardNote.missing(3, "today", "", false);
        check("flips not uploaded yet", waiting.equals("Your flips show here after the next upload."), waiting);
        String failed = LeaderboardNote.missing(0, "today", "site said 500", false);
        String held = LeaderboardNote.missing(3, "today", "", true);
        check("held for review", held.contains("being checked"), held);
        double[] board = {300, 200, 100};
        check("rank between entries", LeaderboardNote.wouldRank(board, 250, 10) == 2, "");
        check("rank at the end of a short list", LeaderboardNote.wouldRank(board, 50, 10) == 4, "");
        check("below a full list has no rank", LeaderboardNote.wouldRank(board, 50, 3) == 0, "");
        String claim = LeaderboardNote.unlinked(5, 4, "this week");
        check("claim line", claim.equals("You'd be #4 this week. Link to claim it."), claim);
        String join = LeaderboardNote.unlinked(0, 1, "today");
        check("no flips: no rank claimed", join.equals("Link your account to join the board."), join);
        check("upload error wins", failed.equals("Couldn't upload your stats: site said 500"), failed);
    }
}
