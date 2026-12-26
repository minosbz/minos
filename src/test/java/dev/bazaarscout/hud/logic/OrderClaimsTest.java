package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

import java.util.List;

final class OrderClaimsTest {
    private OrderClaimsTest() {}

    static void run() {
        long mythic = OrderClaims.fromLore(List.of("Filled: 1,600/2k (80%)", "You have 3,969,750 coins to claim!"), true, 6700, 1600, 2000);
        check("sell claim from coins to claim", mythic == 1000, mythic);
        long teeth = OrderClaims.fromLore(List.of("You have 1,533 items to claim!"), false, 5900, 2000, 2000);
        check("buy claim from items to claim", teeth == 467, teeth);
        long none = OrderClaims.fromLore(List.of("Filled: 64/1,092 (5.8%)"), true, 6500, 64, 1092);
        check("no line: all claimed", none == 64, none);
        long unsold = OrderClaims.fromLore(List.of(), true, 6500, 0, 1092);
        check("nothing sold yet", unsold == 0, unsold);
        long odd = OrderClaims.fromLore(List.of("Filled: 2,000/2k 100%!"), true, 6700, 2000, 2000);
        check("filled without a line: wording changed", odd == OrderClaims.UNKNOWN, odd);
        long wrongKind = OrderClaims.fromLore(List.of("You have 5 items to claim!"), true, 6700, 100, 200);
        check("items on a sell offer: unknown", wrongKind == OrderClaims.UNKNOWN, wrongKind);

        List<OrderClaims.Candidate> two = List.of(
            new OrderClaims.Candidate("a", 3000, 192, 0),
            new OrderClaims.Candidate("b", 3100, 1405, 0));
        String b = OrderClaims.pick(two, true, 192, 192 * 3100 * 0.9875);
        check("claim goes to the order at its price", "b".equals(b), b);
        String a = OrderClaims.pick(two, true, 192, 192 * 3000 * 0.9875);
        check("and the other one", "a".equals(a), a);
        String tooMany = OrderClaims.pick(two, true, 1500, 1500 * 3100 * 0.9875);
        check("more than either has waiting: none", tooMany == null, tooMany);
        String unknown = OrderClaims.pick(List.of(new OrderClaims.Candidate("c", 3000, 500, OrderClaims.UNKNOWN)), true, 10, 29625);
        check("unknown claims stay unknown", unknown == null, unknown);
    }
}
