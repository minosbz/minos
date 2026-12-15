package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class TokenGuardTest {
    private TokenGuardTest() {}

    private static final Set<String> HOSTS = Set.of("minos.bz", "api.hypixel.net", "textures.minecraft.net", "github.com");
    private static final Pattern READ = Pattern.compile("(\\w+)\\s*=\\s*[\\w.()]*getAccessToken\\(\\)");
    private static final Pattern URL = Pattern.compile("https?://([A-Za-z0-9.-]+)");
    private static final Pattern NETWORK = Pattern.compile("new\\s+(?:java\\.net\\.)?(?:Socket|ServerSocket|DatagramSocket|URL)\\s*\\(|ProcessBuilder|Runtime\\s*\\.\\s*getRuntime|URLConnection|WebSocket");
    private static final Pattern COMMENT_OR_STRING = Pattern.compile(
        "\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'|(//[^\\n]*)|(/\\*[\\s\\S]*?\\*/)");

    static void run() {
        List<Path> files = sources();
        check("found the mod's sources", !files.isEmpty(), "run from the mod's folder");
        List<String> reads = new ArrayList<>();
        List<String> otherUses = new ArrayList<>();
        List<String> badHosts = new ArrayList<>();
        List<String> network = new ArrayList<>();
        for (Path file : files) {
            String code = withoutComments(read(file));
            String[] lines = code.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                String where = file.getFileName() + ":" + (i + 1);
                if (lines[i].contains("getAccessToken")) reads.add(where);
                Matcher url = URL.matcher(lines[i]);
                while (url.find()) if (!HOSTS.contains(url.group(1).toLowerCase())) badHosts.add(where + " " + url.group(1));
                if (NETWORK.matcher(lines[i]).find()) network.add(where);
            }
            Matcher read = READ.matcher(code);
            while (read.find()) {
                Matcher use = Pattern.compile("\\b" + read.group(1) + "\\b").matcher(code);
                int count = 0;
                while (use.find()) {
                    count++;
                    int lineStart = code.lastIndexOf('\n', use.start()) + 1;
                    int lineEnd = code.indexOf('\n', use.start());
                    String line = code.substring(lineStart, lineEnd < 0 ? code.length() : lineEnd);
                    boolean assignment = line.contains("getAccessToken");
                    if (assignment ? !line.trim().matches("(final\\s+)?\\w+\\s+\\w+\\s*=\\s*[\\w.()]*getAccessToken\\(\\);")
                        : !line.contains("joinServer(")) otherUses.add(file.getFileName() + ": " + line.trim());
                }
                if (count != 2) otherUses.add(file.getFileName() + ": " + read.group(1) + " appears " + count + " times, expected 2");
            }
        }
        check("the session token is read in exactly one place", reads.size() == 1, reads);
        check("the token is used only for Mojang's joinServer", otherUses.isEmpty(), otherUses);
        check("the mod names no web address beyond " + HOSTS, badHosts.isEmpty(), badHosts);
        check("the mod opens no network connection of its own", network.isEmpty(), network);
    }

    private static List<Path> sources() {
        try (Stream<Path> walk = Files.walk(Path.of("src", "main", "java"))) {
            return walk.filter(p -> p.toString().endsWith(".java")).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static String withoutComments(String source) {
        Matcher m = COMMENT_OR_STRING.matcher(source.replace("\r\n", "\n"));
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            boolean comment = m.group(1) != null || m.group(2) != null;
            m.appendReplacement(out, Matcher.quoteReplacement(comment ? "\n".repeat((int) m.group().chars().filter(c -> c == '\n').count()) : m.group()));
        }
        m.appendTail(out);
        return out.toString();
    }
}
