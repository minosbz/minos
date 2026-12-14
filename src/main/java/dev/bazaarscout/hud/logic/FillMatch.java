package dev.bazaarscout.hud.logic;

import dev.bazaarscout.hud.logic.OrderAnalysis.Side;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

public final class FillMatch {
    private FillMatch() {}

    public record Candidate(String key, Side side, String item, String productId, long amount, long remaining, double price) {}

    public static String pick(Side side, String item, String productId, long units, List<Candidate> orders) {
        String name = Names.normalize(item);
        Predicate<Candidate> same = c -> c.side() == side && c.remaining() > 0
            && (Names.normalize(c.item()).equals(name) || (productId != null && productId.equals(c.productId())));
        List<Predicate<Candidate>> tiers = List.of(c -> c.amount() == units, c -> c.remaining() == units, c -> true);
        Comparator<Candidate> byPrice = Comparator.comparingDouble(Candidate::price);
        if (side == Side.BUY) byPrice = byPrice.reversed();
        for (Predicate<Candidate> tier : tiers) {
            Candidate best = orders.stream().filter(same.and(tier)).min(byPrice).orElse(null);
            if (best != null) return best.key();
        }
        return null;
    }
}
