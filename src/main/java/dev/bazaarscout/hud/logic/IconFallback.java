package dev.bazaarscout.hud.logic;

public final class IconFallback {
    private IconFallback() {}

    public static String of(String productId) {
        if (productId.startsWith("ESSENCE_")) return "item:minecraft:nether_star";
        if (productId.startsWith("SHARD_")) return "item:minecraft:prismarine_shard";
        if (productId.startsWith("ENCHANTMENT_")) return "item:minecraft:enchanted_book*";
        if (productId.startsWith("FACTION_RABBIT_")) return "item:minecraft:rabbit_foot";
        if (productId.equals("BAZAAR_COOKIE")) return "item:minecraft:cookie";
        return "item:minecraft:paper";
    }
}
