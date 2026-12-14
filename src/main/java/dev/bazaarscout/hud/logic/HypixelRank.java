package dev.bazaarscout.hud.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HypixelRank {
    private HypixelRank() {}

    public record Segment(String text, int rgb) {}

    private static final Pattern RANK = Pattern.compile("\\[(VIP\\+?|MVP\\+{0,2}|YOUTUBE|YT|ADMIN|MOD|GM|HELPER|OWNER|PIG\\+{3}|INNIT|MOJANG|EVENTS)\\]");

    public static List<Segment> find(List<Segment> line, String name) {
        StringBuilder plain = new StringBuilder();
        for (Segment s : line) plain.append(s.text());
        String text = plain.toString();
        Matcher word = Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(name) + "(?![A-Za-z0-9_])").matcher(text);
        if (!word.find()) return null;
        String before = text.substring(0, word.start()).stripTrailing();
        Matcher rank = RANK.matcher(before);
        int start = -1, end = -1;
        while (rank.find()) { start = rank.start(); end = rank.end(); }
        if (start < 0 || end != before.length()) return List.of();
        return slice(line, start, end);
    }

    private static List<Segment> slice(List<Segment> line, int from, int to) {
        List<Segment> out = new ArrayList<>();
        int pos = 0;
        for (Segment s : line) {
            int a = Math.max(from, pos), b = Math.min(to, pos + s.text().length());
            if (a < b) {
                String piece = s.text().substring(a - pos, b - pos);
                Segment last = out.isEmpty() ? null : out.get(out.size() - 1);
                if (last != null && last.rgb() == s.rgb()) out.set(out.size() - 1, new Segment(last.text() + piece, s.rgb()));
                else out.add(new Segment(piece, s.rgb()));
            }
            pos += s.text().length();
        }
        return out;
    }
}
