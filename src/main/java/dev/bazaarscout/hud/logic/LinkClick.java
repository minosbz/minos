package dev.bazaarscout.hud.logic;

import com.mojang.blaze3d.platform.InputConstants;

public enum LinkClick {
    NOTHING, CONFIRM, CANCEL;

    public static final long IGNORE_CLICKS_MS = 400L;

    public static LinkClick of(int button, long openForMs, boolean onConfirm, boolean onCancel) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT || openForMs < IGNORE_CLICKS_MS) return NOTHING;
        return onConfirm ? CONFIRM : onCancel ? CANCEL : NOTHING;
    }
}
