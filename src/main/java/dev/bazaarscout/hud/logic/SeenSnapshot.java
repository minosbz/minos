package dev.bazaarscout.hud.logic;

public record SeenSnapshot(long lastUpdated, String lastModified) {
    public static final SeenSnapshot NONE = new SeenSnapshot(0, null);

    public String modifiedSince(long known) {
        return known > 0 && known == lastUpdated ? lastModified : null;
    }
}
