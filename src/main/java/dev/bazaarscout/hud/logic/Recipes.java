package dev.bazaarscout.hud.logic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class Recipes {
    public record Recipe(int count, Map<String, Double> inputs, Map<String, Double> npc) {}

    private final Map<String, Recipe> recipes;
    private final Map<String, Double> npcPrices;

    public Recipes(Map<String, Recipe> recipes, Map<String, Double> npcPrices) {
        this.recipes = recipes;
        this.npcPrices = npcPrices;
    }

    public static final Recipes EMPTY = new Recipes(Map.of(), Map.of());

    private static Recipes bundled;

    public static synchronized Recipes bundled() {
        if (bundled == null) {
            try (InputStream in = Recipes.class.getResourceAsStream("/assets/bazaarhud/recipes.json")) {
                bundled = in == null ? EMPTY : parse(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (Exception e) {
                bundled = EMPTY;
            }
        }
        return bundled;
    }

    public static Recipes parse(JsonObject root) {
        Map<String, Double> npc = numbers(root.getAsJsonObject("npc"));
        Map<String, Recipe> out = new HashMap<>();
        JsonObject rs = root.getAsJsonObject("recipes");
        if (rs != null) for (Map.Entry<String, JsonElement> e : rs.entrySet()) {
            JsonObject r = e.getValue().getAsJsonObject();
            int count = r.has("count") ? r.get("count").getAsInt() : 1;
            out.put(e.getKey(), new Recipe(Math.max(1, count), numbers(r.getAsJsonObject("inputs")), numbers(r.getAsJsonObject("npc"))));
        }
        return new Recipes(out, npc);
    }

    private static Map<String, Double> numbers(JsonObject o) {
        Map<String, Double> m = new HashMap<>();
        if (o != null) for (Map.Entry<String, JsonElement> e : o.entrySet()) m.put(e.getKey(), e.getValue().getAsDouble());
        return m;
    }

    public Recipe get(String productId) {
        return productId == null ? null : recipes.get(productId);
    }

    public double npcPrice(String id) {
        Double p = npcPrices.get(id);
        return p == null ? Double.NaN : p;
    }
}
