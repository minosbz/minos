package dev.bazaarscout.hud.logic;

import java.util.Locale;

public final class LinkCode {
    private LinkCode() {}

    public static final String HINT = "Log in on the site, get a code on your Profile page, then type /minos link <code> here.";

    public static String clean(String typed) {
        return typed == null ? "" : typed.replaceAll("[\s-]", "").toUpperCase(Locale.ROOT);
    }

    public static boolean plausible(String typed) {
        return clean(typed).matches("[A-Z0-9]{4,16}");
    }
}
