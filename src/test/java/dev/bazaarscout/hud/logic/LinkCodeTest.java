package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

final class LinkCodeTest {
    private LinkCodeTest() {}

    static void run() {
        check("link code with dash", LinkCode.clean("K7Q-2MX").equals("K7Q2MX"), LinkCode.clean("K7Q-2MX"));
        check("link code lowercase, no dash", LinkCode.clean("k7q2mx").equals("K7Q2MX"), LinkCode.clean("k7q2mx"));
        check("link code with spaces", LinkCode.clean(" k7q 2mx ").equals("K7Q2MX"), LinkCode.clean(" k7q 2mx "));
        check("plausible code", LinkCode.plausible("k7q-2mx"), "");
        check("too short is not a code", !LinkCode.plausible("k7"), "");
        check("symbols are not a code", !LinkCode.plausible("K7Q!2MX"), "");
        check("nothing is not a code", !LinkCode.plausible(null) && !LinkCode.plausible("  "), "");
    }
}
