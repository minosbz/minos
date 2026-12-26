package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

final class SeenSnapshotTest {
    private SeenSnapshotTest() {}

    static void run() {
        String date = "Sun, 20 Dec 2026 11:11:47 GMT";
        SeenSnapshot seen = new SeenSnapshot(1000, date);
        check("same snapshot asks for newer only", date.equals(seen.modifiedSince(1000)), seen.modifiedSince(1000));
        check("new products ask for everything", seen.modifiedSince(0) == null, seen.modifiedSince(0));
        check("another snapshot asks for everything", seen.modifiedSince(900) == null, seen.modifiedSince(900));
        check("nothing read yet asks for everything", SeenSnapshot.NONE.modifiedSince(0) == null, SeenSnapshot.NONE.modifiedSince(0));
        check("no header asks for everything", new SeenSnapshot(1000, null).modifiedSince(1000) == null, "header sent");
    }
}
