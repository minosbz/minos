package dev.bazaarscout.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.bazaarscout.hud.logic.IconFallback;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

final class FlipIcons {
    private static final String PACK_NAMESPACE = "hypixel_skyblock";
    private static Map<String, Identifier> packModels;
    private static Map<String, String> bundled;
    private static final Map<String, ItemStack> cache = new HashMap<>();
    private static final long PACK_RETRY_MS = 30_000L;
    private static long lastPackScan;

    private FlipIcons() {}

    static ItemStack icon(String name, String productId) {
        ItemStack real = known(name, productId);
        return real.isEmpty() ? fromSpec(IconFallback.of(productId.toUpperCase(Locale.ROOT))) : real;
    }

    static ItemStack known(String name, String productId) {
        ItemStack seen = BazaarHudClient.seenIcon(name);
        if (!seen.isEmpty()) return seen;
        String id = productId.toUpperCase(Locale.ROOT);
        ItemStack cached = cache.get(id);
        if (cached != null) return cached;
        ItemStack built = fromPack(id);
        if (built.isEmpty()) built = fromBundled(id);
        if (!built.isEmpty()) cache.put(id, built);
        return built;
    }

    static void invalidate() {
        packModels = null;
        lastPackScan = 0;
        cache.clear();
    }

    private static ItemStack fromPack(String id) {
        Map<String, Identifier> models = packModels();
        Identifier model = models.get(id);
        if (model == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.ITEM_MODEL, model);
        return stack;
    }

    private static Map<String, Identifier> packModels() {
        if (packModels != null) return packModels;
        long now = System.currentTimeMillis();
        if (now - lastPackScan < PACK_RETRY_MS) return Map.of();
        lastPackScan = now;
        Map<String, Identifier> found = new HashMap<>();
        try {
            var resources = Minecraft.getInstance().getResourceManager()
                .listResources("items", loc -> loc.getNamespace().equals(PACK_NAMESPACE) && loc.getPath().endsWith(".json"));
            for (Identifier loc : resources.keySet()) {
                String path = loc.getPath().substring("items/".length(), loc.getPath().length() - ".json".length());
                String file = path.substring(path.lastIndexOf('/') + 1).toUpperCase(Locale.ROOT);
                found.putIfAbsent(file, Identifier.fromNamespaceAndPath(PACK_NAMESPACE, path));
            }
        } catch (Exception ignored) {
        }
        if (!found.isEmpty()) packModels = found;
        return found;
    }

    private static ItemStack fromBundled(String id) {
        String entry = bundled().get(id);
        return entry == null ? ItemStack.EMPTY : fromSpec(entry);
    }

    private static ItemStack fromSpec(String entry) {
        if (entry.startsWith("skull:")) return skull(entry.substring(6));
        if (entry.startsWith("model:")) {
            Identifier model = Identifier.tryParse(entry.substring(6));
            if (model == null) return ItemStack.EMPTY;
            ItemStack stack = new ItemStack(Items.PAPER);
            stack.set(DataComponents.ITEM_MODEL, model);
            return stack;
        }
        if (entry.startsWith("item:")) entry = entry.substring(5);
        boolean glint = entry.endsWith("*");
        Identifier itemId = Identifier.tryParse(glint ? entry.substring(0, entry.length() - 1) : entry);
        if (itemId == null) return ItemStack.EMPTY;
        ItemStack stack = BuiltInRegistries.ITEM.getOptional(itemId).map(ItemStack::new).orElse(ItemStack.EMPTY);
        if (glint && !stack.isEmpty()) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    private static ItemStack skull(String hash) {
        String textures = "{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/" + hash + "\"}}}";
        JsonObject property = new JsonObject();
        property.addProperty("name", "textures");
        property.addProperty("value", Base64.getEncoder().encodeToString(textures.getBytes(StandardCharsets.UTF_8)));
        JsonArray properties = new JsonArray();
        properties.add(property);
        JsonObject profile = new JsonObject();
        profile.add("properties", properties);
        ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
        ResolvableProfile.CODEC.parse(JsonOps.INSTANCE, profile).result()
            .ifPresent(p -> stack.set(DataComponents.PROFILE, p));
        return stack;
    }

    private static Map<String, String> bundled() {
        if (bundled != null) return bundled;
        Map<String, String> map = new HashMap<>();
        try (var in = FlipIcons.class.getResourceAsStream("/assets/bazaarhud/flip-icons.json")) {
            if (in != null) {
                JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : root.entrySet()) map.put(e.getKey(), e.getValue().getAsString());
            }
        } catch (Exception ignored) {
        }
        bundled = map;
        return map;
    }
}
