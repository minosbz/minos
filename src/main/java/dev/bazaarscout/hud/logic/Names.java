package dev.bazaarscout.hud.logic;

import java.util.Locale;
import java.util.regex.Pattern;

public final class Names {
    private static final Pattern FORMAT = Pattern.compile("§.");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private Names() {}

    public static String clean(String raw) {
        if (raw == null) return "";
        String s = raw.indexOf('§') >= 0 ? FORMAT.matcher(raw).replaceAll("") : raw;
        return needsSpaceFix(s) ? SPACES.matcher(s).replaceAll(" ").trim() : s.trim();
    }

    public static String normalize(String raw) {
        return clean(raw).toLowerCase(Locale.ROOT);
    }

    public static String itemName(String raw) {
        String s = clean(raw);
        int i = 0;
        while (i < s.length() && !Character.isLetterOrDigit(s.charAt(i))) i++;
        int j = s.length();
        while (j > i && (Character.isWhitespace(s.charAt(j - 1)) || Character.isSpaceChar(s.charAt(j - 1)))) j--;
        return s.substring(i, j);
    }

    public static String stripFormatting(String raw) {
        if (raw == null) return "";
        return raw.indexOf('§') >= 0 ? FORMAT.matcher(raw).replaceAll("") : raw;
    }

    private static boolean needsSpaceFix(String s) {
        boolean previousSpace = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                if (c != ' ' || previousSpace) return true;
                previousSpace = true;
            } else {
                previousSpace = false;
            }
        }
        return false;
    }
}
