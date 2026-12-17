package dev.bazaarscout.hud.logic;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

public final class SiteAddress {
    private SiteAddress() {}

    private static final Set<String> OFFICIAL = Set.of("minos.bz");

    public static boolean trusted(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException | NullPointerException e) {
            return false;
        }
        if (uri.getScheme() == null || uri.getHost() == null || uri.getRawUserInfo() != null) return false;
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return scheme.equals("https") && OFFICIAL.contains(host) && (uri.getPort() == -1 || uri.getPort() == 443);
    }
}
