package dev.bazaarscout.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.bazaarscout.hud.logic.HypixelRank;
import dev.bazaarscout.hud.logic.HypixelRank.Segment;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

final class RankReader {
    private RankReader() {}

    private static List<Segment> last;

    static void attach(JsonObject body) {
        List<Segment> rank = read();
        if (rank != null) last = rank;
        if (last == null) return;
        JsonArray out = new JsonArray();
        for (Segment s : last) {
            JsonObject o = new JsonObject();
            o.addProperty("t", s.text());
            if (s.rgb() >= 0) o.addProperty("c", String.format("#%06X", s.rgb()));
            out.add(o);
        }
        body.add("rank", out);
    }

    private static List<Segment> read() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || mc.player == null) return null;
        String name = mc.getUser().getName();
        for (PlayerInfo info : connection.getListedOnlinePlayers()) {
            Component display = info.getTabListDisplayName();
            if (display == null) continue;
            List<Segment> line = new ArrayList<>();
            display.visit((style, text) -> {
                if (!text.isEmpty()) line.add(new Segment(text, style.getColor() == null ? -1 : style.getColor().getValue()));
                return Optional.empty();
            }, Style.EMPTY);
            List<Segment> rank = HypixelRank.find(line, name);
            if (rank != null) return rank;
        }
        return null;
    }
}
