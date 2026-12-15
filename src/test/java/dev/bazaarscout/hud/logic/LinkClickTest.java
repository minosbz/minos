package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

final class LinkClickTest {
    private LinkClickTest() {}

    static void run() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, right = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
        check("left click on Confirm links", LinkClick.of(left, 1000, true, false) == LinkClick.CONFIRM, "");
        check("left click on Cancel cancels", LinkClick.of(left, 1000, false, true) == LinkClick.CANCEL, "");
        check("left click elsewhere does nothing", LinkClick.of(left, 1000, false, false) == LinkClick.NOTHING, "");
        check("right click never links", LinkClick.of(right, 1000, true, false) == LinkClick.NOTHING, "");
        check("a click right after opening never links", LinkClick.of(left, 399, true, false) == LinkClick.NOTHING, "");
        check("clicks count once the guard is over", LinkClick.of(left, 400, true, false) == LinkClick.CONFIRM, "");
    }
}
