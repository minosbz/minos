package dev.bazaarscout.hud.logic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class ProductIds {
    private ProductIds() {}

    public static String shard(String id) {
        if (id != null && id.endsWith("_SHARD") && !id.endsWith("PRISMARINE_SHARD")) {
            return "SHARD_" + id.substring(0, id.length() - "_SHARD".length());
        }
        return id;
    }

    public static String fromNamesList(String name, String listed) {
        if (listed == null || listed.isBlank()) return null;
        String id = shard(listed);
        if (id.equals(listed)) return id;
        String byName = shardFromName(name);
        return byName != null ? byName : id;
    }

    private static Map<String, String> aliases;
    private static Set<String> knownShards;

    static String key(String name) {
        String k = Names.stripFormatting(name).trim().toLowerCase(Locale.ROOT);
        return k.endsWith(" shard") ? k.substring(0, k.length() - 6).trim() : k;
    }

    public static synchronized Map<String, String> aliases() {
        if (aliases == null) {
            Map<String, String> map = new HashMap<>();
            JsonObject root = resource("/assets/bazaarhud/shard-aliases.json");
            if (root != null && root.has("aliases")) {
                root.getAsJsonObject("aliases").entrySet().forEach(e -> map.put(key(e.getKey()), e.getValue().getAsString()));
            }
            aliases = Map.copyOf(map);
        }
        return aliases;
    }

    public static synchronized Set<String> knownShards() {
        if (knownShards == null) {
            Set<String> set = new HashSet<>(aliases().values());
            JsonObject root = resource("/assets/bazaarhud/shard-aliases.json");
            if (root != null && root.has("bazaarIds")) for (var e : root.getAsJsonArray("bazaarIds")) set.add(e.getAsString());
            JsonObject icons = resource("/assets/bazaarhud/flip-icons.json");
            if (icons != null) for (String id : icons.keySet()) if (id.startsWith("SHARD_")) set.add(id);
            knownShards = Set.copyOf(set);
        }
        return knownShards;
    }

    private static JsonObject resource(String path) {
        try (InputStream in = ProductIds.class.getResourceAsStream(path)) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    public static String shardFromName(String name, Map<String, String> aliases, Set<String> known) {
        String k = key(name);
        String alias = aliases.get(k);
        if (alias != null) return alias;
        if (!Names.stripFormatting(name).trim().toLowerCase(Locale.ROOT).endsWith(" shard")) return null;
        String words = k.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
        if (words.isEmpty()) return null;
        String guess = "SHARD_" + words;
        if (known.contains(guess)) return guess;
        String match = null;
        for (String id : known) {
            String tail = id.substring("SHARD_".length());
            if (!tail.isEmpty() && words.endsWith("_" + tail)) {
                if (match != null) return guess;
                match = id;
            }
        }
        return match != null ? match : guess;
    }

    public static String shardFromName(String name) {
        return shardFromName(name, aliases(), knownShards());
    }

    private static Set<String> enchantments;
    private static final java.util.regex.Pattern BOOK = java.util.regex.Pattern.compile("^(.+?)\\s+([IVXLC]+|\\d+)$");

    public static synchronized Set<String> knownEnchantments() {
        if (enchantments == null) {
            Set<String> set = new HashSet<>();
            JsonObject root = resource("/assets/bazaarhud/enchantment-ids.json");
            if (root != null && root.has("ids")) for (var e : root.getAsJsonArray("ids")) set.add(e.getAsString());
            enchantments = Set.copyOf(set);
        }
        return enchantments;
    }

    public static String bookFromName(String name, Set<String> known) {
        java.util.regex.Matcher m = BOOK.matcher(Names.itemName(name));
        if (!m.matches()) return null;
        int level = m.group(2).chars().allMatch(Character::isDigit) ? Integer.parseInt(m.group(2)) : roman(m.group(2));
        if (level <= 0) return null;
        String words = m.group(1).toUpperCase(Locale.ROOT).replace("'", "").replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
        if (words.isEmpty()) return null;
        for (String id : List.of("ENCHANTMENT_" + words + "_" + level, "ENCHANTMENT_ULTIMATE_" + words + "_" + level)) {
            if (known.contains(id)) return id;
        }
        return null;
    }

    public static String bookFromName(String name) {
        return bookFromName(name, knownEnchantments());
    }

    static int roman(String s) {
        int total = 0, prev = 0;
        for (int i = s.length() - 1; i >= 0; i--) {
            int v = switch (s.charAt(i)) { case 'I' -> 1; case 'V' -> 5; case 'X' -> 10; case 'L' -> 50; case 'C' -> 100; default -> 0; };
            if (v == 0) return 0;
            total += v < prev ? -v : v;
            prev = Math.max(prev, v);
        }
        return total;
    }

    private static final Set<String> unknown = ConcurrentHashMap.newKeySet();

    public static void reportFromSite(Collection<String> unknownIds, Collection<String> knownIds) {
        unknown.addAll(unknownIds);
        unknown.removeAll(knownIds);
    }

    public static boolean isUnknown(String productId) {
        return productId != null && unknown.contains(productId);
    }
}
