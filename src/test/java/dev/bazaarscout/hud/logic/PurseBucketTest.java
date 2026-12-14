package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

final class PurseBucketTest {
    private PurseBucketTest() {}

    static void run() {
        same(48_700_000L, 49_000_000L);
        same(48_200_000L, 48_000_000L);
        same(99_600_000L, 100_000_000L);
        same(10_000_000L, 10_000_000L);
        same(0L, 1_000L);
    }

    private static void same(long purse, long want) {
        long got = PurseBucket.of(purse);
        check("purse bucket " + purse, got == want, String.valueOf(got));
    }
}
