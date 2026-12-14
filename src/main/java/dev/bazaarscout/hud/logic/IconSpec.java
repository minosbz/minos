package dev.bazaarscout.hud.logic;

public final class IconSpec {
    private IconSpec() {}

    public static String of(String skinHash, String model, String itemId, boolean isProduct) {
        if (skinHash != null && !skinHash.isEmpty()) return "skull:" + skinHash;
        if (model != null && !model.startsWith("minecraft:")) return "model:" + model;
        if (isProduct && itemId != null && !itemId.isEmpty()) return "item:" + itemId;
        return null;
    }
}
