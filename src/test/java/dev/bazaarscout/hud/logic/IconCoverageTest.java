package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class IconCoverageTest {
    private IconCoverageTest() {}

    static void run() {
        String icons = resource("/assets/bazaarhud/flip-icons.json");
        List<String> products = resource("/bazaar-products.txt").lines().toList();
        List<String> blank = products.stream()
            .filter(id -> !icons.contains("\"" + id + "\":"))
            .filter(id -> IconFallback.of(id).endsWith(":paper") && !id.equals("SLEEPY_HOLLOW"))
            .toList();
        check("every product has a bundled or fitting icon", blank.isEmpty(), blank.toString());
        check("wilted rose", icons.contains("\"ENDSTONE_ROSE\":\"item:minecraft:poppy*\""), "");
        check("copper block", icons.contains("\"ENCHANTED_COPPER_BLOCK\":\"item:minecraft:copper_block*\""), "");
    }

    private static String resource(String path) {
        try (InputStream in = IconCoverageTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
