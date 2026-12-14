package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

final class SiteAddressTest {
    private SiteAddressTest() {}

    static void run() {
        for (String ok : new String[] {
            "https://minos.bz/api/orders", "HTTPS://Minos.BZ", "https://minos.bz:443/x",
            "http://localhost:3000/api/orders", "http://127.0.0.1:3126", "http://[::1]:3000/"
        }) check("secrets allowed: " + ok, SiteAddress.trusted(ok), "refused");
        for (String bad : new String[] {
            "http://minos.bz/api/orders", "https://minos.bz.evil.com", "https://evil.com/minos.bz",
            "https://minos.bz@evil.com", "https://me@minos.bz", "https://minos.bz:8443",
            "http://localhost.evil.com", "https://other.minos.bz", "ftp://localhost", "minos.bz", "", "not a url", null
        }) check("secrets refused: " + bad, !SiteAddress.trusted(bad), "allowed");
    }
}
